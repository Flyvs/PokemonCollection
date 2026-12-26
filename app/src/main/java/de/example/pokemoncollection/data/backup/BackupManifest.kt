package de.example.pokemoncollection.data.backup



data class BackupManifest(
    val format: String = FORMAT,
    val formatVersion: Int = CURRENT_VERSION,
    val createdAt: String,
    val contents: List<String>
) {
    companion object {
        const val FORMAT = "pokemon-collection-backup"
        const val CURRENT_VERSION = 2

        const val COLLECTION_FILE = "collection.json"
        const val SETTINGS_FILE = "settings.json"
        const val WISHLISTS_FILE = "wishlists.json"
        const val MANIFEST_FILE = "manifest.json"
    }
}
