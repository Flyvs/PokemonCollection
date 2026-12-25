package de.example.pokemoncollection.data.profile

import de.example.pokemoncollection.data.local.WishlistEntryEntity

data class WishlistTransferPackage(
    val format: String = FORMAT,
    val version: Int = CURRENT_VERSION,
    val wishlistName: String,
    val exportedAt: Long = System.currentTimeMillis(),
    val entries: List<WishlistEntryEntity>
) {
    companion object {
        const val FORMAT = "pkmn-scanner-wishlist"
        const val CURRENT_VERSION = 1
    }
}
