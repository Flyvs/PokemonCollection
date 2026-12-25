package de.example.pokemoncollection.data.price

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CardPriceDao {
    @Query("SELECT * FROM card_prices")
    fun observeCurrentPrices(): Flow<List<CardPriceEntity>>

    @Query("SELECT * FROM card_price_history ORDER BY day ASC")
    fun observeHistory(): Flow<List<CardPriceHistoryEntity>>

    @Query("SELECT * FROM card_price_settings")
    fun observePriceSettings(): Flow<List<CardPriceSettingsEntity>>

    @Query(
        "SELECT * FROM card_price_settings " +
            "WHERE catalog = :catalog AND setId = :setId AND cardId = :cardId " +
            "AND variantId = :variantId LIMIT 1"
    )
    suspend fun getPriceSettings(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ): CardPriceSettingsEntity?

    @Upsert
    suspend fun upsertPriceSettings(settings: CardPriceSettingsEntity)

    @Upsert
    suspend fun upsertPriceSettings(settings: List<CardPriceSettingsEntity>)

    @Query("DELETE FROM card_price_settings")
    suspend fun deleteAllPriceSettings()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPriceSettingsIfAbsent(settings: CardPriceSettingsEntity)

    @Query(
        "UPDATE card_price_settings SET " +
            "manualPrice = :price, manualPriceUpdatedAt = :updatedAt, " +
            "firstApiPriceNoticePending = CASE " +
            "WHEN :price IS NULL THEN 0 ELSE firstApiPriceNoticePending END " +
            "WHERE catalog = :catalog AND setId = :setId AND cardId = :cardId " +
            "AND variantId = :variantId"
    )
    suspend fun updateManualPrice(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        price: Double?,
        updatedAt: Long?
    )

    /** Aktualisiert ausschließlich den manuellen Preis innerhalb einer Transaktion. */
    @Transaction
    suspend fun setManualPrice(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        price: Double?,
        updatedAt: Long?
    ) {
        insertPriceSettingsIfAbsent(
            CardPriceSettingsEntity(catalog, setId, cardId, variantId)
        )
        updateManualPrice(catalog, setId, cardId, variantId, price, updatedAt)
    }

    @Query(
        "UPDATE card_price_settings SET excludedFromValuation = :excluded " +
            "WHERE catalog = :catalog AND setId = :setId AND cardId = :cardId " +
            "AND variantId = :variantId"
    )
    suspend fun updateExcludedFromValuation(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        excluded: Boolean
    )

    /** Ändert nur den Bewertungsfilter und erhält alle anderen Preisregeln. */
    @Transaction
    suspend fun setExcludedFromValuation(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String,
        excluded: Boolean
    ) {
        insertPriceSettingsIfAbsent(
            CardPriceSettingsEntity(catalog, setId, cardId, variantId)
        )
        updateExcludedFromValuation(catalog, setId, cardId, variantId, excluded)
    }

    @Query(
        "UPDATE card_price_settings SET firstApiPriceNoticePending = 0 " +
            "WHERE catalog = :catalog AND setId = :setId AND cardId = :cardId " +
            "AND variantId = :variantId"
    )
    suspend fun dismissFirstApiPriceNotice(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    )

    @Query(
        "UPDATE card_price_settings SET apiPriceMissingObserved = " +
            "CASE WHEN firstApiPriceNoticeShown = 0 THEN 1 ELSE apiPriceMissingObserved END " +
            "WHERE catalog = :catalog AND setId = :setId AND cardId = :cardId " +
            "AND variantId = :variantId"
    )
    suspend fun updateApiPriceMissing(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    )

    /** Merkt einen erfolgreichen API-Aufruf ohne Preis, ohne Benutzereinstellungen anzutasten. */
    @Transaction
    suspend fun markApiPriceMissing(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ) {
        insertPriceSettingsIfAbsent(
            CardPriceSettingsEntity(catalog, setId, cardId, variantId)
        )
        updateApiPriceMissing(catalog, setId, cardId, variantId)
    }

    @Query(
        "UPDATE card_price_settings SET " +
            "firstApiPriceNoticePending = CASE " +
            "WHEN apiPriceMissingObserved = 1 AND firstApiPriceNoticeShown = 0 " +
            "AND manualPrice IS NOT NULL THEN 1 " +
            "ELSE firstApiPriceNoticePending END, " +
            // Consume the one-time first-availability event even when there is no manual price.
            // This prevents a later disappearance/reappearance from creating a delayed popup.
            "firstApiPriceNoticeShown = CASE " +
            "WHEN apiPriceMissingObserved = 1 AND firstApiPriceNoticeShown = 0 THEN 1 " +
            "ELSE firstApiPriceNoticeShown END, " +
            "apiPriceMissingObserved = 0 " +
            "WHERE catalog = :catalog AND setId = :setId AND cardId = :cardId " +
            "AND variantId = :variantId"
    )
    suspend fun updateApiPriceAvailable(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    )

    /** Markiert den ersten später verfügbaren Preis genau einmal. */
    @Transaction
    suspend fun markApiPriceAvailable(
        catalog: String,
        setId: String,
        cardId: String,
        variantId: String
    ) {
        insertPriceSettingsIfAbsent(
            CardPriceSettingsEntity(catalog, setId, cardId, variantId)
        )
        updateApiPriceAvailable(catalog, setId, cardId, variantId)
    }

    @Upsert
    suspend fun upsertCurrentPrices(prices: List<CardPriceEntity>)

    @Upsert
    suspend fun upsertHistory(prices: List<CardPriceHistoryEntity>)

    @Query("DELETE FROM card_price_history WHERE day < :cutoffDay")
    suspend fun deleteHistoryBefore(cutoffDay: String)

    @Query(
        "SELECT MAX(day) FROM card_price_history " +
            "WHERE setId = :setId AND cardId = :cardId AND variantId = :variantId"
    )
    suspend fun latestHistoryDay(setId: String, cardId: String, variantId: String): String?

    @Query(
        "SELECT MIN(day) FROM card_price_history " +
            "WHERE setId = :setId AND cardId = :cardId AND variantId = :variantId"
    )
    suspend fun earliestHistoryDay(setId: String, cardId: String, variantId: String): String?

    @Query(
        "SELECT MAX(priceDay) FROM card_prices " +
            "WHERE setId = :setId AND cardId = :cardId AND variantId = :variantId"
    )
    suspend fun latestCurrentPriceDay(setId: String, cardId: String, variantId: String): String?

    @Query(
        "SELECT EXISTS(SELECT 1 FROM card_price_history " +
            "WHERE setId = :setId AND cardId = :cardId AND variantId = :variantId " +
            "AND sourceCatalog = '')"
    )
    suspend fun hasHistoryWithoutSourceCatalog(setId: String, cardId: String, variantId: String): Boolean
}
