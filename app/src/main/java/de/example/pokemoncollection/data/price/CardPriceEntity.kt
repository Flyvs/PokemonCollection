package de.example.pokemoncollection.data.price

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "card_prices",
    primaryKeys = ["setId", "cardId", "variantId"],
    indices = [Index(value = ["priceDay"])]
)
data class CardPriceEntity(
    val setId: String,
    val cardId: String,
    val variantId: String,
    val price: Double,
    val trend: Double?,
    val priceDay: String,
    @ColumnInfo(defaultValue = "''")
    val sourceCatalog: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)
