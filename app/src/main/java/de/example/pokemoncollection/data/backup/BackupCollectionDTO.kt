package de.example.pokemoncollection.data.backup

import de.example.pokemoncollection.data.local.CollectionEntryEntity

data class BackupCollectionDto(
    val entries: List<BackupCollectionEntryDto>
)

data class BackupCollectionEntryDto(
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
    val imageId: String?,
    val quantity: Int,
    val addedAt: Long
) {
    fun toEntity(): CollectionEntryEntity {
        return CollectionEntryEntity(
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

    companion object {
        fun fromEntity(
            entity: CollectionEntryEntity
        ): BackupCollectionEntryDto {
            return BackupCollectionEntryDto(
                cardId = entity.cardId,
                variantId = entity.variantId,
                setId = entity.setId,
                catalog = entity.catalog,
                language = entity.language,
                cardName = entity.cardName,
                englishName = entity.englishName,
                setName = entity.setName,
                cardNumber = entity.cardNumber,
                rarity = entity.rarity,
                variantName = entity.variantName,
                finish = entity.finish,
                imageId = entity.imageId,
                quantity = entity.quantity,
                addedAt = entity.addedAt
            )
        }
    }
}
