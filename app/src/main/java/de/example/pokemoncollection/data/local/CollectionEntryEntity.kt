package de.example.pokemoncollection.data.local

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "collection_entries",
    primaryKeys = ["profileId", "catalog", "setId", "cardId", "variantId"],
    indices = [
        Index(value = ["profileId"]),
        Index(value = ["profileId", "setId"]),
        Index(value = ["profileId", "catalog", "setId"])
    ]
)
data class CollectionEntryEntity(
    val cardId: String,
    val variantId: String,

    val setId: String,
    val catalog: String,
    val language: String,

    // Gespeicherte Kartendaten für die Offline-Anzeige
    val cardName: String,
    val englishName: String?,
    val setName: String,
    val cardNumber: String?,
    val rarity: String?,

    // Informationen zur konkreten Variante
    val variantName: String,
    val finish: String?,
    val imageId: String?,

    // Profil, zu dem dieser Sammlungseintrag gehört
    val profileId: String = ProfileEntity.DEFAULT_PROFILE_ID,

    // Persönlicher Bestand
    val quantity: Int = 1,
    val addedAt: Long = System.currentTimeMillis()
)
