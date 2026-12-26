package de.example.pokemoncollection.ui.sets

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.example.pokemoncollection.PokemonCollectionApplication
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.data.local.CollectionRepository
import de.example.pokemoncollection.data.local.WishlistEntryEntity
import de.example.pokemoncollection.data.local.WishlistSummary
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.model.CardCorpusCardIndex
import de.example.pokemoncollection.data.model.CardCorpusCard
import de.example.pokemoncollection.data.model.CardCorpusPokemonCardReference
import de.example.pokemoncollection.data.model.CardCorpusPokemonCardPointer
import de.example.pokemoncollection.data.model.CardCorpusPokemonSpecies
import de.example.pokemoncollection.data.model.CardCorpusSet
import de.example.pokemoncollection.data.model.CardCorpusSetDetail
import de.example.pokemoncollection.data.model.CardCorpusVariant
import de.example.pokemoncollection.data.repository.CardCorpusRepository
import de.example.pokemoncollection.data.remote.CardCorpusClient
import de.example.pokemoncollection.data.price.CardPriceEntity
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.Locale

private const val COLLECTION_SUCCESS_MESSAGE = "Karte zur Sammlung hinzugefügt."

data class CardCorpusSetListItem(
    val set: CardCorpusSet,
    val logoUrl: String?,
    val symbolUrl: String?
)

data class CardCorpusCardListItem(
    val card: CardCorpusCard,
    val imageUrl: String?
)

data class SetCardCounterpartReference(
    val catalog: String,
    val setId: String,
    val cardId: String
)

data class SetCardLanguageInfo(
    val availableLanguages: List<String>,
    val languageByCatalog: Map<String, String>
)

private data class SetCounterpartLoadResult(
    val counterparts: Map<String, Set<SetCardCounterpartReference>>,
    val languageInfo: Map<String, SetCardLanguageInfo>
)

data class CardCorpusVariantListItem(
    val variant: CardCorpusVariant,
    val imageUrl: String?
)

data class PokemonSpeciesSearchItem(
    val species: CardCorpusPokemonSpecies,
    val artworkUrl: String?
) {
    val displayName: String
        get() = species.names["de"]
            ?: species.names["en"]
            ?: species.name

    val englishName: String
        get() = species.names["en"] ?: species.name
}

data class PokemonCardOverviewItem(
    val reference: CardCorpusPokemonCardReference,
    val imageUrl: String?,
    val languageName: String,
    val returnToTrainerCatalog: Boolean = false
) {
    val key: String
        get() = reference.key
}

data class TrainerCardOverviewItem(
    val reference: CardCorpusPokemonCardReference,
    val imageUrl: String?,
    val languageName: String,
    val cardType: String,
    val setName: String,
    val subtype: String? = null
) {
    val key: String
        get() = reference.key

    fun asCardOverviewItem(): PokemonCardOverviewItem = PokemonCardOverviewItem(
        reference = reference,
        imageUrl = imageUrl,
        languageName = languageName,
        returnToTrainerCatalog = true
    )
}

data class PokemonCardDetailState(
    val catalog: String,
    val languageName: String,
    val setId: String,
    val cardId: String,
    val setName: String,
    val card: CardCorpusCard? = null,
    val variants: List<CardCorpusVariantListItem> = emptyList(),
    val selectedVariantId: String? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val collectionQuantity: Int = 0,
    val collectionMessage: String? = null,
    val isAddingToCollection: Boolean = false,
    val isRemovingFromCollection: Boolean = false,
    val returnToTrainerCatalog: Boolean = false
)

data class SetsUiState(
    val selectedLanguage: CardCorpusCatalog = CardCorpusCatalog.GERMAN,
    val activeCatalogId: String = CardCorpusCatalog.GERMAN.id,
    val activeLanguageName: String = CardCorpusCatalog.GERMAN.displayName,
    val sets: List<CardCorpusSetListItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val selectedSet: CardCorpusSetDetail? = null,
    val selectedSetCards: List<CardCorpusCardListItem> = emptyList(),
    val selectedSetCounterparts: Map<String, Set<SetCardCounterpartReference>> = emptyMap(),
    val selectedSetCardLanguageInfo: Map<String, SetCardLanguageInfo> = emptyMap(),
    val selectedSetCounterpartsLoaded: Boolean = false,
    val isLoadingSelectedSetCounterparts: Boolean = false,
    val isLoadingSetDetail: Boolean = false,
    val setDetailError: String? = null,
    val selectedCard: CardCorpusCard? = null,
    val selectedCardVariants: List<CardCorpusVariantListItem> = emptyList(),
    val selectedVariantId: String? = null,
    val isLoadingCardDetail: Boolean = false,
    val cardDetailError: String? = null,

    // Sammlungsinformationen
    val collectionQuantity: Int = 0,
    val collectionMessage: String? = null,
    val isAddingToCollection: Boolean = false,
    val isRemovingFromCollection: Boolean = false,

    // Lokal durchsuchbarer Index aller Pokémon-Arten.
    val pokemonSpeciesSearchItems: List<PokemonSpeciesSearchItem> = emptyList(),
    val isLoadingPokemonIndex: Boolean = false,
    val pokemonIndexError: String? = null,

    // Pokédex-Nummern der Pokémon, zu denen das aktive Profil mindestens eine Karte besitzt.
    val ownedPokemonDexes: Set<Int> = emptySet(),
    val isLoadingOwnedPokemon: Boolean = false,
    val ownedPokemonError: String? = null,

    // Sprachübergreifende Kartenübersicht eines Pokémon.
    val isShowingPokemonCards: Boolean = false,
    val pokemonCardsOwnedOnly: Boolean = false,
    val selectedPokemonSpecies: CardCorpusPokemonSpecies? = null,
    val pokemonCardItems: List<PokemonCardOverviewItem> = emptyList(),
    val isLoadingPokemonCards: Boolean = false,
    val pokemonCardsError: String? = null,
    val pokemonCardsMessage: String? = null,
    val isAddingPokemonCardKey: String? = null,

    // Trainer-, Item- und Energiekarten des aktuell gewählten Sprachkatalogs.
    val trainerCardsCatalogId: String? = null,
    val trainerCardsLoaded: Boolean = false,
    val trainerCardItems: List<TrainerCardOverviewItem> = emptyList(),
    val isLoadingTrainerCards: Boolean = false,
    val trainerCardsError: String? = null,
    val areTrainerCardSubtypesLoaded: Boolean = false,
    val isLoadingTrainerCardSubtypes: Boolean = false,
    val trainerCardSubtypeError: String? = null,

    // Separater Detailzustand für Karten, die aus einer Kartenübersicht geöffnet werden.
    val pokemonCardDetail: PokemonCardDetailState? = null
)

class SetsViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val app = application as PokemonCollectionApplication
    private val repository = CardCorpusRepository()
    private val collectionRepository: CollectionRepository = app.collectionRepository
    private val wishlistRepository = app.wishlistRepository
    private val priceDao = app.database.cardPriceDao()

    val wishlists: StateFlow<List<WishlistSummary>> = wishlistRepository.wishlists
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _wishlistMessage = MutableStateFlow<String?>(null)
    val wishlistMessage: StateFlow<String?> = _wishlistMessage.asStateFlow()

    private val _isUpdatingWishlist = MutableStateFlow(false)
    val isUpdatingWishlist: StateFlow<Boolean> = _isUpdatingWishlist.asStateFlow()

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


    fun observeWishlistEntriesForCard(
        catalog: String,
        setId: String,
        cardId: String
    ): Flow<List<WishlistEntryEntity>> = wishlistRepository.observeCardEntries(catalog, setId, cardId)

    /** Erstellt den aktuellen Karteneintrag für die ausgewählte Druckvariante. */
    private fun createCurrentWishlistEntry(
        wishlistId: String,
        quantity: Int
    ): WishlistEntryEntity? {
        val state = _uiState.value
        return if (state.pokemonCardDetail != null) {
            val detail = state.pokemonCardDetail
            val card = detail.card
            val variantId = detail.selectedVariantId
            val variant = detail.variants.firstOrNull { it.variant.id == variantId }?.variant
            if (card == null || variant == null) {
                _wishlistMessage.value = "Die Kartendetails sind noch nicht vollständig geladen."
                null
            } else {
                WishlistEntryEntity(
                    wishlistId = wishlistId,
                    cardId = card.id,
                    variantId = variant.id,
                    setId = detail.setId,
                    catalog = detail.catalog,
                    language = detail.languageName,
                    cardName = card.name,
                    englishName = card.englishName,
                    setName = detail.setName,
                    cardNumber = card.number?.printed ?: card.number?.short,
                    rarity = card.rarity,
                    variantName = variant.name,
                    finish = variant.finish,
                    edition = variant.edition,
                    stamp = variant.stamp,
                    imageId = variant.picture?.front?.image ?: card.picture?.front?.image,
                    quantity = quantity
                )
            }
        } else {
            val card = state.selectedCard
            val variantId = state.selectedVariantId
            val variant = state.selectedCardVariants.firstOrNull { it.variant.id == variantId }?.variant
            val set = state.selectedSet
            if (card == null || variant == null || set == null) {
                _wishlistMessage.value = "Die Kartendetails sind noch nicht vollständig geladen."
                null
            } else {
                WishlistEntryEntity(
                    wishlistId = wishlistId,
                    cardId = card.id,
                    variantId = variant.id,
                    setId = set.id,
                    catalog = state.activeCatalogId,
                    language = state.activeLanguageName,
                    cardName = card.name,
                    englishName = card.englishName,
                    setName = set.name,
                    cardNumber = card.number?.printed ?: card.number?.short,
                    rarity = card.rarity,
                    variantName = variant.name,
                    finish = variant.finish,
                    edition = variant.edition,
                    stamp = variant.stamp,
                    imageId = variant.picture?.front?.image ?: card.picture?.front?.image,
                    quantity = quantity
                )
            }
        }
    }

    /** Fügt die gewählte Menge der aktuell geöffneten Kartenvariante einer Wunschliste hinzu. */
    fun addCurrentCardToWishlist(wishlistId: String, quantity: Int = 1) {
        if (_isUpdatingWishlist.value) return
        val safeQuantity = quantity.coerceIn(1, 999)
        val wishlistEntry = createCurrentWishlistEntry(wishlistId, safeQuantity) ?: return

        _isUpdatingWishlist.value = true
        _wishlistMessage.value = null
        viewModelScope.launch {
            try {
                wishlistRepository.addCard(wishlistEntry)
                _wishlistMessage.value = if (safeQuantity == 1) {
                    "Karte zur Wunschliste hinzugefügt."
                } else {
                    "$safeQuantity Karten zur Wunschliste hinzugefügt."
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _wishlistMessage.value = exception.localizedMessage
                    ?: "Die Karte konnte nicht zur Wunschliste hinzugefügt werden."
            } finally {
                _isUpdatingWishlist.value = false
            }
        }
    }

    /** Entfernt eine gewählte Menge der aktuell ausgewählten Variante aus einer Wunschliste. */
    fun removeCurrentCardFromWishlist(wishlistId: String, quantity: Int) {
        if (_isUpdatingWishlist.value) return
        val safeQuantity = quantity.coerceAtLeast(1)
        val wishlistEntry = createCurrentWishlistEntry(wishlistId, safeQuantity) ?: return

        _isUpdatingWishlist.value = true
        _wishlistMessage.value = null
        viewModelScope.launch {
            try {
                wishlistRepository.adjustQuantity(wishlistEntry, -safeQuantity)
                _wishlistMessage.value = if (safeQuantity == 1) {
                    "Karte aus der Wunschliste entfernt."
                } else {
                    "$safeQuantity Karten aus der Wunschliste entfernt."
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _wishlistMessage.value = exception.localizedMessage
                    ?: "Die Karte konnte nicht aus der Wunschliste entfernt werden."
            } finally {
                _isUpdatingWishlist.value = false
            }
        }
    }

    /** Entfernt alle Druckvarianten dieser Karte aus genau einer Wunschliste. */
    fun removeCurrentCardAllVariantsFromWishlist(wishlistId: String) {
        if (_isUpdatingWishlist.value) return
        val wishlistEntry = createCurrentWishlistEntry(wishlistId, 1) ?: return

        _isUpdatingWishlist.value = true
        _wishlistMessage.value = null
        viewModelScope.launch {
            try {
                wishlistRepository.removeCardVariants(
                    wishlistId = wishlistId,
                    catalog = wishlistEntry.catalog,
                    setId = wishlistEntry.setId,
                    cardId = wishlistEntry.cardId
                )
                _wishlistMessage.value = "Alle Varianten der Karte wurden aus der Wunschliste entfernt."
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _wishlistMessage.value = exception.localizedMessage
                    ?: "Die Karte konnte nicht vollständig aus der Wunschliste entfernt werden."
            } finally {
                _isUpdatingWishlist.value = false
            }
        }
    }

    fun clearWishlistMessage() {
        _wishlistMessage.value = null
    }

    fun setManualPrice(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        price: Double?
    ) {
        if (catalog.isBlank() || setId.isBlank() || cardId.isBlank() || variantId.isBlank()) return
        if (price != null && (!price.isFinite() || price < 0.0)) return

        viewModelScope.launch {
            priceDao.setManualPrice(
                catalog = catalog,
                setId = setId,
                cardId = cardId,
                variantId = variantId,
                price = price,
                updatedAt = if (price == null) null else System.currentTimeMillis()
            )
        }
    }

    fun setIncludedInValuation(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        included: Boolean
    ) {
        if (catalog.isBlank() || setId.isBlank() || cardId.isBlank() || variantId.isBlank()) return

        viewModelScope.launch {
            priceDao.setExcludedFromValuation(
                catalog = catalog,
                setId = setId,
                cardId = cardId,
                variantId = variantId,
                excluded = !included
            )
        }
    }

    fun dismissFirstApiPriceNotice(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ) {
        viewModelScope.launch {
            priceDao.dismissFirstApiPriceNotice(catalog, setId, cardId, variantId)
        }
    }

    private val _loadingPriceSetIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingPriceSetIds: StateFlow<Set<String>> = _loadingPriceSetIds.asStateFlow()

    private val _loadingPriceCardKeys = MutableStateFlow<Set<String>>(emptySet())
    val loadingPriceCardKeys: StateFlow<Set<String>> = _loadingPriceCardKeys.asStateFlow()

    private val _uiState = MutableStateFlow(SetsUiState())
    val uiState: StateFlow<SetsUiState> = _uiState.asStateFlow()

    val collectionEntries = collectionRepository.getAllEntries()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private var loadJob: Job? = null
    private var setDetailJob: Job? = null
    private var setCounterpartsJob: Job? = null
    private var cardDetailJob: Job? = null
    private var collectionJob: Job? = null
    private var pokemonCardsJob: Job? = null
    private var pokemonSpeciesJob: Job? = null
    private var ownedPokemonJob: Job? = null
    private var lastOwnedPokemonSignature: Set<String>? = null
    private var pokemonCardDetailJob: Job? = null
    private var pokemonCardCollectionJob: Job? = null
    private var trainerCardsJob: Job? = null
    private var trainerCardSubtypesJob: Job? = null

    // Schlanke Katalog- und Settextdaten werden unabhängig von der Sammlungsansicht
    // im ViewModel zwischengespeichert, damit auch nicht besessene Karten erscheinen.
    private val trainerCatalogCacheMutex = Mutex()
    private val trainerCatalogCache = mutableMapOf<String, List<CardCorpusCardIndex>>()
    private val trainerSetTextCacheMutex = Mutex()
    private val trainerSetTextCache = mutableMapOf<String, Map<String, String>>()

    private suspend fun getTrainerCatalogCards(catalog: String): List<CardCorpusCardIndex> {
        val cached = trainerCatalogCacheMutex.withLock { trainerCatalogCache[catalog] }
        if (cached != null) return cached

        val loaded = CardCorpusClient.api.getCards(catalog).cards
        return trainerCatalogCacheMutex.withLock {
            trainerCatalogCache.getOrPut(catalog) { loaded }
        }
    }

    private suspend fun getTrainerSetSubtypes(setId: String): Map<String, String> {
        val cached = trainerSetTextCacheMutex.withLock { trainerSetTextCache[setId] }
        if (cached != null) return cached

        val loaded = CardCorpusClient.api.getSetText(setId).cards
            .mapNotNull { entry ->
                entry.text?.subtype?.takeIf { it.isNotBlank() }?.let { entry.id to it }
            }
            .toMap()
        return trainerSetTextCacheMutex.withLock {
            trainerSetTextCache.getOrPut(setId) { loaded }
        }
    }

    private fun refreshPricesForSet(setId: String) {
        if (setId.isBlank() || setId in _loadingPriceSetIds.value) return
        _loadingPriceSetIds.update { it + setId }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                app.priceRepository.refreshPricesForSet(setId)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                android.util.Log.w(
                    "SetsViewModel",
                    "Cardmarket-Preise für Set $setId konnten nicht geladen werden.",
                    exception
                )
            } finally {
                _loadingPriceSetIds.update { it - setId }
            }
        }
    }

    private fun refreshPricesForCard(setId: String, cardId: String) {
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
                    "SetsViewModel",
                    "Cardmarket-Preise für Karte $setId/$cardId konnten nicht geladen werden.",
                    exception
                )
            } finally {
                _loadingPriceCardKeys.update { it - key }
            }
        }
    }

    fun returnToSetOverview() {
        closeSet()
    }

    fun openCollectionCard(entry: CollectionEntryEntity) {
        setCounterpartsJob?.cancel()
        loadJob?.cancel()
        setDetailJob?.cancel()
        cardDetailJob?.cancel()
        collectionJob?.cancel()
        pokemonCardsJob?.cancel()
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()
        refreshPricesForSet(entry.setId)
        refreshPricesForCard(entry.setId, entry.cardId)

        val catalog = CardCorpusCatalog.entries.firstOrNull {
            it.id == entry.catalog
        } ?: _uiState.value.selectedLanguage

        _uiState.update {
            it.copy(
                selectedLanguage = catalog,
                activeCatalogId = entry.catalog,
                activeLanguageName = entry.language,
                selectedSet = null,
                selectedSetCards = emptyList(),
                selectedSetCounterparts = emptyMap(),
                selectedSetCardLanguageInfo = emptyMap(),
                selectedSetCounterpartsLoaded = false,
                isLoadingSelectedSetCounterparts = false,
                selectedCard = null,
                selectedCardVariants = emptyList(),
                selectedVariantId = null,
                isLoadingSetDetail = false,
                isLoadingCardDetail = true,
                setDetailError = null,
                cardDetailError = null,
                collectionQuantity = 0,
                collectionMessage = null,
                isAddingToCollection = false,
                isRemovingFromCollection = false,
                isShowingPokemonCards = false,
                pokemonCardsOwnedOnly = false,
                selectedPokemonSpecies = null,
                pokemonCardItems = emptyList(),
                isLoadingPokemonCards = false,
                pokemonCardsError = null,
                pokemonCardsMessage = null,
                isAddingPokemonCardKey = null,
                pokemonCardDetail = null
            )
        }

        cardDetailJob = viewModelScope.launch {
            try {
                val setDetail = repository.getSet(entry.setId)
                val index = repository.getIndex()

                val cardItems = setDetail.cards.map { card ->
                    val imageId = card.picture?.front?.image

                    CardCorpusCardListItem(
                        card = card,
                        imageUrl = imageId?.let {
                            repository.getImageUrl(it, index, 480)
                        }
                    )
                }

                val card = setDetail.cards.firstOrNull {
                    it.id == entry.cardId
                }

                if (card == null) {
                    _uiState.update {
                        it.copy(
                            isLoadingCardDetail = false,
                            cardDetailError =
                                "Die Karte konnte im zugehörigen Set nicht gefunden werden."
                        )
                    }
                    return@launch
                }

                val variantItems = card.variants.map { variant ->
                    val imageId = variant.picture?.front?.image
                        ?: card.picture?.front?.image

                    CardCorpusVariantListItem(
                        variant = variant,
                        imageUrl = imageId?.let {
                            repository.getImageUrl(it, index, 480)
                        }
                    )
                }

                val selectedVariantId = variantItems
                    .firstOrNull { it.variant.id == entry.variantId }
                    ?.variant
                    ?.id
                    ?: card.defaultVariant
                        ?.takeIf { id -> card.variants.any { it.id == id } }
                    ?: card.variants.firstOrNull()?.id

                _uiState.update {
                    it.copy(
                        selectedSet = setDetail,
                        selectedSetCards = cardItems,
                        selectedCard = card,
                        selectedCardVariants = variantItems,
                        selectedVariantId = selectedVariantId,
                        isLoadingCardDetail = false,
                        cardDetailError = null
                    )
                }

                selectedVariantId?.let { variantId ->
                    loadCollectionQuantity(
                        catalog = entry.catalog,
                        setId = entry.setId,
                        cardId = card.id,
                        variantId = variantId
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingCardDetail = false,
                        cardDetailError = exception.message
                            ?: "Die Kartendetails konnten nicht geladen werden."
                    )
                }
            }
        }
    }

    fun loadSets(
        language: CardCorpusCatalog = _uiState.value.selectedLanguage
    ) {
        setCounterpartsJob?.cancel()
        loadJob?.cancel()
        setDetailJob?.cancel()
        cardDetailJob?.cancel()
        collectionJob?.cancel()
        pokemonCardsJob?.cancel()
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()

        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedLanguage = language,
                    activeCatalogId = language.id,
                    activeLanguageName = language.displayName,
                    isLoading = true,
                    errorMessage = null,
                    selectedSet = null,
                    selectedSetCards = emptyList(),
                    selectedSetCounterparts = emptyMap(),
                selectedSetCardLanguageInfo = emptyMap(),
                    selectedSetCounterpartsLoaded = false,
                    isLoadingSelectedSetCounterparts = false,
                    selectedCard = null,
                    selectedCardVariants = emptyList(),
                    selectedVariantId = null,
                    isLoadingSetDetail = false,
                    isLoadingCardDetail = false,
                    setDetailError = null,
                    cardDetailError = null,
                    collectionQuantity = 0,
                    collectionMessage = null,
                    isAddingToCollection = false,
                    isRemovingFromCollection = false,
                    isShowingPokemonCards = false,
                    selectedPokemonSpecies = null,
                    pokemonCardItems = emptyList(),
                    isLoadingPokemonCards = false,
                    pokemonCardsError = null,
                    pokemonCardsMessage = null,
                    isAddingPokemonCardKey = null,
                    pokemonCardDetail = null
                )
            }

            try {
                val index = repository.getIndex()
                val sets = repository.getSets(language)

                val setItems = sets.map { set ->
                    CardCorpusSetListItem(
                        set = set,
                        logoUrl = set.logo?.let {
                            repository.getImageUrl(it, index)
                        },
                        symbolUrl = set.symbol?.let {
                            repository.getImageUrl(it, index)
                        }
                    )
                }

                _uiState.update {
                    it.copy(
                        sets = setItems,
                        isLoading = false,
                        errorMessage = null
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = exception.message
                            ?: "Die Sets konnten nicht geladen werden."
                    )
                }
            }
        }
    }

    fun openSet(setId: String) {
        setCounterpartsJob?.cancel()
        setDetailJob?.cancel()
        cardDetailJob?.cancel()
        collectionJob?.cancel()
        pokemonCardsJob?.cancel()
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()

        setDetailJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    activeCatalogId = it.selectedLanguage.id,
                    activeLanguageName = it.selectedLanguage.displayName,
                    selectedSet = null,
                    selectedSetCards = emptyList(),
                    selectedSetCounterparts = emptyMap(),
                selectedSetCardLanguageInfo = emptyMap(),
                    selectedSetCounterpartsLoaded = false,
                    isLoadingSelectedSetCounterparts = false,
                    isLoadingSetDetail = true,
                    setDetailError = null,
                    selectedCard = null,
                    selectedCardVariants = emptyList(),
                    selectedVariantId = null,
                    isLoadingCardDetail = false,
                    cardDetailError = null,
                    collectionQuantity = 0,
                    collectionMessage = null,
                    isAddingToCollection = false,
                    isRemovingFromCollection = false,
                    isShowingPokemonCards = false,
                    selectedPokemonSpecies = null,
                    pokemonCardItems = emptyList(),
                    isLoadingPokemonCards = false,
                    pokemonCardsError = null,
                    pokemonCardsMessage = null,
                    isAddingPokemonCardKey = null,
                    pokemonCardDetail = null
                )
            }

            try {
                val setDetail = repository.getSet(setId)
                val index = repository.getIndex()

                val cardItems = setDetail.cards.map { card ->
                    val imageId = card.picture?.front?.image

                    CardCorpusCardListItem(
                        card = card,
                        imageUrl = imageId?.let {
                            repository.getImageUrl(it, index, 480)
                        }
                    )
                }

                _uiState.update {
                    it.copy(
                        selectedSet = setDetail,
                        selectedSetCards = cardItems,
                        selectedSetCounterparts = emptyMap(),
                selectedSetCardLanguageInfo = emptyMap(),
                        selectedSetCounterpartsLoaded = false,
                        isLoadingSelectedSetCounterparts = false,
                        isLoadingSetDetail = false,
                        setDetailError = null
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingSetDetail = false,
                        setDetailError = exception.message
                            ?: "Das Set konnte nicht geladen werden."
                    )
                }
            }
        }
    }

    /** Lädt Gegenstücke erst dann, wenn im Set die sprachübergreifende Ansicht gewählt wird. */
    fun loadSelectedSetCounterparts() {
        val set = _uiState.value.selectedSet ?: return
        val currentState = _uiState.value
        if (
            currentState.isLoadingSelectedSetCounterparts ||
            currentState.selectedSetCounterpartsLoaded
        ) {
            return
        }

        setCounterpartsJob?.cancel()
        _uiState.update {
            it.copy(isLoadingSelectedSetCounterparts = true)
        }

        setCounterpartsJob = viewModelScope.launch {
            try {
                val result = loadSetCounterparts(set)
                _uiState.update { state ->
                    if (state.selectedSet?.id == set.id) {
                        state.copy(
                            selectedSetCounterparts = result.counterparts,
                            selectedSetCardLanguageInfo = result.languageInfo,
                            selectedSetCounterpartsLoaded = true,
                            isLoadingSelectedSetCounterparts = false
                        )
                    } else {
                        state
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                _uiState.update { state ->
                    if (state.selectedSet?.id == set.id) {
                        state.copy(
                            selectedSetCounterparts = emptyMap(),
                            selectedSetCardLanguageInfo = emptyMap(),
                            selectedSetCounterpartsLoaded = false,
                            isLoadingSelectedSetCounterparts = false
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    private suspend fun loadSetCounterparts(
        set: CardCorpusSetDetail
    ): SetCounterpartLoadResult {
        val cardsWithPaintings = set.cards.filter { !it.painting?.id.isNullOrBlank() }
        val fallbackLanguageInfo = set.cards.associate { card ->
            val language = repository.getLanguageDisplayName(
                languageCode = card.language ?: set.catalog,
                catalog = set.catalog
            )
            card.id to SetCardLanguageInfo(
                availableLanguages = listOf(language),
                languageByCatalog = mapOf(set.catalog to language)
            )
        }
        if (cardsWithPaintings.isEmpty()) {
            return SetCounterpartLoadResult(
                counterparts = emptyMap(),
                languageInfo = fallbackLanguageInfo
            )
        }

        // Die Kartenillustration enthält sowohl die verknüpften Sprachfassungen
        // als auch die Reihenfolge der Kartenidentität. Der erste Eintrag der
        // passenden Gruppe ist die ursprüngliche Druckfassung dieser Karte.
        val rawResults = coroutineScope {
            val semaphore = Semaphore(6)
            cardsWithPaintings.map { card ->
                async {
                    semaphore.withPermit {
                        try {
                            val paintingId = card.painting?.id
                                ?: return@withPermit Triple(
                                    card.id,
                                    emptySet<SetCardCounterpartReference>(),
                                    null
                                )
                            val painting = repository.getPainting(paintingId)
                            val print = painting.prints[set.id]?.get(card.id)
                            val references = print?.links?.counterparts.orEmpty()
                                .map { (catalog, pointer) ->
                                    SetCardCounterpartReference(
                                        catalog = catalog,
                                        setId = pointer.set,
                                        cardId = pointer.id
                                    )
                                }
                                .toSet()

                            val currentLanguageCode = print?.language ?: card.language ?: set.catalog
                            val availableLanguagePairs = linkedMapOf<String, String>()
                            availableLanguagePairs[currentLanguageCode] = set.catalog

                            references.forEach { reference ->
                                val counterpartPrint = painting.prints[reference.setId]
                                    ?.get(reference.cardId)
                                val languageCode = counterpartPrint?.language
                                    ?: reference.catalog
                                availableLanguagePairs.putIfAbsent(
                                    languageCode,
                                    reference.catalog
                                )
                            }

                            val languageByCatalog = availableLanguagePairs.map { (languageCode, catalog) ->
                                catalog to repository.getLanguageDisplayName(
                                    languageCode = languageCode,
                                    catalog = catalog
                                )
                            }.toMap()
                            val availableLanguages = languageByCatalog.values.distinct()

                            val languageInfo = SetCardLanguageInfo(
                                availableLanguages = availableLanguages,
                                languageByCatalog = languageByCatalog
                            )

                            Triple(card.id, references, languageInfo)
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (_: Exception) {
                            Triple(
                                card.id,
                                emptySet<SetCardCounterpartReference>(),
                                null
                            )
                        }
                    }
                }
            }.awaitAll()
        }

        val rawCounterparts = rawResults.associate { it.first to it.second }
        val languageInfo = fallbackLanguageInfo.toMutableMap().apply {
            rawResults.forEach { result ->
                result.third?.let { this[result.first] = it }
            }
        }

        // Wie in der bestehenden Logik werden für den Besitzabgleich nur Sets
        // mit identischem englischem Setnamen zusammengefasst. Die Sprachinfo
        // oben bleibt dagegen vollständig und nennt auch andere Sprachfassungen.
        val targetSetReferences = rawCounterparts.values
            .asSequence()
            .flatten()
            .distinctBy { it.catalog to it.setId }
            .toList()
        val targetSetNames = mutableMapOf<Pair<String, String>, String>()

        for (reference in targetSetReferences) {
            try {
                val targetSet = repository.getSet(reference.setId)
                targetSetNames[reference.catalog to reference.setId] = normalizeSetGroupName(
                    targetSet.englishName.ifBlank { targetSet.name }
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                // Nicht erreichbare Setdetails werden nicht als gültige Gruppe gewertet.
            }
        }

        val selectedSetName = normalizeSetGroupName(
            set.englishName.ifBlank { set.name }
        )

        val groupedCounterparts = rawCounterparts.mapValues { (_, references) ->
            references.filterTo(mutableSetOf()) { reference ->
                targetSetNames[reference.catalog to reference.setId] == selectedSetName
            }
        }

        return SetCounterpartLoadResult(
            counterparts = groupedCounterparts,
            languageInfo = languageInfo
        )
    }

    private fun normalizeSetGroupName(value: String): String =
        value.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")

    fun openCard(cardId: String) {
        val currentState = _uiState.value
        val set = currentState.selectedSet ?: return
        val card = set.cards.firstOrNull { it.id == cardId } ?: return
        val catalogId = currentState.selectedLanguage.id
        refreshPricesForSet(set.id)
        refreshPricesForCard(set.id, card.id)

        cardDetailJob?.cancel()
        collectionJob?.cancel()
        pokemonCardsJob?.cancel()
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()

        _uiState.update {
            it.copy(
                isShowingPokemonCards = false,
                selectedPokemonSpecies = null,
                pokemonCardItems = emptyList(),
                isLoadingPokemonCards = false,
                pokemonCardsError = null,
                pokemonCardsMessage = null,
                isAddingPokemonCardKey = null,
                pokemonCardDetail = null
            )
        }

        val defaultVariantId = card.defaultVariant
            ?.takeIf { id -> card.variants.any { it.id == id } }
            ?: card.variants.firstOrNull()?.id

        _uiState.update {
            it.copy(
                activeCatalogId = catalogId,
                activeLanguageName = it.selectedLanguage.displayName,
                selectedCard = card,
                selectedCardVariants = emptyList(),
                selectedVariantId = defaultVariantId,
                isLoadingCardDetail = true,
                cardDetailError = null,
                collectionQuantity = 0,
                collectionMessage = null,
                isAddingToCollection = false,
                isRemovingFromCollection = false
            )
        }

        cardDetailJob = viewModelScope.launch {
            try {
                val index = repository.getIndex()

                // Manche Varianten verwenden das Bild der Standardvariante.
                val variantItems = card.variants.map { variant ->
                    val imageId = variant.picture?.front?.image
                        ?: card.picture?.front?.image

                    CardCorpusVariantListItem(
                        variant = variant,
                        imageUrl = imageId?.let {
                            repository.getImageUrl(it, index, 480)
                        }
                    )
                }

                _uiState.update {
                    it.copy(
                        selectedCardVariants = variantItems,
                        isLoadingCardDetail = false,
                        cardDetailError = null
                    )
                }

                defaultVariantId?.let { variantId ->
                    loadCollectionQuantity(
                        catalog = catalogId,
                        setId = set.id,
                        cardId = card.id,
                        variantId = variantId
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingCardDetail = false,
                        cardDetailError = exception.message
                            ?: "Die Kartendetails konnten nicht geladen werden."
                    )
                }
            }
        }
    }

    /**
     * Lädt Trainer- und Energiekarten des ausgewählten Sprachkatalogs aus der
     * schlanken CardCorpus-Kartenliste. Die vollständigen Kartendetails werden
     * erst beim Öffnen einer einzelnen Karte geladen.
     */
    fun loadTrainerCards(catalog: String, force: Boolean = false) {
        val current = _uiState.value
        if (
            !force &&
            current.trainerCardsCatalogId == catalog &&
            current.trainerCardsLoaded
        ) {
            return
        }

        trainerCardsJob?.cancel()
        trainerCardSubtypesJob?.cancel()
        _uiState.update {
            it.copy(
                trainerCardsCatalogId = catalog,
                trainerCardsLoaded = false,
                trainerCardItems = emptyList(),
                isLoadingTrainerCards = true,
                trainerCardsError = null,
                pokemonCardsMessage = null,
                isAddingPokemonCardKey = null,
                areTrainerCardSubtypesLoaded = false,
                isLoadingTrainerCardSubtypes = false,
                trainerCardSubtypeError = null
            )
        }

        trainerCardsJob = viewModelScope.launch {
            try {
                val catalogCards = getTrainerCatalogCards(catalog)
                val nonPokemonCards = catalogCards.filter { card ->
                    card.cardType.equals("trainer", ignoreCase = true) ||
                            card.cardType.equals("energy", ignoreCase = true)
                }
                val imageIndex = try {
                    repository.getIndex()
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    null
                }
                val setNames = _uiState.value.sets.associate { item ->
                    item.set.id to item.set.name
                }

                val items = nonPokemonCards.map { card ->
                    val language = card.language ?: catalog
                    val pointer = CardCorpusPokemonCardPointer(
                        id = card.id,
                        set = card.set,
                        name = card.name,
                        englishName = card.englishName,
                        number = card.number,
                        rarity = card.rarity,
                        cardType = card.cardType,
                        language = language,
                        released = card.released,
                        picture = card.picture
                    )
                    val imageId = card.picture?.front?.image

                    TrainerCardOverviewItem(
                        reference = CardCorpusPokemonCardReference(
                            catalog = catalog,
                            card = pointer
                        ),
                        imageUrl = if (imageId != null && imageIndex != null) {
                            repository.getImageUrl(imageId, imageIndex, 480)
                        } else {
                            null
                        },
                        languageName = repository.getLanguageDisplayName(
                            languageCode = language,
                            catalog = catalog
                        ),
                        cardType = card.cardType.orEmpty().lowercase(Locale.ROOT),
                        setName = setNames[card.set] ?: card.set.substringAfter('/')
                    )
                }

                _uiState.update { state ->
                    if (state.trainerCardsCatalogId == catalog) {
                        state.copy(
                            trainerCardItems = items,
                            trainerCardsLoaded = true,
                            isLoadingTrainerCards = false,
                            trainerCardsError = null
                        )
                    } else {
                        state
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { state ->
                    if (state.trainerCardsCatalogId == catalog) {
                        state.copy(
                            trainerCardsLoaded = false,
                            isLoadingTrainerCards = false,
                            trainerCardsError = exception.message
                                ?: "Trainer- und Energiekarten konnten nicht geladen werden."
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    /**
     * Lädt Unterkategorien bei Bedarf. CardCorpus führt Item, Supporter, Stadium
     * und Energie-Unterarten in text/{set}.json; deshalb werden diese Dateien
     * erst geladen, wenn eine konkrete Unterkategorie ausgewählt wird.
     */
    fun loadTrainerCardSubtypes(catalog: String) {
        val current = _uiState.value
        if (
            current.trainerCardsCatalogId != catalog ||
            !current.trainerCardsLoaded ||
            current.areTrainerCardSubtypesLoaded ||
            current.isLoadingTrainerCardSubtypes
        ) {
            return
        }

        trainerCardSubtypesJob?.cancel()
        _uiState.update {
            it.copy(
                isLoadingTrainerCardSubtypes = true,
                trainerCardSubtypeError = null
            )
        }

        trainerCardSubtypesJob = viewModelScope.launch {
            try {
                val setIds = current.trainerCardItems
                    .map { it.reference.card.set }
                    .distinct()
                val semaphore = Semaphore(6)
                val results = coroutineScope {
                    setIds.map { setId ->
                        async {
                            semaphore.withPermit {
                                try {
                                    setId to getTrainerSetSubtypes(setId)
                                } catch (exception: CancellationException) {
                                    throw exception
                                } catch (_: Exception) {
                                    setId to null
                                }
                            }
                        }
                    }.awaitAll()
                }

                val failedSets = results.count { it.second == null }
                val subtypes = results.flatMap { (setId, subtypeByCardId) ->
                    subtypeByCardId.orEmpty().map { (cardId, subtype) ->
                        "$setId|$cardId" to subtype
                    }
                }.toMap()

                _uiState.update { state ->
                    if (state.trainerCardsCatalogId == catalog) {
                        state.copy(
                            trainerCardItems = state.trainerCardItems.map { item ->
                                val key = "${item.reference.card.set}|${item.reference.card.id}"
                                item.copy(subtype = subtypes[key])
                            },
                            areTrainerCardSubtypesLoaded = true,
                            isLoadingTrainerCardSubtypes = false,
                            trainerCardSubtypeError = if (failedSets > 0) {
                                "Set-Textdateien konnten für $failedSets Sets nicht geladen werden; einzelne Unterkategorien können unvollständig sein."
                            } else {
                                null
                            }
                        )
                    } else {
                        state
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { state ->
                    if (state.trainerCardsCatalogId == catalog) {
                        state.copy(
                            isLoadingTrainerCardSubtypes = false,
                            trainerCardSubtypeError = exception.message
                                ?: "Die Trainer-Unterkategorien konnten nicht geladen werden."
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    /**
     * Lädt den Pokémon-Index für die lokale Suche.
     * Namen und Pokédex-Nummern werden danach ohne weitere API-Aufrufe
     * direkt auf dem geladenen Index gefiltert.
     */
    fun loadPokemonSpeciesIndex() {
        val current = _uiState.value
        if (current.pokemonSpeciesSearchItems.isNotEmpty() || current.isLoadingPokemonIndex) {
            return
        }

        pokemonSpeciesJob?.cancel()
        _uiState.update {
            it.copy(
                isLoadingPokemonIndex = true,
                pokemonIndexError = null
            )
        }

        pokemonSpeciesJob = viewModelScope.launch {
            try {
                val species = repository.getPokemonSpecies()
                val imageIndex = try {
                    repository.getIndex()
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    null
                }

                val items = species.map { pokemon ->
                    val artworkId = pokemon.pictures?.artwork
                    PokemonSpeciesSearchItem(
                        species = pokemon,
                        artworkUrl = if (artworkId != null && imageIndex != null) {
                            repository.getImageUrl(artworkId, imageIndex, 240)
                        } else {
                            null
                        }
                    )
                }

                _uiState.update {
                    it.copy(
                        pokemonSpeciesSearchItems = items,
                        isLoadingPokemonIndex = false,
                        pokemonIndexError = null
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingPokemonIndex = false,
                        pokemonIndexError = exception.message
                            ?: "Die Pokémon-Liste konnte nicht geladen werden."
                    )
                }
            }
        }
    }

    /**
     * Ermittelt die Pokémon-Arten, zu denen das aktive Profil mindestens eine
     * Karte besitzt. Die Zuordnung kommt aus dem CardCorpus-Feld card.species,
     * nicht aus dem Kartennamen. Pro unterschiedlichem Set wird nur ein Abruf
     * benötigt; mehrere Sets werden mit begrenzter Parallelität geladen.
     */
    fun loadOwnedPokemon(
        collectionEntries: List<CollectionEntryEntity>,
        force: Boolean = false
    ) {
        val signature = collectionEntries
            .map { "${it.catalog}|${it.setId}|${it.cardId}" }
            .toSet()

        if (!force && signature == lastOwnedPokemonSignature) return
        lastOwnedPokemonSignature = signature
        ownedPokemonJob?.cancel()

        if (collectionEntries.isEmpty()) {
            _uiState.update {
                it.copy(
                    ownedPokemonDexes = emptySet(),
                    isLoadingOwnedPokemon = false,
                    ownedPokemonError = null
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                ownedPokemonDexes = emptySet(),
                isLoadingOwnedPokemon = true,
                ownedPokemonError = null
            )
        }

        ownedPokemonJob = viewModelScope.launch {
            try {
                val entriesBySet = collectionEntries.groupBy { it.setId }
                val semaphore = Semaphore(4)

                val results = coroutineScope {
                    entriesBySet.map { (setId, entriesForSet) ->
                        async {
                            semaphore.withPermit {
                                try {
                                    val setDetail = repository.getSet(setId)
                                    val ownedCardIds = entriesForSet
                                        .map { it.cardId }
                                        .toSet()

                                    val dexNumbers = setDetail.cards
                                        .asSequence()
                                        .filter { it.id in ownedCardIds }
                                        .flatMap { it.species.orEmpty().asSequence() }
                                        .map { it.id }
                                        .toSet()

                                    dexNumbers to null
                                } catch (exception: CancellationException) {
                                    throw exception
                                } catch (exception: Exception) {
                                    emptySet<Int>() to (exception.message
                                        ?: "Set $setId konnte nicht ausgewertet werden.")
                                }
                            }
                        }
                    }.awaitAll()
                }

                val ownedDexes = results.flatMap { it.first }.toSet()
                val failedSets = results.count { it.second != null }
                val errorMessage = if (failedSets > 0) {
                    if (ownedDexes.isEmpty()) {
                        "Die Pokémon in deinem Besitz konnten nicht vollständig ermittelt werden. Bitte erneut versuchen."
                    } else {
                        "$failedSets Sets konnten nicht ausgewertet werden; die angezeigte Besitzliste kann unvollständig sein."
                    }
                } else {
                    null
                }

                _uiState.update {
                    it.copy(
                        ownedPokemonDexes = ownedDexes,
                        isLoadingOwnedPokemon = false,
                        ownedPokemonError = errorMessage
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingOwnedPokemon = false,
                        ownedPokemonError = exception.message
                            ?: "Die Pokémon in deinem Besitz konnten nicht geladen werden."
                    )
                }
            }
        }
    }

    /** Öffnet die sprachübergreifende Kartenübersicht einer Pokémon-Art. */
    fun openPokemonCards(dex: Int, onlyOwned: Boolean = false) {
        pokemonCardsJob?.cancel()
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()

        _uiState.update {
            it.copy(
                isShowingPokemonCards = true,
                pokemonCardsOwnedOnly = onlyOwned,
                selectedPokemonSpecies = null,
                pokemonCardItems = emptyList(),
                isLoadingPokemonCards = true,
                pokemonCardsError = null,
                pokemonCardsMessage = null,
                isAddingPokemonCardKey = null,
                pokemonCardDetail = null
            )
        }

        pokemonCardsJob = viewModelScope.launch {
            try {
                val species = repository.getPokemonSpecies(dex)
                val references = repository.getPokemonCards(species)
                val index = repository.getIndex()

                val items = references.map { reference ->
                    val imageId = reference.card.picture?.front?.image

                    PokemonCardOverviewItem(
                        reference = reference,
                        imageUrl = imageId?.let {
                            repository.getImageUrl(it, index, 480)
                        },
                        languageName = repository.getLanguageDisplayName(
                            languageCode = reference.card.language,
                            catalog = reference.catalog
                        )
                    )
                }

                _uiState.update {
                    it.copy(
                        selectedPokemonSpecies = species,
                        pokemonCardItems = items,
                        isLoadingPokemonCards = false,
                        pokemonCardsError = null
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingPokemonCards = false,
                        pokemonCardsError = exception.message
                            ?: "Die Pokémon-Karten konnten nicht geladen werden."
                    )
                }
            }
        }
    }

    /** Öffnet die normale Kartendetailansicht für einen Treffer der Artenübersicht. */
    fun openPokemonCard(item: PokemonCardOverviewItem) {
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()

        val reference = item.reference
        refreshPricesForSet(reference.card.set)
        refreshPricesForCard(reference.card.set, reference.card.id)
        _uiState.update {
            it.copy(
                isShowingPokemonCards = false,
                pokemonCardsMessage = null,
                pokemonCardDetail = PokemonCardDetailState(
                    catalog = reference.catalog,
                    languageName = item.languageName,
                    setId = reference.card.set,
                    cardId = reference.card.id,
                    setName = reference.card.set,
                    isLoading = true,
                    returnToTrainerCatalog = item.returnToTrainerCatalog
                )
            )
        }

        pokemonCardDetailJob = viewModelScope.launch {
            try {
                val set = repository.getSet(reference.card.set)
                val card = set.cards.firstOrNull { it.id == reference.card.id }
                    ?: throw IllegalStateException(
                        "Die Karte konnte im Set ${reference.card.set} nicht gefunden werden."
                    )

                val index = repository.getIndex()
                val variants = card.variants.map { variant ->
                    val imageId = variant.picture?.front?.image
                        ?: card.picture?.front?.image

                    CardCorpusVariantListItem(
                        variant = variant,
                        imageUrl = imageId?.let {
                            repository.getImageUrl(it, index, 480)
                        }
                    )
                }

                val selectedVariantId = reference.card.defaultVariant
                    ?.takeIf { id -> variants.any { it.variant.id == id } }
                    ?: card.defaultVariant
                        ?.takeIf { id -> variants.any { it.variant.id == id } }
                    ?: variants.firstOrNull()?.variant?.id

                _uiState.update { current ->
                    val stillSameCard = current.pokemonCardDetail?.let {
                        it.catalog == reference.catalog &&
                                it.setId == reference.card.set &&
                                it.cardId == reference.card.id
                    } == true

                    if (stillSameCard) {
                        current.copy(
                            pokemonCardDetail = current.pokemonCardDetail?.copy(
                                setName = set.name,
                                card = card,
                                variants = variants,
                                selectedVariantId = selectedVariantId,
                                isLoading = false,
                                error = null
                            )
                        )
                    } else {
                        current
                    }
                }

                selectedVariantId?.let { variantId ->
                    loadPokemonCardCollectionQuantity(
                        catalog = reference.catalog,
                        setId = reference.card.set,
                        cardId = reference.card.id,
                        variantId = variantId
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { current ->
                    val stillSameCard = current.pokemonCardDetail?.let {
                        it.catalog == reference.catalog &&
                                it.setId == reference.card.set &&
                                it.cardId == reference.card.id
                    } == true

                    if (stillSameCard) {
                        current.copy(
                            pokemonCardDetail = current.pokemonCardDetail?.copy(
                                isLoading = false,
                                error = exception.message
                                    ?: "Die Kartendetails konnten nicht geladen werden."
                            )
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    /** Zurück aus der Detailansicht einer Artenkarte in die 2er-Kartenübersicht. */
    fun closePokemonCardDetail() {
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()
        val returnToTrainerCatalog =
            _uiState.value.pokemonCardDetail?.returnToTrainerCatalog == true
        _uiState.update {
            it.copy(
                pokemonCardDetail = null,
                isShowingPokemonCards = !returnToTrainerCatalog
            )
        }
    }

    /** Zurück aus der Pokémon-Kartenübersicht zur zuvor geöffneten Karte. */
    fun closePokemonCards() {
        pokemonCardsJob?.cancel()
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()
        _uiState.update {
            it.copy(
                isShowingPokemonCards = false,
                pokemonCardsOwnedOnly = false,
                selectedPokemonSpecies = null,
                pokemonCardItems = emptyList(),
                isLoadingPokemonCards = false,
                pokemonCardsError = null,
                pokemonCardsMessage = null,
                isAddingPokemonCardKey = null,
                pokemonCardDetail = null
            )
        }
    }

    fun selectPokemonCardVariant(variantId: String) {
        val detail = _uiState.value.pokemonCardDetail ?: return
        if (detail.variants.none { it.variant.id == variantId }) return

        _uiState.update { current ->
            current.copy(
                pokemonCardDetail = current.pokemonCardDetail?.copy(
                    selectedVariantId = variantId,
                    collectionMessage = null,
                    isAddingToCollection = false,
                    isRemovingFromCollection = false
                )
            )
        }

        detail.card?.let { card ->
            loadPokemonCardCollectionQuantity(
                catalog = detail.catalog,
                setId = detail.setId,
                cardId = card.id,
                variantId = variantId
            )
        }
    }

    private fun loadPokemonCardCollectionQuantity(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ) {
        pokemonCardCollectionJob?.cancel()
        pokemonCardCollectionJob = viewModelScope.launch {
            try {
                val entry = collectionRepository.getEntry(
                    catalog = catalog,
                    setId = setId,
                    cardId = cardId,
                    variantId = variantId
                )

                _uiState.update { current ->
                    val detail = current.pokemonCardDetail
                    val stillSameSelection = detail?.let {
                        it.catalog == catalog &&
                                it.setId == setId &&
                                it.cardId == cardId &&
                                it.selectedVariantId == variantId
                    } == true

                    if (stillSameSelection) {
                        current.copy(
                            pokemonCardDetail = detail?.copy(
                                collectionQuantity = entry?.quantity ?: 0
                            )
                        )
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                // Der Detailbildschirm bleibt nutzbar, auch wenn die Bestandsabfrage fehlschlägt.
            }
        }
    }

    /** Fügt eine beliebige Anzahl einer Karte aus der Artenübersicht hinzu. */
    fun addPokemonSpeciesCardToCollection(
        item: PokemonCardOverviewItem,
        quantity: Int
    ) {
        val safeQuantity = quantity.coerceIn(1, 999)
        val reference = item.reference
        val key = item.key

        if (_uiState.value.isAddingPokemonCardKey != null) return

        _uiState.update {
            it.copy(
                isAddingPokemonCardKey = key,
                pokemonCardsMessage = null
            )
        }

        viewModelScope.launch {
            try {
                val set = repository.getSet(reference.card.set)
                val card = set.cards.firstOrNull { it.id == reference.card.id }
                    ?: throw IllegalStateException("Die Karte wurde im Set nicht gefunden.")

                val variant = card.variants.firstOrNull {
                    it.id == reference.card.defaultVariant
                } ?: card.variants.firstOrNull {
                    it.id == card.defaultVariant
                } ?: card.variants.firstOrNull()
                    ?: throw IllegalStateException("Für diese Karte ist keine Druckvariante vorhanden.")

                val imageId = variant.picture?.front?.image
                    ?: card.picture?.front?.image

                collectionRepository.addCard(
                    CollectionEntryEntity(
                        cardId = card.id,
                        variantId = variant.id,
                        setId = set.id,
                        catalog = reference.catalog,
                        language = item.languageName,
                        cardName = card.name,
                        englishName = card.englishName,
                        setName = set.name,
                        cardNumber = card.number?.printed ?: card.number?.short,
                        rarity = card.rarity,
                        variantName = variant.name,
                        finish = variant.finish,
                        imageId = imageId,
                        quantity = safeQuantity
                    )
                )

                _uiState.update { current ->
                    if (current.isAddingPokemonCardKey == key) {
                        current.copy(
                            isAddingPokemonCardKey = null,
                            pokemonCardsMessage =
                                "$safeQuantity × ${card.name} (${
                                    item.languageName
                                }) zur Sammlung hinzugefügt."
                        )
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { current ->
                    if (current.isAddingPokemonCardKey == key) {
                        current.copy(
                            isAddingPokemonCardKey = null,
                            pokemonCardsMessage = exception.message
                                ?: "Die Karte konnte nicht hinzugefügt werden."
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun selectVariant(variantId: String) {
        val state = _uiState.value
        val variantExists = state.selectedCardVariants.any {
            it.variant.id == variantId
        }

        if (!variantExists) return

        _uiState.update {
            it.copy(
                selectedVariantId = variantId,
                collectionMessage = null,
                isAddingToCollection = false
            )
        }

        val card = state.selectedCard ?: return
        val set = state.selectedSet ?: return

        loadCollectionQuantity(
            catalog = state.activeCatalogId,
            setId = set.id,
            cardId = card.id,
            variantId = variantId
        )
    }

    /**
     * Lädt den Bestand anhand der vollständigen Kartenidentität.
     * Ein verspätetes Ergebnis darf keine inzwischen andere Auswahl überschreiben.
     */
    private fun loadCollectionQuantity(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ) {
        collectionJob?.cancel()

        collectionJob = viewModelScope.launch {
            try {
                val entry = collectionRepository.getEntry(
                    catalog = catalog,
                    setId = setId,
                    cardId = cardId,
                    variantId = variantId
                )

                _uiState.update { current ->
                    val stillSameSelection =
                        current.activeCatalogId == catalog &&
                                current.selectedSet?.id == setId &&
                                current.selectedCard?.id == cardId &&
                                current.selectedVariantId == variantId

                    if (stillSameSelection) {
                        current.copy(collectionQuantity = entry?.quantity ?: 0)
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                _uiState.update { current ->
                    val stillSameSelection =
                        current.activeCatalogId == catalog &&
                                current.selectedSet?.id == setId &&
                                current.selectedCard?.id == cardId &&
                                current.selectedVariantId == variantId

                    if (stillSameSelection) {
                        current.copy(
                            collectionMessage =
                                "Der Sammlungsbestand konnte nicht geladen werden."
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun addSelectedCardToCollection(quantity: Int = 1) {
        val state = _uiState.value
        val card = state.selectedCard ?: return
        val variantId = state.selectedVariantId ?: return
        val set = state.selectedSet ?: return
        val catalogId = state.activeCatalogId
        val languageName = state.activeLanguageName
        val safeQuantity = quantity.coerceIn(1, 999)

        if (state.isAddingToCollection || state.isRemovingFromCollection) return

        val selectedVariant = state.selectedCardVariants.firstOrNull {
            it.variant.id == variantId
        } ?: return

        val variant = selectedVariant.variant
        val imageId = variant.picture?.front?.image
            ?: card.picture?.front?.image

        collectionJob?.cancel()
        _uiState.update {
            it.copy(
                isAddingToCollection = true,
                collectionMessage = null
            )
        }

        viewModelScope.launch {
            try {
                collectionRepository.addCard(
                    CollectionEntryEntity(
                        cardId = card.id,
                        variantId = variant.id,
                        setId = set.id,
                        catalog = catalogId,
                        language = languageName,
                        cardName = card.name,
                        englishName = card.englishName,
                        setName = set.name,
                        cardNumber = card.number?.printed
                            ?: card.number?.short,
                        rarity = card.rarity,
                        variantName = variant.name,
                        finish = variant.finish,
                        imageId = imageId,
                        quantity = safeQuantity
                    )
                )

                val updatedEntry = collectionRepository.getEntry(
                    catalog = catalogId,
                    setId = set.id,
                    cardId = card.id,
                    variantId = variant.id
                )

                _uiState.update { current ->
                    val stillSameSelection =
                        current.activeCatalogId == catalogId &&
                                current.selectedSet?.id == set.id &&
                                current.selectedCard?.id == card.id &&
                                current.selectedVariantId == variant.id

                    if (stillSameSelection) {
                        current.copy(
                            collectionQuantity = updatedEntry?.quantity ?: safeQuantity,
                            collectionMessage = if (safeQuantity == 1) {
                                COLLECTION_SUCCESS_MESSAGE
                            } else {
                                "$safeQuantity Karten zur Sammlung hinzugefügt."
                            },
                            isAddingToCollection = false
                        )
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { current ->
                    val stillSameSelection =
                        current.activeCatalogId == catalogId &&
                                current.selectedSet?.id == set.id &&
                                current.selectedCard?.id == card.id &&
                                current.selectedVariantId == variant.id

                    if (stillSameSelection) {
                        current.copy(
                            collectionMessage =
                                "Die Karte konnte nicht hinzugefügt werden: " +
                                        (exception.message ?: "Unbekannter Fehler"),
                            isAddingToCollection = false
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }


    /** Entfernt eine frei gewählte Anzahl der aktuell ausgewählten Variante aus der Sammlung. */
    fun removeSelectedCardFromCollection(quantity: Int = 1) {
        val state = _uiState.value
        val card = state.selectedCard ?: return
        val variantId = state.selectedVariantId ?: return
        val set = state.selectedSet ?: return
        val catalogId = state.activeCatalogId
        val requestedQuantity = quantity.coerceAtLeast(1)

        if (state.isAddingToCollection || state.isRemovingFromCollection) return

        collectionJob?.cancel()
        _uiState.update {
            it.copy(
                isRemovingFromCollection = true,
                collectionMessage = null
            )
        }

        viewModelScope.launch {
            try {
                val existingEntry = collectionRepository.getEntry(
                    catalog = catalogId,
                    setId = set.id,
                    cardId = card.id,
                    variantId = variantId
                )
                val quantityToRemove = minOf(requestedQuantity, existingEntry?.quantity ?: 0)

                if (existingEntry == null || quantityToRemove <= 0) {
                    _uiState.update { current ->
                        val stillSameSelection =
                            current.activeCatalogId == catalogId &&
                                    current.selectedSet?.id == set.id &&
                                    current.selectedCard?.id == card.id &&
                                    current.selectedVariantId == variantId
                        if (stillSameSelection) current.copy(isRemovingFromCollection = false) else current
                    }
                    return@launch
                }

                collectionRepository.updateQuantity(
                    catalog = catalogId,
                    setId = set.id,
                    cardId = card.id,
                    variantId = variantId,
                    quantity = existingEntry.quantity - quantityToRemove
                )

                val updatedEntry = collectionRepository.getEntry(
                    catalog = catalogId,
                    setId = set.id,
                    cardId = card.id,
                    variantId = variantId
                )

                _uiState.update { current ->
                    val stillSameSelection =
                        current.activeCatalogId == catalogId &&
                                current.selectedSet?.id == set.id &&
                                current.selectedCard?.id == card.id &&
                                current.selectedVariantId == variantId

                    if (stillSameSelection) {
                        current.copy(
                            collectionQuantity = updatedEntry?.quantity ?: 0,
                            collectionMessage = if (quantityToRemove == 1) {
                                "Karte aus der Sammlung entfernt."
                            } else {
                                "$quantityToRemove Karten aus der Sammlung entfernt."
                            },
                            isRemovingFromCollection = false
                        )
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { current ->
                    val stillSameSelection =
                        current.activeCatalogId == catalogId &&
                                current.selectedSet?.id == set.id &&
                                current.selectedCard?.id == card.id &&
                                current.selectedVariantId == variantId

                    if (stillSameSelection) {
                        current.copy(
                            collectionMessage = "Die Karte konnte nicht aus der Sammlung entfernt werden: " +
                                    (exception.message ?: "Unbekannter Fehler"),
                            isRemovingFromCollection = false
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }


    /** Entfernt alle Varianten und Exemplare der ausgewählten Karte aus der Sammlung. */
    fun removeSelectedCardAllVariantsFromCollection() {
        val state = _uiState.value
        val card = state.selectedCard ?: return
        val set = state.selectedSet ?: return
        val catalogId = state.activeCatalogId

        if (state.isAddingToCollection || state.isRemovingFromCollection) return

        collectionJob?.cancel()
        _uiState.update { current ->
            current.copy(isRemovingFromCollection = true, collectionMessage = null)
        }

        viewModelScope.launch {
            try {
                collectionRepository.removeCardVariants(
                    catalog = catalogId,
                    setId = set.id,
                    cardId = card.id
                )
                _uiState.update { current ->
                    val stillSameSelection = current.activeCatalogId == catalogId &&
                        current.selectedSet?.id == set.id &&
                        current.selectedCard?.id == card.id
                    if (stillSameSelection) {
                        current.copy(
                            collectionQuantity = 0,
                            collectionMessage = "Alle Exemplare der Karte wurden aus der Sammlung entfernt.",
                            isRemovingFromCollection = false
                        )
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { current ->
                    val stillSameSelection = current.activeCatalogId == catalogId &&
                        current.selectedSet?.id == set.id &&
                        current.selectedCard?.id == card.id
                    if (stillSameSelection) {
                        current.copy(
                            collectionMessage = "Die Karte konnte nicht vollständig aus der Sammlung entfernt werden: " +
                                (exception.message ?: "Unbekannter Fehler"),
                            isRemovingFromCollection = false
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    /** Entfernt eine frei gewählte Anzahl der Pokémon-Karte aus der Sammlung. */
    fun removePokemonCardDetailFromCollection(quantity: Int = 1) {
        val detail = _uiState.value.pokemonCardDetail ?: return
        val card = detail.card ?: return
        val variantId = detail.selectedVariantId ?: return
        val requestedQuantity = quantity.coerceAtLeast(1)

        if (detail.isAddingToCollection || detail.isRemovingFromCollection) return

        pokemonCardCollectionJob?.cancel()
        _uiState.update { current ->
            current.copy(
                pokemonCardDetail = current.pokemonCardDetail?.copy(
                    isRemovingFromCollection = true,
                    collectionMessage = null
                )
            )
        }

        viewModelScope.launch {
            try {
                val existingEntry = collectionRepository.getEntry(
                    catalog = detail.catalog,
                    setId = detail.setId,
                    cardId = card.id,
                    variantId = variantId
                )
                val quantityToRemove = minOf(requestedQuantity, existingEntry?.quantity ?: 0)

                if (existingEntry == null || quantityToRemove <= 0) {
                    _uiState.update { current ->
                        val currentDetail = current.pokemonCardDetail
                        val stillSameSelection = currentDetail?.let {
                            it.catalog == detail.catalog &&
                                    it.setId == detail.setId &&
                                    it.cardId == card.id &&
                                    it.selectedVariantId == variantId
                        } == true

                        if (stillSameSelection) {
                            current.copy(
                                pokemonCardDetail = currentDetail?.copy(
                                    isRemovingFromCollection = false
                                )
                            )
                        } else {
                            current
                        }
                    }
                    return@launch
                }

                collectionRepository.updateQuantity(
                    catalog = detail.catalog,
                    setId = detail.setId,
                    cardId = card.id,
                    variantId = variantId,
                    quantity = existingEntry.quantity - quantityToRemove
                )

                val updatedEntry = collectionRepository.getEntry(
                    catalog = detail.catalog,
                    setId = detail.setId,
                    cardId = card.id,
                    variantId = variantId
                )

                _uiState.update { current ->
                    val currentDetail = current.pokemonCardDetail
                    val stillSameSelection = currentDetail?.let {
                        it.catalog == detail.catalog &&
                                it.setId == detail.setId &&
                                it.cardId == card.id &&
                                it.selectedVariantId == variantId
                    } == true

                    if (stillSameSelection) {
                        current.copy(
                            pokemonCardDetail = currentDetail?.copy(
                                collectionQuantity = updatedEntry?.quantity ?: 0,
                                collectionMessage = if (quantityToRemove == 1) {
                                    "Karte aus der Sammlung entfernt."
                                } else {
                                    "$quantityToRemove Karten aus der Sammlung entfernt."
                                },
                                isRemovingFromCollection = false
                            )
                        )
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { current ->
                    val currentDetail = current.pokemonCardDetail
                    val stillSameSelection = currentDetail?.let {
                        it.catalog == detail.catalog &&
                                it.setId == detail.setId &&
                                it.cardId == card.id &&
                                it.selectedVariantId == variantId
                    } == true

                    if (stillSameSelection) {
                        current.copy(
                            pokemonCardDetail = currentDetail?.copy(
                                collectionMessage = "Die Karte konnte nicht aus der Sammlung entfernt werden: " +
                                        (exception.message ?: "Unbekannter Fehler"),
                                isRemovingFromCollection = false
                            )
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    /** Entfernt alle Varianten und Exemplare der Pokémon-Karte aus der Sammlung. */
    fun removePokemonCardDetailAllVariantsFromCollection() {
        val detail = _uiState.value.pokemonCardDetail ?: return
        val card = detail.card ?: return

        if (detail.isAddingToCollection || detail.isRemovingFromCollection) return

        pokemonCardCollectionJob?.cancel()
        _uiState.update { current ->
            current.copy(
                pokemonCardDetail = current.pokemonCardDetail?.copy(
                    isRemovingFromCollection = true,
                    collectionMessage = null
                )
            )
        }

        viewModelScope.launch {
            try {
                collectionRepository.removeCardVariants(
                    catalog = detail.catalog,
                    setId = detail.setId,
                    cardId = card.id
                )
                _uiState.update { current ->
                    val currentDetail = current.pokemonCardDetail
                    val stillSameSelection = currentDetail?.let {
                        it.catalog == detail.catalog &&
                            it.setId == detail.setId &&
                            it.cardId == card.id
                    } == true
                    if (stillSameSelection) {
                        current.copy(
                            pokemonCardDetail = currentDetail?.copy(
                                collectionQuantity = 0,
                                collectionMessage = "Alle Exemplare der Karte wurden aus der Sammlung entfernt.",
                                isRemovingFromCollection = false
                            )
                        )
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { current ->
                    val currentDetail = current.pokemonCardDetail
                    val stillSameSelection = currentDetail?.let {
                        it.catalog == detail.catalog &&
                            it.setId == detail.setId &&
                            it.cardId == card.id
                    } == true
                    if (stillSameSelection) {
                        current.copy(
                            pokemonCardDetail = currentDetail?.copy(
                                collectionMessage = "Die Karte konnte nicht vollständig aus der Sammlung entfernt werden: " +
                                    (exception.message ?: "Unbekannter Fehler"),
                                isRemovingFromCollection = false
                            )
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    /** Fügt eine frei gewählte Anzahl der Karte aus der Artenübersicht hinzu. */
    fun addPokemonCardDetailToCollection(quantity: Int = 1) {
        val detail = _uiState.value.pokemonCardDetail ?: return
        val card = detail.card ?: return
        val variantId = detail.selectedVariantId ?: return
        val setName = detail.setName
        val safeQuantity = quantity.coerceIn(1, 999)

        if (detail.isAddingToCollection || detail.isRemovingFromCollection) return

        val selectedVariant = detail.variants.firstOrNull {
            it.variant.id == variantId
        } ?: return
        val variant = selectedVariant.variant
        val imageId = variant.picture?.front?.image
            ?: card.picture?.front?.image

        pokemonCardCollectionJob?.cancel()
        _uiState.update { current ->
            current.copy(
                pokemonCardDetail = current.pokemonCardDetail?.copy(
                    isAddingToCollection = true,
                    collectionMessage = null
                )
            )
        }

        viewModelScope.launch {
            try {
                collectionRepository.addCard(
                    CollectionEntryEntity(
                        cardId = card.id,
                        variantId = variant.id,
                        setId = detail.setId,
                        catalog = detail.catalog,
                        language = detail.languageName,
                        cardName = card.name,
                        englishName = card.englishName,
                        setName = setName,
                        cardNumber = card.number?.printed ?: card.number?.short,
                        rarity = card.rarity,
                        variantName = variant.name,
                        finish = variant.finish,
                        imageId = imageId,
                        quantity = safeQuantity
                    )
                )

                val updatedEntry = collectionRepository.getEntry(
                    catalog = detail.catalog,
                    setId = detail.setId,
                    cardId = card.id,
                    variantId = variant.id
                )

                _uiState.update { current ->
                    val currentDetail = current.pokemonCardDetail
                    val stillSameSelection = currentDetail?.let {
                        it.catalog == detail.catalog &&
                                it.setId == detail.setId &&
                                it.cardId == card.id &&
                                it.selectedVariantId == variant.id
                    } == true

                    if (stillSameSelection) {
                        current.copy(
                            pokemonCardDetail = currentDetail?.copy(
                                collectionQuantity = updatedEntry?.quantity ?: safeQuantity,
                                collectionMessage = if (safeQuantity == 1) {
                                    COLLECTION_SUCCESS_MESSAGE
                                } else {
                                    "$safeQuantity Karten zur Sammlung hinzugefügt."
                                },
                                isAddingToCollection = false
                            )
                        )
                    } else {
                        current
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.update { current ->
                    val currentDetail = current.pokemonCardDetail
                    val stillSameSelection = currentDetail?.let {
                        it.catalog == detail.catalog &&
                                it.setId == detail.setId &&
                                it.cardId == card.id &&
                                it.selectedVariantId == variant.id
                    } == true

                    if (stillSameSelection) {
                        current.copy(
                            pokemonCardDetail = currentDetail?.copy(
                                collectionMessage =
                                    "Die Karte konnte nicht hinzugefügt werden: " +
                                            (exception.message ?: "Unbekannter Fehler"),
                                isAddingToCollection = false
                            )
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun closeCard() {
        cardDetailJob?.cancel()
        collectionJob?.cancel()

        _uiState.update {
            it.copy(
                selectedCard = null,
                selectedCardVariants = emptyList(),
                selectedVariantId = null,
                isLoadingCardDetail = false,
                cardDetailError = null,
                collectionQuantity = 0,
                collectionMessage = null,
                isAddingToCollection = false
            )
        }
    }

    fun closeSet() {
        setCounterpartsJob?.cancel()
        setDetailJob?.cancel()
        cardDetailJob?.cancel()
        collectionJob?.cancel()
        pokemonCardsJob?.cancel()
        pokemonCardDetailJob?.cancel()
        pokemonCardCollectionJob?.cancel()

        _uiState.update {
            it.copy(
                selectedSet = null,
                selectedSetCards = emptyList(),
                selectedSetCounterparts = emptyMap(),
                selectedSetCardLanguageInfo = emptyMap(),
                selectedSetCounterpartsLoaded = false,
                isLoadingSelectedSetCounterparts = false,
                isLoadingSetDetail = false,
                setDetailError = null,
                selectedCard = null,
                selectedCardVariants = emptyList(),
                selectedVariantId = null,
                isLoadingCardDetail = false,
                cardDetailError = null,
                collectionQuantity = 0,
                collectionMessage = null,
                isAddingToCollection = false,
                isRemovingFromCollection = false,
                isShowingPokemonCards = false,
                selectedPokemonSpecies = null,
                pokemonCardItems = emptyList(),
                isLoadingPokemonCards = false,
                pokemonCardsError = null,
                pokemonCardsMessage = null,
                isAddingPokemonCardKey = null,
                pokemonCardDetail = null
            )
        }
    }
}
