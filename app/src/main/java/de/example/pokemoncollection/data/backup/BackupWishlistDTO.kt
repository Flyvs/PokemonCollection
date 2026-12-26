package de.example.pokemoncollection.data.backup

import de.example.pokemoncollection.data.local.WishlistEntity
import de.example.pokemoncollection.data.local.WishlistEntryEntity

data class BackupWishlistsDto(
    val wishlists: List<BackupWishlistDto>
)

data class BackupWishlistDto(
    val wishlistId: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val entries: List<BackupWishlistEntryDto>
) {
    fun toEntity() = WishlistEntity(
        wishlistId = wishlistId,
        name = name,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun fromEntity(
            wishlist: WishlistEntity,
            entries: List<WishlistEntryEntity>
        ) = BackupWishlistDto(
            wishlistId = wishlist.wishlistId,
            name = wishlist.name,
            createdAt = wishlist.createdAt,
            updatedAt = wishlist.updatedAt,
            entries = entries.map(BackupWishlistEntryDto::fromEntity)
        )
    }
}

data class BackupWishlistEntryDto(
    val cardId: String,
    val variantId: String,
    val setId: String,
    val catalog: String,
    val language: String,
    val cardName: String,
    val englishName: String?,
    val setName: String,
    val cardNumber: String?,
    val rarity: String?,
    val variantName: String,
    val finish: String?,
    val edition: String?,
    val stamp: String?,
    val imageId: String?,
    val quantity: Int,
    val addedAt: Long
) {
    fun toEntity(wishlistId: String) = WishlistEntryEntity(
        wishlistId = wishlistId,
        cardId = cardId,
        variantId = variantId,
        setId = setId,
        catalog = catalog,
        language = language,
        cardName = cardName,
        englishName = englishName,
        setName = setName,
        cardNumber = cardNumber,
        rarity = rarity,
        variantName = variantName,
        finish = finish,
        edition = edition,
        stamp = stamp,
        imageId = imageId,
        quantity = quantity,
        addedAt = addedAt
    )

    companion object {
        fun fromEntity(entry: WishlistEntryEntity) = BackupWishlistEntryDto(
            cardId = entry.cardId,
            variantId = entry.variantId,
            setId = entry.setId,
            catalog = entry.catalog,
            language = entry.language,
            cardName = entry.cardName,
            englishName = entry.englishName,
            setName = entry.setName,
            cardNumber = entry.cardNumber,
            rarity = entry.rarity,
            variantName = entry.variantName,
            finish = entry.finish,
            edition = entry.edition,
            stamp = entry.stamp,
            imageId = entry.imageId,
            quantity = entry.quantity,
            addedAt = entry.addedAt
        )
    }
}
