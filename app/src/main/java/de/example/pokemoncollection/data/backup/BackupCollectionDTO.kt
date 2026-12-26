package de.example.pokemoncollection.data.backup

import de.example.pokemoncollection.data.local.CollectionEntryEntity
import de.example.pokemoncollection.data.local.ProfileEntity

data class BackupCollectionDto(
    val entries: List<BackupCollectionEntryDto>,
    val profiles: List<BackupProfileDto>? = null,
    val activeProfileId: String? = null
)

data class BackupProfileDto(
    val profileId: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val entries: List<BackupCollectionEntryDto>
) {
    fun toEntity() = ProfileEntity(
        profileId = profileId,
        name = name,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun fromEntity(
            profile: ProfileEntity,
            entries: List<CollectionEntryEntity>
        ) = BackupProfileDto(
            profileId = profile.profileId,
            name = profile.name,
            createdAt = profile.createdAt,
            updatedAt = profile.updatedAt,
            entries = entries.map(BackupCollectionEntryDto::fromEntity)
        )
    }
}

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
