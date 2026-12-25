package de.example.pokemoncollection.data.backup

import de.example.pokemoncollection.data.price.CardPriceSettingsEntity

data class BackupSettingsDto(
    val settings: Map<String, String> = emptyMap(),
    // Nullable, damit ältere Backups ohne dieses Feld ihre vorhandenen lokalen
    // Preisregeln beim Import nicht versehentlich löschen.
    val cardPriceSettings: List<BackupCardPriceSettingsDto>? = null
)

data class BackupCardPriceSettingsDto(
    val catalog: String,
    val setId: String,
    val cardId: String,
    val variantId: String,
    val manualPrice: Double? = null,
    val excludedFromValuation: Boolean = false,
    val manualPriceUpdatedAt: Long? = null
) {
    fun toEntity(): CardPriceSettingsEntity = CardPriceSettingsEntity(
        catalog = catalog,
        setId = setId,
        cardId = cardId,
        variantId = variantId,
        manualPrice = manualPrice,
        excludedFromValuation = excludedFromValuation,
        manualPriceUpdatedAt = manualPriceUpdatedAt
    )

    companion object {
        fun fromEntity(entity: CardPriceSettingsEntity) = BackupCardPriceSettingsDto(
            catalog = entity.catalog,
            setId = entity.setId,
            cardId = entity.cardId,
            variantId = entity.variantId,
            manualPrice = entity.manualPrice,
            excludedFromValuation = entity.excludedFromValuation,
            manualPriceUpdatedAt = entity.manualPriceUpdatedAt
        )
    }
}
