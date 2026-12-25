package de.example.pokemoncollection.data.local

import androidx.room.Entity
import androidx.room.Index

/** Ein Eintrag steht für eine konkrete Druckvariante einer Karte. quantity erlaubt mehrere Exemplare. */
@Entity(
    tableName = "wishlist_entries",
    primaryKeys = ["wishlistId", "catalog", "setId", "cardId", "variantId"],
    indices = [
        Index(value = ["wishlistId"]),
        Index(value = ["wishlistId", "setId"]),
        Index(value = ["wishlistId", "catalog", "setId"])
    ]
)
data class WishlistEntryEntity(
    val wishlistId: String,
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
    val quantity: Int = 1,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toCollectionEntry(): CollectionEntryEntity = CollectionEntryEntity(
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
        imageId = imageId,
        quantity = quantity,
        addedAt = addedAt
    )
}
