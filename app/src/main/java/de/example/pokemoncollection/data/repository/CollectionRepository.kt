package de.example.pokemoncollection.data.local

import de.example.pokemoncollection.data.profile.ProfileRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionRepository(
    private val collectionDao: CollectionDao,
    private val profileRepository: ProfileRepository
) {

    val activeProfileId: String
        get() = profileRepository.activeProfileId.value

    fun getAllEntries(): Flow<List<CollectionEntryEntity>> =
        profileRepository.activeProfileId.flatMapLatest { profileId ->
            collectionDao.getAllEntries(profileId)
        }

    fun getEntriesForSet(setId: String): Flow<List<CollectionEntryEntity>> =
        profileRepository.activeProfileId.flatMapLatest { profileId ->
            collectionDao.getEntriesForSet(profileId, setId)
        }

    fun getEntriesForSet(catalog: String, setId: String): Flow<List<CollectionEntryEntity>> =
        profileRepository.activeProfileId.flatMapLatest { profileId ->
            collectionDao.getEntriesForSet(profileId, catalog, setId)
        }

    fun getTotalCardCount(): Flow<Int> =
        profileRepository.activeProfileId.flatMapLatest { profileId ->
            collectionDao.getTotalCardCount(profileId)
        }

    fun getUniqueCardCount(): Flow<Int> =
        profileRepository.activeProfileId.flatMapLatest { profileId ->
            collectionDao.getUniqueCardCount(profileId)
        }

    suspend fun getEntry(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ): CollectionEntryEntity? = collectionDao.getEntry(
        profileId = activeProfileId,
        catalog = catalog,
        setId = setId,
        cardId = cardId,
        variantId = variantId
    )

    suspend fun addCard(entry: CollectionEntryEntity) {
        val profileId = activeProfileId
        val scopedEntry = entry.copy(profileId = profileId)
        val existing = collectionDao.getEntry(
            profileId = profileId,
            catalog = scopedEntry.catalog,
            setId = scopedEntry.setId,
            cardId = scopedEntry.cardId,
            variantId = scopedEntry.variantId
        )

        if (existing != null) {
            collectionDao.updateQuantity(
                profileId = profileId,
                catalog = scopedEntry.catalog,
                setId = scopedEntry.setId,
                cardId = scopedEntry.cardId,
                variantId = scopedEntry.variantId,
                quantity = Math.addExact(existing.quantity, scopedEntry.quantity)
            )
        } else {
            collectionDao.upsertEntry(scopedEntry)
        }
    }

    suspend fun updateQuantity(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        quantity: Int
    ) {
        val profileId = activeProfileId
        if (quantity <= 0) {
            collectionDao.deleteEntry(profileId, catalog, setId, cardId, variantId)
        } else {
            collectionDao.updateQuantity(profileId, catalog, setId, cardId, variantId, quantity)
        }
    }

    suspend fun removeCard(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ) {
        collectionDao.deleteEntry(activeProfileId, catalog, setId, cardId, variantId)
    }

    /** Entfernt alle Varianten einer konkreten Karte aus dem aktiven Profil. */
    suspend fun removeCardVariants(
        catalog: String,
        setId: String,
        cardId: String
    ) {
        collectionDao.deleteCardEntries(
            profileId = activeProfileId,
            catalog = catalog,
            setId = setId,
            cardId = cardId
        )
    }

    suspend fun clearCollection() {
        collectionDao.clearCollection(activeProfileId)
    }

    suspend fun mergeEntries(entries: List<CollectionEntryEntity>) {
        mergeEntriesToProfile(entries, activeProfileId)
    }

    suspend fun mergeEntriesToProfile(
        entries: List<CollectionEntryEntity>,
        profileId: String
    ) {
        profileRepository.ensureProfileExists(profileId)
        collectionDao.mergeEntries(profileId, entries)
    }

    suspend fun replaceAllEntries(entries: List<CollectionEntryEntity>) {
        replaceAllEntriesInProfile(entries, activeProfileId)
    }

    suspend fun replaceAllEntriesInProfile(
        entries: List<CollectionEntryEntity>,
        profileId: String
    ) {
        profileRepository.ensureProfileExists(profileId)
        collectionDao.replaceEntries(profileId, entries)
    }
}
