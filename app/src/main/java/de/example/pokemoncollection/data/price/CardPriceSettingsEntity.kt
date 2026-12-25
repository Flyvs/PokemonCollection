package de.example.pokemoncollection.data.price

import androidx.room.ColumnInfo
import androidx.room.Entity

/** Persistente, profilübergreifende Einstellungen für den Preis einer konkreten Druckvariante. */
@Entity(
    tableName = "card_price_settings",
    primaryKeys = ["catalog", "setId", "cardId", "variantId"]
)
data class CardPriceSettingsEntity(
    val catalog: String,
    val setId: String,
    val cardId: String,
    val variantId: String,
    val manualPrice: Double? = null,
    @ColumnInfo(defaultValue = "0")
    val excludedFromValuation: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val apiPriceMissingObserved: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val firstApiPriceNoticePending: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val firstApiPriceNoticeShown: Boolean = false,
    val manualPriceUpdatedAt: Long? = null
)
