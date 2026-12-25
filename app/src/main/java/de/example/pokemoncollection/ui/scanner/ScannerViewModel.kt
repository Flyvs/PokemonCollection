package de.example.pokemoncollection.ui.scanner

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.example.pokemoncollection.PokemonCollectionApplication
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.data.local.CollectionRepository
import de.example.pokemoncollection.data.model.CardCorpusCardIndex
import de.example.pokemoncollection.data.model.CardCorpusSet
import de.example.pokemoncollection.data.price.CardPriceEntity
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.model.CardCorpusVariant
import de.example.pokemoncollection.data.repository.ScannerCardCorpusRepository
import de.example.pokemoncollection.ui.common.AppFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

const val SCAN_QUEUE_LIMIT = 50

data class ScannerCardCandidate(
    val card: CardCorpusCardIndex
) {
    val catalogId: String get() = card.set.substringBefore('/')
    val setId: String get() = card.set
    val cardId: String get() = card.id
    val displaySetName: String
        get() = card.set.substringAfter('/').replace('-', ' ')
            .split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
}

data class ScannerQueueVariant(
    val id: String,
    val name: String,
    val finish: String?,
    val imageId: String?,
    val edition: String? = null,
    val stamp: String? = null
)

data class ScannerQueueItem(
    val queueId: String,
    val entry: CollectionEntryEntity,
    val variants: List<ScannerQueueVariant>
)

data class ScannerUiState(
    val queue: List<ScannerQueueItem> = emptyList(),
    val candidates: List<ScannerCardCandidate> = emptyList(),
    val manualResults: List<ScannerCardCandidate> = emptyList(),
    val isSearching: Boolean = false,
    val isManualSearching: Boolean = false,
    val isCommitting: Boolean = false,
    val matchMessage: String? = null,
    val manualSearchMessage: String? = null,
    val availableManualSets: List<CardCorpusSet> = emptyList(),
    val isLoadingManualSets: Boolean = false,
    val manualSetLoadMessage: String? = null,
    val selectedManualSet: CardCorpusSet? = null,
    val queueMessage: String? = null,
    val lastQueuedPhotoKey: String? = null,
    val activeCatalogIds: List<String> = emptyList(),
    val selectedCandidateDetail: ScannerQueueItem? = null,
    val isLoadingCandidateDetail: Boolean = false,
    val candidateDetailError: String? = null
) {
    val queuedCardCount: Int
        get() = queue.sumOf { it.entry.quantity }

    val remainingQueueCapacity: Int
        get() = (SCAN_QUEUE_LIMIT - queuedCardCount).coerceAtLeast(0)
}

class ScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PokemonCollectionApplication
    private val cardRepository = ScannerCardCorpusRepository()
    private val collectionRepository: CollectionRepository = app.collectionRepository
    private val priceDao = app.database.cardPriceDao()

    val collectionEntries: StateFlow<List<CollectionEntryEntity>> = collectionRepository.getAllEntries()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val currentPrices: StateFlow<List<CardPriceEntity>> = priceDao.observeCurrentPrices()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val priceSettings: StateFlow<List<CardPriceSettingsEntity>> = priceDao.observePriceSettings()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun setManualPrice(entry: CollectionEntryEntity, price: Double?) {
        if (price != null && (!price.isFinite() || price < 0.0)) return
        viewModelScope.launch {
            priceDao.setManualPrice(
                catalog = entry.catalog,
                setId = entry.setId,
                cardId = entry.cardId,
                variantId = entry.variantId,
                price = price,
                updatedAt = if (price == null) null else System.currentTimeMillis()
            )
        }
    }

    fun setIncludedInValuation(entry: CollectionEntryEntity, included: Boolean) {
        viewModelScope.launch {
            priceDao.setExcludedFromValuation(
                catalog = entry.catalog,
                setId = entry.setId,
                cardId = entry.cardId,
                variantId = entry.variantId,
                excluded = !included
            )
        }
    }

    fun dismissFirstApiPriceNotice(entry: CollectionEntryEntity) {
        viewModelScope.launch {
            priceDao.dismissFirstApiPriceNotice(
                entry.catalog,
                entry.setId,
                entry.cardId,
                entry.variantId
            )
        }
    }

    private val _loadingPriceCardKeys = MutableStateFlow<Set<String>>(emptySet())
    val loadingPriceCardKeys = _loadingPriceCardKeys.asStateFlow()

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState = _uiState.asStateFlow()

    private val queuedPhotoKeys = mutableSetOf<String>()
    private val addingPhotoKeys = mutableSetOf<String>()
    private val requestedOcrResults = mutableSetOf<String>()
    private var activeMatchJob: Job? = null
    private var activeManualSearchJob: Job? = null
    private var candidateDetailJob: Job? = null

    /** Lädt beim Öffnen einer Detailansicht den aktuellen Preis inklusive Sprach-Fallbacks. */
    fun ensurePriceLoaded(setId: String, cardId: String) {
        if (setId.isBlank() || cardId.isBlank()) return
        val key = "$setId|$cardId"
        if (key in _loadingPriceCardKeys.value) return

        _loadingPriceCardKeys.update { it + key }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                app.priceRepository.refreshPricesForCard(setId, cardId)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                android.util.Log.w(
                    "ScannerViewModel",
                    "Cardmarket-Preis für Karte $setId/$cardId konnte nicht geladen werden.",
                    exception
                )
            } finally {
                _loadingPriceCardKeys.update { it - key }
            }
        }
    }

    fun matchRecognizedText(
        photoKey: String,
        text: String,
        catalogIds: List<String>,
        recognitionSource: String
    ) {
        if (text.isBlank() || catalogIds.isEmpty()) return
        if (photoKey in queuedPhotoKeys) return

        val requestKey = "$photoKey|${text.hashCode()}|${catalogIds.sorted().joinToString()}|$recognitionSource"
        if (!requestedOcrResults.add(requestKey)) return

        // Ein neuer OCR-Durchlauf gehört immer zum aktuell angezeigten Foto.
        // Langsame Antworten eines vorherigen Fotos dürfen keine alten Treffer
        // nachträglich in die Queue schreiben.
        activeMatchJob?.cancel()
        activeMatchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSearching = true,
                    candidates = emptyList(),
                    manualResults = emptyList(),
                    matchMessage = "Karten werden abgeglichen ...",
                    manualSearchMessage = null,
                    activeCatalogIds = catalogIds.distinct()
                )
            }

            try {
                // Sobald die Sprache eindeutig erkannt wurde, enthält catalogIds
                // nur den passenden Sprachkatalog. Es gibt bewusst keinen DE/EN-
                // Fallback auf einen anderen Katalog: sprachfremde Treffer sind
                // bei einer erkannten Sprache ausdrücklich ausgeschlossen.
                val matches = cardRepository.searchOcrText(text, catalogIds.distinct())
                    .map(::ScannerCardCandidate)

                when (matches.size) {
                    0 -> _uiState.update {
                        it.copy(
                            isSearching = false,
                            candidates = emptyList(),
                            matchMessage = "Kein Treffer. Suche manuell oder prüfe die OCR-Sprache."
                        )
                    }

                    1 -> {
                        // Ein eindeutiger OCR-Treffer wird direkt mit der
                        // Standardvariante in die Queue übernommen. Bei
                        // mehreren Treffern bleibt die manuelle Auswahl nötig.
                        queueCandidate(
                            candidate = matches.single(),
                            photoKey = photoKey
                        )
                    }

                    else -> _uiState.update {
                        it.copy(
                            isSearching = false,
                            candidates = matches,
                            matchMessage = "${matches.size} passende Karten in ${catalogIds.distinct().size} Sprachkatalog(en) gefunden. Bitte den richtigen Treffer auswählen."
                        )
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        candidates = emptyList(),
                        matchMessage = "Kartensuche fehlgeschlagen: ${exception.message ?: "Unbekannter Fehler"}"
                    )
                }
            }
        }
    }

    fun loadManualSearchSets() {
        val current = _uiState.value
        if (current.isLoadingManualSets || current.availableManualSets.isNotEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingManualSets = true,
                    manualSetLoadMessage = null
                )
            }

            try {
                val sets = cardRepository.getManualSearchSets()
                _uiState.update {
                    it.copy(
                        availableManualSets = sets,
                        isLoadingManualSets = false,
                        manualSetLoadMessage = if (sets.isEmpty()) {
                            "Setliste konnte nicht geladen werden."
                        } else {
                            null
                        }
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingManualSets = false,
                        manualSetLoadMessage = "Setliste konnte nicht geladen werden: ${exception.message ?: "Unbekannter Fehler"}"
                    )
                }
            }
        }
    }

    fun selectManualSearchSet(set: CardCorpusSet?) {
        _uiState.update {
            it.copy(
                selectedManualSet = set,
                manualResults = emptyList(),
                manualSearchMessage = null
            )
        }
    }

    fun searchManually(query: String) {
        val cleanedQuery = query.trim()
        val isShortNumericId = cleanedQuery.matches(Regex("\\d{1,4}"))
        val selectedSet = _uiState.value.selectedManualSet
        val catalogIds = selectedSet?.let { listOf(it.catalog) }
            ?: CardCorpusCatalog.entries.map { it.id }

        if ((cleanedQuery.length < 2 && !isShortNumericId) || catalogIds.isEmpty()) {
            _uiState.update {
                it.copy(
                    manualResults = emptyList(),
                    manualSearchMessage = "Bitte mindestens zwei Zeichen oder eine Kartennummer eingeben."
                )
            }
            return
        }

        activeManualSearchJob?.cancel()
        activeManualSearchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isManualSearching = true,
                    manualResults = emptyList(),
                    manualSearchMessage = null
                )
            }

            try {
                val results = cardRepository.searchManually(
                    query = cleanedQuery,
                    catalogIds = catalogIds,
                    setId = selectedSet?.id
                ).map(::ScannerCardCandidate)

                _uiState.update {
                    it.copy(
                        isManualSearching = false,
                        manualResults = results,
                        manualSearchMessage = if (results.isEmpty()) {
                            "Keine passende Karte gefunden."
                        } else {
                            "${results.size} Treffer${if (selectedSet != null) " im Set ${selectedSet.name}" else " in allen Sprachen"}."
                        }
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isManualSearching = false,
                        manualResults = emptyList(),
                        manualSearchMessage = "Suche fehlgeschlagen: ${exception.message ?: "Unbekannter Fehler"}"
                    )
                }
            }
        }
    }

    fun selectCandidate(candidate: ScannerCardCandidate, photoKey: String) {
        if (photoKey in queuedPhotoKeys) return
        viewModelScope.launch { queueCandidate(candidate, photoKey) }
    }

    /** Fügt eine Karte aus der sprachunabhängigen manuellen Suche hinzu. */
    fun addCandidateFromManualSearch(candidate: ScannerCardCandidate) {
        val actionKey = "manual-search:${UUID.randomUUID()}"
        viewModelScope.launch {
            queueCandidate(
                candidate = candidate,
                photoKey = actionKey,
                preserveManualResults = true
            )
        }
    }

    private suspend fun queueCandidate(
        candidate: ScannerCardCandidate,
        photoKey: String,
        preserveManualResults: Boolean = false
    ) {
        if (photoKey in queuedPhotoKeys || !addingPhotoKeys.add(photoKey)) return

        _uiState.update {
            it.copy(
                isSearching = false,
                matchMessage = "Kartendetails werden geladen ..."
            )
        }

        try {
            val set = cardRepository.getSet(candidate.setId)
            val card = set.cards.firstOrNull { it.id == candidate.cardId }
                ?: throw IllegalStateException("Die Karte wurde im zugehörigen Set nicht gefunden.")

            val variantOptions = card.variants.map { variant ->
                ScannerQueueVariant(
                    id = variant.id,
                    name = variant.name,
                    finish = variant.finish,
                    imageId = variant.picture?.front?.image
                        ?: card.picture?.front?.image,
                    edition = variant.edition,
                    stamp = variant.stamp
                )
            }.ifEmpty {
                listOf(
                    ScannerQueueVariant(
                        id = card.defaultVariant ?: "normal",
                        name = "Normal",
                        finish = null,
                        imageId = card.picture?.front?.image
                    )
                )
            }

            val selectedVariant = variantOptions.firstOrNull {
                it.id == card.defaultVariant
            } ?: variantOptions.first()

            val entry = CollectionEntryEntity(
                cardId = card.id,
                variantId = selectedVariant.id,
                setId = set.id,
                catalog = candidate.catalogId,
                language = languageLabel(
                    languageCode = candidate.card.language,
                    fallbackCatalogId = candidate.catalogId
                ),
                cardName = card.name,
                englishName = card.englishName,
                setName = set.name,
                cardNumber = card.number?.printed ?: card.number?.short,
                rarity = card.rarity,
                variantName = selectedVariant.name,
                finish = selectedVariant.finish,
                imageId = selectedVariant.imageId,
                quantity = 1
            )

            val current = _uiState.value
            val currentCount = current.queuedCardCount
            if (currentCount >= SCAN_QUEUE_LIMIT) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        candidates = if (preserveManualResults) it.candidates else listOf(candidate),
                        matchMessage = "Die Warteschlange ist voll ($SCAN_QUEUE_LIMIT Karten). Entferne zuerst Einträge oder füge alle Karten hinzu.",
                        queueMessage = if (preserveManualResults) {
                            "Die Warteschlange ist voll ($SCAN_QUEUE_LIMIT Karten). Entferne zuerst Einträge."
                        } else {
                            it.queueMessage
                        }
                    )
                }
                return
            }

            val existingIndex = current.queue.indexOfFirst { item ->
                item.entry.catalog == entry.catalog &&
                    item.entry.setId == entry.setId &&
                    item.entry.cardId == entry.cardId &&
                    item.entry.variantId == entry.variantId
            }

            val updatedQueue = if (existingIndex >= 0) {
                current.queue.toMutableList().also { items ->
                    val existing = items[existingIndex]
                    items[existingIndex] = existing.copy(
                        entry = existing.entry.copy(quantity = existing.entry.quantity + 1)
                    )
                }
            } else {
                current.queue + ScannerQueueItem(
                    queueId = UUID.randomUUID().toString(),
                    entry = entry,
                    variants = variantOptions
                )
            }

            if (!preserveManualResults) {
                queuedPhotoKeys += photoKey
            }
            AppFeedback.showSuccess()
            _uiState.update {
                it.copy(
                    queue = updatedQueue,
                    candidates = if (preserveManualResults) it.candidates else emptyList(),
                    manualResults = if (preserveManualResults) it.manualResults else emptyList(),
                    isSearching = false,
                    isManualSearching = if (preserveManualResults) it.isManualSearching else false,
                    matchMessage = "${card.name} wurde zur Warteschlange hinzugefügt.",
                    manualSearchMessage = if (preserveManualResults) {
                        it.manualSearchMessage
                    } else {
                        null
                    },
                    lastQueuedPhotoKey = if (preserveManualResults) {
                        it.lastQueuedPhotoKey
                    } else {
                        photoKey
                    },
                    queueMessage = if (preserveManualResults) {
                        "${card.name} wurde zur Warteschlange hinzugefügt."
                    } else {
                        null
                    }
                )
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            _uiState.update {
                it.copy(
                    isSearching = false,
                    candidates = if (preserveManualResults) it.candidates else listOf(candidate),
                    matchMessage = "Karte konnte nicht vorgemerkt werden: ${exception.message ?: "Unbekannter Fehler"}",
                    queueMessage = if (preserveManualResults) {
                        "Karte konnte nicht vorgemerkt werden: ${exception.message ?: "Unbekannter Fehler"}"
                    } else {
                        it.queueMessage
                    }
                )
            }
        } finally {
            addingPhotoKeys.remove(photoKey)
        }
    }

    /** Öffnet die Detailansicht eines Suchtreffers und lädt dessen Varianten. */
    fun openCandidateDetail(candidate: ScannerCardCandidate) {
        candidateDetailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedCandidateDetail = null,
                isLoadingCandidateDetail = true,
                candidateDetailError = null
            )
        }

        candidateDetailJob = viewModelScope.launch {
            try {
                val item = createQueueItem(candidate)
                _uiState.update {
                    it.copy(
                        selectedCandidateDetail = item,
                        isLoadingCandidateDetail = false,
                        candidateDetailError = null
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        selectedCandidateDetail = null,
                        isLoadingCandidateDetail = false,
                        candidateDetailError = exception.message
                            ?: "Unbekannter Fehler beim Laden der Kartendetails."
                    )
                }
            }
        }
    }

    fun closeCandidateDetail() {
        candidateDetailJob?.cancel()
        candidateDetailJob = null
        _uiState.update {
            it.copy(
                selectedCandidateDetail = null,
                isLoadingCandidateDetail = false,
                candidateDetailError = null
            )
        }
    }

    /** Fügt einen Suchtreffer direkt mit einem Exemplar zur Queue hinzu. */
    fun addCandidateDirectly(
        candidate: ScannerCardCandidate,
        photoKey: String
    ) {
        selectCandidate(candidate, photoKey)
    }

    /** Ändert die Variante in der geöffneten Suchtreffer-Detailansicht. */
    fun changeCandidateDetailVariant(variantId: String) {
        _uiState.update { current ->
            val item = current.selectedCandidateDetail ?: return@update current
            val variant = item.variants.firstOrNull { it.id == variantId }
                ?: return@update current

            current.copy(
                selectedCandidateDetail = item.copy(
                    entry = item.entry.copy(
                        variantId = variant.id,
                        variantName = variant.name,
                        finish = variant.finish,
                        imageId = variant.imageId
                    )
                )
            )
        }
    }

    /** Fügt die gewählte Anzahl aus der Suchtreffer-Detailansicht hinzu. */
    fun addCandidateDetailToQueue(photoKey: String, quantity: Int) {
        addCandidateDetailToQueueInternal(
            photoKey = photoKey,
            quantity = quantity,
            preserveManualResults = false
        )
    }

    /** Queue-Aktion aus der separaten manuellen Suchansicht. */
    fun addCandidateDetailToQueueManually(quantity: Int) {
        addCandidateDetailToQueueInternal(
            photoKey = "manual-search-detail:${UUID.randomUUID()}",
            quantity = quantity,
            preserveManualResults = true
        )
    }

    private fun addCandidateDetailToQueueInternal(
        photoKey: String,
        quantity: Int,
        preserveManualResults: Boolean
    ) {
        if (quantity <= 0 || photoKey in queuedPhotoKeys) return

        _uiState.update { current ->
            val detail = current.selectedCandidateDetail ?: return@update current
            if (quantity > current.remainingQueueCapacity) {
                return@update current.copy(
                    queueMessage = "Es sind nur noch ${current.remainingQueueCapacity} Plätze in der Warteschlange frei."
                )
            }

            val newEntry = detail.entry.copy(quantity = quantity)
            val duplicateIndex = current.queue.indexOfFirst { queued ->
                queued.entry.catalog == newEntry.catalog &&
                    queued.entry.setId == newEntry.setId &&
                    queued.entry.cardId == newEntry.cardId &&
                    queued.entry.variantId == newEntry.variantId
            }

            val updatedQueue = if (duplicateIndex >= 0) {
                current.queue.toMutableList().also { items ->
                    val existing = items[duplicateIndex]
                    items[duplicateIndex] = existing.copy(
                        entry = existing.entry.copy(
                            quantity = existing.entry.quantity + quantity
                        )
                    )
                }
            } else {
                current.queue + detail.copy(
                    queueId = UUID.randomUUID().toString(),
                    entry = newEntry
                )
            }

            if (!preserveManualResults) {
                queuedPhotoKeys += photoKey
            }
            AppFeedback.showSuccess()
            current.copy(
                queue = updatedQueue,
                candidates = if (preserveManualResults) current.candidates else emptyList(),
                manualResults = if (preserveManualResults) current.manualResults else emptyList(),
                isSearching = false,
                isManualSearching = if (preserveManualResults) current.isManualSearching else false,
                matchMessage = "${detail.entry.cardName} wurde $quantity-mal zur Warteschlange hinzugefügt.",
                manualSearchMessage = if (preserveManualResults) {
                    current.manualSearchMessage
                } else {
                    null
                },
                lastQueuedPhotoKey = if (preserveManualResults) {
                    current.lastQueuedPhotoKey
                } else {
                    photoKey
                },
                selectedCandidateDetail = null,
                isLoadingCandidateDetail = false,
                candidateDetailError = null,
                queueMessage = if (preserveManualResults) {
                    "${detail.entry.cardName} wurde $quantity-mal zur Warteschlange hinzugefügt."
                } else {
                    null
                }
            )
        }
    }

    /** Lädt Set, Kartendaten und verfügbare Druckvarianten für einen Treffer. */
    private suspend fun createQueueItem(
        candidate: ScannerCardCandidate
    ): ScannerQueueItem {
        val set = cardRepository.getSet(candidate.setId)
        val card = set.cards.firstOrNull { it.id == candidate.cardId }
            ?: throw IllegalStateException("Die Karte wurde im zugehörigen Set nicht gefunden.")

        val variantOptions = card.variants.map { variant ->
            ScannerQueueVariant(
                id = variant.id,
                name = variant.name,
                finish = variant.finish,
                imageId = variant.picture?.front?.image
                    ?: card.picture?.front?.image,
                edition = variant.edition,
                stamp = variant.stamp
            )
        }.ifEmpty {
            listOf(
                ScannerQueueVariant(
                    id = card.defaultVariant ?: "normal",
                    name = "Normal",
                    finish = null,
                    imageId = card.picture?.front?.image
                )
            )
        }

        val selectedVariant = variantOptions.firstOrNull {
            it.id == card.defaultVariant
        } ?: variantOptions.first()

        val entry = CollectionEntryEntity(
            cardId = card.id,
            variantId = selectedVariant.id,
            setId = set.id,
            catalog = candidate.catalogId,
            language = languageLabel(
                languageCode = candidate.card.language,
                fallbackCatalogId = candidate.catalogId
            ),
            cardName = card.name,
            englishName = card.englishName,
            setName = set.name,
            cardNumber = card.number?.printed ?: card.number?.short,
            rarity = card.rarity,
            variantName = selectedVariant.name,
            finish = selectedVariant.finish,
            imageId = selectedVariant.imageId,
            quantity = 1
        )

        return ScannerQueueItem(
            queueId = UUID.randomUUID().toString(),
            entry = entry,
            variants = variantOptions
        )
    }

    /** Erhöht die Menge eines bereits vorgemerkten Queue-Eintrags. */
    fun addCopiesToQueue(queueId: String, quantity: Int) {
        if (quantity <= 0) return

        _uiState.update { current ->
            val item = current.queue.firstOrNull { it.queueId == queueId }
                ?: return@update current

            if (quantity > current.remainingQueueCapacity) {
                return@update current.copy(
                    queueMessage = "Es sind nur noch ${current.remainingQueueCapacity} Plätze in der Warteschlange frei."
                )
            }

            current.copy(
                queue = current.queue.map { queued ->
                    if (queued.queueId == queueId) {
                        queued.copy(
                            entry = queued.entry.copy(
                                quantity = queued.entry.quantity + quantity
                            )
                        )
                    } else {
                        queued
                    }
                },
                queueMessage = null
            )
        }
    }

    fun changeVariant(queueId: String, variantId: String) {
        _uiState.update { current ->
            val item = current.queue.firstOrNull { it.queueId == queueId } ?: return@update current
            val variant = item.variants.firstOrNull { it.id == variantId } ?: return@update current

            val changedEntry = item.entry.copy(
                variantId = variant.id,
                variantName = variant.name,
                finish = variant.finish,
                imageId = variant.imageId
            )

            val targetIndex = current.queue.indexOfFirst { it.queueId == queueId }
            val duplicateIndex = current.queue.indexOfFirst { other ->
                other.queueId != queueId &&
                    other.entry.catalog == changedEntry.catalog &&
                    other.entry.setId == changedEntry.setId &&
                    other.entry.cardId == changedEntry.cardId &&
                    other.entry.variantId == changedEntry.variantId
            }

            val updated = current.queue.toMutableList()
            if (duplicateIndex >= 0) {
                val duplicate = updated[duplicateIndex]
                updated[duplicateIndex] = duplicate.copy(
                    entry = duplicate.entry.copy(
                        quantity = duplicate.entry.quantity + changedEntry.quantity
                    )
                )
                updated.removeAt(targetIndex)
            } else {
                updated[targetIndex] = item.copy(entry = changedEntry)
            }
            current.copy(queue = updated, queueMessage = null)
        }
    }

    /** Entfernt genau ein Exemplar aus der Warteschlange. */
    fun removeQueueItem(queueId: String) {
        _uiState.update { current ->
            val item = current.queue.firstOrNull { it.queueId == queueId }
                ?: return@update current

            val updatedQueue = if (item.entry.quantity > 1) {
                current.queue.map { queueItem ->
                    if (queueItem.queueId == queueId) {
                        queueItem.copy(
                            entry = queueItem.entry.copy(
                                quantity = queueItem.entry.quantity - 1
                            )
                        )
                    } else {
                        queueItem
                    }
                }
            } else {
                current.queue.filterNot { it.queueId == queueId }
            }

            current.copy(
                queue = updatedQueue,
                queueMessage = null
            )
        }
    }

    /** Entfernt alle Exemplare eines ausgewählten Queue-Eintrags. */
    fun removeAllCopiesFromQueue(queueId: String) {
        _uiState.update { current ->
            if (current.queue.none { it.queueId == queueId }) {
                return@update current
            }

            current.copy(
                queue = current.queue.filterNot { it.queueId == queueId },
                queueMessage = null
            )
        }
    }

    /** Leert die gesamte Warteschlange. */
    fun clearQueue() {
        if (_uiState.value.isCommitting) return

        activeMatchJob?.cancel()
        activeMatchJob = null
        queuedPhotoKeys.clear()
        requestedOcrResults.clear()

        _uiState.update { current ->
            current.copy(
                queue = emptyList(),
                candidates = emptyList(),
                manualResults = emptyList(),
                isSearching = false,
                isManualSearching = false,
                matchMessage = null,
                manualSearchMessage = null,
                queueMessage = null,
                lastQueuedPhotoKey = null
            )
        }
    }

    fun addAllToCollection() {
        val entries = _uiState.value.queue.map { it.entry }
        if (entries.isEmpty() || _uiState.value.isCommitting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isCommitting = true, queueMessage = null) }
            try {
                val count = entries.sumOf { it.quantity }
                collectionRepository.mergeEntries(entries)
                AppFeedback.showSuccess()
                _uiState.update {
                    it.copy(
                        queue = emptyList(),
                        isCommitting = false,
                        queueMessage = "$count Karten wurden zur Sammlung hinzugefügt."
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isCommitting = false,
                        queueMessage = "Die Karten konnten nicht vollständig hinzugefügt werden: ${exception.message ?: "Unbekannter Fehler"}"
                    )
                }
            }
        }
    }

    fun clearPhotoMatchState() {
        activeMatchJob?.cancel()
        activeMatchJob = null
        requestedOcrResults.clear()
        _uiState.update {
            it.copy(
                candidates = emptyList(),
                manualResults = emptyList(),
                isSearching = false,
                isManualSearching = false,
                matchMessage = null,
                manualSearchMessage = null
            )
        }
    }

    private fun languageLabel(languageCode: String?, fallbackCatalogId: String): String {
        return when (languageCode?.lowercase()) {
            "de" -> "Deutsch"
            "en" -> "Englisch"
            "ja" -> "Japanisch"
            "ko" -> "Koreanisch"
            "zh-hans" -> "Chinesisch (vereinfacht)"
            "zh-hant" -> "Chinesisch (traditionell)"
            else -> CardCorpusCatalog.entries.firstOrNull {
                it.id == fallbackCatalogId
            }?.displayName ?: languageCode ?: fallbackCatalogId
        }
    }
}
