package de.example.pokemoncollection.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.example.pokemoncollection.PokemonCollectionApplication
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.model.CardCorpusIndex
import de.example.pokemoncollection.data.repository.CardCorpusRepository
import de.example.pokemoncollection.data.price.CardPriceEntity
import de.example.pokemoncollection.data.price.CardPriceHistoryEntity
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PriceHistoryPoint(
    val day: String,
    val value: Double,
    val coveredEntries: Int,
    val totalEntries: Int
)

data class PriceOverviewCard(
    val key: String,
    val sourceEntry: CollectionEntryEntity,
    val imageUrl: String? = null,
    val cardName: String,
    val englishName: String?,
    val setName: String,
    val setSearchAliases: List<String> = emptyList(),
    val cardNumber: String?,
    val variantName: String,
    val finish: String?,
    val originalCatalog: String,
    val quantity: Int,
    val currentPrice: Double?,
    val currentPriceDay: String?,
    val currentSourceCatalog: String?,
    val hasManualPrice: Boolean = false,
    val isExcludedFromValuation: Boolean = false,
    val lowestPrice: Double?,
    val lowestPriceDay: String?,
    val lowestSourceCatalog: String?,
    val highestPrice: Double?,
    val highestPriceDay: String?,
    val highestSourceCatalog: String?,
    val historyValueCount: Int,
    val setLogoUrl: String? = null,
    val setSymbolUrl: String? = null,
    val setCardOrder: Int? = null,
    val isSetCardOrderLoaded: Boolean = false
) {
    val hasPriceData: Boolean
        get() = currentPrice != null || historyValueCount > 0
}

data class HomeUiState(
    val totalCardCount: Int = 0,
    val uniqueCardCount: Int = 0,
    val setCount: Int = 0,
    val collectionValue: Double? = null,
    val pricedEntryCount: Int = 0,
    val unpricedEntryCount: Int = 0,
    val excludedEntryCount: Int = 0,
    val priceDay: String? = null,
    val priceHistory: List<PriceHistoryPoint> = emptyList(),
    val pricedCards: List<PriceOverviewCard> = emptyList(),
    val unpricedCards: List<PriceOverviewCard> = emptyList(),
    val isLoading: Boolean = true
)

class HomeViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val app = application as PokemonCollectionApplication
    private val collectionRepository = app.collectionRepository
    private val priceDao = app.database.cardPriceDao()
    private val cardCorpusRepository = CardCorpusRepository()
    private val cardCorpusIndex = MutableStateFlow<CardCorpusIndex?>(null)
    private val setAssets = MutableStateFlow<Map<String, PriceOverviewSetAssets>>(emptyMap())
    private val setCardOrders = MutableStateFlow<Map<String, Map<String, Int>>>(emptyMap())
    private val requestedSetCardOrders = mutableSetOf<String>()

    private val _isRefreshingPrices = MutableStateFlow(false)
    val isRefreshingPrices = _isRefreshingPrices.asStateFlow()

    private val _priceSyncError = MutableStateFlow<String?>(null)
    val priceSyncError = _priceSyncError.asStateFlow()

    init {
        // Der erste WorkManager-Lauf kann stattgefunden haben, bevor Karten
        // zur Sammlung hinzugefügt wurden. Beim Öffnen des Homescreens deshalb
        // erneut synchronisieren.
        refreshPrices()
        viewModelScope.launch {
            try {
                cardCorpusIndex.value = withContext(Dispatchers.IO) {
                    cardCorpusRepository.getIndex()
                }
            } catch (exception: kotlinx.coroutines.CancellationException) {
                throw exception
            } catch (_: Exception) {
                // Die Preisübersicht bleibt auch ohne Bildindex nutzbar.
            }
        }

        viewModelScope.launch {
            collectionRepository.getAllEntries()
                .map { entries ->
                    entries
                        .map { it.catalog to it.setId }
                        .distinct()
                        .sortedWith(compareBy({ it.first }, { it.second }))
                }
                .distinctUntilChanged()
                .collectLatest { setKeys ->
                    loadSetAssets(setKeys)
                }
        }
    }

    /**
     * Lädt dieselben Set-Logos und -Symbole, die auch in "Meine Sammlung"
     * für die Set-Überschriften verwendet werden.
     */
    private suspend fun loadSetAssets(setKeys: List<Pair<String, String>>) {
        if (setKeys.isEmpty()) {
            setAssets.value = emptyMap()
            return
        }

        val index = cardCorpusIndex.value ?: try {
            cardCorpusRepository.getIndex().also { cardCorpusIndex.value = it }
        } catch (exception: kotlinx.coroutines.CancellationException) {
            throw exception
        } catch (_: Exception) {
            null
        }

        val setsByCatalog = mutableMapOf<String, List<de.example.pokemoncollection.data.model.CardCorpusSet>>()
        setKeys.map { it.first }.distinct().forEach { catalogId ->
            val catalog = CardCorpusCatalog.entries.firstOrNull { it.id == catalogId }
                ?: return@forEach

            try {
                setsByCatalog[catalogId] = cardCorpusRepository.getSets(catalog)
            } catch (exception: kotlinx.coroutines.CancellationException) {
                throw exception
            } catch (_: Exception) {
                // Die Preisübersicht bleibt auch ohne Set-Metadaten verwendbar.
            }
        }

        val loadedAssets = mutableMapOf<String, PriceOverviewSetAssets>()
        for ((catalogId, setId) in setKeys) {
            val set = setsByCatalog[catalogId]?.firstOrNull { it.id == setId }
                ?: continue

            loadedAssets[createSetKey(catalogId, setId)] = PriceOverviewSetAssets(
                logoUrl = if (index != null) {
                    set.logo?.let { cardCorpusRepository.getImageUrl(it, index) }
                } else {
                    null
                },
                symbolUrl = if (index != null) {
                    set.symbol?.let { cardCorpusRepository.getImageUrl(it, index) }
                } else {
                    null
                },
                setSearchAliases = listOfNotNull(set.id, set.code, set.printedCode)
                    .filter { it.isNotBlank() }
                    .distinct()
            )
        }

        setAssets.value = loadedAssets
    }

    /** Lädt die originale Kartenreihenfolge eines Sets wie in "Meine Sammlung". */
    fun loadSetCardOrder(catalogId: String, setId: String) {
        val key = createSetKey(catalogId, setId)
        val shouldLoad = synchronized(requestedSetCardOrders) {
            if (key in setCardOrders.value || key in requestedSetCardOrders) {
                false
            } else {
                requestedSetCardOrders.add(key)
                true
            }
        }
        if (!shouldLoad) return

        viewModelScope.launch {
            try {
                val cardOrder = withContext(Dispatchers.IO) {
                    cardCorpusRepository.getSet(setId).cards
                        .mapIndexed { index, card -> card.id to index }
                        .toMap()
                }
                setCardOrders.value = setCardOrders.value + (key to cardOrder)
            } catch (exception: kotlinx.coroutines.CancellationException) {
                throw exception
            } catch (_: Exception) {
                // Der UI-Ladevorgang wird abgeschlossen; dann greift die Nummernsortierung als Fallback.
                setCardOrders.value = setCardOrders.value + (key to emptyMap())
            } finally {
                synchronized(requestedSetCardOrders) {
                    requestedSetCardOrders.remove(key)
                }
            }
        }
    }

    fun refreshPrices() {
        if (_isRefreshingPrices.value) return
        viewModelScope.launch {
            _isRefreshingPrices.value = true
            _priceSyncError.value = null
            try {
                withContext(Dispatchers.IO) {
                    app.priceRepository.refreshAll()
                }
            } catch (exception: kotlinx.coroutines.CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _priceSyncError.value = exception.message ?: exception.javaClass.simpleName
            } finally {
                _isRefreshingPrices.value = false
            }
        }
    }

    private val collectionInputs = combine(
        collectionRepository.getAllEntries(),
        collectionRepository.getTotalCardCount(),
        collectionRepository.getUniqueCardCount()
    ) { entries, totalCardCount, uniqueCardCount ->
        Triple(entries, totalCardCount, uniqueCardCount)
    }

    private val pricingInputs = combine(
        priceDao.observeCurrentPrices(),
        priceDao.observeHistory(),
        priceDao.observePriceSettings()
    ) { currentPrices, history, priceSettings ->
        Triple(currentPrices, history, priceSettings)
    }

    private val baseUiState = combine(collectionInputs, pricingInputs) { collectionData, priceData ->
        val (entries, totalCardCount, uniqueCardCount) = collectionData
        val (currentPrices, history, priceSettings) = priceData

        val setCount = entries.distinctBy { it.catalog to it.setId }.size
        val priceMap = currentPrices.associateBy { priceKey(it.setId, it.cardId, it.variantId) }
        val historyByCard = history.groupBy { priceKey(it.setId, it.cardId, it.variantId) }
        val settingsMap = priceSettings.associateBy {
            priceSettingsKey(it.catalog, it.setId, it.cardId, it.variantId)
        }
        val includedEntries = entries.filter { entry ->
            settingsMap[priceSettingsKey(entry.catalog, entry.setId, entry.cardId, entry.variantId)]
                ?.excludedFromValuation != true
        }
        fun manualPriceFor(entry: CollectionEntryEntity): CardPriceSettingsEntity? =
            settingsMap[priceSettingsKey(entry.catalog, entry.setId, entry.cardId, entry.variantId)]

        fun effectivePriceFor(entry: CollectionEntryEntity): Double? =
            manualPriceFor(entry)?.manualPrice
                ?: priceMap[priceKey(entry.setId, entry.cardId, entry.variantId)]?.price

        val pricedEntries = includedEntries.filter { effectivePriceFor(it) != null }
        val currentValue = if (entries.isEmpty() || includedEntries.isEmpty()) {
            0.0
        } else if (pricedEntries.isEmpty()) {
            null
        } else {
            pricedEntries.sumOf { entry ->
                (effectivePriceFor(entry) ?: 0.0) * entry.quantity
            }
        }

        val overviewCards = entries.map { entry ->
            val key = priceKey(entry.setId, entry.cardId, entry.variantId)
            val current = priceMap[key]
            val settings = manualPriceFor(entry)
            val manualPrice = settings?.manualPrice
            val effectivePriceDay = if (manualPrice != null) {
                settings.manualPriceUpdatedAt?.let(::manualPriceDay)
            } else {
                current?.priceDay
            }
            val historicalValues = historyByCard[key].orEmpty()
            val observations = buildList {
                historicalValues.forEach { row ->
                    add(
                        PriceObservation(
                            day = row.day,
                            price = row.price,
                            sourceCatalog = row.sourceCatalog.takeIf { it.isNotBlank() }
                        )
                    )
                }
                current?.takeIf { manualPrice == null }?.let { row ->
                    add(
                        PriceObservation(
                            day = row.priceDay,
                            price = row.price,
                            sourceCatalog = row.sourceCatalog.takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
            val lowest = observations.minWithOrNull(
                compareBy<PriceObservation> { it.price }.thenByDescending { it.day }
            )
            val highest = observations.maxWithOrNull(
                compareBy<PriceObservation> { it.price }.thenBy { it.day }
            )

            PriceOverviewCard(
                key = "$key\u0000${entry.catalog}",
                sourceEntry = entry,
                cardName = entry.cardName,
                englishName = entry.englishName,
                setName = entry.setName,
                cardNumber = entry.cardNumber,
                variantName = entry.variantName,
                finish = entry.finish,
                originalCatalog = entry.catalog,
                quantity = entry.quantity,
                currentPrice = manualPrice ?: current?.price,
                currentPriceDay = effectivePriceDay,
                currentSourceCatalog = if (manualPrice == null) {
                    current?.sourceCatalog?.takeIf { it.isNotBlank() }
                } else {
                    null
                },
                hasManualPrice = manualPrice != null,
                isExcludedFromValuation = settings?.excludedFromValuation == true,
                lowestPrice = lowest?.price,
                lowestPriceDay = lowest?.day,
                lowestSourceCatalog = lowest?.sourceCatalog,
                highestPrice = highest?.price,
                highestPriceDay = highest?.day,
                highestSourceCatalog = highest?.sourceCatalog,
                historyValueCount = historicalValues.size
            )
        }.sortedWith(
            compareBy<PriceOverviewCard> { it.setName.lowercase() }
                .thenBy { it.cardNumber?.filter(Char::isDigit)?.toIntOrNull() ?: Int.MAX_VALUE }
                .thenBy { it.cardName.lowercase() }
                .thenBy { it.variantName.lowercase() }
        )

        // Eine Tageshistorie ist je Karte nicht zwingend lückenlos. Würden wir nur
        // exakt tagesgleiche Datensätze addieren, verschwänden Karten an Tagen ohne
        // neue Notierung komplett aus dem Sammlungswert. Deshalb führen wir je Karte
        // den letzten bekannten historischen Preis bis zur nächsten Notierung fort.
        // Der aktuelle Snapshot wird ebenfalls als Beobachtung aufgenommen und
        // überschreibt an seinem Stichtag den historischen Wert. So entspricht der
        // letzte Diagrammpunkt dem aktuellen Sammlungswert der bepreisten Einträge.
        val historyEventsByDay = mutableMapOf<String, MutableMap<String, Double>>()
        pricedEntries.forEach { entry ->
            val key = priceKey(entry.setId, entry.cardId, entry.variantId)
            val current = priceMap[key]
            val settings = manualPriceFor(entry)
            val manualPrice = settings?.manualPrice
            val manualDay = if (manualPrice != null) {
                settings.manualPriceUpdatedAt?.let(::manualPriceDay) ?: LocalDate.now().toString()
            } else {
                null
            }
            if (current == null && manualPrice == null) return@forEach
            val observationsForCard = linkedMapOf<String, Double>()

            historyByCard[key].orEmpty()
                .asSequence()
                // Historische Werte nach dem aktuellen Preissnapshot sind für diese
                // Karte nicht mehr maßgeblich und dürfen den aktuellen Stand nicht ersetzen.
                .filter { row ->
                    if (manualDay != null) row.day < manualDay
                    else current != null && row.day <= current.priceDay
                }
                .forEach { row -> observationsForCard[row.day] = row.price }

            if (manualPrice != null && manualDay != null) {
                // Ab dem Tag der manuellen Änderung wird der festgelegte Wert
                // fortgeschrieben. Spätere API-Werte verändern ihn nicht.
                observationsForCard[manualDay] = manualPrice
            } else if (current != null) {
                // Bei gleichem Tag hat der aktuelle API-Snapshot Vorrang.
                observationsForCard[current.priceDay] = current.price
            }

            observationsForCard.forEach { (day, price) ->
                historyEventsByDay.getOrPut(day) { mutableMapOf() }[key] = price
            }
        }

        val quantityByKey = pricedEntries.associate { entry ->
            priceKey(entry.setId, entry.cardId, entry.variantId) to entry.quantity
        }
        val eventsByDate = historyEventsByDay.mapNotNull { (day, prices) ->
            runCatching { LocalDate.parse(day) }.getOrNull()?.let { it to prices }
        }.toMap()
        val firstHistoryDate = eventsByDate.keys.minOrNull()
        val lastHistoryDate = eventsByDate.keys.maxOrNull()
        val latestPriceByKey = mutableMapOf<String, Double>()
        val historyPoints = if (firstHistoryDate != null && lastHistoryDate != null) {
            buildList {
                var date = firstHistoryDate!!
                val endDate = lastHistoryDate!!
                while (!date.isAfter(endDate)) {
                    // Für jeden Kalendertag einen Wert erzeugen. Ohne neue Notierung
                    // bleibt der zuletzt bekannte Preis unverändert; so entstehen
                    // keine irreführenden diagonalen Sprünge über Datenlücken hinweg.
                    eventsByDate[date]?.let(latestPriceByKey::putAll)
                    if (latestPriceByKey.isNotEmpty()) {
                        val value = latestPriceByKey.entries.sumOf { (key, price) ->
                            price * (quantityByKey[key] ?: 0)
                        }
                        add(
                            PriceHistoryPoint(
                                day = date.toString(),
                                value = value,
                                coveredEntries = latestPriceByKey.size,
                                // Der Graph bezieht sich auf bepreiste Sammlungseinträge.
                                totalEntries = pricedEntries.size
                            )
                        )
                    }
                    date = date.plusDays(1)
                }
            }
        } else {
            emptyList()
        }

        HomeUiState(
            totalCardCount = totalCardCount,
            uniqueCardCount = uniqueCardCount,
            setCount = setCount,
            collectionValue = currentValue,
            pricedEntryCount = pricedEntries.size,
            unpricedEntryCount = includedEntries.size - pricedEntries.size,
            priceDay = pricedEntries.mapNotNull { entry ->
                val settings = manualPriceFor(entry)
                if (settings?.manualPrice != null) {
                    settings.manualPriceUpdatedAt?.let(::manualPriceDay)
                } else {
                    priceMap[priceKey(entry.setId, entry.cardId, entry.variantId)]?.priceDay
                }
            }.maxOrNull(),
            priceHistory = historyPoints,
            pricedCards = overviewCards.filter { it.hasPriceData },
            unpricedCards = overviewCards.filterNot { it.hasPriceData },
            excludedEntryCount = entries.count { entry ->
                manualPriceFor(entry)?.excludedFromValuation == true
            },
            isLoading = false
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(
        baseUiState,
        cardCorpusIndex,
        setAssets,
        setCardOrders
    ) { state, index, assets, cardOrders ->
        fun withSetData(cards: List<PriceOverviewCard>) = cards.map { card ->
            val setKey = createSetKey(
                card.sourceEntry.catalog,
                card.sourceEntry.setId
            )
            val cardOrder = cardOrders[setKey]
            card.copy(
                imageUrl = index?.let { pictureIndex ->
                    card.sourceEntry.imageId?.let { imageId ->
                        cardCorpusRepository.getImageUrl(imageId, pictureIndex, 360)
                    }
                },
                setLogoUrl = assets[setKey]?.logoUrl,
                setSymbolUrl = assets[setKey]?.symbolUrl,
                setSearchAliases = assets[setKey]?.setSearchAliases.orEmpty(),
                setCardOrder = cardOrder?.get(card.sourceEntry.cardId),
                isSetCardOrderLoaded = cardOrder != null
            )
        }

        state.copy(
            pricedCards = withSetData(state.pricedCards),
            unpricedCards = withSetData(state.unpricedCards)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    private data class PriceObservation(
        val day: String,
        val price: Double,
        val sourceCatalog: String?
    )

    private data class PriceOverviewSetAssets(
        val logoUrl: String?,
        val symbolUrl: String?,
        val setSearchAliases: List<String> = emptyList()
    )

    private fun createSetKey(catalog: String, setId: String): String = "$catalog::$setId"

    private fun priceKey(setId: String, cardId: String, variantId: String) =
        "$setId\u0000$cardId\u0000$variantId"

    private fun priceSettingsKey(catalog: String, setId: String, cardId: String, variantId: String) =
        "$catalog\u0000$setId\u0000$cardId\u0000$variantId"

    private fun manualPriceDay(timestamp: Long): String =
        Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate().toString()
}
