package de.example.pokemoncollection.data.local

import androidx.room.withTransaction
import de.example.pokemoncollection.data.profile.WishlistTransferPackage
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class WishlistRepository(
    private val database: CollectionDatabase
) {
    private val dao = database.wishlistDao()

    val wishlists: Flow<List<WishlistSummary>> = dao.observeWishlistSummaries()

    fun observeEntries(wishlistId: String): Flow<List<WishlistEntryEntity>> =
        dao.observeEntries(wishlistId)

    fun observeCardEntries(catalog: String, setId: String, cardId: String): Flow<List<WishlistEntryEntity>> =
        dao.observeCardEntries(catalog, setId, cardId)

    suspend fun createWishlist(name: String): WishlistEntity {
        val cleanName = validateName(name)
        val now = System.currentTimeMillis()
        val wishlist = WishlistEntity(
            wishlistId = UUID.randomUUID().toString(),
            name = cleanName,
            createdAt = now,
            updatedAt = now
        )
        database.withTransaction {
            require(dao.getAllWishlists().none { it.name.equals(cleanName, ignoreCase = true) }) {
                "Eine Wunschliste mit diesem Namen existiert bereits."
            }
            dao.insertWishlist(wishlist)
        }
        return wishlist
    }

    suspend fun renameWishlist(wishlistId: String, name: String) {
        val cleanName = validateName(name)
        database.withTransaction {
            val lists = dao.getAllWishlists()
            require(lists.any { it.wishlistId == wishlistId }) { "Die Wunschliste existiert nicht mehr." }
            require(lists.none { it.wishlistId != wishlistId && it.name.equals(cleanName, ignoreCase = true) }) {
                "Eine andere Wunschliste hat bereits diesen Namen."
            }
            dao.renameWishlist(wishlistId, cleanName, System.currentTimeMillis())
        }
    }

    suspend fun deleteWishlist(wishlistId: String) {
        require(dao.getWishlist(wishlistId) != null) { "Die Wunschliste wurde nicht gefunden." }
        database.withTransaction {
            dao.clearEntries(wishlistId)
            dao.deleteWishlist(wishlistId)
        }
    }

    suspend fun addCard(entry: WishlistEntryEntity) {
        require(entry.quantity > 0) { "Die Kartenmenge muss größer als 0 sein." }
        database.withTransaction {
            require(dao.getWishlist(entry.wishlistId) != null) { "Die Wunschliste existiert nicht mehr." }
            val existing = dao.getEntry(
                entry.wishlistId, entry.catalog, entry.setId, entry.cardId, entry.variantId
            )
            if (existing == null) {
                dao.upsertEntry(entry.copy(quantity = entry.quantity.coerceAtMost(MAX_QUANTITY)))
            } else {
                dao.updateQuantity(
                    wishlistId = entry.wishlistId,
                    catalog = entry.catalog,
                    setId = entry.setId,
                    cardId = entry.cardId,
                    variantId = entry.variantId,
                    quantity = (existing.quantity.toLong() + entry.quantity.toLong())
                        .coerceAtMost(MAX_QUANTITY.toLong()).toInt()
                )
            }
            dao.touchWishlist(entry.wishlistId, System.currentTimeMillis())
        }
    }

    suspend fun updateQuantity(
        wishlistId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        quantity: Int
    ) {
        database.withTransaction {
            if (quantity <= 0) {
                dao.deleteEntry(wishlistId, catalog, setId, cardId, variantId)
            } else {
                dao.updateQuantity(
                    wishlistId, catalog, setId, cardId, variantId, quantity.coerceAtMost(MAX_QUANTITY)
                )
            }
            dao.touchWishlist(wishlistId, System.currentTimeMillis())
        }
    }

    suspend fun adjustQuantity(entry: WishlistEntryEntity, delta: Int) {
        if (delta == 0) return
        database.withTransaction {
            dao.adjustQuantity(
                wishlistId = entry.wishlistId,
                catalog = entry.catalog,
                setId = entry.setId,
                cardId = entry.cardId,
                variantId = entry.variantId,
                delta = delta
            )
            dao.deleteEntryIfEmpty(
                wishlistId = entry.wishlistId,
                catalog = entry.catalog,
                setId = entry.setId,
                cardId = entry.cardId,
                variantId = entry.variantId
            )
            dao.touchWishlist(entry.wishlistId, System.currentTimeMillis())
        }
    }

    suspend fun removeCardVariants(
        wishlistId: String,
        catalog: String,
        setId: String,
        cardId: String
    ) {
        database.withTransaction {
            dao.deleteCardVariants(wishlistId, catalog, setId, cardId)
            dao.touchWishlist(wishlistId, System.currentTimeMillis())
        }
    }

    suspend fun exportWishlist(wishlistId: String): Pair<WishlistEntity, List<WishlistEntryEntity>> =
        database.withTransaction {
            val wishlist = dao.getWishlist(wishlistId)
                ?: throw IllegalArgumentException("Die Wunschliste wurde nicht gefunden.")
            wishlist to dao.getEntries(wishlistId)
        }

    suspend fun importWishlist(transferPackage: WishlistTransferPackage): WishlistEntity {
        require(transferPackage.format == WishlistTransferPackage.FORMAT) {
            "Die Datei ist keine Wunschliste von Pkmn Scanner."
        }
        require(transferPackage.version == WishlistTransferPackage.CURRENT_VERSION) {
            "Diese Wunschlistenversion wird nicht unterstützt."
        }
        require(transferPackage.entries.size <= MAX_IMPORT_ENTRIES) {
            "Die Wunschliste enthält ungewöhnlich viele Einträge und wurde abgelehnt."
        }
        require(transferPackage.entries.all {
            it.quantity in 1..MAX_QUANTITY &&
                it.cardId.isNotBlank() && it.variantId.isNotBlank() &&
                it.setId.isNotBlank() && it.catalog.isNotBlank() &&
                it.cardName.isNotBlank() && it.variantName.isNotBlank() && it.setName.isNotBlank()
        }) { "Die Wunschliste enthält ungültige Karteneinträge." }

        val sourceName = transferPackage.wishlistName.trim().ifBlank { "Importierte Wunschliste" }
        val existingNames = dao.getAllWishlists().map { it.name.lowercase() }.toSet()
        var suffix = 1
        var name: String
        while (true) {
            val suffixText = if (suffix == 1) " (Import)" else " (Import $suffix)"
            val base = sourceName.take((MAX_NAME_LENGTH - suffixText.length).coerceAtLeast(1))
            name = base + suffixText
            if (name.lowercase() !in existingNames) break
            suffix++
        }
        val now = System.currentTimeMillis()
        val wishlist = WishlistEntity(
            wishlistId = UUID.randomUUID().toString(),
            name = name,
            createdAt = now,
            updatedAt = now
        )
        database.withTransaction {
            dao.insertWishlist(wishlist)
            dao.replaceEntries(wishlist.wishlistId, transferPackage.entries)
        }
        return wishlist
    }

    private fun validateName(name: String): String {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Bitte gib einen Namen für die Wunschliste ein." }
        require(cleanName.length <= MAX_NAME_LENGTH) { "Der Name darf höchstens 40 Zeichen lang sein." }
        return cleanName
    }

    companion object {
        private const val MAX_IMPORT_ENTRIES = 100_000
        private const val MAX_NAME_LENGTH = 40
        private const val MAX_QUANTITY = 999
    }
}
