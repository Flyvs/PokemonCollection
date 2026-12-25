package de.example.pokemoncollection.data.local



data class WishlistSummary(
    val wishlistId: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val totalCardCount: Int,
    val uniqueCardCount: Int
)
