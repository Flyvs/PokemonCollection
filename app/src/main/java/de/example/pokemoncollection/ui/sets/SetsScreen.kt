package de.example.pokemoncollection.ui.sets

import de.example.pokemoncollection.localized
import de.example.pokemoncollection.localizedDisplayName

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import de.example.pokemoncollection.ui.common.AppButton
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import de.example.pokemoncollection.ui.common.OutlinedIconButton
import de.example.pokemoncollection.ui.common.AppFeedback
import de.example.pokemoncollection.ui.common.InfoIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.SubcomposeAsyncImage
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.data.local.WishlistEntryEntity
import de.example.pokemoncollection.data.local.WishlistSummary
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.price.CardPriceEntity
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity
import de.example.pokemoncollection.ui.carddetail.CardDetailAssetImage
import de.example.pokemoncollection.ui.carddetail.CardDetailHero
import de.example.pokemoncollection.ui.carddetail.CardDetailInfoCard
import de.example.pokemoncollection.ui.carddetail.CardDetailPage
import de.example.pokemoncollection.ui.carddetail.CardDetailPriceSection
import de.example.pokemoncollection.ui.carddetail.CardDetailSectionCard
import de.example.pokemoncollection.ui.carddetail.CardDetailVariantRow
import de.example.pokemoncollection.ui.carddetail.CardDetailVariantsHeading
import de.example.pokemoncollection.ui.carddetail.QuantityStepButton
import de.example.pokemoncollection.ui.carddetail.cardPriceSourceLanguage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

private enum class CatalogBrowseMode(val key: String) {
    SETS("SETS"),
    POKEMON("POKEMON"),
    TRAINER("TRAINER");

    companion object {
        fun fromKey(key: String): CatalogBrowseMode =
            values().firstOrNull { it.key == key } ?: SETS
    }
}

private enum class PokemonListMode(val key: String) {
    ALL("ALL"),
    OWNED("OWNED");

    companion object {
        fun fromKey(key: String): PokemonListMode =
            values().firstOrNull { it.key == key } ?: ALL
    }
}


private enum class TrainerCardCategory(
    val key: String,
    val label: String,
    val cardType: String,
    val subtype: String? = null
) {
    ALL_TRAINER("ALL_TRAINER", "Alle Trainer", "trainer"),
    ITEM("ITEM", "Items", "trainer", "Item"),
    SUPPORTER("SUPPORTER", "Supporter", "trainer", "Supporter"),
    STADIUM("STADIUM", "Stadien", "trainer", "Stadium"),
    POKEMON_TOOL("POKEMON_TOOL", "Ausrüstung", "trainer", "Pokémon Tool"),
    OTHER_TRAINER("OTHER_TRAINER", "Sonstige Trainer", "trainer", "Trainer"),
    ALL_ENERGY("ALL_ENERGY", "Energien", "energy");

    // Alle sichtbaren Einzelkategorien außer dem Sammel-Tab "Energien"
    // benötigen die Unterkategorisierung aus den CardCorpus-Set-Textdaten.
    val requiresSubtype: Boolean
        get() = this != ALL_TRAINER && this != ALL_ENERGY

    fun matches(item: TrainerCardOverviewItem): Boolean {
        if (!item.cardType.equals(cardType, ignoreCase = true)) return false
        return when (key) {
            OTHER_TRAINER.key -> {
                val knownSubtypes = setOf(
                    "Item",
                    "Supporter",
                    "Stadium",
                    "Pokémon Tool",
                    "Pokemon Tool"
                )
                item.subtype.isNullOrBlank() ||
                        knownSubtypes.none { known ->
                            item.subtype.equals(known, ignoreCase = true)
                        }
            }
            else -> subtype == null || item.subtype.equals(subtype, ignoreCase = true)
        }
    }

    companion object {
        fun fromKey(key: String): TrainerCardCategory = when (key) {
            // Alte gespeicherte Tabs werden auf die zusammengeführte Energie-Kategorie abgebildet.
            "BASIC_ENERGY", "SPECIAL_ENERGY" -> ALL_ENERGY
            else -> values().firstOrNull { it.key == key && it != ALL_TRAINER } ?: ITEM
        }
    }
}

private enum class PokemonReleaseYearFilterMode(
    val key: String,
    val label: String
) {
    ALL("ALL", "Alle Jahre"),
    EXACT("EXACT", "Genaues Jahr"),
    BEFORE("BEFORE", "Vor Jahr"),
    AFTER("AFTER", "Nach Jahr");

    companion object {
        fun fromKey(key: String): PokemonReleaseYearFilterMode =
            values().firstOrNull { it.key == key } ?: ALL
    }
}

private val releaseYearPattern = Regex("(?<!\\d)(?:19|20)\\d{2}(?!\\d)")

/** Das Veröffentlichungsjahr stammt aus dem Release-Datum der CardCorpus-Pokémon-Kartenreferenz. */
private fun releaseYearFor(item: PokemonCardOverviewItem): Int? {
    val release = item.reference.card.released
    return listOfNotNull(release?.date, release?.sort)
        .firstNotNullOfOrNull { value ->
            releaseYearPattern.find(value)?.value?.toIntOrNull()
        }
}

private fun matchesReleaseYear(
    item: PokemonCardOverviewItem,
    mode: PokemonReleaseYearFilterMode,
    selectedYear: Int?
): Boolean {
    if (mode == PokemonReleaseYearFilterMode.ALL || selectedYear == null) return true
    val cardYear = releaseYearFor(item) ?: return false

    return when (mode) {
        PokemonReleaseYearFilterMode.ALL -> true
        PokemonReleaseYearFilterMode.EXACT -> cardYear == selectedYear
        PokemonReleaseYearFilterMode.BEFORE -> cardYear < selectedYear
        PokemonReleaseYearFilterMode.AFTER -> cardYear > selectedYear
    }
}

/** Legt fest, ob der Sammlungsbesitz nur sprachgenau oder regional zusammengefasst markiert wird. */
private enum class SetOwnershipDisplayMode(val key: String, val label: String) {
    SEPARATE("SEPARATE", "Getrennt"),
    COMBINED("COMBINED", "Zusammen");

    companion object {
        fun fromKey(key: String): SetOwnershipDisplayMode =
            values().firstOrNull { it.key == key } ?: SEPARATE
    }
}

private enum class PokemonLanguageGroup(val key: String) {
    ALL("ALL"),
    LATIN("LATIN"),
    EAST_ASIAN("EAST_ASIAN"),
    OTHER("OTHER");

    companion object {
        fun fromKey(key: String): PokemonLanguageGroup =
            values().firstOrNull { it.key == key } ?: ALL
    }
}

/** Ordnet Karten anhand ihres tatsächlichen Sprachcodes einer Sprachgruppe zu. */
private fun languageGroupFor(languageCode: String): PokemonLanguageGroup {
    val normalized = languageCode
        .trim()
        .lowercase(Locale.ROOT)
        .replace('_', '-')
    val parts = normalized.split('-')
    val baseLanguage = parts.firstOrNull().orEmpty()

    if (
        baseLanguage in setOf("ja", "ko", "zh") ||
        parts.any { it in setOf("jpan", "hrkt", "hans", "hant", "hani", "kore") }
    ) {
        return PokemonLanguageGroup.EAST_ASIAN
    }

    if (
        "latn" in parts ||
        baseLanguage in setOf(
            "de", "en", "fr", "es", "nl", "it", "pt", "id", "pl",
            "sv", "da", "no", "fi", "is", "ga", "cy", "ca", "eu",
            "gl", "ro", "cs", "sk", "sl", "hr", "hu", "tr", "vi",
            "ms", "af", "sw", "sq", "et", "lv", "lt"
        )
    ) {
        return PokemonLanguageGroup.LATIN
    }

    return PokemonLanguageGroup.OTHER
}

private fun languageGroupForCatalog(catalogId: String): PokemonLanguageGroup {
    val languageCode = when (catalogId.trim().lowercase(Locale.ROOT)) {
        "german" -> "de"
        "english" -> "en"
        "japanese" -> "ja"
        "korean" -> "ko"
        "zh-hans" -> "zh-hans"
        "zh-hant" -> "zh-hant"
        "french" -> "fr"
        "spanish" -> "es"
        "dutch" -> "nl"
        "italian" -> "it"
        "portuguese" -> "pt"
        "indonesian" -> "id"
        "polish" -> "pl"
        "swedish" -> "sv"
        "danish" -> "da"
        "norwegian" -> "no"
        "finnish" -> "fi"
        "vietnamese" -> "vi"
        "thai" -> "th"
        else -> catalogId
    }
    return languageGroupFor(languageCode)
}

private data class OwnedCardKey(
    val catalog: String,
    val setId: String,
    val cardId: String
)

private data class ReadyCardDetailSnapshot(
    val card: de.example.pokemoncollection.data.model.CardCorpusCard,
    val setName: String?,
    val cardLanguage: String,
    val variants: List<CardCorpusVariantListItem>,
    val selectedVariantId: String?,
    val collectionQuantity: Int,
    val variantCollectionQuantities: Map<String, Int>,
    val currentPrice: CardPriceEntity?,
    val priceSettings: CardPriceSettingsEntity?,
    val isPriceLoading: Boolean
)


@Composable
fun SetsScreen(
    collectionEntryToOpen: CollectionEntryEntity? = null,
    openedFromWishlist: Boolean = false,
    collectionSwipeEntries: List<CollectionEntryEntity>? = null,
    onCollectionEntryHandled: () -> Unit = {},
    onBackToCollection: () -> Unit = {},
    resetKey: Int = 0,
    viewModel: SetsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val collectionEntries by viewModel.collectionEntries.collectAsStateWithLifecycle()
    val currentPrices by viewModel.currentPrices.collectAsStateWithLifecycle()
    val priceSettings by viewModel.priceSettings.collectAsStateWithLifecycle()
    val wishlists by viewModel.wishlists.collectAsStateWithLifecycle()
    val wishlistMessage by viewModel.wishlistMessage.collectAsStateWithLifecycle()
    val isUpdatingWishlist by viewModel.isUpdatingWishlist.collectAsStateWithLifecycle()
    var selectedWishlistId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(wishlists, selectedWishlistId) {
        if (
            wishlists.isNotEmpty() &&
            wishlists.none { it.wishlistId == selectedWishlistId }
        ) {
            selectedWishlistId = wishlists.first().wishlistId
        }
    }

    val activeWishlistCardKey = when {
        uiState.pokemonCardDetail?.card != null -> uiState.pokemonCardDetail?.let { detail ->
            Triple(detail.catalog, detail.setId, detail.cardId)
        }
        uiState.selectedCard != null && uiState.selectedSet != null -> Triple(
            uiState.activeCatalogId,
            uiState.selectedSet?.id.orEmpty(),
            uiState.selectedCard?.id.orEmpty()
        )
        else -> null
    }
    val wishlistCardEntries by remember(activeWishlistCardKey) {
        activeWishlistCardKey?.let { (catalog, setId, cardId) ->
            viewModel.observeWishlistEntriesForCard(catalog, setId, cardId)
        } ?: flowOf(emptyList<WishlistEntryEntity>())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val loadingPriceSetIds by viewModel.loadingPriceSetIds.collectAsStateWithLifecycle()
    val loadingPriceCardKeys by viewModel.loadingPriceCardKeys.collectAsStateWithLifecycle()

    var setOwnershipDisplayModeKey by rememberSaveable {
        mutableStateOf(SetOwnershipDisplayMode.SEPARATE.key)
    }
    val setOwnershipDisplayMode =
        SetOwnershipDisplayMode.fromKey(setOwnershipDisplayModeKey)

    val ownedCardIds = remember(collectionEntries) {
        collectionEntries.map { entry ->
            OwnedCardKey(
                catalog = entry.catalog,
                setId = entry.setId,
                cardId = entry.cardId
            )
        }.toSet()
    }

    val collectionOwnedCardIdsForSelectedSet = remember(
        collectionEntries,
        uiState.activeCatalogId,
        uiState.selectedSet?.id
    ) {
        val selectedSetId = uiState.selectedSet?.id
        if (selectedSetId == null) {
            emptySet()
        } else {
            collectionEntries.asSequence()
                .filter { entry ->
                    entry.catalog == uiState.activeCatalogId &&
                            entry.setId == selectedSetId &&
                            entry.quantity > 0
                }
                .map { it.cardId }
                .toSet()
        }
    }

    val ownedCardQuantities = remember(collectionEntries) {
        collectionEntries
            .groupBy { entry ->
                OwnedCardKey(
                    catalog = entry.catalog,
                    setId = entry.setId,
                    cardId = entry.cardId
                )
            }
            .mapValues { (_, entries) -> entries.sumOf { it.quantity } }
    }

    val ownedLanguagesByCard = remember(
        collectionEntries,
        uiState.selectedSetCounterparts,
        uiState.selectedSetCardLanguageInfo,
        uiState.selectedSet?.id,
        uiState.selectedSet?.cards,
        uiState.selectedLanguage.id
    ) {
        val ownedKeys = collectionEntries.map { entry ->
            OwnedCardKey(entry.catalog, entry.setId, entry.cardId)
        }.toSet()
        uiState.selectedSet?.cards.orEmpty().associate { card ->
            val cardId = card.id
            val info = uiState.selectedSetCardLanguageInfo[cardId]
            val counterparts = uiState.selectedSetCounterparts[cardId].orEmpty()
            val catalogs = buildSet {
                if (
                    OwnedCardKey(
                        catalog = uiState.selectedLanguage.id,
                        setId = uiState.selectedSet?.id.orEmpty(),
                        cardId = cardId
                    ) in ownedKeys
                ) {
                    add(uiState.selectedLanguage.id)
                }
                counterparts.forEach { reference ->
                    if (
                        OwnedCardKey(reference.catalog, reference.setId, reference.cardId) in ownedKeys
                    ) {
                        add(reference.catalog)
                    }
                }
            }
            cardId to catalogs.mapNotNull { catalog ->
                info?.languageByCatalog?.get(catalog)
            }.distinct().sorted()
        }
    }

    val combinedOwnedSetCardIds = remember(
        collectionEntries,
        ownedCardIds,
        uiState.selectedSetCounterparts,
        uiState.selectedLanguage.id
    ) {
        val selectedRegion = languageGroupForCatalog(uiState.selectedLanguage.id)
        uiState.selectedSetCounterparts.mapNotNull { (cardId, counterparts) ->
            val counterpartIsOwned = counterparts.any { counterpart ->
                languageGroupForCatalog(counterpart.catalog) == selectedRegion &&
                    OwnedCardKey(
                        catalog = counterpart.catalog,
                        setId = counterpart.setId,
                        cardId = counterpart.cardId
                    ) in ownedCardIds
            }
            cardId.takeIf { counterpartIsOwned }
        }.toSet()
    }

    val selectedCardVariantQuantities = remember(
        collectionEntries,
        uiState.activeCatalogId,
        uiState.selectedSet?.id,
        uiState.selectedCard?.id
    ) {
        val catalog = uiState.activeCatalogId
        val setId = uiState.selectedSet?.id
        val cardId = uiState.selectedCard?.id
        collectionEntries
            .asSequence()
            .filter { it.catalog == catalog && it.setId == setId && it.cardId == cardId }
            .associate { it.variantId to it.quantity }
    }

    val pokemonDetailVariantQuantities = remember(
        collectionEntries,
        uiState.pokemonCardDetail?.catalog,
        uiState.pokemonCardDetail?.setId,
        uiState.pokemonCardDetail?.cardId
    ) {
        val detail = uiState.pokemonCardDetail
        collectionEntries
            .asSequence()
            .filter {
                detail != null &&
                        it.catalog == detail.catalog &&
                        it.setId == detail.setId &&
                        it.cardId == detail.cardId
            }
            .associate { it.variantId to it.quantity }
    }

    val selectedCardPrices = remember(
        currentPrices,
        uiState.selectedSet?.id,
        uiState.selectedCard?.id
    ) {
        val setId = uiState.selectedSet?.id
        val cardId = uiState.selectedCard?.id
        currentPrices.asSequence()
            .filter { it.setId == setId && it.cardId == cardId }
            .associateBy { it.variantId }
    }
    val selectedCardPriceLoading = uiState.selectedSet?.let { set ->
        set.id in loadingPriceSetIds ||
            uiState.selectedCard?.id?.let { cardId -> "${set.id}|${cardId}" in loadingPriceCardKeys } == true
    } == true

    val pokemonDetailPrices = remember(
        currentPrices,
        uiState.pokemonCardDetail?.setId,
        uiState.pokemonCardDetail?.cardId
    ) {
        val detail = uiState.pokemonCardDetail
        currentPrices.asSequence()
            .filter { detail != null && it.setId == detail.setId && it.cardId == detail.cardId }
            .associateBy { it.variantId }
    }
    val pokemonDetailPriceLoading = uiState.pokemonCardDetail?.let { detail ->
        detail.setId in loadingPriceSetIds || "${detail.setId}|${detail.cardId}" in loadingPriceCardKeys
    } == true

    // Die vollständige Pokémon-Ansicht behält ihre Regions- und Sprachgruppen.
    // Der Besitz-Modus verwendet diese Filter ausdrücklich nicht.
    var selectedPokemonLanguageGroupKey by rememberSaveable {
        mutableStateOf(PokemonLanguageGroup.LATIN.key)
    }
    var expandedPokemonLanguageKeys by remember {
        mutableStateOf<Set<String>>(emptySet())
    }
    val selectedPokemonLanguageGroup =
        PokemonLanguageGroup.fromKey(selectedPokemonLanguageGroupKey)

    var pokemonReleaseYearFilterModeKey by rememberSaveable {
        mutableStateOf(PokemonReleaseYearFilterMode.ALL.key)
    }
    var pokemonReleaseYearInput by rememberSaveable {
        mutableStateOf("")
    }
    val pokemonReleaseYearFilterMode =
        PokemonReleaseYearFilterMode.fromKey(pokemonReleaseYearFilterModeKey)
    val selectedPokemonReleaseYear = pokemonReleaseYearInput
        .takeIf { it.length == 4 }
        ?.toIntOrNull()

    var setPokemonSearchQuery by rememberSaveable {
        mutableStateOf("")
    }

    val matchingSetPokemonDexes = remember(
        uiState.pokemonSpeciesSearchItems,
        setPokemonSearchQuery
    ) {
        findMatchingPokemonDexes(
            speciesItems = uiState.pokemonSpeciesSearchItems,
            query = setPokemonSearchQuery
        )
    }

    val visibleSetCardItems = remember(
        uiState.selectedSetCards,
        setPokemonSearchQuery,
        matchingSetPokemonDexes
    ) {
        if (setPokemonSearchQuery.isBlank()) {
            uiState.selectedSetCards
        } else {
            uiState.selectedSetCards.filter { item ->
                item.card.species.orEmpty().any { species ->
                    species.id in matchingSetPokemonDexes
                }
            }
        }
    }

    // In "Mein Besitz" werden auch auf der Kartenebene nur Karten des aktiven
    // Profils angezeigt. Varianten und Mengen werden dabei zu einer Karte gebündelt.
    val pokemonCardItemsForOverview = remember(
        uiState.pokemonCardItems,
        uiState.pokemonCardsOwnedOnly,
        ownedCardIds
    ) {
        if (uiState.pokemonCardsOwnedOnly) {
            uiState.pokemonCardItems.filter { item ->
                val card = item.reference.card
                OwnedCardKey(
                    catalog = item.reference.catalog,
                    setId = card.set,
                    cardId = card.id
                ) in ownedCardIds
            }
        } else {
            uiState.pokemonCardItems
        }
    }

    // Release-Jahr wird nach dem Besitzfilter angewendet und gilt in beiden
    // Pokémon-Kartenansichten: "Alle Karten" und "Mein Besitz".
    val yearFilteredPokemonCardItems = remember(
        pokemonCardItemsForOverview,
        pokemonReleaseYearFilterMode,
        selectedPokemonReleaseYear
    ) {
        pokemonCardItemsForOverview.filter { item ->
            matchesReleaseYear(
                item = item,
                mode = pokemonReleaseYearFilterMode,
                selectedYear = selectedPokemonReleaseYear
            )
        }
    }

    // Die Wisch-Navigation folgt den tatsächlich sichtbaren Karten. In "Alle
    // Pokémon" werden Region, Jahresfilter und aufgeklappte Sprachabschnitte
    // berücksichtigt; in "Mein Besitz" die Jahresfilterung der Besitzliste.
    val visiblePokemonCardItems = remember(
        yearFilteredPokemonCardItems,
        uiState.pokemonCardsOwnedOnly,
        selectedPokemonLanguageGroupKey,
        expandedPokemonLanguageKeys
    ) {
        if (uiState.pokemonCardsOwnedOnly) {
            yearFilteredPokemonCardItems
        } else {
            yearFilteredPokemonCardItems
                .filter { item ->
                    selectedPokemonLanguageGroup == PokemonLanguageGroup.ALL ||
                            languageGroupFor(item.reference.card.language) ==
                            selectedPokemonLanguageGroup
                }
                .groupBy { it.languageName }
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                .filterKeys { languageName ->
                    languageName.lowercase(Locale.ROOT) in expandedPokemonLanguageKeys
                }
                .values
                .flatten()
        }
    }

    var lastHandledResetKey by remember {
        mutableStateOf(resetKey)
    }

    var cardDetailOpenedFromCollection by remember {
        mutableStateOf(false)
    }
    var cardDetailOpenedFromWishlist by remember {
        mutableStateOf(false)
    }

    /*
     * Suchbegriff für die Setübersicht.
     * Bleibt auch beim Wechsel zwischen den Tabs erhalten.
     */
    var setSearchQuery by rememberSaveable {
        mutableStateOf("")
    }

    var pokemonSearchQuery by rememberSaveable {
        mutableStateOf("")
    }

    var pokemonListModeKey by rememberSaveable {
        mutableStateOf(PokemonListMode.ALL.key)
    }
    val pokemonListMode = PokemonListMode.fromKey(pokemonListModeKey)

    var catalogBrowseModeKey by rememberSaveable {
        mutableStateOf(CatalogBrowseMode.SETS.key)
    }
    val catalogBrowseMode = CatalogBrowseMode.fromKey(catalogBrowseModeKey)

    var trainerListModeKey by rememberSaveable {
        mutableStateOf(PokemonListMode.ALL.key)
    }
    val trainerListMode = PokemonListMode.fromKey(trainerListModeKey)

    var trainerCategoryKey by rememberSaveable {
        mutableStateOf(TrainerCardCategory.ALL_TRAINER.key)
    }
    val trainerCategory = TrainerCardCategory.fromKey(trainerCategoryKey)

    var trainerSearchQuery by rememberSaveable {
        mutableStateOf("")
    }

    /*
     * Öffnet eine Karte, die aus der Sammlung ausgewählt wurde.
     */
    LaunchedEffect(
        collectionEntryToOpen?.catalog,
        collectionEntryToOpen?.setId,
        collectionEntryToOpen?.cardId,
        collectionEntryToOpen?.variantId,
        openedFromWishlist
    ) {
        collectionEntryToOpen?.let { entry ->
            cardDetailOpenedFromCollection = true
            cardDetailOpenedFromWishlist = openedFromWishlist
            viewModel.openCollectionCard(entry)
            onCollectionEntryHandled()
        }
    }

    fun handleCardBack() {
        if (cardDetailOpenedFromCollection) {
            cardDetailOpenedFromCollection = false
            cardDetailOpenedFromWishlist = false
            viewModel.closeCard()
            onBackToCollection()
        } else {
            viewModel.closeCard()
        }
    }

    BackHandler(
        enabled = uiState.pokemonCardDetail != null ||
                uiState.isShowingPokemonCards ||
                uiState.isLoadingPokemonCards ||
                uiState.selectedCard != null ||
                uiState.isLoadingCardDetail ||
                uiState.selectedSet != null
    ) {
        when {
            uiState.pokemonCardDetail != null -> {
                viewModel.closePokemonCardDetail()
            }

            uiState.isShowingPokemonCards || uiState.isLoadingPokemonCards -> {
                viewModel.closePokemonCards()
            }

            uiState.selectedCard != null || uiState.isLoadingCardDetail -> {
                handleCardBack()
            }

            uiState.selectedSet != null -> {
                viewModel.closeSet()
            }
        }
    }

    /*
     * Reagiert auf Änderungen des Reset-Keys.
     * Ein gerade zu öffnender Sammlungseintrag wird dabei nicht zurückgesetzt.
     */
    LaunchedEffect(resetKey) {
        if (resetKey != lastHandledResetKey) {
            lastHandledResetKey = resetKey

            if (collectionEntryToOpen == null) {
                viewModel.returnToSetOverview()
            }
        }
    }

    /*
     * Zeigt nach erfolgreichem Hinzufügen eine kurze Animation.
     */
    LaunchedEffect(
        uiState.collectionMessage,
        uiState.pokemonCardDetail?.collectionMessage
    ) {
        val message = if (uiState.pokemonCardDetail != null) {
            uiState.pokemonCardDetail?.collectionMessage
        } else {
            uiState.collectionMessage
        }

        if (
            message?.contains("zur Sammlung hinzugefügt.") == true ||
            message?.contains("aus der Sammlung entfernt.") == true
        ) {
            AppFeedback.showSuccess()
        }
    }

    LaunchedEffect(wishlistMessage) {
        if (
            wishlistMessage?.contains("zur Wunschliste hinzugefügt.") == true ||
            wishlistMessage?.contains("aus der Wunschliste entfernt.") == true ||
            wishlistMessage?.startsWith("Alle Varianten der Karte wurden aus der Wunschliste entfernt.") == true
        ) {
            AppFeedback.showSuccess()
        }
    }

    val coroutineScope = rememberCoroutineScope()

    val setsListState = rememberLazyListState()
    val pokemonSearchListState = rememberLazyListState()
    val cardsGridState = rememberLazyGridState()
    val pokemonCardsGridState = rememberLazyGridState()
    val trainerCardsGridState = rememberLazyGridState()
    val cardDetailListState = rememberLazyListState()
    val pokemonCardDetailListState = rememberLazyListState()

    LaunchedEffect(catalogBrowseModeKey, collectionEntries) {
        if (catalogBrowseMode == CatalogBrowseMode.POKEMON) {
            viewModel.loadPokemonSpeciesIndex()
            viewModel.loadOwnedPokemon(collectionEntries)
            pokemonSearchListState.scrollToItem(0)
        }
    }

    LaunchedEffect(catalogBrowseModeKey, uiState.selectedLanguage.id) {
        if (catalogBrowseMode == CatalogBrowseMode.TRAINER) {
            viewModel.loadTrainerCards(uiState.selectedLanguage.id)
            trainerCardsGridState.scrollToItem(0)
        }
    }

    LaunchedEffect(
        catalogBrowseModeKey,
        trainerCategoryKey,
        uiState.selectedLanguage.id,
        uiState.trainerCardsCatalogId,
        uiState.trainerCardsLoaded
    ) {
        if (
            catalogBrowseMode == CatalogBrowseMode.TRAINER &&
            trainerCategory.requiresSubtype &&
            uiState.trainerCardsLoaded &&
            uiState.trainerCardsCatalogId == uiState.selectedLanguage.id
        ) {
            viewModel.loadTrainerCardSubtypes(uiState.selectedLanguage.id)
        }
    }

    LaunchedEffect(trainerSearchQuery, trainerCategoryKey, trainerListModeKey, uiState.trainerCardItems) {
        trainerCardsGridState.scrollToItem(0)
    }

    LaunchedEffect(
        pokemonSearchQuery,
        pokemonListModeKey,
        uiState.ownedPokemonDexes
    ) {
        pokemonSearchListState.scrollToItem(0)
    }

    LaunchedEffect(uiState.selectedSet?.id) {
        cardsGridState.scrollToItem(0)
        if (uiState.selectedSet != null) {
            setPokemonSearchQuery = ""
            viewModel.loadPokemonSpeciesIndex()
        }
    }

    LaunchedEffect(uiState.selectedSet?.id, uiState.selectedCard?.id, setOwnershipDisplayMode) {
        if (
            uiState.selectedSet != null &&
            uiState.selectedCard == null &&
            setOwnershipDisplayMode == SetOwnershipDisplayMode.COMBINED
        ) {
            viewModel.loadSelectedSetCounterparts()
        }
    }

    LaunchedEffect(
        setPokemonSearchQuery,
        uiState.selectedSetCards,
        uiState.pokemonSpeciesSearchItems
    ) {
        if (uiState.selectedSet != null) {
            cardsGridState.scrollToItem(0)
        }
    }

    LaunchedEffect(uiState.selectedPokemonSpecies?.dex) {
        pokemonCardsGridState.scrollToItem(0)
        selectedPokemonLanguageGroupKey = PokemonLanguageGroup.LATIN.key
        expandedPokemonLanguageKeys = emptySet()
        pokemonReleaseYearFilterModeKey = PokemonReleaseYearFilterMode.ALL.key
        pokemonReleaseYearInput = ""
    }

    LaunchedEffect(
        selectedPokemonLanguageGroupKey,
        expandedPokemonLanguageKeys,
        pokemonReleaseYearFilterModeKey,
        pokemonReleaseYearInput
    ) {
        pokemonCardsGridState.scrollToItem(0)
    }

    /*
     * Bei jedem Kartenwechsel wird die Detailansicht wieder nach oben
     * gesetzt.
     */
    LaunchedEffect(uiState.selectedCard?.id) {
        if (uiState.selectedCard != null) {
            cardDetailListState.scrollToItem(0)
        }
    }

    LaunchedEffect(
        uiState.selectedCard?.id,
        uiState.selectedVariantId,
        uiState.pokemonCardDetail?.cardId,
        uiState.pokemonCardDetail?.selectedVariantId
    ) {
        viewModel.clearWishlistMessage()
    }

    LaunchedEffect(uiState.pokemonCardDetail?.card?.id) {
        if (uiState.pokemonCardDetail?.card != null) {
            pokemonCardDetailListState.scrollToItem(0)
        }
    }

    var languageMenuExpanded by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(Unit) {
        if (collectionEntryToOpen == null) {
            viewModel.returnToSetOverview()

            if (uiState.sets.isEmpty()) {
                viewModel.loadSets()
            }
        }
    }

    /*
     * Box wird für die Erfolgsanimation benötigt.
     * Die Animation liegt über dem eigentlichen Bildschirminhalt.
     */
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    if (
                        uiState.pokemonCardDetail != null ||
                        uiState.selectedCard != null ||
                        uiState.isLoadingCardDetail
                    ) 0.dp else 16.dp
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when {
                uiState.pokemonCardDetail != null -> {
                    val detail = uiState.pokemonCardDetail
                    val detailPrice = currentPrices.firstOrNull { price ->
                        price.setId == detail?.setId &&
                                price.cardId == detail?.cardId &&
                                price.variantId == detail?.selectedVariantId
                    }
                    val detailPriceLoading = detail?.let { currentDetail ->
                        "${currentDetail.setId}|${currentDetail.cardId}" in loadingPriceCardKeys ||
                                currentDetail.setId in loadingPriceSetIds
                    } == true
                    val detailPriceSettings = detail?.let { currentDetail ->
                        currentDetail.selectedVariantId?.let { variantId ->
                            priceSettings.firstOrNull { setting ->
                                setting.catalog == currentDetail.catalog &&
                                        setting.setId == currentDetail.setId &&
                                        setting.cardId == currentDetail.cardId &&
                                        setting.variantId == variantId
                            }
                        }
                    }
                    val detailIndex = detail?.let { currentDetail ->
                        visiblePokemonCardItems.indexOfFirst { item ->
                            item.reference.catalog == currentDetail.catalog &&
                                    item.reference.card.set == currentDetail.setId &&
                                    item.reference.card.id == currentDetail.cardId
                        }
                    } ?: -1
                    val previousCard = if (detailIndex > 0) {
                        visiblePokemonCardItems.getOrNull(detailIndex - 1)
                    } else {
                        null
                    }
                    val nextCard = if (detailIndex >= 0) {
                        visiblePokemonCardItems.getOrNull(detailIndex + 1)
                    } else {
                        null
                    }

                    CardDetailContent(
                        card = detail?.card,
                        setName = detail?.setName,
                        cardLanguage = detail?.languageName ?: "Unbekannt",
                        variants = detail?.variants.orEmpty(),
                        selectedVariantId = detail?.selectedVariantId,
                        currentPrice = detailPrice,
                        priceSettings = detailPriceSettings,
                        isPriceLoading = detailPriceLoading,
                        isLoading = detail?.isLoading == true,
                        error = detail?.error,
                        collectionQuantity = detail?.collectionQuantity ?: 0,
                        variantCollectionQuantities = pokemonDetailVariantQuantities,
                        isAddingToCollection = detail?.isAddingToCollection == true,
                        isRemovingFromCollection = detail?.isRemovingFromCollection == true,
                        listState = pokemonCardDetailListState,
                        canSwipePrevious = previousCard != null,
                        canSwipeNext = nextCard != null,
                        onSwipePrevious = {
                            previousCard?.let(viewModel::openPokemonCard)
                        },
                        onSwipeNext = {
                            nextCard?.let(viewModel::openPokemonCard)
                        },
                        onBack = viewModel::closePokemonCardDetail,
                        onVariantSelected = viewModel::selectPokemonCardVariant,
                        onAddToCollection = { quantity ->
                            viewModel.addPokemonCardDetailToCollection(quantity)
                        },
                        onRemoveFromCollection = { quantity ->
                            viewModel.removePokemonCardDetailFromCollection(quantity)
                        },
                        onRemoveAllFromCollection = viewModel::removePokemonCardDetailAllVariantsFromCollection,
                        onManualPriceChanged = { amount ->
                            val currentDetail = detail
                            val variantId = currentDetail?.selectedVariantId
                            if (currentDetail != null && variantId != null) {
                                viewModel.setManualPrice(
                                    currentDetail.catalog,
                                    currentDetail.setId,
                                    currentDetail.cardId,
                                    variantId,
                                    amount
                                )
                            }
                        },
                        onIncludeInValuationChanged = { included ->
                            val currentDetail = detail
                            val variantId = currentDetail?.selectedVariantId
                            if (currentDetail != null && variantId != null) {
                                viewModel.setIncludedInValuation(
                                    currentDetail.catalog,
                                    currentDetail.setId,
                                    currentDetail.cardId,
                                    variantId,
                                    included
                                )
                            }
                        },
                        onDismissApiPriceNotice = {
                            val currentDetail = detail
                            val variantId = currentDetail?.selectedVariantId
                            if (currentDetail != null && variantId != null) {
                                viewModel.dismissFirstApiPriceNotice(
                                    currentDetail.catalog,
                                    currentDetail.setId,
                                    currentDetail.cardId,
                                    variantId
                                )
                            }
                        },
                        hideCardNumber = false,
                        wishlists = wishlists,
                        selectedWishlistId = selectedWishlistId,
                        onSelectedWishlistChange = { selectedWishlistId = it },
                        wishlistMessage = wishlistMessage,
                        wishlistEntries = wishlistCardEntries,
                        isUpdatingWishlist = isUpdatingWishlist,
                        onAddToWishlist = viewModel::addCurrentCardToWishlist,
                        onRemoveFromWishlist = viewModel::removeCurrentCardFromWishlist,
                        onRemoveAllFromWishlist = viewModel::removeCurrentCardAllVariantsFromWishlist
                    )
                }

                uiState.isShowingPokemonCards || uiState.isLoadingPokemonCards -> {
                    PokemonCardsOverviewContent(
                        uiState = uiState,
                        cardItems = yearFilteredPokemonCardItems,
                        isOwnedOnly = uiState.pokemonCardsOwnedOnly,
                        releaseYearFilterMode = pokemonReleaseYearFilterMode,
                        releaseYearInput = pokemonReleaseYearInput,
                        onReleaseYearFilterModeSelected = { mode ->
                            pokemonReleaseYearFilterModeKey = mode.key
                        },
                        onReleaseYearInputChange = { value ->
                            if (value.length <= 4 && value.all(Char::isDigit)) {
                                pokemonReleaseYearInput = value
                            }
                        },
                        onClearReleaseYearFilter = {
                            pokemonReleaseYearFilterModeKey = PokemonReleaseYearFilterMode.ALL.key
                            pokemonReleaseYearInput = ""
                        },
                        selectedLanguageGroupKey = selectedPokemonLanguageGroupKey,
                        expandedLanguageKeys = expandedPokemonLanguageKeys,
                        onLanguageGroupSelected = { groupKey ->
                            selectedPokemonLanguageGroupKey = groupKey
                            expandedPokemonLanguageKeys = emptySet()
                        },
                        onToggleLanguage = { languageKey ->
                            expandedPokemonLanguageKeys =
                                if (languageKey in expandedPokemonLanguageKeys) {
                                    expandedPokemonLanguageKeys - languageKey
                                } else {
                                    expandedPokemonLanguageKeys + languageKey
                                }
                        },
                        ownedQuantities = ownedCardQuantities,
                        gridState = pokemonCardsGridState,
                        onBack = viewModel::closePokemonCards,
                        onCardSelected = viewModel::openPokemonCard,
                        onAddToCollection = viewModel::addPokemonSpeciesCardToCollection,
                        onScrollToTop = {
                            coroutineScope.launch {
                                pokemonCardsGridState.scrollToItem(0)
                            }
                        },
                        onScrollToBottom = {
                            coroutineScope.launch {
                                val lastIndex = pokemonCardsGridState.layoutInfo.totalItemsCount - 1
                                if (lastIndex >= 0) pokemonCardsGridState.scrollToItem(lastIndex)
                            }
                        }
                    )
                }

                uiState.selectedCard != null || uiState.isLoadingCardDetail -> {
                    val selectedCardId = uiState.selectedCard?.id
                    val filteredListContainsCard = visibleSetCardItems.any {
                        it.card.id == selectedCardId
                    }
                    val detailCardItems = when {
                        cardDetailOpenedFromCollection -> {
                            uiState.selectedSetCards.filter { item ->
                                item.card.id in collectionOwnedCardIdsForSelectedSet
                            }
                        }

                        filteredListContainsCard -> visibleSetCardItems
                        else -> uiState.selectedSetCards
                    }
                    val detailCardIndex = detailCardItems.indexOfFirst {
                        it.card.id == selectedCardId
                    }
                    val previousCard = if (detailCardIndex > 0) {
                        detailCardItems.getOrNull(detailCardIndex - 1)
                    } else {
                        null
                    }
                    val nextCard = if (detailCardIndex >= 0) {
                        detailCardItems.getOrNull(detailCardIndex + 1)
                    } else {
                        null
                    }

                    val useRestrictedCollectionSwipe =
                        cardDetailOpenedFromCollection && collectionSwipeEntries != null
                    val restrictedEntries = collectionSwipeEntries.orEmpty()
                    val exactSwipeIndex = if (useRestrictedCollectionSwipe) {
                        restrictedEntries.indexOfFirst { entry ->
                            entry.catalog == uiState.activeCatalogId &&
                                    entry.setId == uiState.selectedSet?.id &&
                                    entry.cardId == selectedCardId &&
                                    entry.variantId == uiState.selectedVariantId
                        }
                    } else {
                        -1
                    }
                    val restrictedSwipeIndex = if (exactSwipeIndex >= 0) {
                        exactSwipeIndex
                    } else if (useRestrictedCollectionSwipe) {
                        restrictedEntries.indexOfFirst { entry ->
                            entry.catalog == uiState.activeCatalogId &&
                                    entry.setId == uiState.selectedSet?.id &&
                                    entry.cardId == selectedCardId
                        }
                    } else {
                        -1
                    }
                    val previousCollectionEntry = if (restrictedSwipeIndex > 0) {
                        restrictedEntries.getOrNull(restrictedSwipeIndex - 1)
                    } else {
                        null
                    }
                    val nextCollectionEntry = if (restrictedSwipeIndex >= 0) {
                        restrictedEntries.getOrNull(restrictedSwipeIndex + 1)
                    } else {
                        null
                    }

                    val selectedDetailPrice = currentPrices.firstOrNull { price ->
                        price.setId == uiState.selectedSet?.id &&
                                price.cardId == uiState.selectedCard?.id &&
                                price.variantId == uiState.selectedVariantId
                    }
                    val selectedDetailPriceLoading = uiState.selectedSet?.id?.let { setId ->
                        val cardId = uiState.selectedCard?.id
                        (cardId != null && "$setId|$cardId" in loadingPriceCardKeys) ||
                                setId in loadingPriceSetIds
                    } == true
                    // Capture the delegated Compose state in a stable local value;
                    // Kotlin cannot smart-cast uiState.selectedSet directly.
                    val selectedSetForPriceSettings = uiState.selectedSet
                    val selectedDetailPriceSettings = if (
                        selectedCardId != null && uiState.selectedVariantId != null &&
                        selectedSetForPriceSettings != null
                    ) {
                        priceSettings.firstOrNull { setting ->
                            setting.catalog == uiState.activeCatalogId &&
                                    setting.setId == selectedSetForPriceSettings.id &&
                                    setting.cardId == selectedCardId &&
                                    setting.variantId == uiState.selectedVariantId
                        }
                    } else {
                        null
                    }

                    CardDetailContent(
                        card = uiState.selectedCard,
                        setName = uiState.selectedSet?.name,
                        cardLanguage = uiState.activeLanguageName,
                        variants = uiState.selectedCardVariants,
                        selectedVariantId = uiState.selectedVariantId,
                        currentPrice = selectedDetailPrice,
                        priceSettings = selectedDetailPriceSettings,
                        isPriceLoading = selectedDetailPriceLoading,
                        isLoading = uiState.isLoadingCardDetail,
                        error = uiState.cardDetailError,
                        collectionQuantity = uiState.collectionQuantity,
                        variantCollectionQuantities = selectedCardVariantQuantities,
                        isAddingToCollection = uiState.isAddingToCollection,
                        isRemovingFromCollection = uiState.isRemovingFromCollection,
                        listState = cardDetailListState,
                        canSwipePrevious = if (useRestrictedCollectionSwipe) {
                            previousCollectionEntry != null
                        } else {
                            previousCard != null
                        },
                        canSwipeNext = if (useRestrictedCollectionSwipe) {
                            nextCollectionEntry != null
                        } else {
                            nextCard != null
                        },
                        onSwipePrevious = {
                            if (useRestrictedCollectionSwipe) {
                                previousCollectionEntry?.let(viewModel::openCollectionCard)
                            } else {
                                previousCard?.let { viewModel.openCard(it.card.id) }
                            }
                        },
                        onSwipeNext = {
                            if (useRestrictedCollectionSwipe) {
                                nextCollectionEntry?.let(viewModel::openCollectionCard)
                            } else {
                                nextCard?.let { viewModel.openCard(it.card.id) }
                            }
                        },
                        onBack = ::handleCardBack,
                        onVariantSelected = viewModel::selectVariant,
                        onAddToCollection = { quantity ->
                            viewModel.addSelectedCardToCollection(quantity)
                        },
                        onRemoveFromCollection = { quantity ->
                            viewModel.removeSelectedCardFromCollection(quantity)
                        },
                        onRemoveAllFromCollection = viewModel::removeSelectedCardAllVariantsFromCollection,
                        onManualPriceChanged = { amount ->
                            val card = uiState.selectedCard
                            val set = uiState.selectedSet
                            val variantId = uiState.selectedVariantId
                            if (card != null && set != null && variantId != null) {
                                viewModel.setManualPrice(
                                    uiState.activeCatalogId,
                                    set.id,
                                    card.id,
                                    variantId,
                                    amount
                                )
                            }
                        },
                        onIncludeInValuationChanged = { included ->
                            val card = uiState.selectedCard
                            val set = uiState.selectedSet
                            val variantId = uiState.selectedVariantId
                            if (card != null && set != null && variantId != null) {
                                viewModel.setIncludedInValuation(
                                    uiState.activeCatalogId,
                                    set.id,
                                    card.id,
                                    variantId,
                                    included
                                )
                            }
                        },
                        onDismissApiPriceNotice = {
                            val card = uiState.selectedCard
                            val set = uiState.selectedSet
                            val variantId = uiState.selectedVariantId
                            if (card != null && set != null && variantId != null) {
                                viewModel.dismissFirstApiPriceNotice(
                                    uiState.activeCatalogId,
                                    set.id,
                                    card.id,
                                    variantId
                                )
                            }
                        },
                        hideCardNumber = cardDetailOpenedFromWishlist,
                        wishlists = wishlists,
                        selectedWishlistId = selectedWishlistId,
                        onSelectedWishlistChange = { selectedWishlistId = it },
                        wishlistMessage = wishlistMessage,
                        wishlistEntries = wishlistCardEntries,
                        isUpdatingWishlist = isUpdatingWishlist,
                        onAddToWishlist = viewModel::addCurrentCardToWishlist,
                        onRemoveFromWishlist = viewModel::removeCurrentCardFromWishlist,
                        onRemoveAllFromWishlist = viewModel::removeCurrentCardAllVariantsFromWishlist
                    )
                }

                uiState.selectedSet != null ||
                        uiState.isLoadingSetDetail ||
                        uiState.setDetailError != null -> {
                    SetDetailContent(
                        uiState = uiState,
                        cardItems = visibleSetCardItems,
                        searchQuery = setPokemonSearchQuery,
                        onSearchQueryChange = { setPokemonSearchQuery = it },
                        isPokemonIndexLoading = uiState.isLoadingPokemonIndex &&
                                uiState.pokemonSpeciesSearchItems.isEmpty(),
                        pokemonIndexError = uiState.pokemonIndexError,
                        onRetryPokemonIndex = viewModel::loadPokemonSpeciesIndex,
                        ownedCardIds = ownedCardIds,
                        ownedLanguagesByCard = ownedLanguagesByCard,
                        combinedOwnedCardIds = combinedOwnedSetCardIds,
                        ownershipDisplayMode = setOwnershipDisplayMode,
                        onOwnershipDisplayModeSelected = { mode ->
                            setOwnershipDisplayModeKey = mode.key
                        },
                        isLoadingCombinedOwnership = uiState.isLoadingSelectedSetCounterparts,
                        gridState = cardsGridState,
                        onBack = viewModel::closeSet,
                        onCardSelected = viewModel::openCard,
                        onScrollToTop = {
                            coroutineScope.launch {
                                cardsGridState.scrollToItem(0)
                            }
                        },
                        onScrollToBottom = {
                            coroutineScope.launch {
                                val lastIndex = cardsGridState.layoutInfo.totalItemsCount - 1
                                if (lastIndex >= 0) cardsGridState.scrollToItem(lastIndex)
                            }
                        }
                    )
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Kartenkatalog".localized(),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.headlineMedium
                        )

                        OutlinedIconButton(
                            onClick = {
                                coroutineScope.launch {
                                    when (catalogBrowseMode) {
                                        CatalogBrowseMode.SETS -> setsListState.scrollToItem(0)
                                        CatalogBrowseMode.POKEMON -> pokemonSearchListState.scrollToItem(0)
                                        CatalogBrowseMode.TRAINER -> trainerCardsGridState.scrollToItem(0)
                                    }
                                }
                            },
                            enabled = when (catalogBrowseMode) {
                                CatalogBrowseMode.SETS -> setsListState.canScrollBackward
                                CatalogBrowseMode.POKEMON -> pokemonSearchListState.canScrollBackward
                                CatalogBrowseMode.TRAINER -> trainerCardsGridState.canScrollBackward
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowUpward,
                                contentDescription = "Ganz nach oben springen".localized()
                            )
                        }

                        OutlinedIconButton(
                            onClick = {
                                coroutineScope.launch {
                                    when (catalogBrowseMode) {
                                        CatalogBrowseMode.SETS -> {
                                            val lastIndex = setsListState.layoutInfo.totalItemsCount - 1
                                            if (lastIndex >= 0) setsListState.scrollToItem(lastIndex)
                                        }
                                        CatalogBrowseMode.POKEMON -> {
                                            val lastIndex = pokemonSearchListState.layoutInfo.totalItemsCount - 1
                                            if (lastIndex >= 0) pokemonSearchListState.scrollToItem(lastIndex)
                                        }
                                        CatalogBrowseMode.TRAINER -> {
                                            val lastIndex = trainerCardsGridState.layoutInfo.totalItemsCount - 1
                                            if (lastIndex >= 0) trainerCardsGridState.scrollToItem(lastIndex)
                                        }
                                    }
                                }
                            },
                            enabled = when (catalogBrowseMode) {
                                CatalogBrowseMode.SETS -> setsListState.canScrollForward
                                CatalogBrowseMode.POKEMON -> pokemonSearchListState.canScrollForward
                                CatalogBrowseMode.TRAINER -> trainerCardsGridState.canScrollForward
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Ganz nach unten springen".localized()
                            )
                        }
                    }

                    SetsListContent(
                        modifier = Modifier.weight(1f),
                        uiState = uiState,
                        browseMode = catalogBrowseMode,
                        onBrowseModeSelected = { mode ->
                            catalogBrowseModeKey = mode.key
                        },
                        listState = setsListState,
                        searchQuery = setSearchQuery,
                        onSearchQueryChange = {
                            setSearchQuery = it
                        },
                        pokemonSearchListState = pokemonSearchListState,
                        pokemonSearchQuery = pokemonSearchQuery,
                        onPokemonSearchQueryChange = {
                            pokemonSearchQuery = it
                        },
                        pokemonListMode = pokemonListMode,
                        onPokemonListModeSelected = { mode ->
                            pokemonListModeKey = mode.key
                        },
                        ownedPokemonDexes = uiState.ownedPokemonDexes,
                        isLoadingOwnedPokemon = uiState.isLoadingOwnedPokemon,
                        ownedPokemonError = uiState.ownedPokemonError,
                        onRetryOwnedPokemon = {
                            viewModel.loadOwnedPokemon(collectionEntries, force = true)
                        },
                        languageMenuExpanded = languageMenuExpanded,
                        onLanguageMenuExpandedChange = {
                            languageMenuExpanded = it
                        },
                        onLanguageSelected = { language ->
                            coroutineScope.launch {
                                setsListState.scrollToItem(0)
                            }
                            viewModel.loadSets(language)
                        },
                        onSetSelected = viewModel::openSet,
                        onPokemonSelected = { dex ->
                            viewModel.openPokemonCards(
                                dex = dex,
                                onlyOwned = pokemonListMode == PokemonListMode.OWNED
                            )
                        },
                        onRetryPokemonIndex = viewModel::loadPokemonSpeciesIndex,
                        trainerGridState = trainerCardsGridState,
                        trainerSearchQuery = trainerSearchQuery,
                        onTrainerSearchQueryChange = { trainerSearchQuery = it },
                        trainerListMode = trainerListMode,
                        onTrainerListModeSelected = { trainerListModeKey = it.key },
                        trainerCategory = trainerCategory,
                        onTrainerCategorySelected = { trainerCategoryKey = it.key },
                        trainerOwnedQuantities = ownedCardQuantities,
                        onTrainerCardSelected = { item ->
                            viewModel.openPokemonCard(item.asCardOverviewItem())
                        },
                        onTrainerCardAdd = { item, quantity ->
                            viewModel.addPokemonSpeciesCardToCollection(
                                item.asCardOverviewItem(),
                                quantity
                            )
                        },
                        onRetryTrainerCards = {
                            viewModel.loadTrainerCards(uiState.selectedLanguage.id, force = true)
                        }
                    )
                }
            }
        }


    }
}

@Composable
private fun SetsListContent(
    modifier: Modifier = Modifier,
    uiState: SetsUiState,
    browseMode: CatalogBrowseMode,
    onBrowseModeSelected: (CatalogBrowseMode) -> Unit,
    listState: LazyListState,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    pokemonSearchListState: LazyListState,
    pokemonSearchQuery: String,
    onPokemonSearchQueryChange: (String) -> Unit,
    pokemonListMode: PokemonListMode,
    onPokemonListModeSelected: (PokemonListMode) -> Unit,
    ownedPokemonDexes: Set<Int>,
    isLoadingOwnedPokemon: Boolean,
    ownedPokemonError: String?,
    onRetryOwnedPokemon: () -> Unit,
    languageMenuExpanded: Boolean,
    onLanguageMenuExpandedChange: (Boolean) -> Unit,
    onLanguageSelected: (CardCorpusCatalog) -> Unit,
    onSetSelected: (String) -> Unit,
    onPokemonSelected: (Int) -> Unit,
    onRetryPokemonIndex: () -> Unit,
    trainerGridState: LazyGridState,
    trainerSearchQuery: String,
    onTrainerSearchQueryChange: (String) -> Unit,
    trainerListMode: PokemonListMode,
    onTrainerListModeSelected: (PokemonListMode) -> Unit,
    trainerCategory: TrainerCardCategory,
    onTrainerCategorySelected: (TrainerCardCategory) -> Unit,
    trainerOwnedQuantities: Map<OwnedCardKey, Int>,
    onTrainerCardSelected: (TrainerCardOverviewItem) -> Unit,
    onTrainerCardAdd: (TrainerCardOverviewItem, Int) -> Unit,
    onRetryTrainerCards: () -> Unit
) {
    val setSearchTerms = remember(searchQuery) {
        normalizeSetSearchText(searchQuery)
            .split(" ")
            .filter { it.isNotBlank() }
    }

    val filteredSets = remember(uiState.sets, setSearchTerms) {
        if (setSearchTerms.isEmpty()) {
            uiState.sets
        } else {
            uiState.sets.filter { item ->
                val searchableText = normalizeSetSearchText(
                    listOfNotNull(
                        item.set.name,
                        item.set.englishName,
                        item.set.id,
                        item.set.code,
                        item.set.printedCode
                    ).joinToString(" ")
                )

                setSearchTerms.all { term ->
                    searchableText.contains(term)
                }
            }
        }
    }

    val pokemonListBase = remember(
        uiState.pokemonSpeciesSearchItems,
        ownedPokemonDexes,
        pokemonListMode
    ) {
        when (pokemonListMode) {
            PokemonListMode.ALL -> uiState.pokemonSpeciesSearchItems
            PokemonListMode.OWNED -> uiState.pokemonSpeciesSearchItems.filter {
                it.species.dex in ownedPokemonDexes
            }
        }
    }

    val matchingPokemonDexes = remember(pokemonListBase, pokemonSearchQuery) {
        findMatchingPokemonDexes(
            speciesItems = pokemonListBase,
            query = pokemonSearchQuery
        )
    }

    val filteredPokemon = remember(pokemonListBase, pokemonSearchQuery, matchingPokemonDexes) {
        if (pokemonSearchQuery.isBlank()) {
            pokemonListBase
        } else {
            pokemonListBase.filter { it.species.dex in matchingPokemonDexes }
        }
    }

    val catalogNavigation: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = browseMode == CatalogBrowseMode.SETS,
                onClick = { onBrowseModeSelected(CatalogBrowseMode.SETS) },
                label = { Text("Sets".localized()) }
            )

            FilterChip(
                selected = browseMode == CatalogBrowseMode.POKEMON,
                onClick = { onBrowseModeSelected(CatalogBrowseMode.POKEMON) },
                label = { Text("Pokémon".localized()) }
            )

            TrainerCardCategory.values()
                .filter { it != TrainerCardCategory.ALL_TRAINER }
                .forEach { category ->
                    FilterChip(
                        selected = browseMode == CatalogBrowseMode.TRAINER &&
                                trainerCategory == category,
                        onClick = {
                            onBrowseModeSelected(CatalogBrowseMode.TRAINER)
                            onTrainerCategorySelected(category)
                        },
                        label = { Text(category.label.localized()) }
                    )
                }
        }
    }

    when (browseMode) {
        CatalogBrowseMode.SETS -> {
            LazyColumn(
                state = listState,
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item(key = "catalog-navigation") {
                    catalogNavigation()
                }

                item(key = "sets-heading") {
                    Text(
                        text = "Pokémon-Sets".localized(),
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                item(key = "sets-language") {
                    Box {
                        AppButton(onClick = { onLanguageMenuExpandedChange(true) }) {
                            Text(uiState.selectedLanguage.displayName.localized())
                        }

                        DropdownMenu(
                            expanded = languageMenuExpanded,
                            onDismissRequest = { onLanguageMenuExpandedChange(false) }
                        ) {
                            CardCorpusCatalog.entries.forEach { language ->
                                DropdownMenuItem(
                                    text = { Text(language.displayName.localized()) },
                                    onClick = {
                                        onLanguageMenuExpandedChange(false)
                                        onLanguageSelected(language)
                                    }
                                )
                            }
                        }
                    }
                }

                item(key = "sets-search") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Set suchen (Name, ID, Code)".localized()) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Sets suchen".localized()
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotBlank()) {
                                OutlinedIconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Suche löschen".localized()
                                    )
                                }
                            }
                        }
                    )
                }

                when {
                    uiState.isLoading && uiState.sets.isEmpty() -> {
                        item(key = "sets-loading") { LoadingContent() }
                    }

                    uiState.errorMessage != null && uiState.sets.isEmpty() -> {
                        item(key = "sets-error") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ErrorContent(uiState.errorMessage)
                                AppButton(onClick = { onLanguageSelected(uiState.selectedLanguage) }) {
                                    Text("Erneut versuchen".localized())
                                }
                            }
                        }
                    }

                    uiState.sets.isEmpty() -> {
                        item(key = "sets-empty") { Text("Keine Sets gefunden.".localized()) }
                    }

                    else -> {
                        if (uiState.isLoading) {
                            item(key = "sets-refresh-loading") {
                                CircularProgressIndicator()
                            }
                        }

                        uiState.errorMessage?.let { error ->
                            item(key = "sets-refresh-error") {
                                Text(
                                    text = "Aktualisierung fehlgeschlagen: $error".localized(),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        item(key = "sets-count") {
                            Text(
                                text = "${filteredSets.size} Sets gefunden".localized(),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        if (filteredSets.isEmpty()) {
                            item(key = "sets-search-empty") {
                                Text(
                                    text = "Keine Sets für \"$searchQuery\" gefunden.".localized(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(
                                items = filteredSets,
                                key = { it.set.id },
                                contentType = { "set" }
                            ) { item ->
                                SetCard(
                                    item = item,
                                    onClick = { onSetSelected(item.set.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        CatalogBrowseMode.POKEMON -> {
            LazyColumn(
                state = pokemonSearchListState,
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item(key = "catalog-navigation") { catalogNavigation() }

                item(key = "pokemon-heading") {
                    Text(
                        text = if (pokemonListMode == PokemonListMode.ALL) {
                            "Alle Pokémon".localized()
                        } else {
                            "Pokémon in meinem Besitz".localized()
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                item(key = "pokemon-list-mode") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = pokemonListMode == PokemonListMode.ALL,
                            onClick = { onPokemonListModeSelected(PokemonListMode.ALL) },
                            label = { Text("Alle Pokémon".localized()) }
                        )

                        FilterChip(
                            selected = pokemonListMode == PokemonListMode.OWNED,
                            onClick = { onPokemonListModeSelected(PokemonListMode.OWNED) },
                            label = { Text("Mein Besitz (${ownedPokemonDexes.size})".localized()) }
                        )
                    }
                }

                item(key = "pokemon-search") {
                    OutlinedTextField(
                        value = pokemonSearchQuery,
                        onValueChange = onPokemonSearchQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Name oder Pokédex-Nr.".localized()) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Pokémon suchen".localized()
                            )
                        },
                        trailingIcon = {
                            if (pokemonSearchQuery.isNotBlank()) {
                                OutlinedIconButton(onClick = { onPokemonSearchQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Suche löschen".localized()
                                    )
                                }
                            }
                        }
                    )
                }

                when {
                    uiState.isLoadingPokemonIndex && uiState.pokemonSpeciesSearchItems.isEmpty() -> {
                        item(key = "pokemon-index-loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    uiState.pokemonIndexError != null && uiState.pokemonSpeciesSearchItems.isEmpty() -> {
                        item(key = "pokemon-index-error") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ErrorContent(uiState.pokemonIndexError)
                                AppButton(onClick = onRetryPokemonIndex) {
                                    Text("Erneut versuchen".localized())
                                }
                            }
                        }
                    }

                    pokemonListMode == PokemonListMode.OWNED &&
                            isLoadingOwnedPokemon && ownedPokemonDexes.isEmpty() -> {
                        item(key = "owned-pokemon-loading") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    pokemonListMode == PokemonListMode.OWNED &&
                            ownedPokemonError != null && ownedPokemonDexes.isEmpty() -> {
                        item(key = "owned-pokemon-error") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ErrorContent(ownedPokemonError)
                                AppButton(onClick = onRetryOwnedPokemon) {
                                    Text("Erneut versuchen".localized())
                                }
                            }
                        }
                    }

                    filteredPokemon.isEmpty() -> {
                        item(key = "pokemon-empty") {
                            val message = when {
                                pokemonListMode == PokemonListMode.OWNED && pokemonSearchQuery.isBlank() ->
                                    "Keine Pokémon-Karten im aktuellen Profil.".localized()
                                pokemonListMode == PokemonListMode.OWNED ->
                                    "Kein Treffer im Besitz.".localized()
                                else -> "Kein Treffer gefunden.".localized()
                            }
                            Text(
                                text = message.localized(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    else -> {
                        ownedPokemonError?.takeIf {
                            pokemonListMode == PokemonListMode.OWNED
                        }?.let { message ->
                            item(key = "owned-pokemon-warning") {
                                Text(
                                    text = message.localized(),
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        item(key = "pokemon-count") {
                            Text(
                                text = "${filteredPokemon.size} Pokémon gefunden".localized(),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        items(
                            items = filteredPokemon,
                            key = { it.species.dex },
                            contentType = { "pokemon-species" }
                        ) { item ->
                            PokemonSpeciesSearchRow(
                                item = item,
                                onClick = { onPokemonSelected(item.species.dex) }
                            )
                        }
                    }
                }
            }
        }

        CatalogBrowseMode.TRAINER -> {
            TrainerCardsCatalogContent(
                modifier = modifier,
                catalogNavigationContent = catalogNavigation,
                uiState = uiState,
                cardItems = uiState.trainerCardItems,
                isLoading = uiState.isLoadingTrainerCards,
                error = uiState.trainerCardsError,
                isLoadingSubtypes = uiState.isLoadingTrainerCardSubtypes,
                subtypeError = uiState.trainerCardSubtypeError,
                subtypesLoaded = uiState.areTrainerCardSubtypesLoaded,
                onLanguageMenuExpandedChange = onLanguageMenuExpandedChange,
                languageMenuExpanded = languageMenuExpanded,
                onLanguageSelected = onLanguageSelected,
                searchQuery = trainerSearchQuery,
                onSearchQueryChange = onTrainerSearchQueryChange,
                listMode = trainerListMode,
                onListModeSelected = onTrainerListModeSelected,
                category = trainerCategory,
                ownedQuantities = trainerOwnedQuantities,
                gridState = trainerGridState,
                onCardSelected = onTrainerCardSelected,
                onAddToCollection = onTrainerCardAdd,
                onRetry = onRetryTrainerCards
            )
        }
    }
}

@Composable
private fun TrainerCardsCatalogContent(
    modifier: Modifier = Modifier,
    catalogNavigationContent: @Composable () -> Unit,
    uiState: SetsUiState,
    cardItems: List<TrainerCardOverviewItem>,
    isLoading: Boolean,
    error: String?,
    isLoadingSubtypes: Boolean,
    subtypeError: String?,
    subtypesLoaded: Boolean,
    languageMenuExpanded: Boolean,
    onLanguageMenuExpandedChange: (Boolean) -> Unit,
    onLanguageSelected: (CardCorpusCatalog) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    listMode: PokemonListMode,
    onListModeSelected: (PokemonListMode) -> Unit,
    category: TrainerCardCategory,
    ownedQuantities: Map<OwnedCardKey, Int>,
    gridState: LazyGridState,
    onCardSelected: (TrainerCardOverviewItem) -> Unit,
    onAddToCollection: (TrainerCardOverviewItem, Int) -> Unit,
    onRetry: () -> Unit
) {
    val categoryItems = remember(cardItems, category) {
        cardItems.filter(category::matches)
    }

    val ownedCategoryItems = remember(categoryItems, ownedQuantities) {
        categoryItems.filter { item ->
            val reference = item.reference
            (ownedQuantities[
                OwnedCardKey(
                    catalog = reference.catalog,
                    setId = reference.card.set,
                    cardId = reference.card.id
                )
            ] ?: 0) > 0
        }
    }

    val baseItems = if (listMode == PokemonListMode.OWNED) {
        ownedCategoryItems
    } else {
        categoryItems
    }

    val searchTerms = remember(searchQuery) {
        normalizeSetSearchText(searchQuery)
            .split(" ")
            .filter { it.isNotBlank() }
    }

    val filteredItems = remember(baseItems, searchTerms) {
        if (searchTerms.isEmpty()) {
            baseItems
        } else {
            baseItems.filter { item ->
                val card = item.reference.card
                val searchable = normalizeSetSearchText(
                    "${card.name} ${card.englishName.orEmpty()} " +
                            "${card.number?.printed.orEmpty()} ${card.number?.short.orEmpty()} " +
                            "${card.rarity.orEmpty()} ${item.setName} ${card.set} ${item.subtype.orEmpty()}"
                )
                searchTerms.all { term -> searchable.contains(term) }
            }
        }
    }

    val waitingForSubtypes = category.requiresSubtype &&
            (!subtypesLoaded || isLoadingSubtypes)

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(
            key = "catalog-navigation",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            catalogNavigationContent()
        }

        item(
            key = "trainer-category-heading",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            Text(
                text = category.label.localized(),
                style = MaterialTheme.typography.titleLarge
            )
        }

        item(
            key = "trainer-language-and-mode",
            span = { GridItemSpan(maxLineSpan) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    AppButton(onClick = { onLanguageMenuExpandedChange(true) }) {
                        Text(uiState.selectedLanguage.displayName.localized())
                    }

                    DropdownMenu(
                        expanded = languageMenuExpanded,
                        onDismissRequest = { onLanguageMenuExpandedChange(false) }
                    ) {
                        CardCorpusCatalog.entries.forEach { language ->
                            DropdownMenuItem(
                                text = { Text(language.displayName.localized()) },
                                onClick = {
                                    onLanguageMenuExpandedChange(false)
                                    onLanguageSelected(language)
                                }
                            )
                        }
                    }
                }

                FilterChip(
                    selected = listMode == PokemonListMode.ALL,
                    onClick = { onListModeSelected(PokemonListMode.ALL) },
                    label = { Text("Alle Karten (${categoryItems.size})".localized()) }
                )
                FilterChip(
                    selected = listMode == PokemonListMode.OWNED,
                    onClick = { onListModeSelected(PokemonListMode.OWNED) },
                    label = { Text("Mein Besitz (${ownedCategoryItems.size})".localized()) }
                )
            }
        }

        item(key = "trainer-search", span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Name, Nr. oder Set-ID".localized()) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Trainer- und Energiekarten suchen".localized()
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        OutlinedIconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Suche löschen".localized()
                            )
                        }
                    }
                }
            )
        }

        uiState.pokemonCardsMessage?.let { message ->
            item(key = "trainer-message", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = message.localized(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        when {
            isLoading && cardItems.isEmpty() -> {
                item(key = "trainer-loading", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            error != null && cardItems.isEmpty() -> {
                item(key = "trainer-error", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErrorContent(error)
                        AppButton(onClick = onRetry) { Text("Erneut versuchen".localized()) }
                    }
                }
            }

            waitingForSubtypes -> {
                item(key = "trainer-subtypes-loading", span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Text(
                                text = "Unterkategorien werden geladen …".localized(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            else -> {
                subtypeError?.let { message ->
                    item(key = "trainer-subtype-error", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = message.localized(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                item(key = "trainer-card-count", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "${filteredItems.size} Karten".localized(),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                if (filteredItems.isEmpty()) {
                    item(key = "trainer-empty", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "Keine Treffer.".localized()
                                listMode == PokemonListMode.OWNED -> "Keine Karten in deinem Besitz.".localized()
                                else -> "Keine Karten in dieser Kategorie.".localized()
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(
                        items = filteredItems,
                        key = { it.key },
                        contentType = { "trainer-card" }
                    ) { trainerItem ->
                        PokemonCatalogCardItem(
                            uiState = uiState,
                            item = trainerItem.asCardOverviewItem(),
                            ownedQuantities = ownedQuantities,
                            onCardSelected = { onCardSelected(trainerItem) },
                            onAddToCollection = { _, quantity ->
                                onAddToCollection(trainerItem, quantity)
                            }
                        )
                    }
                }
            }
        }
    }
}

/*
 * Vereinheitlicht Texte für den Suchvergleich:
 * - Groß-/Kleinschreibung wird ignoriert.
 * - Akzente werden entfernt.
 * - Sonderzeichen werden zu Leerzeichen.
 */
private fun normalizeSetSearchText(value: String): String {
    return Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
}

/** Gleiche Namens- und Pokédex-Suche wie im Pokémon-Katalog-Tab. */
private fun findMatchingPokemonDexes(
    speciesItems: List<PokemonSpeciesSearchItem>,
    query: String
): Set<Int> {
    val rawQuery = query.trim().removePrefix("#").trim()
    if (rawQuery.isBlank()) return emptySet()

    val dexQuery = rawQuery.toIntOrNull()
    if (dexQuery != null && rawQuery.all { it.isDigit() }) {
        return speciesItems
            .asSequence()
            .filter { it.species.dex == dexQuery }
            .map { it.species.dex }
            .toSet()
    }

    // Regionale Formen teilen sich im CardCorpus-Pokédex die Dex-Nummer
    // mit der Basis-Spezies. Die Regionsbezeichnung ist daher ein Suchzusatz
    // und darf die Suche nach dem eigentlichen Pokémon nicht verhindern.
    // So findet z. B. "Alola Vulnona" dieselbe Spezies wie "Vulnona".
    val regionalFormQualifiers = setOf(
        "alola", "alolan",
        "galar", "galarian", "galarisch",
        "hisui", "hisuian",
        "paldea", "paldean"
    )

    val terms = normalizeSetSearchText(rawQuery)
        .split(" ")
        .filter { it.isNotBlank() && it !in regionalFormQualifiers }
    if (terms.isEmpty()) return emptySet()

    return speciesItems
        .asSequence()
        .filter { item ->
            val searchableText = normalizeSetSearchText(
                buildString {
                    append(item.species.name)
                    append(' ')
                    item.species.names.values.forEach {
                        append(it)
                        append(' ')
                    }
                    append(item.species.dex)
                    append(' ')
                    append(item.species.dex.toString().padStart(4, '0'))
                }
            )
            terms.all { term -> searchableText.contains(term) }
        }
        .map { it.species.dex }
        .toSet()
}

@Composable
private fun SetDetailContent(
    uiState: SetsUiState,
    cardItems: List<CardCorpusCardListItem>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isPokemonIndexLoading: Boolean,
    pokemonIndexError: String?,
    onRetryPokemonIndex: () -> Unit,
    gridState: LazyGridState,
    ownedCardIds: Set<OwnedCardKey>,
    ownedLanguagesByCard: Map<String, List<String>>,
    combinedOwnedCardIds: Set<String>,
    ownershipDisplayMode: SetOwnershipDisplayMode,
    onOwnershipDisplayModeSelected: (SetOwnershipDisplayMode) -> Unit,
    isLoadingCombinedOwnership: Boolean,
    onBack: () -> Unit,
    onCardSelected: (String) -> Unit,
    onScrollToTop: () -> Unit,
    onScrollToBottom: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedIconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Zurück".localized()
            )
        }

        Text(
            text = uiState.selectedSet?.name ?: "Set wird geladen".localized(),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f)
        )

        OutlinedIconButton(
            onClick = onScrollToTop,
            enabled = gridState.canScrollBackward
        ) {
            Icon(
                imageVector = Icons.Default.ArrowUpward,
                contentDescription = "Eine Bildschirmseite nach oben scrollen".localized()
            )
        }

        OutlinedIconButton(
            onClick = onScrollToBottom,
            enabled = gridState.canScrollForward
        ) {
            Icon(
                imageVector = Icons.Default.ArrowDownward,
                contentDescription = "Eine Bildschirmseite nach unten scrollen".localized()
            )
        }
    }

    when {
        uiState.isLoadingSetDetail -> {
            LoadingContent()
        }

        uiState.setDetailError != null -> {
            ErrorContent(uiState.setDetailError)

            AppButton(onClick = onBack) {
                Text("Zurück".localized())
            }
        }

        uiState.selectedSet != null -> {
            val set = uiState.selectedSet

            when {
                searchQuery.isNotBlank() && isPokemonIndexLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                searchQuery.isNotBlank() &&
                        pokemonIndexError != null &&
                        uiState.pokemonSpeciesSearchItems.isEmpty() -> {
                    ErrorContent(pokemonIndexError)
                    AppButton(onClick = onRetryPokemonIndex) {
                        Text("Erneut versuchen".localized())
                    }
                }

                cardItems.isEmpty() -> {
                    Text(
                        if (searchQuery.isBlank()) {
                            "Keine Karten in diesem Set.".localized()
                        } else {
                            "Keine Karten für dieses Pokémon.".localized()
                        }
                    )
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 125.dp),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "set_catalog_filters") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    placeholder = { Text("Name oder Pokédex-Nr.".localized()) },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Pokémon suchen".localized()) },
                                    trailingIcon = {
                                        if (searchQuery.isNotBlank()) {
                                            OutlinedIconButton(onClick = { onSearchQueryChange("") }) {
                                                Icon(Icons.Default.Clear, contentDescription = "Suche löschen".localized())
                                            }
                                        }
                                    }
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SetOwnershipDisplayMode.values().forEach { mode ->
                                        FilterChip(
                                            modifier = Modifier.weight(1f),
                                            selected = ownershipDisplayMode == mode,
                                            onClick = { onOwnershipDisplayModeSelected(mode) },
                                            label = { Text(mode.label.localized(), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                                        )
                                    }
                                }
                                if (ownershipDisplayMode == SetOwnershipDisplayMode.COMBINED && isLoadingCombinedOwnership) {
                                    Text("Sprachübergreifender Sammlungsbesitz wird abgeglichen …".localized(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (
                set.englishName.isNotBlank() &&
                !set.englishName.equals(set.name, ignoreCase = true)
            ) {
                Text(
                    text = set.englishName,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Text(
                text = "${cardItems.size} Karten".localized(),
                style = MaterialTheme.typography.bodyMedium
            )
                            }
                        }
                        items(
                            count = cardItems.size,
                            key = { index ->
                                cardItems[index].card.id
                            }
                        ) { index ->
                            val item = cardItems[index]

                            CardGridItem(
                                item = item,
                                isOwned = OwnedCardKey(
                                    catalog = uiState.selectedLanguage.id,
                                    setId = set.id,
                                    cardId = item.card.id
                                ) in ownedCardIds || (
                                    ownershipDisplayMode == SetOwnershipDisplayMode.COMBINED &&
                                        item.card.id in combinedOwnedCardIds
                                    ),
                                languageInfo = uiState.selectedSetCardLanguageInfo[item.card.id],
                                ownedLanguages = ownedLanguagesByCard[item.card.id].orEmpty(),
                                onClick = {
                                    onCardSelected(item.card.id)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PokemonCardsOverviewContent(
    uiState: SetsUiState,
    cardItems: List<PokemonCardOverviewItem>,
    isOwnedOnly: Boolean,
    releaseYearFilterMode: PokemonReleaseYearFilterMode,
    releaseYearInput: String,
    onReleaseYearFilterModeSelected: (PokemonReleaseYearFilterMode) -> Unit,
    onReleaseYearInputChange: (String) -> Unit,
    onClearReleaseYearFilter: () -> Unit,
    selectedLanguageGroupKey: String,
    expandedLanguageKeys: Set<String>,
    onLanguageGroupSelected: (String) -> Unit,
    onToggleLanguage: (String) -> Unit,
    ownedQuantities: Map<OwnedCardKey, Int>,
    gridState: LazyGridState,
    onBack: () -> Unit,
    onCardSelected: (PokemonCardOverviewItem) -> Unit,
    onAddToCollection: (PokemonCardOverviewItem, Int) -> Unit,
    onScrollToTop: () -> Unit,
    onScrollToBottom: () -> Unit
) {
    val species = uiState.selectedPokemonSpecies
    val speciesName = species?.names?.get("de")
        ?: species?.names?.get("en")
        ?: species?.name
        ?: "Pokémon"
    val selectedGroup = PokemonLanguageGroup.fromKey(selectedLanguageGroupKey)

    // Nur "Alle Pokémon" erhält die Sprach-/Regionsfilter und aufklappbaren
    // Sprachabschnitte. "Mein Besitz" bleibt das bisherige direkte 2er-Raster.
    val filteredItems = remember(cardItems, selectedGroup, isOwnedOnly) {
        if (isOwnedOnly || selectedGroup == PokemonLanguageGroup.ALL) {
            cardItems
        } else {
            cardItems.filter { item ->
                languageGroupFor(item.reference.card.language) == selectedGroup
            }
        }
    }

    val itemsByLanguage = remember(filteredItems, isOwnedOnly) {
        if (isOwnedOnly) {
            emptyMap()
        } else {
            filteredItems
                .groupBy { it.languageName }
                .toSortedMap(String.CASE_INSENSITIVE_ORDER)
        }
    }

    val groupCounts = remember(cardItems) {
        PokemonLanguageGroup.values()
            .filter { it != PokemonLanguageGroup.ALL }
            .associateWith { group ->
                cardItems.count { item ->
                    languageGroupFor(item.reference.card.language) == group
                }
            }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Zurück".localized()
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isOwnedOnly) {
                        "Karten von $speciesName".localized()
                    } else {
                        "Alle Karten von $speciesName".localized()
                    },
                    style = MaterialTheme.typography.titleLarge
                )

                if (species != null) {
                    Text(
                        text = buildString {
                            append("Pokédex-Nr. ${species.dex} · ${cardItems.size} Karten".localized())
                            if (isOwnedOnly) append(" in deinem Besitz".localized())
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedIconButton(
                onClick = onScrollToTop,
                enabled = gridState.canScrollBackward
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = "Eine Bildschirmseite nach oben scrollen".localized()
                )
            }

            OutlinedIconButton(
                onClick = onScrollToBottom,
                enabled = gridState.canScrollForward
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowDownward,
                    contentDescription = "Eine Bildschirmseite nach unten scrollen".localized()
                )
            }
        }

        when {
            uiState.isLoadingPokemonCards -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            uiState.pokemonCardsError != null -> {
                ErrorContent(uiState.pokemonCardsError)
            }

            cardItems.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when {
                            releaseYearFilterMode != PokemonReleaseYearFilterMode.ALL &&
                                    releaseYearInput.length == 4 && releaseYearInput.toIntOrNull() != null -> {
                                "Keine Karten für dieses Jahr.".localized()
                            }
                            isOwnedOnly -> "Keine Karten dieses Pokémon in deinem Besitz.".localized()
                            else -> "Keine Karten für dieses Pokémon.".localized()
                        }
                    )
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "pokemon_catalog_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isOwnedOnly) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = selectedGroup == PokemonLanguageGroup.ALL,
                    onClick = { onLanguageGroupSelected(PokemonLanguageGroup.ALL.key) },
                    label = { Text("Alle (${cardItems.size})".localized()) }
                )
                FilterChip(
                    selected = selectedGroup == PokemonLanguageGroup.LATIN,
                    onClick = { onLanguageGroupSelected(PokemonLanguageGroup.LATIN.key) },
                    enabled = (groupCounts[PokemonLanguageGroup.LATIN] ?: 0) > 0,
                    label = {
                        Text("Lateinisch (${groupCounts[PokemonLanguageGroup.LATIN] ?: 0})".localized())
                    }
                )
                FilterChip(
                    selected = selectedGroup == PokemonLanguageGroup.EAST_ASIAN,
                    onClick = { onLanguageGroupSelected(PokemonLanguageGroup.EAST_ASIAN.key) },
                    enabled = (groupCounts[PokemonLanguageGroup.EAST_ASIAN] ?: 0) > 0,
                    label = {
                        Text("Ostasiatisch (${groupCounts[PokemonLanguageGroup.EAST_ASIAN] ?: 0})".localized())
                    }
                )
                FilterChip(
                    selected = selectedGroup == PokemonLanguageGroup.OTHER,
                    onClick = { onLanguageGroupSelected(PokemonLanguageGroup.OTHER.key) },
                    enabled = (groupCounts[PokemonLanguageGroup.OTHER] ?: 0) > 0,
                    label = { Text("Weitere (${groupCounts[PokemonLanguageGroup.OTHER] ?: 0})".localized()) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var releaseYearMenuExpanded by remember { mutableStateOf(false) }

            Box {
                FilterChip(
                    selected = releaseYearFilterMode != PokemonReleaseYearFilterMode.ALL,
                    onClick = { releaseYearMenuExpanded = true },
                    label = {
                        Text("Jahr: ".localized() + releaseYearFilterMode.label.localized())
                    }
                )

                DropdownMenu(
                    expanded = releaseYearMenuExpanded,
                    onDismissRequest = { releaseYearMenuExpanded = false }
                ) {
                    PokemonReleaseYearFilterMode.values().forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label.localized()) },
                            onClick = {
                                onReleaseYearFilterModeSelected(mode)
                                releaseYearMenuExpanded = false
                                if (mode == PokemonReleaseYearFilterMode.ALL) {
                                    onClearReleaseYearFilter()
                                }
                            }
                        )
                    }
                }
            }

            if (releaseYearFilterMode != PokemonReleaseYearFilterMode.ALL) {
                OutlinedTextField(
                    value = releaseYearInput,
                    onValueChange = onReleaseYearInputChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Jahr".localized()) },
                    placeholder = { Text("z. B. 2016".localized()) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number
                    ),
                    trailingIcon = {
                        if (releaseYearInput.isNotBlank()) {
                            OutlinedIconButton(onClick = onClearReleaseYearFilter) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Jahresfilter zurücksetzen".localized()
                                )
                            }
                        }
                    }
                )
            } else {
                Text(
                    text = "Nach Veröffentlichungsjahr filtern".localized(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        uiState.pokemonCardsMessage?.let { message ->
            Text(
                text = message.localized(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
                        }
                    }
                    if (isOwnedOnly) {
                        items(
                            items = cardItems,
                            key = { it.key },
                            contentType = { "pokemon-card" }
                        ) { item ->
                            PokemonCatalogCardItem(
                                uiState = uiState,
                                item = item,
                                ownedQuantities = ownedQuantities,
                                onCardSelected = onCardSelected,
                                onAddToCollection = onAddToCollection
                            )
                        }
                    } else {
                        itemsByLanguage.forEach { (languageName, languageItems) ->
                            val languageKey = languageName.lowercase(Locale.ROOT)
                            val isExpanded = languageKey in expandedLanguageKeys

                            item(
                                key = "language_header_$languageKey",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = { "pokemon-language-header" }
                            ) {
                                Card(
                                    onClick = { onToggleLanguage(languageKey) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$languageName (${languageItems.size})".localized(),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = if (isExpanded) {
                                                Icons.Default.ExpandLess
                                            } else {
                                                Icons.Default.ExpandMore
                                            },
                                            contentDescription = if (isExpanded) {
                                                "$languageName einklappen".localized()
                                            } else {
                                                "$languageName ausklappen".localized()
                                            }
                                        )
                                    }
                                }
                            }

                            if (isExpanded) {
                                items(
                                    items = languageItems,
                                    key = { it.key },
                                    contentType = { "pokemon-card" }
                                ) { item ->
                                    PokemonCatalogCardItem(
                                        uiState = uiState,
                                        item = item,
                                        ownedQuantities = ownedQuantities,
                                        onCardSelected = onCardSelected,
                                        onAddToCollection = onAddToCollection
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PokemonCatalogCardItem(
    uiState: SetsUiState,
    item: PokemonCardOverviewItem,
    ownedQuantities: Map<OwnedCardKey, Int>,
    onCardSelected: (PokemonCardOverviewItem) -> Unit,
    onAddToCollection: (PokemonCardOverviewItem, Int) -> Unit
) {
    var quantity by rememberSaveable(item.key) {
        mutableIntStateOf(1)
    }

    val card = item.reference.card
    val ownedKey = OwnedCardKey(
        catalog = item.reference.catalog,
        setId = card.set,
        cardId = card.id
    )
    val ownedQuantity = ownedQuantities[ownedKey] ?: 0
    val isAdding = uiState.isAddingPokemonCardKey == item.key

    Card(
        onClick = { onCardSelected(item) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (item.imageUrl != null) {
                SubcomposeAsyncImage(
                    model = item.imageUrl,
                    contentDescription = card.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .clip(RoundedCornerShape(8.dp)),
                    loading = {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    },
                    error = {
                        AssetPlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "Kein Kartenbild".localized()
                        )
                    }
                )
            } else {
                AssetPlaceholder(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f),
                    label = "Kein Kartenbild".localized()
                )
            }

            Text(
                text = localizedDisplayName(card.name, card.englishName),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2
            )

            Text(
                text = item.languageName.localized(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Text(
                text = buildString {
                    card.number?.printed?.let { append(it) }
                    card.rarity?.let {
                        if (isNotEmpty()) append(" · ")
                        append(it)
                    }
                }.ifBlank { "Kartennummer unbekannt".localized() },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )

            Text(
                text = "In Sammlung: $ownedQuantity".localized(),
                style = MaterialTheme.typography.labelSmall
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                QuantityStepButton(
                    icon = Icons.Default.Remove,
                    contentDescription = "Anzahl verringern".localized(),
                    enabled = quantity > 1 && !isAdding
                ) { step ->
                    quantity = (quantity - step).coerceAtLeast(1)
                }

                Text(
                    text = quantity.toString(),
                    style = MaterialTheme.typography.titleMedium
                )

                QuantityStepButton(
                    icon = Icons.Default.Add,
                    contentDescription = "Anzahl erhöhen".localized(),
                    enabled = quantity < 999 && !isAdding
                ) { step ->
                    quantity = (quantity + step).coerceAtMost(999)
                }
            }

            AppButton(
                onClick = { onAddToCollection(item, quantity) },
                enabled = !isAdding && uiState.isAddingPokemonCardKey == null,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isAdding) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("${quantity}× hinzufügen".localized())
                }
            }
        }
    }
}

@Composable
private fun CardDetailContent(
    card: de.example.pokemoncollection.data.model.CardCorpusCard?,
    setName: String?,
    cardLanguage: String,
    variants: List<CardCorpusVariantListItem>,
    selectedVariantId: String?,
    isLoading: Boolean,
    error: String?,
    collectionQuantity: Int,
    variantCollectionQuantities: Map<String, Int>,
    currentPrice: CardPriceEntity?,
    priceSettings: CardPriceSettingsEntity?,
    isPriceLoading: Boolean,
    isAddingToCollection: Boolean,
    isRemovingFromCollection: Boolean,
    listState: LazyListState,
    canSwipePrevious: Boolean,
    canSwipeNext: Boolean,
    onSwipePrevious: () -> Unit,
    onSwipeNext: () -> Unit,
    onBack: () -> Unit,
    onVariantSelected: (String) -> Unit,
    onAddToCollection: (Int) -> Unit,
    onRemoveFromCollection: (Int) -> Unit,
    onRemoveAllFromCollection: () -> Unit,
    onManualPriceChanged: (Double?) -> Unit,
    onIncludeInValuationChanged: (Boolean) -> Unit,
    onDismissApiPriceNotice: () -> Unit,
    hideCardNumber: Boolean,
    wishlists: List<WishlistSummary>,
    selectedWishlistId: String?,
    onSelectedWishlistChange: (String) -> Unit,
    wishlistEntries: List<WishlistEntryEntity>,
    wishlistMessage: String?,
    isUpdatingWishlist: Boolean,
    onAddToWishlist: (String, Int) -> Unit,
    onRemoveFromWishlist: (String, Int) -> Unit,
    onRemoveAllFromWishlist: (String) -> Unit
) {
    var lastReadySnapshot by remember {
        mutableStateOf<ReadyCardDetailSnapshot?>(null)
    }

    LaunchedEffect(
        card?.id,
        setName,
        cardLanguage,
        variants,
        selectedVariantId,
        isLoading,
        collectionQuantity,
        variantCollectionQuantities,
        currentPrice,
        priceSettings,
        isPriceLoading
    ) {
        if (card != null && !isLoading) {
            lastReadySnapshot = ReadyCardDetailSnapshot(
                card = card,
                setName = setName,
                cardLanguage = cardLanguage,
                variants = variants,
                selectedVariantId = selectedVariantId,
                collectionQuantity = collectionQuantity,
                variantCollectionQuantities = variantCollectionQuantities,
                currentPrice = currentPrice,
                priceSettings = priceSettings,
                isPriceLoading = isPriceLoading
            )
        }
    }

    // Beim Kartenwechsel bleibt die zuletzt vollständig geladene Karte sichtbar,
    // bis Bild, Varianten und Preise der nächsten Karte bereitstehen.
    val loadingSnapshot = if (isLoading) lastReadySnapshot else null
    val displayedCard = if (isLoading) loadingSnapshot?.card else card
    val displayedSetName = if (isLoading) loadingSnapshot?.setName else setName
    val displayedCardLanguage = if (isLoading) loadingSnapshot?.cardLanguage ?: cardLanguage else cardLanguage
    val displayedVariants = if (isLoading) loadingSnapshot?.variants.orEmpty() else variants
    val displayedSelectedVariantId = if (isLoading) {
        loadingSnapshot?.selectedVariantId
    } else {
        selectedVariantId
    }
    val displayedCollectionQuantity = if (isLoading) {
        loadingSnapshot?.collectionQuantity ?: 0
    } else {
        collectionQuantity
    }
    val displayedVariantCollectionQuantities = if (isLoading) {
        loadingSnapshot?.variantCollectionQuantities ?: variantCollectionQuantities
    } else {
        variantCollectionQuantities
    }
    val displayedCurrentPrice = if (isLoading) loadingSnapshot?.currentPrice else currentPrice
    val displayedPriceSettings = if (isLoading) loadingSnapshot?.priceSettings else priceSettings
    val displayedIsPriceLoading = if (isLoading) {
        loadingSnapshot?.isPriceLoading ?: isPriceLoading
    } else {
        isPriceLoading
    }
    // Die Menge muss zur aktuell ausgewählten Druckvariante gehören.
    // Fehlt diese Variante in der Bestandsmap, besitzt der Nutzer davon 0 Exemplare.
    val selectedVariantCollectionQuantity = displayedSelectedVariantId?.let { variantId ->
        displayedVariantCollectionQuantities[variantId] ?: 0
    } ?: displayedCollectionQuantity
    val canNavigatePrevious = canSwipePrevious && !isLoading
    val canNavigateNext = canSwipeNext && !isLoading
    var showRemoveAllConfirmation by rememberSaveable(displayedCard?.id) {
        mutableStateOf(false)
    }
    var wishlistToRemoveAll by rememberSaveable(displayedCard?.id) {
        mutableStateOf<String?>(null)
    }
    var wishlistMenuExpanded by rememberSaveable(displayedCard?.id) {
        mutableStateOf(false)
    }

    when {
        error != null -> {
            CardDetailPage(
                title = displayedCard?.let { localizedDisplayName(it.name, it.englishName) }
                    ?: "Karte wird geladen".localized(),
                onBack = onBack,
                listState = listState
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErrorContent(error)
                        AppButton(onClick = onBack) {
                            Text("Zurück".localized())
                        }
                    }
                }
            }
        }

        displayedCard != null -> {
            val visibleCard = displayedCard
            val selectedVariant = displayedVariants.firstOrNull {
                it.variant.id == displayedSelectedVariantId
            } ?: displayedVariants.firstOrNull()

            var addQuantity by rememberSaveable(visibleCard.id, displayedSelectedVariantId) {
                mutableIntStateOf(1)
            }
            var removeQuantity by rememberSaveable(visibleCard.id, displayedSelectedVariantId) {
                mutableIntStateOf(1)
            }
            val totalCardCollectionQuantity = displayedVariantCollectionQuantities.values.sum()
                .takeIf { it > 0 } ?: displayedCollectionQuantity

            LaunchedEffect(selectedVariantCollectionQuantity) {
                removeQuantity = if (selectedVariantCollectionQuantity <= 0) {
                    0
                } else {
                    removeQuantity.coerceIn(1, selectedVariantCollectionQuantity)
                }
            }

            val latestOnSwipePrevious by rememberUpdatedState(onSwipePrevious)
            val latestOnSwipeNext by rememberUpdatedState(onSwipeNext)
            var swipeDirection by remember { mutableIntStateOf(1) }
            val swipeModifier = Modifier.pointerInput(
                visibleCard.id,
                displayedSetName,
                canNavigatePrevious,
                canNavigateNext
            ) {
                var horizontalDrag = 0f
                val swipeThreshold = 72.dp.toPx()

                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            horizontalDrag <= -swipeThreshold && canNavigateNext -> {
                                swipeDirection = 1
                                latestOnSwipeNext()
                            }

                            horizontalDrag >= swipeThreshold && canNavigatePrevious -> {
                                swipeDirection = -1
                                latestOnSwipePrevious()
                            }
                        }
                        horizontalDrag = 0f
                    },
                    onDragCancel = { horizontalDrag = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        horizontalDrag += dragAmount
                        change.consume()
                    }
                )
            }

            CardDetailPage(
                title = localizedDisplayName(visibleCard.name, visibleCard.englishName),
                onBack = onBack,
                listState = listState,
                contentModifier = swipeModifier
            ) {
                item {
                    AnimatedContent(
                        targetState = Triple(
                            visibleCard,
                            selectedVariant?.imageUrl,
                            selectedVariant?.variant?.finish
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        transitionSpec = {
                            if (swipeDirection >= 0) {
                                (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { -it / 4 } + fadeOut())
                            } else {
                                (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { it / 4 } + fadeOut())
                            }
                        },
                        label = "cardDetailSwipeAnimation".localized()
                    ) { (animatedCard, imageUrl, finish) ->
                        CardDetailHero {
                            HoloCard(
                                modifier = Modifier.fillMaxSize(),
                                rarity = animatedCard.rarity,
                                finish = finish,
                                enableTilt = false
                            ) {
                                if (imageUrl != null) {
                                    CardDetailAssetImage(
                                        url = imageUrl,
                                        contentDescription = animatedCard.name,
                                        modifier = Modifier.fillMaxSize(),
                                        fallbackText = "Kein Kartenbild"
                                    )
                                } else {
                                    AssetPlaceholder(
                                        modifier = Modifier.fillMaxSize(),
                                        label = "Kein Kartenbild".localized()
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    CardDetailPriceSection(
                        currentPrice = displayedCurrentPrice,
                        manualPrice = displayedPriceSettings?.manualPrice,
                        isExcludedFromValuation = displayedPriceSettings?.excludedFromValuation == true,
                        showApiPriceAvailableNotice = displayedPriceSettings?.firstApiPriceNoticePending == true,
                        isLoading = displayedIsPriceLoading,
                        onManualPriceChanged = onManualPriceChanged,
                        onIncludeInValuationChanged = onIncludeInValuationChanged,
                        onDismissApiPriceNotice = onDismissApiPriceNotice
                    )
                }

                item {
                    CardDetailSectionCard(
                        title = "Sammlung".localized(),
                        trailingText = "In Sammlung: $selectedVariantCollectionQuantity".localized()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                QuantityStepButton(
                                    icon = Icons.Default.Remove,
                                    contentDescription = "Hinzufügen-Menge verringern".localized(),
                                    enabled = addQuantity > 1 && !isAddingToCollection &&
                                        !isRemovingFromCollection && !isLoading
                                ) { step ->
                                    addQuantity = (addQuantity - step).coerceAtLeast(1)
                                }
                                Text(
                                    text = addQuantity.toString(),
                                    style = MaterialTheme.typography.titleLarge
                                )
                                QuantityStepButton(
                                    icon = Icons.Default.Add,
                                    contentDescription = "Hinzufügen-Menge erhöhen".localized(),
                                    enabled = addQuantity < 999 && !isAddingToCollection &&
                                        !isRemovingFromCollection && !isLoading
                                ) { step ->
                                    addQuantity = (addQuantity + step).coerceAtMost(999)
                                }
                            }

                            AppButton(
                                onClick = { onAddToCollection(addQuantity) },
                                enabled = !isLoading && !isAddingToCollection &&
                                    !isRemovingFromCollection && displayedSelectedVariantId != null,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isAddingToCollection) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("Hinzufügen".localized())
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                QuantityStepButton(
                                    icon = Icons.Default.Remove,
                                    contentDescription = "Entfernen-Menge verringern".localized(),
                                    enabled = removeQuantity > 1 && !isAddingToCollection &&
                                        !isRemovingFromCollection && !isLoading
                                ) { step ->
                                    removeQuantity = (removeQuantity - step).coerceAtLeast(1)
                                }
                                Text(
                                    text = removeQuantity.toString(),
                                    style = MaterialTheme.typography.titleLarge
                                )
                                QuantityStepButton(
                                    icon = Icons.Default.Add,
                                    contentDescription = "Entfernen-Menge erhöhen".localized(),
                                    enabled = removeQuantity < selectedVariantCollectionQuantity &&
                                        !isAddingToCollection && !isRemovingFromCollection && !isLoading
                                ) { step ->
                                    removeQuantity = (removeQuantity + step)
                                        .coerceAtMost(selectedVariantCollectionQuantity)
                                }
                            }

                            AppButton(
                                onClick = { onRemoveFromCollection(removeQuantity) },
                                enabled = selectedVariantCollectionQuantity > 0 &&
                                    removeQuantity in 1..selectedVariantCollectionQuantity &&
                                    !isLoading && !isAddingToCollection && !isRemovingFromCollection &&
                                    displayedSelectedVariantId != null,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isRemovingFromCollection) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("Entfernen".localized())
                                }
                            }
                        }

                        if (totalCardCollectionQuantity > 0) {
                            OutlinedButton(
                                onClick = { showRemoveAllConfirmation = true },
                                enabled = !isLoading && !isAddingToCollection && !isRemovingFromCollection,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Alle entfernen ($totalCardCollectionQuantity)".localized(),
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                item {
                    CardDetailSectionCard(title = "Wunschliste".localized()) {
                        if (wishlists.isEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Keine Wunschliste vorhanden.".localized(),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                InfoIconButton(
                                    title = "Wunschliste hinzufügen".localized(),
                                    description = "Erstelle zuerst im Bereich Profile unter Wunschlisten eine Liste. Danach kannst du diese Karte hier hinzufügen.".localized()
                                )
                            }
                        } else {
                            val selectedWishlist = wishlists.firstOrNull {
                                it.wishlistId == selectedWishlistId
                            } ?: wishlists.first()
                            Box {
                                OutlinedButton(
                                    onClick = { wishlistMenuExpanded = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = selectedWishlist.name,
                                        modifier = Modifier.weight(1f),
                                        textAlign = TextAlign.Start
                                    )
                                    Text("Ändern".localized())
                                }
                                DropdownMenu(
                                    expanded = wishlistMenuExpanded,
                                    onDismissRequest = { wishlistMenuExpanded = false }
                                ) {
                                    wishlists.forEach { wishlist ->
                                        DropdownMenuItem(
                                            text = { Text(wishlist.name) },
                                            onClick = {
                                                onSelectedWishlistChange(wishlist.wishlistId)
                                                wishlistMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                            key(selectedWishlist.wishlistId) {
                                WishlistCardManagementControls(
                                    wishlist = selectedWishlist,
                                    entries = wishlistEntries.filter {
                                        it.wishlistId == selectedWishlist.wishlistId
                                    },
                                    cardKey = "${visibleCard.id}|${displayedSetName.orEmpty()}|${displayedCardLanguage}",
                                    selectedVariantId = displayedSelectedVariantId,
                                    isUpdating = isUpdatingWishlist,
                                    isLoading = isLoading,
                                    onAdd = onAddToWishlist,
                                    onRemove = onRemoveFromWishlist,
                                    onRemoveAll = {
                                        wishlistToRemoveAll = selectedWishlist.wishlistId
                                    }
                                )
                            }
                        }
                        wishlistMessage
                            ?.takeUnless {
                                it.contains("zur Wunschliste hinzugefügt.", ignoreCase = true) ||
                                    it.contains("aus der Wunschliste entfernt.", ignoreCase = true) ||
                                    it.startsWith("Alle Varianten der Karte wurden aus der Wunschliste entfernt.", ignoreCase = true)
                            }
                            ?.let { message ->
                                Text(
                                    text = message.localized(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                    }
                }

                item {
                    CardDetailInfoCard(
                        contentKey = visibleCard.id,
                        rows = buildList {
                            add("Set" to (displayedSetName ?: "Unbekannt".localized()))
                            add("Kartensprache" to displayedCardLanguage.localized())
                            add(
                                "Preisquelle" to when {
                                    displayedIsPriceLoading -> "Wird geladen …".localized()
                                    displayedCurrentPrice != null -> {
                                        cardPriceSourceLanguage(displayedCurrentPrice.sourceCatalog)
                                            ?.let { "$it (Cardmarket)" }
                                            ?: "Unbekannt (Cardmarket)"
                                    }
                                    else -> "Nicht verfügbar".localized()
                                }
                            )
                            if (!hideCardNumber) {
                                add(
                                    "Kartennummer" to (
                                        visibleCard.number?.printed ?: visibleCard.number?.short ?: "Unbekannt".localized()
                                    )
                                )
                            }
                            add("Seltenheit" to (visibleCard.rarity ?: "Unbekannt".localized()))
                            add("Kartentyp" to (visibleCard.cardType ?: "Unbekannt".localized()))
                            add("Vorhanden" to displayedCollectionQuantity.toString())
                        }
                    )
                }

                item {
                    CardDetailVariantsHeading(displayedVariants.size)
                }

                items(
                    items = displayedVariants,
                    key = { it.variant.id }
                ) { variantItem ->
                    val variant = variantItem.variant
                    val variantQuantity =
                        displayedVariantCollectionQuantities[variant.id] ?: 0
                    CardDetailVariantRow(
                        title = "${formatVariantValue(variant.name)} ($variantQuantity)".localized(),
                        details = listOfNotNull(
                            variant.finish?.let(::formatVariantValue),
                            variant.edition?.let { "Edition: ${formatVariantValue(it)}" },
                            variant.stamp?.let { "Stempel: ${formatVariantValue(it)}" }
                        ),
                        selected = variant.id == displayedSelectedVariantId,
                        enabled = !isLoading,
                        image = { imageModifier ->
                            CardDetailAssetImage(
                                url = variantItem.imageUrl,
                                contentDescription = variant.name,
                                modifier = imageModifier,
                                fallbackText = "Kein Bild"
                            )
                        },
                        onClick = {
                            if (!isLoading) onVariantSelected(variant.id)
                        }
                    )
                }
            }
        }

        else -> {
            CardDetailPage(
                title = "Karte wird geladen".localized(),
                onBack = onBack,
                listState = listState
            ) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }

    val wishlistForRemoval = wishlists.firstOrNull { it.wishlistId == wishlistToRemoveAll }
    if (displayedCard != null && wishlistToRemoveAll != null && wishlistForRemoval != null) {
        AlertDialog(
            onDismissRequest = { wishlistToRemoveAll = null },
            title = { Text("Karte aus Wunschliste entfernen?".localized()) },
            text = {
                Text(
                    "Alle Exemplare und Druckvarianten dieser Karte werden aus der Wunschliste '${wishlistForRemoval.name}' entfernt."
                        .localized()
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        val wishlistId = wishlistToRemoveAll
                        wishlistToRemoveAll = null
                        if (wishlistId != null) onRemoveAllFromWishlist(wishlistId)
                    }
                ) {
                    Text("Alle entfernen".localized(), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { wishlistToRemoveAll = null }) {
                    Text("Abbrechen".localized())
                }
            }
        )
    }

    if (displayedCard != null && showRemoveAllConfirmation) {
        AlertDialog(
            onDismissRequest = { showRemoveAllConfirmation = false },
            title = { Text("Alle Exemplare entfernen?".localized()) },
            text = {
                Text(
                    "Damit werden alle Exemplare dieser Karte einschließlich aller Varianten aus deinem aktiven Sammlungsprofil entfernt."
                        .localized()
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        showRemoveAllConfirmation = false
                        onRemoveAllFromCollection()
                    }
                ) {
                    Text("Alle entfernen".localized(), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showRemoveAllConfirmation = false }) {
                    Text("Abbrechen".localized())
                }
            }
        )
    }
}

@Composable
private fun WishlistCardManagementControls(
    wishlist: WishlistSummary,
    entries: List<WishlistEntryEntity>,
    cardKey: String,
    selectedVariantId: String?,
    isUpdating: Boolean,
    isLoading: Boolean,
    onAdd: (String, Int) -> Unit,
    onRemove: (String, Int) -> Unit,
    onRemoveAll: () -> Unit
) {
    val selectedVariantQuantity = entries
        .firstOrNull { it.variantId == selectedVariantId }
        ?.quantity
        ?: 0
    val totalCardQuantity = entries.sumOf { it.quantity }

    var addQuantity by rememberSaveable(wishlist.wishlistId, cardKey, selectedVariantId) {
        mutableIntStateOf(1)
    }
    var removeQuantity by rememberSaveable(wishlist.wishlistId, cardKey, selectedVariantId) {
        mutableIntStateOf(if (selectedVariantQuantity > 0) 1 else 0)
    }

    LaunchedEffect(selectedVariantQuantity) {
        removeQuantity = if (selectedVariantQuantity <= 0) {
            0
        } else {
            removeQuantity.coerceIn(1, selectedVariantQuantity)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = wishlist.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
            )
            Text(
                text = "$selectedVariantQuantity gewünscht".localized(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                QuantityStepButton(
                    icon = Icons.Default.Remove,
                    contentDescription = "Hinzufügen-Menge verringern".localized(),
                    enabled = addQuantity > 1 && !isUpdating && !isLoading
                ) { step ->
                    addQuantity = (addQuantity - step).coerceAtLeast(1)
                }
                Text(text = addQuantity.toString(), style = MaterialTheme.typography.titleLarge)
                QuantityStepButton(
                    icon = Icons.Default.Add,
                    contentDescription = "Hinzufügen-Menge erhöhen".localized(),
                    enabled = addQuantity < 999 && !isUpdating && !isLoading
                ) { step ->
                    addQuantity = (addQuantity + step).coerceAtMost(999)
                }
            }
            AppButton(
                onClick = { onAdd(wishlist.wishlistId, addQuantity) },
                enabled = selectedVariantId != null && !isUpdating && !isLoading,
                modifier = Modifier.weight(1f)
            ) {
                if (isUpdating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Hinzufügen".localized())
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                QuantityStepButton(
                    icon = Icons.Default.Remove,
                    contentDescription = "Entfernen-Menge verringern".localized(),
                    enabled = removeQuantity > 1 && !isUpdating && !isLoading
                ) { step ->
                    removeQuantity = (removeQuantity - step).coerceAtLeast(1)
                }
                Text(text = removeQuantity.toString(), style = MaterialTheme.typography.titleLarge)
                QuantityStepButton(
                    icon = Icons.Default.Add,
                    contentDescription = "Entfernen-Menge erhöhen".localized(),
                    enabled = removeQuantity < selectedVariantQuantity && !isUpdating && !isLoading
                ) { step ->
                    removeQuantity = (removeQuantity + step).coerceAtMost(selectedVariantQuantity)
                }
            }
            AppButton(
                onClick = { onRemove(wishlist.wishlistId, removeQuantity) },
                enabled = selectedVariantQuantity > 0 &&
                    removeQuantity in 1..selectedVariantQuantity && !isUpdating && !isLoading,
                modifier = Modifier.weight(1f)
            ) {
                if (isUpdating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Entfernen".localized())
                }
            }
        }

        if (totalCardQuantity > 0) {
            OutlinedButton(
                onClick = onRemoveAll,
                enabled = !isUpdating && !isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Alle aus Wunschliste entfernen ($totalCardQuantity)".localized(),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun formatVariantValue(value: String): String {
    val normalized = value
        .replace('_', ' ')
        .replace('-', ' ')
        .trim()
        .lowercase(Locale.ROOT)

    return normalized.replaceFirstChar { it.uppercase(Locale.ROOT) }
}

@Composable
private fun PokemonSpeciesSearchRow(
    item: PokemonSpeciesSearchItem,
    onClick: () -> Unit
) {
    val species = item.species

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SetAssetImage(
                url = item.artworkUrl,
                contentDescription = "Artwork von ${item.displayName}".localized(),
                modifier = Modifier.size(68.dp),
                fallbackText = "Pokémon"
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = localizedDisplayName(item.displayName, item.englishName),
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = "Nr. ${species.dex.toString().padStart(4, '0')} · ".localized() +
                            "${species.totalCardCount} Karten".localized(),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun SetCard(
    item: CardCorpusSetListItem,
    onClick: () -> Unit
) {
    val set = item.set

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SetAssetImage(
                url = item.logoUrl,
                contentDescription = "Logo von ${set.name}".localized(),
                modifier = Modifier
                    .width(100.dp)
                    .height(60.dp),
                fallbackText = "Kein Logo"
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = set.name,
                    style = MaterialTheme.typography.titleMedium
                )

                if (
                    set.englishName.isNotBlank() &&
                    !set.englishName.equals(set.name, ignoreCase = true)
                ) {
                    Text(
                        text = set.englishName,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Text("Offiziell nummeriert: ${set.printedTotal ?: "?"}".localized())

                Text(
                    text = "${set.actualTotal ?: set.cardCount} Karten insgesamt".localized(),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            SetAssetImage(
                url = item.symbolUrl,
                contentDescription = "Symbol von ${set.name}".localized(),
                modifier = Modifier.size(36.dp),
                fallbackText = "—"
            )
        }
    }
}

@Composable
private fun CardGridItem(
    item: CardCorpusCardListItem,
    isOwned: Boolean,
    languageInfo: SetCardLanguageInfo?,
    ownedLanguages: List<String>,
    onClick: () -> Unit
) {
    val card = item.card
    val availableLanguages = languageInfo?.availableLanguages.orEmpty()
    var showLanguagesDialog by remember(card.id, languageInfo) {
        mutableStateOf(false)
    }
    var showOwnedLanguagesDialog by remember(card.id, ownedLanguages) {
        mutableStateOf(false)
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (isOwned) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(
            modifier = Modifier
                .padding(8.dp)
                .graphicsLayer {
                    alpha = if (isOwned) 1f else 0.5f
                },
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SetAssetImage(
                url = item.imageUrl,
                contentDescription = card.name,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f),
                fallbackText = "Kein Bild"
            )

            Text(
                text = localizedDisplayName(card.name, card.englishName),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2
            )

            Text(
                text = card.number?.printed
                    ?: card.number?.short
                    ?: "Keine Nummer".localized(),
                style = MaterialTheme.typography.bodySmall
            )

            card.rarity?.let { rarity ->
                Text(
                    text = rarity,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (availableLanguages.size > 1) {
                    AssistChip(
                        onClick = { showLanguagesDialog = true },
                        label = { Text("Mehrsprachig".localized()) }
                    )
                }

                if (ownedLanguages.isNotEmpty()) {
                    AssistChip(
                        onClick = { showOwnedLanguagesDialog = true },
                        label = { Text("Sprachen (${ownedLanguages.size})".localized()) }
                    )
                }
            }
        }
    }

    if (showOwnedLanguagesDialog) {
        AlertDialog(
            onDismissRequest = { showOwnedLanguagesDialog = false },
            title = { Text("Eigene Sprachen".localized()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ownedLanguages.forEach { language ->
                        Text("• ${language.localized()}")
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { showOwnedLanguagesDialog = false }) {
                    Text("Schließen".localized())
                }
            }
        )
    }

    if (showLanguagesDialog) {
        AlertDialog(
            onDismissRequest = { showLanguagesDialog = false },
            title = { Text("Verfügbare Sprachfassungen".localized()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    availableLanguages.forEach { language ->
                        Text("• ${language.localized()}")
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { showLanguagesDialog = false }) {
                    Text("Schließen".localized())
                }
            }
        )
    }
}

@Composable
private fun SetAssetImage(
    url: String?,
    contentDescription: String,
    modifier: Modifier,
    fallbackText: String
) {
    if (url.isNullOrBlank()) {
        AssetPlaceholder(
            modifier = modifier,
            label = fallbackText.localized()
        )
    } else {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit,
            loading = {
                AssetPlaceholder(
                    modifier = Modifier.fillMaxSize(),
                    label = "…".localized()
                )
            },
            error = {
                AssetPlaceholder(
                    modifier = Modifier.fillMaxSize(),
                    label = fallbackText.localized()
                )
            }
        )
    }
}

@Composable
private fun AssetPlaceholder(
    modifier: Modifier,
    label: String
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LoadingContent() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ErrorContent(message: String) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Daten konnten nicht geladen werden.".localized(),
            style = MaterialTheme.typography.titleMedium
        )

        Text(
            text = message.localized(),
            color = MaterialTheme.colorScheme.error
        )
    }
}
