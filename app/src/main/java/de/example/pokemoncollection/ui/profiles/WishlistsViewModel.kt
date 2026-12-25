package de.example.pokemoncollection.ui.profiles

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.example.pokemoncollection.PokemonCollectionApplication
import de.example.pokemoncollection.data.local.WishlistEntryEntity
import de.example.pokemoncollection.data.local.WishlistSummary
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.price.CardPriceEntity
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity
import de.example.pokemoncollection.data.repository.CardCorpusRepository
import de.example.pokemoncollection.ui.common.AppFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class WishlistsUiState(
    val wishlists: List<WishlistSummary> = emptyList(),
    val isLoading: Boolean = true,
    val message: String? = null,
    val messageIsError: Boolean = false
)

data class WishlistSetAssets(
    val logoUrl: String? = null,
    val symbolUrl: String? = null,
    val releaseYear: Int? = null,
    val setNumber: String? = null
)

data class WishlistEntryPrice(
    val unitPrice: Double? = null,
    val excludedFromValuation: Boolean = false
)

data class WishlistDisplayData(
    val setAssets: Map<String, WishlistSetAssets> = emptyMap(),
    val entryPrices: Map<String, WishlistEntryPrice> = emptyMap(),
    val estimatedTotalCost: Double? = null,
    val pricedEntryCount: Int = 0,
    val eligibleEntryCount: Int = 0,
    val excludedEntryCount: Int = 0
)

fun wishlistSetKey(catalog: String, setId: String): String = "$catalog::$setId"

fun wishlistEntryPriceKey(entry: WishlistEntryEntity): String =
    "${entry.catalog}\u0000${entry.setId}\u0000${entry.cardId}\u0000${entry.variantId}"

private val WISHLIST_RELEASE_YEAR_PATTERN = Regex("""(?<!\d)(?:19|20)\d{2}(?!\d)""")

class WishlistsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PokemonCollectionApplication
    private val repository = app.wishlistRepository
    private val priceDao = app.database.cardPriceDao()
    private val cardCorpusRepository = CardCorpusRepository()
    private val setAssetsMutex = Mutex()
    private val setAssetsCache = mutableMapOf<String, WishlistSetAssets>()
    private val _operationMessage = MutableStateFlow<Pair<String?, Boolean>>(null to false)

    val uiState: StateFlow<WishlistsUiState> = combine(
        repository.wishlists,
        _operationMessage
    ) { lists, message ->
        WishlistsUiState(
            wishlists = lists,
            isLoading = false,
            message = message.first,
            messageIsError = message.second
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        WishlistsUiState()
    )

    fun observeEntries(wishlistId: String): Flow<List<WishlistEntryEntity>> =
        repository.observeEntries(wishlistId)

    /** Liefert Setbilder, Erscheinungsjahre und dieselbe Preisbewertung wie "Meine Sammlung". */
    fun observeDisplayData(entries: List<WishlistEntryEntity>): Flow<WishlistDisplayData> = flow {
        val assetsFlow = flow {
            emit(emptyMap<String, WishlistSetAssets>())
            emit(loadSetAssets(entries))
        }
        val pricingFlow = combine(
            priceDao.observeCurrentPrices(),
            priceDao.observePriceSettings()
        ) { currentPrices, priceSettings ->
            buildWishlistDisplayData(entries, currentPrices, priceSettings)
        }

        // Lokale Preisdaten werden sofort angezeigt; Setbilder und Jahr dürfen parallel laden.
        emitAll(
            combine(assetsFlow, pricingFlow) { assets, pricing ->
                pricing.copy(setAssets = assets)
            }
        )
    }

    private suspend fun loadSetAssets(
        entries: List<WishlistEntryEntity>
    ): Map<String, WishlistSetAssets> = setAssetsMutex.withLock {
        val setKeys = entries
            .map { it.catalog to it.setId }
            .distinct()
            .sortedWith(compareBy({ it.first }, { it.second }))
        val missingKeys = setKeys.filter { (catalog, setId) ->
            wishlistSetKey(catalog, setId) !in setAssetsCache
        }

        if (missingKeys.isNotEmpty()) {
            val index = try {
                cardCorpusRepository.getIndex()
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                null
            }

            val setsByCatalog = mutableMapOf<String, List<de.example.pokemoncollection.data.model.CardCorpusSet>>()
            missingKeys.map { it.first }.distinct().forEach { catalogId ->
                val catalog = CardCorpusCatalog.entries.firstOrNull { it.id == catalogId }
                    ?: return@forEach
                try {
                    setsByCatalog[catalogId] = cardCorpusRepository.getSets(catalog)
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    // Wunschlisten bleiben auch ohne erreichbare Set-Metadaten nutzbar.
                }
            }

            missingKeys.forEach { (catalogId, setId) ->
                val set = setsByCatalog[catalogId]?.firstOrNull { it.id == setId }
                    ?: return@forEach
                setAssetsCache[wishlistSetKey(catalogId, setId)] = WishlistSetAssets(
                    logoUrl = if (index != null) {
                        set.logo?.let { cardCorpusRepository.getImageUrl(it, index) }
                    } else null,
                    symbolUrl = if (index != null) {
                        set.symbol?.let { cardCorpusRepository.getImageUrl(it, index) }
                    } else null,
                    releaseYear = set.released?.date?.let { date ->
                        WISHLIST_RELEASE_YEAR_PATTERN.find(date)?.value?.toIntOrNull()
                    },
                    setNumber = set.printedCode?.takeIf { it.isNotBlank() }
                        ?: set.code?.takeIf { it.isNotBlank() }
                )
            }
        }

        setKeys.associate { (catalog, setId) ->
            val key = wishlistSetKey(catalog, setId)
            key to (setAssetsCache[key] ?: WishlistSetAssets())
        }
    }

    private fun buildWishlistDisplayData(
        entries: List<WishlistEntryEntity>,
        currentPrices: List<CardPriceEntity>,
        priceSettings: List<CardPriceSettingsEntity>
    ): WishlistDisplayData {
        val priceMap = currentPrices.associateBy {
            "${it.setId}\u0000${it.cardId}\u0000${it.variantId}"
        }
        val settingsMap = priceSettings.associateBy {
            "${it.catalog}\u0000${it.setId}\u0000${it.cardId}\u0000${it.variantId}"
        }
        val entryPrices = entries.associate { entry ->
            val settingsKey = wishlistEntryPriceKey(entry)
            val settings = settingsMap[settingsKey]
            val price = settings?.manualPrice ?: priceMap[
                "${entry.setId}\u0000${entry.cardId}\u0000${entry.variantId}"
            ]?.price
            settingsKey to WishlistEntryPrice(
                unitPrice = price,
                excludedFromValuation = settings?.excludedFromValuation == true
            )
        }
        val pricedValues = entries.mapNotNull { entry ->
            val price = entryPrices[wishlistEntryPriceKey(entry)] ?: return@mapNotNull null
            if (price.excludedFromValuation) null else price.unitPrice?.times(entry.quantity)
        }
        val excludedCount = entries.count {
            entryPrices[wishlistEntryPriceKey(it)]?.excludedFromValuation == true
        }
        val eligibleCount = entries.size - excludedCount

        return WishlistDisplayData(
            entryPrices = entryPrices,
            estimatedTotalCost = pricedValues.takeIf { it.isNotEmpty() }?.sum(),
            pricedEntryCount = entries.count { entry ->
                val price = entryPrices[wishlistEntryPriceKey(entry)]
                price?.excludedFromValuation != true && price?.unitPrice != null
            },
            eligibleEntryCount = eligibleCount,
            excludedEntryCount = excludedCount
        )
    }

    fun createWishlist(name: String) = runOperation("Wunschliste erstellt.") {
        repository.createWishlist(name)
        Unit
    }

    fun renameWishlist(wishlistId: String, name: String) = runOperation("Wunschliste umbenannt.") {
        repository.renameWishlist(wishlistId, name)
    }

    fun deleteWishlist(wishlistId: String) = runOperation("Wunschliste gelöscht.") {
        repository.deleteWishlist(wishlistId)
    }

    fun updateQuantity(entry: WishlistEntryEntity, quantity: Int) = runOperation(null) {
        repository.updateQuantity(
            wishlistId = entry.wishlistId,
            catalog = entry.catalog,
            setId = entry.setId,
            cardId = entry.cardId,
            variantId = entry.variantId,
            quantity = quantity
        )
    }

    fun adjustQuantity(entry: WishlistEntryEntity, delta: Int) = runOperation(null) {
        repository.adjustQuantity(entry, delta)
    }

    fun removeCardVariants(entry: WishlistEntryEntity) = runOperation("Karte aus der Wunschliste entfernt.") {
        repository.removeCardVariants(entry.wishlistId, entry.catalog, entry.setId, entry.cardId)
    }

    private fun runOperation(
        successMessage: String?,
        operation: suspend () -> Unit
    ) {
        viewModelScope.launch {
            try {
                operation()
                _operationMessage.value = null to false
                if (successMessage != null) AppFeedback.showSuccess()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _operationMessage.value =
                    (exception.localizedMessage ?: "Die Wunschlistenaktion ist fehlgeschlagen.") to true
            }
        }
    }
}
