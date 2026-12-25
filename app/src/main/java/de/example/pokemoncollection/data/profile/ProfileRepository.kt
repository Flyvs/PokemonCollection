package de.example.pokemoncollection.data.profile

import android.content.Context
import androidx.room.withTransaction
import de.example.pokemoncollection.data.local.CollectionDatabase
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.data.local.ProfileEntity
import de.example.pokemoncollection.data.local.ProfileSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class ProfileRepository(
    context: Context,
    private val database: CollectionDatabase
) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    private val profileDao = database.profileDao()
    private val collectionDao = database.collectionDao()

    private val _activeProfileId = MutableStateFlow(
        preferences.getString(KEY_ACTIVE_PROFILE_ID, ProfileEntity.DEFAULT_PROFILE_ID)
            ?: ProfileEntity.DEFAULT_PROFILE_ID
    )
    val activeProfileId = _activeProfileId.asStateFlow()

    val profiles: Flow<List<ProfileSummary>> = profileDao.observeProfileSummaries()

    suspend fun initialize() {
        val existing = profileDao.getAllProfiles()
        if (existing.isEmpty()) {
            profileDao.insertProfile(
                ProfileEntity(
                    profileId = ProfileEntity.DEFAULT_PROFILE_ID,
                    name = ProfileEntity.DEFAULT_PROFILE_NAME
                )
            )
        }

        val profilesNow = profileDao.getAllProfiles()
        if (profilesNow.none { it.profileId == _activeProfileId.value }) {
            setActiveProfile(profilesNow.first().profileId)
        }
    }

    suspend fun createProfile(name: String): ProfileEntity {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Bitte gib einen Profilnamen ein." }
        require(cleanName.length <= 40) { "Der Profilname darf höchstens 40 Zeichen lang sein." }

        val existingNames = profileDao.getAllProfiles().map { it.name }
        require(existingNames.none { it.equals(cleanName, ignoreCase = true) }) {
            "Ein Profil mit diesem Namen existiert bereits."
        }

        val now = System.currentTimeMillis()
        val profile = ProfileEntity(
            profileId = UUID.randomUUID().toString(),
            name = cleanName,
            createdAt = now,
            updatedAt = now
        )
        profileDao.insertProfile(profile)
        return profile
    }

    suspend fun renameProfile(profileId: String, name: String) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Bitte gib einen Profilnamen ein." }
        require(cleanName.length <= 40) { "Der Profilname darf höchstens 40 Zeichen lang sein." }

        val profilesNow = profileDao.getAllProfiles()
        require(profilesNow.any { it.profileId == profileId }) {
            "Das Profil existiert nicht mehr."
        }
        require(profilesNow.none {
            it.profileId != profileId && it.name.equals(cleanName, ignoreCase = true)
        }) {
            "Ein anderes Profil hat bereits diesen Namen."
        }

        profileDao.renameProfile(
            profileId = profileId,
            name = cleanName,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun setActiveProfile(profileId: String) {
        require(profileDao.getProfile(profileId) != null) {
            "Das ausgewählte Profil existiert nicht mehr."
        }
        preferences.edit().putString(KEY_ACTIVE_PROFILE_ID, profileId).apply()
        _activeProfileId.value = profileId
    }

    suspend fun deleteProfile(profileId: String) {
        val existing = profileDao.getAllProfiles()
        require(existing.size > 1) { "Das letzte Profil kann nicht gelöscht werden." }
        require(existing.any { it.profileId == profileId }) { "Das Profil wurde nicht gefunden." }

        val replacement = if (_activeProfileId.value == profileId) {
            existing.first { it.profileId != profileId }
        } else {
            null
        }

        database.withTransaction {
            collectionDao.clearCollection(profileId)
            profileDao.deleteProfile(profileId)
        }

        replacement?.let { setActiveProfile(it.profileId) }
    }

    suspend fun ensureProfileExists(profileId: String) {
        require(profileDao.getProfile(profileId) != null) {
            "Das Profil, zu dem die Warteschlange gehört, wurde inzwischen gelöscht."
        }
    }

    suspend fun exportProfile(profileId: String): ProfileTransferPackage {
        val profile = profileDao.getProfile(profileId)
            ?: throw IllegalArgumentException("Das Profil wurde nicht gefunden.")

        val entries = collectionDao.getEntriesForProfile(profileId)
        return ProfileTransferPackage(
            profileName = profile.name,
            entries = entries
        )
    }

    suspend fun importProfile(transferPackage: ProfileTransferPackage): ProfileEntity {
        require(transferPackage.format == ProfileTransferPackage.FORMAT) {
            "Die Datei ist kein Profil von Pkmn Scanner."
        }
        require(transferPackage.version == ProfileTransferPackage.CURRENT_VERSION) {
            "Diese Profilversion wird nicht unterstützt."
        }
        require(transferPackage.entries.size <= MAX_IMPORT_ENTRIES) {
            "Das Profil enthält ungewöhnlich viele Einträge und wurde abgelehnt."
        }
        require(transferPackage.entries.all { it.quantity > 0 && it.cardId.isNotBlank() }) {
            "Das Profil enthält ungültige Karteneinträge."
        }

        val name = createUniqueImportedName(transferPackage.profileName)
        val now = System.currentTimeMillis()
        val profile = ProfileEntity(
            profileId = UUID.randomUUID().toString(),
            name = name,
            createdAt = now,
            updatedAt = now
        )

        database.withTransaction {
            profileDao.insertProfile(profile)
            collectionDao.replaceEntries(
                profileId = profile.profileId,
                entries = transferPackage.entries.map { entry ->
                    entry.copy(profileId = profile.profileId)
                }
            )
        }

        return profile
    }

    private suspend fun createUniqueImportedName(sourceName: String): String {
        val base = sourceName.trim().ifBlank { "Importiertes Profil" }.take(32)
        val existingNames = profileDao.getAllProfiles().map { it.name.lowercase() }.toSet()

        val firstCandidate = "$base (Import)"
        if (firstCandidate.lowercase() !in existingNames) return firstCandidate

        var suffix = 2
        while (true) {
            val candidate = "$base (Import $suffix)"
            if (candidate.lowercase() !in existingNames) return candidate
            suffix++
        }
    }

    companion object {
        private const val PREFERENCES_NAME = "profile_preferences"
        private const val KEY_ACTIVE_PROFILE_ID = "active_profile_id"
        private const val MAX_IMPORT_ENTRIES = 100_000
    }
}
