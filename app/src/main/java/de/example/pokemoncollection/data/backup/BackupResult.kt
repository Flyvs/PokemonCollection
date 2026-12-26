package de.example.pokemoncollection.data.backup



data class BackupPreview(
    val manifest: BackupManifest,
    val collection: BackupCollectionDto,
    val settings: BackupSettingsDto,
    val wishlists: BackupWishlistsDto = BackupWishlistsDto(emptyList())
) {
    val profiles: List<BackupProfileDto>
        get() = collection.profiles ?: listOf(
            BackupProfileDto(
                profileId = de.example.pokemoncollection.data.local.ProfileEntity.DEFAULT_PROFILE_ID,
                name = de.example.pokemoncollection.data.local.ProfileEntity.DEFAULT_PROFILE_NAME,
                createdAt = 0L,
                updatedAt = 0L,
                entries = collection.entries
            )
        )

    val uniqueCardCount: Int
        get() = profiles.sumOf { it.entries.size }

    val totalCardCount: Long
        get() = profiles.sumOf { profile ->
            profile.entries.sumOf { it.quantity.toLong() }
        }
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
