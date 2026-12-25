package de.example.pokemoncollection.data.backup



data class BackupPreview(
    val manifest: BackupManifest,
    val collection: BackupCollectionDto,
    val settings: BackupSettingsDto
) {
    val uniqueCardCount: Int
        get() = collection.entries.size

    val totalCardCount: Long
        get() = collection.entries.sumOf { it.quantity.toLong() }
}

sealed class BackupResult {

    data class ExportSuccess(
        val entryCount: Int,
        val totalCardCount: Long
    ) : BackupResult()

    data class PreviewReady(
        val preview: BackupPreview
    ) : BackupResult()

    data class Failure(
        val message: String
    ) : BackupResult()
}
