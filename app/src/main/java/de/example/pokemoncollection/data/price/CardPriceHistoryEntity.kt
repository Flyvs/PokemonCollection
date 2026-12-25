package de.example.pokemoncollection.data.price

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "card_price_history",
    primaryKeys = ["setId", "cardId", "variantId", "day"],
    indices = [Index(value = ["day"])]
)
data class CardPriceHistoryEntity(
    val setId: String,
    val cardId: String,
    val variantId: String,
    val day: String,
    val price: Double,
    @ColumnInfo(defaultValue = "''")
    val sourceCatalog: String = ""
)
