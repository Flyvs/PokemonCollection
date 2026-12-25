package de.example.pokemoncollection.data.model



data class PokemonSet(
    val id: String,
    val name: String,
    val logo: String? = null,
    val symbol: String? = null,
    val cardCount: CardCount? = null,
    val translatedName: String? = null,
    val romanizedName: String? = null
)

data class CardCount(
    val total: Int = 0,
    val official: Int? = null
)
