package de.example.pokemoncollection.data.price

import android.util.Log
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import de.example.pokemoncollection.data.local.CollectionDao
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.data.local.ProfileDao
import de.example.pokemoncollection.data.model.CardCorpusCard
import de.example.pokemoncollection.data.model.CardCorpusCardPointer
import de.example.pokemoncollection.data.model.CardCorpusPainting
import de.example.pokemoncollection.data.model.CardCorpusSetDetail
import de.example.pokemoncollection.data.model.CardCorpusVariant
import de.example.pokemoncollection.data.remote.CardCorpusApi
import de.example.pokemoncollection.data.remote.CardCorpusClient
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class CardCorpusPriceRepository(
    private val collectionDao: CollectionDao,
    private val profileDao: ProfileDao,
    private val priceDao: CardPriceDao,
    private val api: CardCorpusPriceApi = CardCorpusPriceClient.api,
    private val cardCorpusApi: CardCorpusApi = CardCorpusClient.api
) {
    private val setPriceRefreshInProgress = ConcurrentHashMap.newKeySet<String>()
    private val setPriceRefreshCompletedAt = ConcurrentHashMap<String, Long>()
    private val cardPriceRefreshInProgress = ConcurrentHashMap.newKeySet<String>()
    private val cardPriceRefreshCompletedAt = ConcurrentHashMap<String, Long>()

    /**
     * Lädt die aktuellen Cardmarket-Preise eines kompletten Sets.
     * Dadurch stehen Preise auch für Karten zur Verfügung, die noch nicht gesammelt wurden.
     * Der Set-Abruf wird für sechs Stunden zwischengespeichert, damit das Öffnen mehrerer
     * Kartendetails desselben Sets keine zusätzlichen Netzwerkaufrufe verursacht.
     */
    suspend fun refreshPricesForSet(setId: String) {
        val now = System.currentTimeMillis()
        val lastSuccessfulRefresh = setPriceRefreshCompletedAt[setId]
        if (lastSuccessfulRefresh != null &&
            now - lastSuccessfulRefresh < SET_PRICE_CACHE_DURATION_MS
        ) {
            return
        }
        if (!setPriceRefreshInProgress.add(setId)) return

        try {
            val response = fetchPricesForSets(listOf(setId))[setId] ?: return
            val setData = response.getAsJsonObject("sets")?.getAsJsonObject(setId)
            val setDetail = try {
                cardCorpusApi.getSet(setId)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.d(TAG, "Set-Metadaten für Preisquelle $setId konnten nicht geladen werden.", exception)
                null
            }
            val priceSourceCatalog = setDetail?.catalog
                ?.takeIf { it.isNotBlank() }
                ?: setId.substringBefore('/')
            val prices = mutableListOf<CardPriceEntity>()

            // Auch ein erfolgreicher Abruf ohne Set-Eintrag bedeutet: Für dieses Set
            // liegen aktuell keine API-Preise vor. Die Kartenvarianten werden trotzdem
            // unten erfasst, damit ein später erstmals verfügbarer Preis erkannt wird.
            if (setData != null) {
                for ((cardId, variantsElement) in setData.entrySet()) {
                    if (!variantsElement.isJsonObject) continue
                    for ((variantId, _) in variantsElement.asJsonObject.entrySet()) {
                        val marketValue = findCardmarketPrice(
                            response,
                            PriceLookupTarget(
                                setId = setId,
                                cardId = cardId,
                                variantId = variantId
                            )
                        ) ?: continue

                        prices += CardPriceEntity(
                            setId = setId,
                            cardId = cardId,
                            variantId = variantId,
                            price = marketValue.price,
                            trend = marketValue.trend,
                            priceDay = marketValue.day,
                            sourceCatalog = priceSourceCatalog
                        )
                    }
                }
            }

            if (prices.isNotEmpty()) {
                priceDao.upsertCurrentPrices(prices)
                Log.d(TAG, "Set-Preise geladen: $setId, ${prices.size} Varianten.")
            } else {
                Log.d(TAG, "Keine Cardmarket-Preise im Set gefunden: $setId")
            }

            // Für Varianten ohne bisherigen Preis merken wir uns, dass CardCorpus
            // bereits erfolgreich abgefragt wurde. Taucht später erstmals ein Preis
            // auf, kann die Detailansicht den Nutzer einmalig darauf hinweisen.
            setDetail?.let { loadedSetDetail ->
                val pricedVariantKeys = prices.map { "${it.cardId}\u0000${it.variantId}" }.toSet()
                loadedSetDetail.cards.forEach { card ->
                    card.variants.forEach { variant ->
                        val hasCurrentPrice = priceDao.latestCurrentPriceDay(
                            setId = setId,
                            cardId = card.id,
                            variantId = variant.id
                        ) != null
                        if ("${card.id}\u0000${variant.id}" in pricedVariantKeys) {
                            recordApiPriceAvailability(
                                catalog = loadedSetDetail.catalog,
                                setId = setId,
                                cardId = card.id,
                                variantId = variant.id,
                                available = true
                            )
                        } else if (!hasCurrentPrice) {
                            recordApiPriceAvailability(
                                catalog = loadedSetDetail.catalog,
                                setId = setId,
                                cardId = card.id,
                                variantId = variant.id,
                                available = false
                            )
                        }
                    }
                }
            }
            setPriceRefreshCompletedAt[setId] = System.currentTimeMillis()
        } finally {
            setPriceRefreshInProgress.remove(setId)
        }
    }
    /**
     * Ermittelt Preise für eine konkrete Karte unabhängig davon, ob sie gesammelt wird.
     * Zuerst wird der Druck im geöffneten Katalog geprüft. Fehlt dort ein Cardmarket-Preis,
     * werden die von CardCorpus verknüpften Sprach-Gegenstücke und deren passende Varianten
     * als Fallback geprüft. Gespeichert wird immer unter der ID des geöffneten Drucks, damit
     * die Detailansicht den Preis direkt ihrer Variante zuordnen kann.
     */
    suspend fun refreshPricesForCard(setId: String, cardId: String) {
        if (setId.isBlank() || cardId.isBlank()) return

        val refreshKey = "$setId|$cardId"
        val now = System.currentTimeMillis()
        val lastSuccessfulRefresh = cardPriceRefreshCompletedAt[refreshKey]
        if (lastSuccessfulRefresh != null &&
            now - lastSuccessfulRefresh < SET_PRICE_CACHE_DURATION_MS
        ) {
            return
        }
        if (!cardPriceRefreshInProgress.add(refreshKey)) return

        try {
            val setCache = mutableMapOf<String, CardCorpusSetDetail?>()
            suspend fun loadSet(targetSetId: String): CardCorpusSetDetail? {
                if (setCache.containsKey(targetSetId)) return setCache[targetSetId]
                val loaded = try {
                    cardCorpusApi.getSet(targetSetId)
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: HttpException) {
                    if (exception.code() == 404) {
                        Log.d(TAG, "Kein CardCorpus-Set für Preis-Fallback: $targetSetId")
                        null
                    } else {
                        throw exception
                    }
                }
                setCache[targetSetId] = loaded
                return loaded
            }

            val sourceSet = loadSet(setId) ?: return
            val sourceCard = sourceSet.cards.firstOrNull { it.id == cardId } ?: return
            if (sourceCard.variants.isEmpty()) return

            // Direkter Druck hat immer Vorrang vor Sprach-Gegenstücken.
            val candidateCards = mutableListOf(setId to sourceCard)
            val sourceCatalog = sourceSet.catalog.takeIf { it.isNotBlank() }
                ?: setId.substringBefore('/')
            val paintingId = sourceCard.painting?.id
            if (!paintingId.isNullOrBlank()) {
                val painting = try {
                    cardCorpusApi.getPainting(paintingId)
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: HttpException) {
                    if (exception.code() == 404) {
                        Log.d(TAG, "Kein Painting für Preis-Fallback: $paintingId")
                        null
                    } else {
                        throw exception
                    }
                }

                val counterparts = painting?.prints
                    ?.get(setId)
                    ?.get(cardId)
                    ?.links
                    ?.counterparts
                    .orEmpty()

                val catalogOrder = buildList {
                    add(sourceCatalog)
                    if (isAsianCatalog(sourceCatalog)) add("japanese")
                    add("english")
                    addAll(counterparts.keys.sorted())
                }.distinct()

                for (catalog in catalogOrder) {
                    val pointer = counterparts[catalog] ?: continue
                    if (pointer.set == setId && pointer.id == cardId) continue
                    val targetSet = loadSet(pointer.set) ?: continue
                    val targetCard = targetSet.cards.firstOrNull { it.id == pointer.id }
                    if (targetCard == null) {
                        Log.d(
                            TAG,
                            "Painting-Gegenstück nicht im Set gefunden: ${pointer.set}/${pointer.id}"
                        )
                        continue
                    }
                    candidateCards += pointer.set to targetCard
                }
            }

            val distinctCandidateCards = candidateCards.distinctBy { (candidateSetId, candidateCard) ->
                "$candidateSetId|${candidateCard.id}"
            }
            val candidatesByVariant = sourceCard.variants.associate { sourceVariant ->
                sourceVariant.id to mutableListOf<PriceLookupTarget>()
            }

            distinctCandidateCards.forEachIndexed { index, (candidateSetId, candidateCard) ->
                sourceCard.variants.forEach { sourceVariant ->
                    val targetVariant = (if (index == 0) {
                        sourceVariant
                    } else {
                        findMatchingVariant(sourceVariant, candidateCard.variants)
                    }) ?: return@forEach

                    candidatesByVariant[sourceVariant.id]?.add(
                        PriceLookupTarget(
                            setId = candidateSetId,
                            cardId = candidateCard.id,
                            variantId = targetVariant.id
                        )
                    )
                }
            }

            val candidateSetIds = distinctCandidateCards.map { it.first }.distinct()
            val priceResponses = fetchPricesForSets(candidateSetIds)
            val resolvedPrices = mutableListOf<CardPriceEntity>()

            sourceCard.variants.forEach { sourceVariant ->
                val candidates = candidatesByVariant[sourceVariant.id].orEmpty()
                for (candidate in candidates) {
                    val response = priceResponses[candidate.setId] ?: continue
                    val marketValue = findCardmarketPrice(response, candidate) ?: continue
                    resolvedPrices += CardPriceEntity(
                        setId = setId,
                        cardId = cardId,
                        variantId = sourceVariant.id,
                        price = marketValue.price,
                        trend = marketValue.trend,
                        priceDay = marketValue.day,
                        sourceCatalog = setCache[candidate.setId]?.catalog
                            ?.takeIf { it.isNotBlank() }
                            ?: candidate.setId.substringBefore('/')
                    )
                    break
                }
            }

            if (resolvedPrices.isNotEmpty()) {
                priceDao.upsertCurrentPrices(resolvedPrices)
                Log.d(
                    TAG,
                    "Kartenpreise geladen: $setId/$cardId, " +
                        "${resolvedPrices.size}/${sourceCard.variants.size} Varianten; " +
                        "Kandidaten=${candidateSetIds.joinToString()}"
                )
            } else {
                Log.d(
                    TAG,
                    "Keine Cardmarket-Preise für Karte $setId/$cardId gefunden " +
                        "(${candidateSetIds.size} Drucke geprüft)."
                )
            }

            val resolvedVariantIds = resolvedPrices.map { it.variantId }.toSet()
            sourceCard.variants.forEach { variant ->
                val hasCurrentPrice = priceDao.latestCurrentPriceDay(
                    setId = setId,
                    cardId = cardId,
                    variantId = variant.id
                ) != null
                if (variant.id in resolvedVariantIds) {
                    recordApiPriceAvailability(
                        catalog = sourceSet.catalog,
                        setId = setId,
                        cardId = cardId,
                        variantId = variant.id,
                        available = true
                    )
                } else if (!hasCurrentPrice) {
                    recordApiPriceAvailability(
                        catalog = sourceSet.catalog,
                        setId = setId,
                        cardId = cardId,
                        variantId = variant.id,
                        available = false
                    )
                }
            }
            cardPriceRefreshCompletedAt[refreshKey] = System.currentTimeMillis()
        } finally {
            cardPriceRefreshInProgress.remove(refreshKey)
        }
    }

    /** Lädt Cardmarket-Preise für alle Karten aller Profile und nutzt Sprach-Fallbacks. */
    suspend fun refreshPrices() {
        val entries = getAllCollectionEntries()
        if (entries.isEmpty()) {
            Log.d(TAG, "Preis-Sync übersprungen: Sammlung enthält keine Einträge.")
            return
        }

        Log.d(TAG, "Preis-Sync gestartet: ${entries.size} Sammlungseinträge.")
        val resolver = CardLookupResolver()
        val resolvedEntries = entries.map { entry ->
            entry to resolver.resolve(entry)
        }

        val requestedSetIds = resolvedEntries
            .flatMap { it.second }
            .map { it.setId }
            .distinct()

        if (requestedSetIds.isEmpty()) {
            Log.w(TAG, "Preis-Sync abgebrochen: Für keine Karte konnte ein Preis-Kandidat ermittelt werden.")
            return
        }

        Log.d(TAG, "Preis-Sync: Abruf für ${requestedSetIds.size} Preis-Sets: ${requestedSetIds.joinToString()}")
        val priceResponses = fetchPricesForSets(requestedSetIds)
        val latestPrices = mutableListOf<CardPriceEntity>()
        val pricedEntryKeys = mutableSetOf<String>()

        resolvedEntries.forEach { (entry, candidates) ->
            for (candidate in candidates) {
                val response = priceResponses[candidate.setId] ?: continue
                val marketValue = findCardmarketPrice(response, candidate) ?: continue

                // Der Preis wird unter den IDs der tatsächlich gesammelten Karte gespeichert.
                // Dadurch funktionieren Sammlung, Profilwerte und Verlauf weiterhin unabhängig
                // davon, aus welchem Sprachkatalog der Preis stammt.
                latestPrices += CardPriceEntity(
                    setId = entry.setId,
                    cardId = entry.cardId,
                    variantId = entry.variantId,
                    price = marketValue.price,
                    trend = marketValue.trend,
                    priceDay = marketValue.day,
                    sourceCatalog = candidate.sourceCatalog.ifBlank {
                        candidate.setId.substringBefore('/')
                    }
                )
                pricedEntryKeys += priceSettingsKey(
                    entry.catalog,
                    entry.setId,
                    entry.cardId,
                    entry.variantId
                )

                Log.d(
                    TAG,
                    "Preis zugeordnet: '${entry.cardName}', Sprache='${entry.language}', " +
                        "Quelle=${candidate.setId}/${candidate.cardId}/${candidate.variantId}, " +
                        "Preis=${marketValue.price} EUR, Tag=${marketValue.day}"
                )
                break
            }
        }

        // Zuerst den neuen Snapshot speichern, damit eine anschließend ausgelöste
        // Erstpreis-Benachrichtigung den zugehörigen API-Preis bereits anzeigen kann.
        if (latestPrices.isNotEmpty()) {
            priceDao.upsertCurrentPrices(latestPrices)
            Log.d(TAG, "Preis-Sync abgeschlossen: ${latestPrices.size}/${entries.size} Cardmarket-Preise gespeichert.")
        } else {
            Log.w(TAG, "Preis-Sync abgeschlossen, aber für keine Karte wurde ein Cardmarket-Preis gefunden.")
        }

        // Auch dauerhaft unbePreiste Einträge werden erfasst. So kann beim
        // späteren ersten API-Preis eine einmalige Benachrichtigung erscheinen.
        entries.distinctBy { priceSettingsKey(it.catalog, it.setId, it.cardId, it.variantId) }
            .forEach { entry ->
                val key = priceSettingsKey(
                    entry.catalog,
                    entry.setId,
                    entry.cardId,
                    entry.variantId
                )
                val hasCurrentPrice = priceDao.latestCurrentPriceDay(
                    entry.setId,
                    entry.cardId,
                    entry.variantId
                ) != null
                if (key in pricedEntryKeys) {
                    recordApiPriceAvailability(
                        catalog = entry.catalog,
                        setId = entry.setId,
                        cardId = entry.cardId,
                        variantId = entry.variantId,
                        available = true
                    )
                } else if (!hasCurrentPrice) {
                    recordApiPriceAvailability(
                        catalog = entry.catalog,
                        setId = entry.setId,
                        cardId = entry.cardId,
                        variantId = entry.variantId,
                        available = false
                    )
                }
            }
    }

    /**
     * Holt tägliche Cardmarket-Werte über die Sprach-Fallback-Reihenfolge.
     * Bereits vorhandene 30-Tage-Datensätze werden gezielt nach hinten aufgefüllt,
     * bis die lokal gespeicherte Historie den gesamten 365-Tage-Zeitraum abdeckt
     * oder CardCorpus für diese Karte keine älteren Preise besitzt.
     */
    suspend fun refreshHistory() {
        val entries = getAllCollectionEntries()
        if (entries.isEmpty()) return

        val cutoff = LocalDate.now().minusDays(364)
        val resolver = CardLookupResolver()
        val historyRows = mutableListOf<CardPriceHistoryEntity>()
        val historyResponseCache = mutableMapOf<String, JsonObject?>()

        entries.forEach { entry ->
            val newestPriceDay = priceDao.latestCurrentPriceDay(
                entry.setId,
                entry.cardId,
                entry.variantId
            )
            val newestStoredHistoryDay = priceDao.latestHistoryDay(
                entry.setId,
                entry.cardId,
                entry.variantId
            )
            val earliestStoredHistoryDay = priceDao.earliestHistoryDay(
                entry.setId,
                entry.cardId,
                entry.variantId
            )
            val historyHasUnknownSourceCatalog = priceDao.hasHistoryWithoutSourceCatalog(
                entry.setId,
                entry.cardId,
                entry.variantId
            )

            val historyIsUpToDate = newestPriceDay != null &&
                newestStoredHistoryDay != null &&
                newestStoredHistoryDay >= newestPriceDay
            val historyCoversRequestedRange = earliestStoredHistoryDay != null &&
                earliestStoredHistoryDay <= cutoff.toString()

            // Nicht nur das neueste Datum prüfen: ältere App-Versionen haben teilweise
            // nur 30 Tage gespeichert. Solche Datensätze müssen einmalig nachgefüllt werden.
            if (historyIsUpToDate && historyCoversRequestedRange && !historyHasUnknownSourceCatalog) {
                return@forEach
            }

            val candidates = resolver.resolve(entry)
            var bestCandidateRows: List<CardPriceHistoryEntity> = emptyList()
            var bestEarliestDay: String? = null

            for (candidate in candidates) {
                val cacheKey = "${candidate.setId}|${candidate.cardId}"
                val response = if (historyResponseCache.containsKey(cacheKey)) {
                    historyResponseCache[cacheKey]
                } else {
                    val loaded = try {
                        cardCorpusApiHistory(candidate.setId, candidate.cardId)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: HttpException) {
                        if (exception.code() == 404) {
                            Log.d(
                                TAG,
                                "Keine Preishistorie für Kandidat ${candidate.setId}/${candidate.cardId}; " +
                                    "nächste Sprache wird versucht."
                            )
                            null
                        } else {
                            Log.e(
                                TAG,
                                "HTTP-Fehler beim Laden der Preishistorie: " +
                                    "set=${candidate.setId}, card=${candidate.cardId}, status=${exception.code()}",
                                exception
                            )
                            throw exception
                        }
                    }
                    historyResponseCache[cacheKey] = loaded
                    loaded
                } ?: continue

                val days = response.getAsJsonArray("days") ?: continue
                val copies = response.getAsJsonObject("copies") ?: continue
                val marketPrices = copies.getAsJsonObject(candidate.variantId)
                    ?.getAsJsonArray("cardmarket")
                    ?: continue

                val candidateRows = mutableListOf<CardPriceHistoryEntity>()
                val count = minOf(days.size(), marketPrices.size())
                for (index in 0 until count) {
                    val day = days[index].asString
                    if (day < cutoff.toString()) continue
                    val value = marketPrices[index].numberOrNull() ?: continue
                    candidateRows += CardPriceHistoryEntity(
                        setId = entry.setId,
                        cardId = entry.cardId,
                        variantId = entry.variantId,
                        day = day,
                        price = value,
                        sourceCatalog = candidate.sourceCatalog.ifBlank {
                            candidate.setId.substringBefore('/')
                        }
                    )
                }

                if (candidateRows.isNotEmpty()) {
                    val candidateEarliestDay = candidateRows.minOf { it.day }
                    if (bestEarliestDay == null || candidateEarliestDay < bestEarliestDay) {
                        bestCandidateRows = candidateRows
                        bestEarliestDay = candidateEarliestDay
                    }

                    // Bevorzugten Sprachdruck verwenden, sobald er den kompletten
                    // angefragten Zeitraum abdeckt. Sonst andere Gegenstücke prüfen.
                    if (candidateEarliestDay <= cutoff.toString()) break
                }
            }

            if (bestCandidateRows.isNotEmpty()) {
                historyRows += bestCandidateRows
                Log.d(
                    TAG,
                    "Preishistorie zugeordnet: '${entry.cardName}', " +
                        "${bestCandidateRows.size} Tageswerte ab ${bestEarliestDay}; " +
                        "365-Tage-Abdeckung=${bestEarliestDay!! <= cutoff.toString()}."
                )
            }
        }

        if (historyRows.isNotEmpty()) {
            priceDao.upsertHistory(historyRows)
            Log.d(TAG, "Preishistorie aktualisiert/backfilled: ${historyRows.size} Tageswerte gespeichert.")
        }
        priceDao.deleteHistoryBefore(cutoff.toString())
    }

    suspend fun refreshAll() {
        refreshPrices()
        refreshHistory()
    }

    private suspend fun getAllCollectionEntries(): List<CollectionEntryEntity> =
        profileDao.getAllProfiles()
            .flatMap { profile -> collectionDao.getEntriesForProfile(profile.profileId) }
            .distinctBy { Triple(it.setId, it.cardId, it.variantId) }

    /** Lädt bis zu 64 Preis-Sets gleichzeitig. Sets ohne Marketplace-Daten bleiben leer. */
    private suspend fun fetchPricesForSets(setIds: List<String>): Map<String, JsonObject> {
        val result = mutableMapOf<String, JsonObject>()
        setIds.distinct().chunked(64).forEach { batch ->
            val response = try {
                api.getPricesForSets(batch.joinToString(","))
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: HttpException) {
                val url = exception.response()?.raw()?.request?.url?.toString() ?: "unbekannt"
                val body = runCatching { exception.response()?.errorBody()?.string() }
                    .getOrNull()?.take(1_000)
                Log.e(
                    TAG,
                    "HTTP-Fehler beim gebündelten Preisabruf: status=${exception.code()}, " +
                        "url=$url, serverAntwort=${body ?: "<leer>"}",
                    exception
                )
                throw exception
            }

            if (response.getAsJsonObject("sets") == null) {
                Log.w(TAG, "Preisantwort enthält kein 'sets'-Objekt. Felder=${response.keySet()}")
                return@forEach
            }
            batch.forEach { setId -> result[setId] = response }
        }
        return result
    }

    private fun findCardmarketPrice(
        response: JsonObject,
        candidate: PriceLookupTarget
    ): MarketValue? {
        val sets = response.getAsJsonObject("sets") ?: return null
        val set = sets.getAsJsonObject(candidate.setId) ?: return null
        val card = set.getAsJsonObject(candidate.cardId) ?: return null
        val variant = card.getAsJsonObject(candidate.variantId) ?: return null
        val market = variant.getAsJsonObject("cardmarket") ?: return null
        val price = market.number("price") ?: return null
        val trend = market.number("trend")
        val day = response.getAsJsonObject("cardmarket")
            ?.get("day")?.asString
            ?: response.get("day")?.asString
            ?: LocalDate.now().toString()
        return MarketValue(price, trend, day)
    }

    private suspend fun cardCorpusApiHistory(setId: String, cardId: String): JsonObject =
        api.getCardHistory(setId, cardId)

    private suspend fun recordApiPriceAvailability(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        available: Boolean
    ) {
        if (catalog.isBlank() || setId.isBlank() || cardId.isBlank() || variantId.isBlank()) return

        if (available) {
            priceDao.markApiPriceAvailable(catalog, setId, cardId, variantId)
        } else {
            priceDao.markApiPriceMissing(catalog, setId, cardId, variantId)
        }
    }

    private fun priceSettingsKey(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ): String = "$catalog\u0000$setId\u0000$cardId\u0000$variantId"

    private data class PriceLookupTarget(
        val setId: String,
        val cardId: String,
        val variantId: String,
        val sourceCatalog: String = ""
    )

    private data class MarketValue(
        val price: Double,
        val trend: Double?,
        val day: String
    )

    /**
     * Ermittelt Sprachfassungen anhand der von CardCorpus gepflegten counterpart-Verknüpfungen.
     * Es wird ausdrücklich nicht anhand von Kartennummern oder Namen geraten.
     */
    private inner class CardLookupResolver {
        private val setCache = mutableMapOf<String, CardCorpusSetDetail?>()
        private val paintingCache = mutableMapOf<String, CardCorpusPainting?>()

        suspend fun resolve(entry: CollectionEntryEntity): List<PriceLookupTarget> {
            val sourceSet = loadSet(entry.setId)
            val sourceCatalog = sourceSet?.catalog?.takeIf { it.isNotBlank() }
                ?: entry.setId.substringBefore('/').ifBlank { entry.catalog }
            val directTarget = PriceLookupTarget(
                setId = entry.setId,
                cardId = entry.cardId,
                variantId = entry.variantId,
                sourceCatalog = sourceCatalog
            )
            val sourceCard = sourceSet?.cards?.firstOrNull { it.id == entry.cardId }

            if (sourceCard == null) {
                Log.w(
                    TAG,
                    "Sprach-Fallback nicht auflösbar: Karte ${entry.setId}/${entry.cardId} " +
                        "nicht im CardCorpus-Set gefunden. Es wird nur der Originaleintrag versucht."
                )
                return listOf(directTarget)
            }

            val sourceVariant = sourceCard.variants.firstOrNull { it.id == entry.variantId }
            if (sourceVariant == null) {
                Log.w(
                    TAG,
                    "Sprach-Fallback nicht auflösbar: Variante ${entry.variantId} " +
                        "fehlt bei ${entry.setId}/${entry.cardId}."
                )
                return listOf(directTarget)
            }

            val paintingId = sourceCard.painting?.id
            if (paintingId.isNullOrBlank()) {
                Log.d(
                    TAG,
                    "Keine painting-Verknüpfung für ${entry.setId}/${entry.cardId}; " +
                        "es wird nur der Originalkatalog versucht."
                )
                return listOf(directTarget)
            }

            val painting = loadPainting(paintingId)
            val sourcePrint = painting?.prints
                ?.get(entry.setId)
                ?.get(entry.cardId)
            val counterparts = sourcePrint?.links?.counterparts.orEmpty()
            if (sourcePrint == null) {
                Log.w(
                    TAG,
                    "Painting $paintingId enthält keinen Druck für ${entry.setId}/${entry.cardId}; " +
                        "Sprach-Fallback ist nicht möglich."
                )
            } else if (counterparts.isEmpty()) {
                Log.w(
                    TAG,
                    "Keine Sprach-Gegenstücke für ${entry.setId}/${entry.cardId} in Painting $paintingId gefunden."
                )
            }

            val preferredCatalog = catalogForLanguage(entry.language) ?: sourceCatalog
            val catalogOrder = buildList {
                add(preferredCatalog)
                if (isAsianCatalog(preferredCatalog)) add("japanese")
                add("english")
                // In Sonderprodukten kann Karten-Sprache und Set-Katalog abweichen.
                // Der konkrete Druck wird dann als zusätzlicher Kandidat behalten.
                add(sourceCatalog)
            }.distinct()

            val targets = mutableListOf<PriceLookupTarget>()
            catalogOrder.forEach { catalog ->
                val pointer = if (catalog == sourceCatalog) {
                    CardCorpusCardPointer(entry.setId, entry.cardId)
                } else {
                    counterparts[catalog]
                } ?: return@forEach

                val targetSet = loadSet(pointer.set) ?: return@forEach
                val targetCard = targetSet.cards.firstOrNull { it.id == pointer.id }
                if (targetCard == null) {
                    Log.w(TAG, "Counterpart-Karte nicht im Set gefunden: ${pointer.set}/${pointer.id}")
                    return@forEach
                }

                val targetVariant = if (pointer.set == entry.setId && pointer.id == entry.cardId) {
                    sourceVariant
                } else {
                    findMatchingVariant(sourceVariant, targetCard.variants)
                }

                if (targetVariant == null) {
                    Log.w(
                        TAG,
                        "Keine eindeutige Varianten-Entsprechung: ${entry.setId}/${entry.cardId}/" +
                            "${entry.variantId} -> ${pointer.set}/${pointer.id}; " +
                            "Zielvarianten=${targetCard.variants.map { it.id }}"
                    )
                    return@forEach
                }

                targets += PriceLookupTarget(
                    setId = pointer.set,
                    cardId = pointer.id,
                    variantId = targetVariant.id,
                    sourceCatalog = targetSet.catalog.ifBlank {
                        pointer.set.substringBefore('/')
                    }
                )
            }

            val distinctTargets = targets.distinctBy { Triple(it.setId, it.cardId, it.variantId) }
            if (distinctTargets.isEmpty()) {
                Log.w(TAG, "Keine Sprach-Kandidaten für ${entry.setId}/${entry.cardId}/${entry.variantId} ermittelt.")
                return listOf(directTarget)
            }

            Log.d(
                TAG,
                "Sprach-Kandidaten für '${entry.cardName}' (${entry.language}): " +
                    distinctTargets.joinToString { "${it.setId}/${it.cardId}/${it.variantId}" }
            )
            return distinctTargets
        }

        private suspend fun loadSet(setId: String): CardCorpusSetDetail? {
            if (setCache.containsKey(setId)) return setCache[setId]
            val set = try {
                cardCorpusApi.getSet(setId)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: HttpException) {
                if (exception.code() == 404) {
                    Log.w(TAG, "CardCorpus-Set nicht gefunden: $setId (HTTP 404).")
                    null
                } else {
                    throw exception
                }
            }
            setCache[setId] = set
            return set
        }

        private suspend fun loadPainting(paintingId: String): CardCorpusPainting? {
            if (paintingCache.containsKey(paintingId)) return paintingCache[paintingId]
            val painting = try {
                cardCorpusApi.getPainting(paintingId)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: HttpException) {
                if (exception.code() == 404) {
                    Log.w(TAG, "CardCorpus-Painting nicht gefunden: $paintingId (HTTP 404).")
                    null
                } else {
                    throw exception
                }
            }
            paintingCache[paintingId] = painting
            return painting
        }
    }

    private fun findMatchingVariant(
        source: CardCorpusVariant,
        targetVariants: List<CardCorpusVariant>
    ): CardCorpusVariant? {
        targetVariants.firstOrNull { it.id == source.id }?.let { return it }

        val matches = targetVariants.filter { candidate ->
            candidate.role.equals(source.role, ignoreCase = true) &&
                candidate.finish.normalized() == source.finish.normalized() &&
                candidate.edition.normalized() == source.edition.normalized() &&
                candidate.stamp.normalized() == source.stamp.normalized()
        }
        return matches.singleOrNull()
    }

    private fun String?.normalized(): String = this?.trim()?.lowercase(Locale.ROOT).orEmpty()

    private fun catalogForLanguage(language: String): String? = when (
        language.trim().lowercase(Locale.ROOT)
            .replace('_', '-')
    ) {
        "de", "deutsch", "german" -> "german"
        "en", "englisch", "english" -> "english"
        "ja", "ja-hrkt", "japanisch", "japanese" -> "japanese"
        "ko", "koreanisch", "korean" -> "korean"
        "zh-hans", "zh-cn", "zh-sg", "chinesisch (vereinfacht)", "simplified chinese" -> "zh-hans"
        "zh-hant", "zh-tw", "zh-hk", "chinesisch (traditionell)", "traditional chinese" -> "zh-hant"
        "th", "thailändisch", "thai" -> "thai"
        "id", "indonesisch", "indonesian" -> "indonesian"
        "fr", "französisch", "french" -> "french"
        "it", "italienisch", "italian" -> "italian"
        "es", "spanisch", "spanish" -> "spanish"
        "es-419", "spanisch (lateinamerika)", "spanish (latin america)", "latin american spanish" -> "latin-american-spanish"
        "pt", "portugiesisch", "portuguese" -> "portuguese"
        "nl", "niederländisch", "dutch" -> "dutch"
        "ru", "russisch", "russian", "русский" -> "russian"
        "pl", "polnisch", "polish" -> "polish"
        else -> null
    }

    private fun isAsianCatalog(catalog: String): Boolean = catalog in ASIAN_CATALOGS

    private fun JsonObject.number(name: String): Double? = get(name)?.numberOrNull()

    private fun JsonElement.numberOrNull(): Double? = try {
        if (isJsonNull) null else asDouble.takeIf { it.isFinite() && it >= 0.0 }
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val TAG = "CardCorpusPriceSync"
        const val SET_PRICE_CACHE_DURATION_MS = 6L * 60L * 60L * 1000L
        val ASIAN_CATALOGS = setOf(
            "japanese",
            "korean",
            "zh-hans",
            "zh-hant",
            "thai",
            "indonesian"
        )
    }
}
