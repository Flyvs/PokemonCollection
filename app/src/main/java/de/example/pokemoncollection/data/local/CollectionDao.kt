package de.example.pokemoncollection.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {

    @Query(
        "SELECT * FROM collection_entries WHERE profileId = :profileId ORDER BY cardName ASC"
    )
    fun getAllEntries(profileId: String): Flow<List<CollectionEntryEntity>>

    @Query(
        "SELECT * FROM collection_entries WHERE profileId = :profileId AND setId = :setId ORDER BY cardName ASC"
    )
    fun getEntriesForSet(profileId: String, setId: String): Flow<List<CollectionEntryEntity>>

    @Query(
        """
        SELECT * FROM collection_entries
        WHERE profileId = :profileId
          AND catalog = :catalog
          AND setId = :setId
        ORDER BY cardName ASC
        """
    )
    fun getEntriesForSet(
        profileId: String,
        catalog: String,
        setId: String
    ): Flow<List<CollectionEntryEntity>>

    @Query("SELECT COALESCE(SUM(quantity), 0) FROM collection_entries WHERE profileId = :profileId")
    fun getTotalCardCount(profileId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM collection_entries WHERE profileId = :profileId")
    fun getUniqueCardCount(profileId: String): Flow<Int>

    @Query(
        """
        SELECT * FROM collection_entries
        WHERE profileId = :profileId
          AND catalog = :catalog
          AND setId = :setId
          AND cardId = :cardId
          AND variantId = :variantId
        LIMIT 1
        """
    )
    suspend fun getEntry(
        profileId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ): CollectionEntryEntity?

    @Query("SELECT * FROM collection_entries WHERE profileId = :profileId ORDER BY cardName ASC")
    suspend fun getEntriesForProfile(profileId: String): List<CollectionEntryEntity>

    @Upsert
    suspend fun upsertEntry(entry: CollectionEntryEntity)

    @Upsert
    suspend fun upsertEntries(entries: List<CollectionEntryEntity>)

    @Query(
        """
        UPDATE collection_entries
        SET quantity = :quantity
        WHERE profileId = :profileId
          AND catalog = :catalog
          AND setId = :setId
          AND cardId = :cardId
          AND variantId = :variantId
        """
    )
    suspend fun updateQuantity(
        profileId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        quantity: Int
    )

    @Query(
        """
        DELETE FROM collection_entries
        WHERE profileId = :profileId
          AND catalog = :catalog
          AND setId = :setId
          AND cardId = :cardId
          AND variantId = :variantId
        """
    )
    suspend fun deleteEntry(
        profileId: String,
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    )

    @Query(
        """
        DELETE FROM collection_entries
        WHERE profileId = :profileId
          AND catalog = :catalog
          AND setId = :setId
          AND cardId = :cardId
        """
    )
    suspend fun deleteCardEntries(
        profileId: String,
        catalog: String,
        setId: String,
        cardId: String
    )

    @Query("DELETE FROM collection_entries WHERE profileId = :profileId")
    suspend fun clearCollection(profileId: String)

    @Query("DELETE FROM collection_entries")
    suspend fun clearAllCollections()

    @Transaction
    suspend fun mergeEntries(profileId: String, entries: List<CollectionEntryEntity>) {
        entries.forEach { incomingEntry ->
            val incoming = incomingEntry.copy(profileId = profileId)
            val existing = getEntry(
                profileId = profileId,
                catalog = incoming.catalog,
                setId = incoming.setId,
                cardId = incoming.cardId,
                variantId = incoming.variantId
            )

            if (existing != null) {
                val newQuantity = Math.addExact(existing.quantity, incoming.quantity)
                updateQuantity(
                    profileId = profileId,
                    catalog = incoming.catalog,
                    setId = incoming.setId,
                    cardId = incoming.cardId,
                    variantId = incoming.variantId,
                    quantity = newQuantity
                )
            } else {
                upsertEntry(incoming)
            }
        }
    }

    @Transaction
    suspend fun mergeSnapshotEntries(profileId: String, entries: List<CollectionEntryEntity>) {
        entries.forEach { incomingEntry ->
            val incoming = incomingEntry.copy(profileId = profileId)
            val existing = getEntry(
                profileId = profileId,
                catalog = incoming.catalog,
                setId = incoming.setId,
                cardId = incoming.cardId,
                variantId = incoming.variantId
            )

            if (existing == null) {
                upsertEntry(incoming)
            } else if (incoming.quantity > existing.quantity) {
                updateQuantity(
                    profileId = profileId,
                    catalog = incoming.catalog,
                    setId = incoming.setId,
                    cardId = incoming.cardId,
                    variantId = incoming.variantId,
                    quantity = incoming.quantity
                )
            }
        }
    }

    @Transaction
    suspend fun replaceEntries(profileId: String, entries: List<CollectionEntryEntity>) {
        clearCollection(profileId)
        upsertEntries(entries.map { it.copy(profileId = profileId) })
    }
}
