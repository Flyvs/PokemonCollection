package de.example.pokemoncollection.ui.backup

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.example.pokemoncollection.PokemonCollectionApplication
import de.example.pokemoncollection.data.backup.AutoBackupSettings
import de.example.pokemoncollection.data.backup.BackupImportMode
import de.example.pokemoncollection.data.backup.BackupPreview
import de.example.pokemoncollection.data.backup.BackupResult
import de.example.pokemoncollection.data.backup.BackupService
import de.example.pokemoncollection.data.price.CardPriceDao
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity
import de.example.pokemoncollection.ui.common.AppFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BackupUiState(
    val isBusy: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
    val preview: BackupPreview? = null,
    val importMode: BackupImportMode = BackupImportMode.MERGE,
    val autoBackupSettings: AutoBackupSettings = AutoBackupSettings()
)

class BackupViewModel(application: Application) :
    AndroidViewModel(application) {

    private val pokemonApplication =
        application as PokemonCollectionApplication

    private val collectionRepository =
        pokemonApplication.collectionRepository

    private val backupService = BackupService()
    private val autoBackupPreferences = pokemonApplication.autoBackupPreferences

    private val _uiState = MutableStateFlow(
        BackupUiState(autoBackupSettings = autoBackupPreferences.settings.value)
    )
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            autoBackupPreferences.settings.collect { settings ->
                _uiState.update { it.copy(autoBackupSettings = settings) }
            }
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        if (enabled && autoBackupPreferences.settings.value.directoryUri.isNullOrBlank()) {
            showError("Wähle zuerst einen Backup-Ordner.")
            return
        }

        autoBackupPreferences.setEnabled(enabled)
    }

    fun setAutoBackupInterval(minutes: Int) {
        autoBackupPreferences.setIntervalMinutes(minutes)
    }

    fun setAutoBackupMaxCount(maxBackups: Int) {
        autoBackupPreferences.setMaxBackups(maxBackups)
    }

    fun setBackupDirectory(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val application = getApplication<Application>()
                val directory = DocumentFile.fromTreeUri(application, uri)
                    ?: throw IllegalArgumentException("Der ausgewählte Ordner ist nicht verfügbar.")

                val permissionFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                application.contentResolver.takePersistableUriPermission(
                    uri,
                    permissionFlags
                )

                if (!directory.isDirectory || !directory.canWrite()) {
                    throw IllegalArgumentException("Der ausgewählte Ordner ist nicht beschreibbar.")
                }

                val previousUri = autoBackupPreferences.settings.value.directoryUri
                autoBackupPreferences.setDirectory(
                    uri = uri.toString(),
                    name = directory.name ?: "Ausgewählter Ordner"
                )

                if (!previousUri.isNullOrBlank() && previousUri != uri.toString()) {
                    releaseDirectoryPermission(Uri.parse(previousUri))
                }

                _uiState.update { it.copy(message = null, messageIsError = false) }
                AppFeedback.showSuccess()
            } catch (exception: Exception) {
                showError(
                    exception.message ?: "Der Backup-Speicherort konnte nicht gespeichert werden."
                )
            }
        }
    }

    fun clearBackupDirectory() {
        val previousUri = autoBackupPreferences.settings.value.directoryUri
        autoBackupPreferences.setDirectory(uri = null, name = null)
        if (!previousUri.isNullOrBlank()) {
            releaseDirectoryPermission(Uri.parse(previousUri))
        }
        _uiState.update { it.copy(message = null, messageIsError = false) }
        AppFeedback.showSuccess()
    }

    private fun releaseDirectoryPermission(uri: Uri) {
        val permissionFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            getApplication<Application>().contentResolver.releasePersistableUriPermission(
                uri,
                permissionFlags
            )
        } catch (_: SecurityException) {
            // The grant may already have been revoked by Android or the user.
        }
    }

    fun exportBackup(uri: Uri) {
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    message = null,
                    messageIsError = false
                )
            }

            try {
                val result = withContext(Dispatchers.IO) {
                    val priceSettings = pokemonApplication.database.cardPriceDao()
                        .observePriceSettings().first()

                    val outputStream =
                        pokemonApplication.contentResolver.openOutputStream(uri)
                            ?: throw IllegalStateException(
                                "Die Backup-Datei konnte nicht geöffnet werden."
                            )

                    backupService.exportBackup(
                        outputStream = outputStream,
                        database = pokemonApplication.database,
                        activeProfileId = collectionRepository.activeProfileId,
                        priceSettings = priceSettings
                    )
                }

                when (result) {
                    is BackupResult.ExportSuccess -> {
                        _uiState.update {
                            it.copy(isBusy = false, message = null, messageIsError = false)
                        }
                        AppFeedback.showSuccess()
                    }

                    is BackupResult.Failure -> {
                        showError(result.message)
                    }

                    is BackupResult.PreviewReady -> {
                        showError("Unerwartetes Ergebnis beim Erstellen des Backups.")
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                showError(
                    exception.message ?: "Das Backup konnte nicht erstellt werden."
                )
            }
        }
    }

    fun inspectBackup(uri: Uri) {
        if (_uiState.value.isBusy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    message = null,
                    messageIsError = false,
                    preview = null
                )
            }

            try {
                val result = withContext(Dispatchers.IO) {
                    val inputStream =
                        pokemonApplication.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException(
                                "Die Backup-Datei konnte nicht geöffnet werden."
                            )

                    backupService.inspectBackup(inputStream)
                }

                when (result) {
                    is BackupResult.PreviewReady -> {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                preview = result.preview,
                                importMode = BackupImportMode.MERGE,
                                message = null
                            )
                        }
                    }

                    is BackupResult.Failure -> {
                        showError(result.message)
                    }

                    is BackupResult.ExportSuccess -> {
                        showError("Unerwartetes Ergebnis beim Prüfen des Backups.")
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                showError(
                    exception.message ?: "Das Backup konnte nicht gelesen werden."
                )
            }
        }
    }

    fun setImportMode(mode: BackupImportMode) {
        if (_uiState.value.isBusy) return

        _uiState.update {
            it.copy(importMode = mode)
        }
    }

    fun importBackup() {
        val currentState = _uiState.value
        val preview = currentState.preview ?: return

        if (currentState.isBusy) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    message = null,
                    messageIsError = false
                )
            }

            try {
                val importedPriceSettings = preview.settings.cardPriceSettings?.map {
                    it.toEntity()
                }

                when (currentState.importMode) {
                    BackupImportMode.MERGE -> {
                        mergeBackup(preview, importedPriceSettings)
                    }

                    BackupImportMode.RESTORE -> {
                        restoreBackup(preview, importedPriceSettings)
                    }
                }

                _uiState.update {
                    it.copy(isBusy = false, preview = null, message = null, messageIsError = false)
                }
                AppFeedback.showSuccess()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                showError(
                    exception.message ?: "Der Import ist fehlgeschlagen."
                )
            }
        }
    }

    fun clearPreview() {
        if (_uiState.value.isBusy) return

        _uiState.update {
            it.copy(
                preview = null,
                message = null,
                messageIsError = false
            )
        }
    }

    fun clearMessage() {
        _uiState.update {
            it.copy(
                message = null,
                messageIsError = false
            )
        }
    }

    private fun showError(message: String) {
        _uiState.update {
            it.copy(
                isBusy = false,
                message = message,
                messageIsError = true
            )
        }
    }

    private suspend fun mergeBackup(
        preview: BackupPreview,
        importedPriceSettings: List<CardPriceSettingsEntity>?
    ) {
        val database = pokemonApplication.database
        val profileDao = database.profileDao()
        val collectionDao = database.collectionDao()
        val wishlistDao = database.wishlistDao()
        val priceDao = database.cardPriceDao()
        val isLegacyBackup = preview.collection.profiles == null
        val profiles = if (isLegacyBackup) {
            preview.profiles.map { it.copy(profileId = collectionRepository.activeProfileId) }
        } else {
            preview.profiles
        }

        database.withTransaction {
            val existingProfiles = profileDao.getAllProfiles().toMutableList()
            profiles.forEach { incoming ->
                val existing = existingProfiles.firstOrNull {
                    it.profileId == incoming.profileId
                } ?: existingProfiles.firstOrNull {
                    it.name.equals(incoming.name, ignoreCase = true)
                }
                val destinationId = if (existing == null) {
                    val imported = incoming.toEntity()
                    profileDao.insertProfile(imported)
                    existingProfiles += imported
                    imported.profileId
                } else {
                    val nameIsAvailable = existingProfiles.none {
                        it.profileId != existing.profileId &&
                            it.name.equals(incoming.name, ignoreCase = true)
                    }
                    if (
                        !isLegacyBackup &&
                        nameIsAvailable &&
                        existing.name != incoming.name &&
                        existing.profileId == incoming.profileId
                    ) {
                        profileDao.renameProfile(
                            incoming.profileId,
                            incoming.name,
                            incoming.updatedAt
                        )
                        existingProfiles[existingProfiles.indexOf(existing)] =
                            existing.copy(name = incoming.name, updatedAt = incoming.updatedAt)
                    }
                    existing.profileId
                }
                collectionDao.mergeSnapshotEntries(
                    destinationId,
                    incoming.entries.map { it.toEntity() }
                )
            }

            val existingWishlists = wishlistDao.getAllWishlists().toMutableList()
            preview.wishlists.wishlists.forEach { incoming ->
                val existing = existingWishlists.firstOrNull {
                    it.wishlistId == incoming.wishlistId
                } ?: existingWishlists.firstOrNull {
                    it.name.equals(incoming.name, ignoreCase = true)
                }
                val destination = if (existing == null) {
                    incoming.toEntity().also {
                        wishlistDao.insertWishlist(it)
                        existingWishlists += it
                    }
                } else {
                    existing
                }
                incoming.entries.forEach { entry ->
                    val imported = entry.toEntity(destination.wishlistId)
                    val stored = wishlistDao.getEntry(
                        wishlistId = destination.wishlistId,
                        catalog = imported.catalog,
                        setId = imported.setId,
                        cardId = imported.cardId,
                        variantId = imported.variantId
                    )
                    wishlistDao.upsertEntry(
                        if (stored == null) imported
                        else imported.copy(
                            quantity = maxOf(stored.quantity, imported.quantity)
                        )
                    )
                }
            }

            applyPriceSettings(priceDao, importedPriceSettings)
        }
    }

    private suspend fun restoreBackup(
        preview: BackupPreview,
        importedPriceSettings: List<CardPriceSettingsEntity>?
    ) {
        val database = pokemonApplication.database
        val priceDao = database.cardPriceDao()
        var restoredActiveProfileId: String? = null

        database.withTransaction {
            if (preview.collection.profiles == null) {
                collectionRepository.replaceAllEntries(preview.collection.entries.map {
                    it.toEntity()
                })
            } else {
                val profileDao = database.profileDao()
                val collectionDao = database.collectionDao()
                collectionDao.clearAllCollections()
                profileDao.deleteAllProfiles()
                preview.profiles.forEach { profile ->
                    profileDao.insertProfile(profile.toEntity())
                    collectionDao.upsertEntries(
                        profile.entries.map { it.toEntity().copy(profileId = profile.profileId) }
                    )
                }
                restoredActiveProfileId = preview.collection.activeProfileId
                    ?.takeIf { id -> preview.profiles.any { it.profileId == id } }
                    ?: preview.profiles.first().profileId

                val wishlistDao = database.wishlistDao()
                wishlistDao.deleteAllEntries()
                wishlistDao.deleteAllWishlists()
                preview.wishlists.wishlists.forEach { wishlist ->
                    wishlistDao.insertWishlist(wishlist.toEntity())
                    wishlistDao.upsertEntries(
                        wishlist.entries.map { it.toEntity(wishlist.wishlistId) }
                    )
                }
            }
            if (importedPriceSettings != null) {
                priceDao.deleteAllPriceSettings()
            }
            applyPriceSettings(priceDao, importedPriceSettings)
        }

        restoredActiveProfileId?.let {
            pokemonApplication.profileRepository.setActiveProfile(it)
        }
    }

    private suspend fun applyPriceSettings(
        priceDao: CardPriceDao,
        settings: List<CardPriceSettingsEntity>?
    ) {
        settings.orEmpty().forEach { incoming ->
            if (incoming.manualPrice != null) {
                priceDao.setManualPrice(
                    catalog = incoming.catalog,
                    setId = incoming.setId,
                    cardId = incoming.cardId,
                    variantId = incoming.variantId,
                    price = incoming.manualPrice,
                    updatedAt = incoming.manualPriceUpdatedAt
                )
            }
            if (incoming.excludedFromValuation) {
                priceDao.setExcludedFromValuation(
                    catalog = incoming.catalog,
                    setId = incoming.setId,
                    cardId = incoming.cardId,
                    variantId = incoming.variantId,
                    excluded = true
                )
            }
        }
    }
}
