package de.example.pokemoncollection.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface WishlistDao {
    @Query("""
        SELECT wishlists.wishlistId AS wishlistId,
               wishlists.name AS name,
               wishlists.createdAt AS createdAt,
               wishlists.updatedAt AS updatedAt,
               COALESCE(SUM(wishlist_entries.quantity), 0) AS totalCardCount,
               COUNT(wishlist_entries.cardId) AS uniqueCardCount
        FROM wishlists
        LEFT JOIN wishlist_entries ON wishlist_entries.wishlistId = wishlists.wishlistId
        GROUP BY wishlists.wishlistId
        ORDER BY wishlists.createdAt ASC
    """)
    fun observeWishlistSummaries(): Flow<List<WishlistSummary>>

    @Query("SELECT * FROM wishlists ORDER BY createdAt ASC")
    suspend fun getAllWishlists(): List<WishlistEntity>

    @Query("SELECT * FROM wishlists WHERE wishlistId = :wishlistId LIMIT 1")
    suspend fun getWishlist(wishlistId: String): WishlistEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWishlist(wishlist: WishlistEntity)

    @Upsert
    suspend fun upsertWishlist(wishlist: WishlistEntity)

    @Query("DELETE FROM wishlists")
    suspend fun deleteAllWishlists()

    @Query("DELETE FROM wishlist_entries")
    suspend fun deleteAllEntries()

    @Query("UPDATE wishlists SET name = :name, updatedAt = :updatedAt WHERE wishlistId = :wishlistId")
    suspend fun renameWishlist(wishlistId: String, name: String, updatedAt: Long)

    @Query("DELETE FROM wishlist_entries WHERE wishlistId = :wishlistId")
    suspend fun clearEntries(wishlistId: String)

    @Query("DELETE FROM wishlists WHERE wishlistId = :wishlistId")
    suspend fun deleteWishlist(wishlistId: String)

    @Query("SELECT * FROM wishlist_entries WHERE wishlistId = :wishlistId ORDER BY cardName COLLATE NOCASE ASC, cardNumber ASC")
    fun observeEntries(wishlistId: String): Flow<List<WishlistEntryEntity>>

    @Query("""
        SELECT * FROM wishlist_entries
        WHERE catalog = :catalog AND setId = :setId AND cardId = :cardId
        ORDER BY wishlistId ASC, variantName COLLATE NOCASE ASC
    """)
    fun observeCardEntries(
        catalog: String,
        setId: String,
        cardId: String
    ): Flow<List<WishlistEntryEntity>>

    @Query("SELECT * FROM wishlist_entries WHERE wishlistId = :wishlistId ORDER BY cardName COLLATE NOCASE ASC, cardNumber ASC")
    suspend fun getEntries(wishlistId: String): List<WishlistEntryEntity>

    @Query("""
        SELECT * FROM wishlist_entries
        WHERE wishlistId = :wishlistId AND catalog = :catalog AND setId = :setId
          AND cardId = :cardId AND variantId = :variantId
        LIMIT 1
    """)
    suspend fun getEntry(
        wishlistId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ): WishlistEntryEntity?

    @Upsert
    suspend fun upsertEntry(entry: WishlistEntryEntity)

    @Upsert
    suspend fun upsertEntries(entries: List<WishlistEntryEntity>)

    @Query("""
        UPDATE wishlist_entries SET quantity = :quantity
        WHERE wishlistId = :wishlistId AND catalog = :catalog AND setId = :setId
          AND cardId = :cardId AND variantId = :variantId
    """)
    suspend fun updateQuantity(
        wishlistId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        quantity: Int
    )

    @Query("""
        DELETE FROM wishlist_entries
        WHERE wishlistId = :wishlistId AND catalog = :catalog AND setId = :setId
          AND cardId = :cardId AND variantId = :variantId
    """)
    suspend fun deleteEntry(
        wishlistId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    )

    @Query("""
        DELETE FROM wishlist_entries
        WHERE wishlistId = :wishlistId AND catalog = :catalog AND setId = :setId AND cardId = :cardId
    """)
    suspend fun deleteCardVariants(wishlistId: String, catalog: String, setId: String, cardId: String)

    @Query("""
        UPDATE wishlist_entries
        SET quantity = CASE
            WHEN quantity + :delta > 999 THEN 999
            WHEN quantity + :delta < 0 THEN 0
            ELSE quantity + :delta
        END
        WHERE wishlistId = :wishlistId AND catalog = :catalog AND setId = :setId
          AND cardId = :cardId AND variantId = :variantId
    """)
    suspend fun adjustQuantity(
        wishlistId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        delta: Int
    )

    @Query("""
        DELETE FROM wishlist_entries
        WHERE wishlistId = :wishlistId AND catalog = :catalog AND setId = :setId
          AND cardId = :cardId AND variantId = :variantId AND quantity <= 0
    """)
    suspend fun deleteEntryIfEmpty(
        wishlistId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    )

    @Query("UPDATE wishlists SET updatedAt = :updatedAt WHERE wishlistId = :wishlistId")
    suspend fun touchWishlist(wishlistId: String, updatedAt: Long)

    @Transaction
    suspend fun replaceEntries(wishlistId: String, entries: List<WishlistEntryEntity>) {
        clearEntries(wishlistId)
        entries.forEach { upsertEntry(it.copy(wishlistId = wishlistId)) }
    }
}
