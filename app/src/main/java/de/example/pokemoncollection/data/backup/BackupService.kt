package de.example.pokemoncollection.data.backup

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity

class BackupService {

    private val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .create()

    companion object {
        private const val MAX_TOTAL_UNCOMPRESSED_SIZE = 100L * 1024L * 1024L
        private const val MAX_ENTRY_SIZE = 50L * 1024L * 1024L
    }

    suspend fun exportBackup(
        outputStream: OutputStream,
        entries: List<de.example.pokemoncollection.data.local.CollectionEntryEntity>,
        priceSettings: List<CardPriceSettingsEntity> = emptyList()
    ): BackupResult = withContext(Dispatchers.IO) {
        try {
            validateCollection(entries)

            val collectionDto = BackupCollectionDto(
                entries = entries.map {
                    BackupCollectionEntryDto.fromEntity(it)
                }
            )

            val settingsDto = BackupSettingsDto(
                cardPriceSettings = priceSettings
                    .filter { it.manualPrice != null || it.excludedFromValuation }
                    .map(BackupCardPriceSettingsDto::fromEntity)
            )

            val manifest = BackupManifest(
                createdAt = Instant.now().toString(),
                contents = listOf(
                    BackupManifest.COLLECTION_FILE,
                    BackupManifest.SETTINGS_FILE
                )
            )

            ZipOutputStream(outputStream).use { zip ->
                writeJsonEntry(zip, BackupManifest.MANIFEST_FILE, manifest)
                writeJsonEntry(zip, BackupManifest.COLLECTION_FILE, collectionDto)
                writeJsonEntry(zip, BackupManifest.SETTINGS_FILE, settingsDto)
            }

            BackupResult.ExportSuccess(
                entryCount = entries.size,
                totalCardCount = entries.sumOf { it.quantity.toLong() }
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            BackupResult.Failure(
                exception.message ?: "Das Backup konnte nicht erstellt werden."
            )
        }
    }

    suspend fun inspectBackup(inputStream: InputStream): BackupResult =
        withContext(Dispatchers.IO) {
            try {
                val files = readZipEntries(inputStream)

                val manifestJson = files[BackupManifest.MANIFEST_FILE]
                    ?: throw IllegalArgumentException("Die Datei manifest.json fehlt.")

                val collectionJson = files[BackupManifest.COLLECTION_FILE]
                    ?: throw IllegalArgumentException("Die Datei collection.json fehlt.")

                val settingsJson = files[BackupManifest.SETTINGS_FILE]
                    ?: throw IllegalArgumentException("Die Datei settings.json fehlt.")

                val manifest = gson.fromJson(
                    manifestJson.toString(Charsets.UTF_8),
                    BackupManifest::class.java
                ) ?: throw IllegalArgumentException("Das Backup-Manifest ist ungültig.")

                validateManifest(manifest)

                val collection = gson.fromJson(
                    collectionJson.toString(Charsets.UTF_8),
                    BackupCollectionDto::class.java
                ) ?: throw IllegalArgumentException("Die Sammlungsdaten sind ungültig.")

                val settings = gson.fromJson(
                    settingsJson.toString(Charsets.UTF_8),
                    BackupSettingsDto::class.java
                ) ?: throw IllegalArgumentException("Die Einstellungsdaten sind ungültig.")

                validateCollection(collection.entries.map { it.toEntity() })

                BackupResult.PreviewReady(
                    BackupPreview(
                        manifest = manifest,
                        collection = collection,
                        settings = settings
                    )
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                BackupResult.Failure(
                    exception.message ?: "Das Backup konnte nicht gelesen werden."
                )
            }
        }

    private fun writeJsonEntry(
        zip: ZipOutputStream,
        fileName: String,
        data: Any
    ) {
        val bytes = gson.toJson(data).toByteArray(Charsets.UTF_8)

        zip.putNextEntry(ZipEntry(fileName))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun readZipEntries(inputStream: InputStream): Map<String, ByteArray> {
        val result = mutableMapOf<String, ByteArray>()
        val seenNames = mutableSetOf<String>()
        var totalSize = 0L

        val allowedFiles = setOf(
            BackupManifest.MANIFEST_FILE,
            BackupManifest.COLLECTION_FILE,
            BackupManifest.SETTINGS_FILE
        )

        ZipInputStream(inputStream).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break

                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }

                val name = entry.name

                if (
                    name.startsWith("/") ||
                    name.contains("\\") ||
                    name.split("/").any { it == ".." }
                ) {
                    throw IllegalArgumentException(
                        "Das Backup enthält einen ungültigen Dateipfad."
                    )
                }

                if (!seenNames.add(name)) {
                    throw IllegalArgumentException(
                        "Das Backup enthält einen doppelten Eintrag: $name"
                    )
                }

                if (name !in allowedFiles) {
                    throw IllegalArgumentException(
                        "Unbekannter Backup-Inhalt: $name"
                    )
                }

                val data = zip.readBytesLimited(MAX_ENTRY_SIZE)

                totalSize += data.size
                if (totalSize > MAX_TOTAL_UNCOMPRESSED_SIZE) {
                    throw IllegalArgumentException("Das Backup ist zu groß.")
                }

                result[name] = data
                zip.closeEntry()
            }
        }

        return result
    }

    private fun validateManifest(manifest: BackupManifest) {
        if (manifest.format != BackupManifest.FORMAT) {
            throw IllegalArgumentException(
                "Das Dateiformat wird nicht unterstützt."
            )
        }

        if (manifest.formatVersion != BackupManifest.CURRENT_VERSION) {
            throw IllegalArgumentException(
                "Die Backupversion ${manifest.formatVersion} wird nicht unterstützt."
            )
        }

        try {
            Instant.parse(manifest.createdAt)
        } catch (exception: Exception) {
            throw IllegalArgumentException(
                "Das Erstellungsdatum im Manifest ist ungültig."
            )
        }

        val requiredFiles = setOf(
            BackupManifest.COLLECTION_FILE,
            BackupManifest.SETTINGS_FILE
        )

        if (
            manifest.contents.size != requiredFiles.size ||
            manifest.contents.toSet() != requiredFiles
        ) {
            throw IllegalArgumentException(
                "Das Manifest enthält ungültige oder unvollständige Dateiangaben."
            )
        }
    }

    private fun validateCollection(
        entries: List<de.example.pokemoncollection.data.local.CollectionEntryEntity>
    ) {
        val existingKeys = mutableSetOf<List<String>>()

        entries.forEach { entry ->
            if (
                entry.cardId.isBlank() ||
                entry.variantId.isBlank() ||
                entry.setId.isBlank() ||
                entry.catalog.isBlank()
            ) {
                throw IllegalArgumentException(
                    "Ein Karteneintrag enthält unvollständige IDs."
                )
            }

            if (entry.quantity <= 0) {
                throw IllegalArgumentException(
                    "Ein Karteneintrag enthält eine ungültige Kartenanzahl."
                )
            }

            val key = listOf(
                entry.catalog,
                entry.setId,
                entry.cardId,
                entry.variantId
            )

            if (!existingKeys.add(key)) {
                throw IllegalArgumentException(
                    "Das Backup enthält einen doppelten Karteneintrag."
                )
            }
        }
    }

    private fun InputStream.readBytesLimited(maxSize: Long): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L

        while (true) {
            val count = read(buffer)

            if (count == -1) {
                break
            }

            total += count

            if (total > maxSize) {
                throw IllegalArgumentException(
                    "Ein Eintrag im Backup überschreitet die erlaubte Größe."
                )
            }

            output.write(buffer, 0, count)
        }

        return output.toByteArray()
    }
}
