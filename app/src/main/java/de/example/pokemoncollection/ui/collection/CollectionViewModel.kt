package de.example.pokemoncollection.ui.collection

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.example.pokemoncollection.PokemonCollectionApplication
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.data.local.CollectionRepository
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.repository.CardCorpusRepository
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

data class CollectionSetGroup(
    val key: String,
    val catalog: String,
    val setId: String,
    val setName: String,
    val setSearchAliases: List<String> = emptyList(),
    val logoUrl: String?,
    val symbolUrl: String?,
    val releaseYear: Int?,
    val entries: List<CollectionEntryEntity>,
    val collectionValue: Double? = null,
    val pricedEntryCount: Int = 0,
    val totalEntryCount: Int = 0,
    val excludedEntryCount: Int = 0
)

data class CollectionUiState(
    val entries: List<CollectionEntryEntity> = emptyList(),
    val setGroups: List<CollectionSetGroup> = emptyList(),
    val totalCardCount: Int = 0,
    val uniqueCardCount: Int = 0
)

private val COLLECTION_RELEASE_YEAR_PATTERN =
    Regex("""(?<!\d)(?:19|20)\d{2}(?!\d)""")

private data class CollectionSetAssets(
    val logoUrl: String?,
    val symbolUrl: String?,
    val releaseYear: Int?,
    val setSearchAliases: List<String> = emptyList(),
    // Reihenfolge der Karten exakt wie in CardCorpus / Kartenkatalog.
    val cardOrder: Map<String, Int> = emptyMap()
)

class CollectionViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val app = application as PokemonCollectionApplication
    private val collectionRepository: CollectionRepository = app.collectionRepository
    private val priceDao = app.database.cardPriceDao()

    private val cardCorpusRepository = CardCorpusRepository()

    private val entries = collectionRepository.getAllEntries()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val setAssets = MutableStateFlow<Map<String, CollectionSetAssets>>(emptyMap())
    private val setCardOrders = MutableStateFlow<Map<String, Map<String, Int>>>(emptyMap())
    private val requestedSetCardOrders = mutableSetOf<String>()

    private val setDisplayData = combine(setAssets, setCardOrders) { assets, cardOrders ->
        (assets.keys + cardOrders.keys).associateWith { key ->
            val asset = assets[key]
            (asset ?: CollectionSetAssets(
                logoUrl = null,
                symbolUrl = null,
                releaseYear = null
            )).copy(cardOrder = cardOrders[key].orEmpty())
        }
    }

    init {
        viewModelScope.launch {
            entries
                .map { allEntries ->
                    allEntries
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

    private val collectionInputs = combine(
        entries,
        collectionRepository.getTotalCardCount(),
        collectionRepository.getUniqueCardCount()
    ) { allEntries, totalCount, uniqueCount ->
        Triple(allEntries, totalCount, uniqueCount)
    }

    private val pricingInputs = combine(
        setDisplayData,
        priceDao.observeCurrentPrices(),
        priceDao.observePriceSettings()
    ) { assets, currentPrices, priceSettings ->
        Triple(assets, currentPrices, priceSettings)
    }

    val uiState: StateFlow<CollectionUiState> =
        combine(collectionInputs, pricingInputs) { collectionData, priceData ->
            val (allEntries, totalCount, uniqueCount) = collectionData
            val (assets, currentPrices, priceSettings) = priceData
            val priceMap = currentPrices.associateBy {
                priceKey(it.setId, it.cardId, it.variantId)
            }
            val settingsMap = priceSettings.associateBy {
                priceSettingsKey(it.catalog, it.setId, it.cardId, it.variantId)
            }
            val groups = allEntries
                .groupBy { entry -> entry.catalog to entry.setId }
                .map { (key, groupEntries) ->
                    val catalog = key.first
                    val setId = key.second
                    val firstEntry = groupEntries.first()
                    val groupKey = createSetKey(catalog, setId)
                    val setAsset = assets[groupKey]
                    fun settingsFor(entry: CollectionEntryEntity): CardPriceSettingsEntity? =
                        settingsMap[priceSettingsKey(entry.catalog, entry.setId, entry.cardId, entry.variantId)]

                    val pricedValues = groupEntries.mapNotNull { entry ->
                        val settings = settingsFor(entry)
                        if (settings?.excludedFromValuation == true) {
                            null
                        } else {
                            (settings?.manualPrice
                                ?: priceMap[priceKey(entry.setId, entry.cardId, entry.variantId)]?.price)
                                ?.let { it * entry.quantity }
                        }
                    }
                    val pricedEntryCount = groupEntries.count { entry ->
                        val settings = settingsFor(entry)
                        settings?.excludedFromValuation != true &&
                                (settings?.manualPrice != null ||
                                        priceMap.containsKey(priceKey(entry.setId, entry.cardId, entry.variantId)))
                    }

                    CollectionSetGroup(
                        key = groupKey,
                        catalog = catalog,
                        setId = setId,
                        setName = firstEntry.setName,
                        setSearchAliases = setAsset?.setSearchAliases.orEmpty(),
                        logoUrl = setAsset?.logoUrl,
                        symbolUrl = setAsset?.symbolUrl,
                        releaseYear = setAsset?.releaseYear,
                        collectionValue = pricedValues.takeIf { it.isNotEmpty() }?.sum(),
                        pricedEntryCount = pricedEntryCount,
                        totalEntryCount = groupEntries.size,
                        excludedEntryCount = groupEntries.count {
                            settingsFor(it)?.excludedFromValuation == true
                        },
                        // Eine Karte wird in der Setübersicht nur einmal angezeigt.
                        // Die Verwaltung der Druckvarianten erfolgt in der Detailansicht.
                        // Als Einstieg wird die Variante mit der höchsten Sammlungsmenge verwendet.
                        entries = groupEntries
                            .groupBy { it.cardId }
                            .values
                            .map { cardVariants ->
                                cardVariants
                                    .sortedWith(
                                        compareByDescending<CollectionEntryEntity> { it.quantity }
                                            .thenBy { it.variantId }
                                    )
                                    .first()
                            }
                            // Die Reihenfolge entspricht dem Kartenkatalog. Da hier nur
                            // Sammlungseinträge gruppiert werden, fehlen nicht besessene Karten.
                            .sortedWith { first, second ->
                                val firstOrder = setAsset?.cardOrder?.get(first.cardId)
                                val secondOrder = setAsset?.cardOrder?.get(second.cardId)
                                when {
                                    firstOrder != null && secondOrder != null ->
                                        firstOrder.compareTo(secondOrder)
                                    firstOrder != null -> -1
                                    secondOrder != null -> 1
                                    else -> compareCollectionEntriesByNumber(first, second)
                                }
                            }
                    )
                }
                .sortedBy { it.setName.lowercase(Locale.ROOT) }

            CollectionUiState(
                entries = allEntries,
                setGroups = groups,
                totalCardCount = totalCount,
                uniqueCardCount = uniqueCount
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = CollectionUiState()
        )

    /**
     * Lädt bei Bedarf die originale CardCorpus-Kartenreihenfolge eines Sets.
     * Der Abruf erfolgt erst beim Aufklappen eines Sets, damit der Einstieg in
     * Meine Sammlung nicht für alle enthaltenen Sets zusätzliche Detail-Requests benötigt.
     */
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
                val cardOrder = cardCorpusRepository.getSet(setId).cards
                    .mapIndexed { index, card -> card.id to index }
                    .toMap()
                setCardOrders.value = setCardOrders.value + (key to cardOrder)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                // Bei einem temporären API-Fehler bleibt die bisherige Nummernsortierung aktiv.
            } finally {
                synchronized(requestedSetCardOrders) {
                    requestedSetCardOrders.remove(key)
                }
            }
        }
    }

    private suspend fun loadSetAssets(setKeys: List<Pair<String, String>>) {
        if (setKeys.isEmpty()) {
            setAssets.value = emptyMap()
            return
        }

        val index = try {
            cardCorpusRepository.getIndex()
        } catch (exception: CancellationException) {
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
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                // Der Sammlungseintrag bleibt auch ohne Set-Metadaten sichtbar.
            }
        }

        val loadedAssets = mutableMapOf<String, CollectionSetAssets>()
        for ((catalogId, setId) in setKeys) {
            val set = setsByCatalog[catalogId]
                ?.firstOrNull { it.id == setId }
                ?: continue

            loadedAssets[createSetKey(catalogId, setId)] = CollectionSetAssets(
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
                releaseYear = set.released?.date?.let { releaseDate ->
                    COLLECTION_RELEASE_YEAR_PATTERN.find(releaseDate)?.value?.toIntOrNull()
                },
                setSearchAliases = listOfNotNull(set.id, set.code, set.printedCode)
                    .filter { it.isNotBlank() }
                    .distinct()
            )
        }

        setAssets.value = loadedAssets
    }

    fun increaseQuantity(entry: CollectionEntryEntity) {
        viewModelScope.launch {
            collectionRepository.updateQuantity(
                catalog = entry.catalog,
                setId = entry.setId,
                cardId = entry.cardId,
                variantId = entry.variantId,
                quantity = entry.quantity + 1
            )
        }
    }

    fun decreaseQuantity(entry: CollectionEntryEntity) {
        viewModelScope.launch {
            collectionRepository.updateQuantity(
                catalog = entry.catalog,
                setId = entry.setId,
                cardId = entry.cardId,
                variantId = entry.variantId,
                quantity = entry.quantity - 1
            )
        }
    }

    fun removeEntry(entry: CollectionEntryEntity) {
        viewModelScope.launch {
            collectionRepository.removeCard(
                catalog = entry.catalog,
                setId = entry.setId,
                cardId = entry.cardId,
                variantId = entry.variantId
            )
        }
    }

    private fun priceKey(setId: String, cardId: String, variantId: String): String =
        "$setId\u0000$cardId\u0000$variantId"

    private fun priceSettingsKey(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ): String = "$catalog\u0000$setId\u0000$cardId\u0000$variantId"

    private fun createSetKey(catalog: String, setId: String): String = "$catalog::$setId"

    private fun compareCollectionEntriesByNumber(
        first: CollectionEntryEntity,
        second: CollectionEntryEntity
    ): Int {
        val firstNumber = first.cardNumber?.trim().orEmpty()
        val secondNumber = second.cardNumber?.trim().orEmpty()

        if (firstNumber.isBlank() || secondNumber.isBlank()) {
            return when {
                firstNumber.isBlank() && secondNumber.isBlank() ->
                    first.cardName.compareTo(second.cardName, ignoreCase = true)
                firstNumber.isBlank() -> 1
                else -> -1
            }
        }

        fun prefix(value: String): String {
            val firstDigit = value.indexOfFirst { it.isDigit() }
            return if (firstDigit < 0) value.trim() else value.substring(0, firstDigit).trim()
        }

        val prefixComparison = prefix(firstNumber).compareTo(prefix(secondNumber), ignoreCase = true)
        if (prefixComparison != 0) return prefixComparison

        val firstDigits = Regex("""\d+""")
            .findAll(firstNumber)
            .map { it.value.toLongOrNull() ?: Long.MAX_VALUE }
            .toList()
        val secondDigits = Regex("""\d+""")
            .findAll(secondNumber)
            .map { it.value.toLongOrNull() ?: Long.MAX_VALUE }
            .toList()

        for (index in 0 until minOf(firstDigits.size, secondDigits.size)) {
            val comparison = firstDigits[index].compareTo(secondDigits[index])
            if (comparison != 0) return comparison
        }

        if (firstDigits.size != secondDigits.size) {
            return firstDigits.size.compareTo(secondDigits.size)
        }

        return firstNumber.compareTo(secondNumber, ignoreCase = true)
    }
}
