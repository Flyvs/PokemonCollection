package de.example.pokemoncollection.data.backup

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import de.example.pokemoncollection.data.local.CollectionRepository
import de.example.pokemoncollection.data.local.CollectionDatabase
import de.example.pokemoncollection.data.price.CardPriceDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Runs automatic backups while the application process is alive.
 * It deliberately uses the same BackupService as the manual export.
 */
class AutoBackupManager(
    context: Context,
    private val collectionRepository: CollectionRepository,
    private val database: CollectionDatabase,
    private val cardPriceDao: CardPriceDao,
    private val preferences: AutoBackupPreferences,
    private val applicationScope: CoroutineScope
) {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver
    private val backupService = BackupService()

    fun start() {
        applicationScope.launch {
            preferences.settings
                .map { settings ->
                    BackupSchedule(
                        isEnabled = settings.isEnabled,
                        intervalMinutes = settings.intervalMinutes,
                        maxBackups = settings.maxBackups,
                        directoryUri = settings.directoryUri
                    )
                }
                .distinctUntilChanged()
                .collectLatest { settings ->
                    val directoryUri = settings.directoryUri
                    if (!settings.isEnabled || directoryUri.isNullOrBlank()) {
                        return@collectLatest
                    }

                    // Changes to the interval, folder or retention limit restart the schedule.
                    while (true) {
                        delay(settings.intervalMinutes.toLong() * MILLIS_PER_MINUTE)

                        try {
                            createBackup(
                                directoryUri = Uri.parse(directoryUri),
                                maxBackups = settings.maxBackups
                            )
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            preferences.markBackupFailed(
                                exception.message ?: "Das automatische Backup ist fehlgeschlagen."
                            )
                        }
                    }
                }
        }
    }

    private suspend fun createBackup(directoryUri: Uri, maxBackups: Int) {
        val directory = DocumentFile.fromTreeUri(appContext, directoryUri)
            ?: throw IllegalStateException("Der ausgewählte Backup-Ordner ist nicht verfügbar.")

        if (!directory.isDirectory || !directory.canWrite()) {
            throw IllegalStateException(
                "Der Backup-Ordner ist nicht beschreibbar. Bitte wähle ihn erneut aus."
            )
        }

        // Remove abandoned temporary files left behind if Android killed the process mid-export.
        directory.listFiles()
            .filter { file ->
                val name = file.name.orEmpty()
                file.isFile && isManagedBackupName(name) && name.endsWith(TEMP_FILE_SUFFIX)
            }
            .forEach { it.delete() }

        val priceSettings = cardPriceDao.observePriceSettings().first()
        val timestamp = LocalDateTime.now().format(FILE_TIMESTAMP_FORMAT)
        val fileName = "$BACKUP_FILE_PREFIX$timestamp.zip"
        val temporaryFileName = "$BACKUP_FILE_PREFIX$timestamp$TEMP_FILE_SUFFIX"
        val backupFile = directory.createFile(BACKUP_MIME_TYPE, temporaryFileName)
            ?: throw IllegalStateException("Die Backup-Datei konnte nicht angelegt werden.")

        try {
            val outputStream = contentResolver.openOutputStream(backupFile.uri, "w")
                ?: throw IllegalStateException("Der Backup-Ordner konnte nicht geöffnet werden.")

            when (
                val result = backupService.exportBackup(
                    outputStream = outputStream,
                    database = database,
                    activeProfileId = collectionRepository.activeProfileId,
                    priceSettings = priceSettings
                )
            ) {
                is BackupResult.ExportSuccess -> Unit
                is BackupResult.Failure -> throw IllegalStateException(result.message)
                is BackupResult.PreviewReady -> throw IllegalStateException(
                    "Unerwartetes Ergebnis beim Erstellen des Backups."
                )
            }

            if (!backupFile.renameTo(fileName)) {
                throw IllegalStateException("Das fertige Backup konnte nicht benannt werden.")
            }

            pruneOldBackups(directory, maxBackups.coerceIn(1, 10))
            preferences.markBackupSucceeded()
        } catch (exception: CancellationException) {
            backupFile.delete()
            throw exception
        } catch (exception: Exception) {
            backupFile.delete()
            throw exception
        }
    }

    private fun pruneOldBackups(directory: DocumentFile, maxBackups: Int) {
        val backupFiles = directory.listFiles()
            .filter { file ->
                val name = file.name.orEmpty()
                file.isFile && isManagedBackupName(name) && name.endsWith(".zip")
            }
            .sortedWith(
                compareBy<DocumentFile> { it.lastModified() }
                    .thenBy { it.name.orEmpty() }
            )

        val filesToDelete = backupFiles.size - maxBackups
        if (filesToDelete <= 0) return

        backupFiles.take(filesToDelete).forEach { oldBackup ->
            if (!oldBackup.delete()) {
                throw IllegalStateException(
                    "Ein älteres Backup konnte nicht gelöscht werden. " +
                        "Bitte überprüfe die Schreibrechte des Backup-Ordners."
                )
            }
        }
    }

    private fun isManagedBackupName(name: String): Boolean =
        name.startsWith(BACKUP_FILE_PREFIX) || name.startsWith(LEGACY_BACKUP_FILE_PREFIX)

    private data class BackupSchedule(
        val isEnabled: Boolean,
        val intervalMinutes: Int,
        val maxBackups: Int,
        val directoryUri: String?
    )

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L
        const val BACKUP_MIME_TYPE = "application/zip"
        const val BACKUP_FILE_PREFIX = "pkmn-scanner-auto-"
        private const val LEGACY_BACKUP_FILE_PREFIX = "pokemon-collection-auto-"
        const val TEMP_FILE_SUFFIX = ".pending"
        val FILE_TIMESTAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
    }
}
