package de.example.pokemoncollection.data.profile

import de.example.pokemoncollection.data.local.CollectionEntryEntity

/**
 * Eigenständiges Austauschformat für ein Profil.
 * Die empfangende Installation vergibt eine neue Profil-ID, damit ein Import
 * niemals versehentlich ein lokal vorhandenes Profil überschreibt.
 */
data class ProfileTransferPackage(
    val format: String = FORMAT,
    val version: Int = CURRENT_VERSION,
    val profileName: String,
    val exportedAt: Long = System.currentTimeMillis(),
    val entries: List<CollectionEntryEntity>
) {
    companion object {
        const val FORMAT = "pokemon-collection-profile"
        const val CURRENT_VERSION = 1
    }
}
