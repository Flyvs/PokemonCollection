package de.example.pokemoncollection.data.model



/** Antwort von /v1/pokemon.json. */
data class CardCorpusPokemonIndexResponse(
    val species: List<CardCorpusPokemonSpecies> = emptyList()
)

/** Ein Pokémon mit stabiler National-Pokédex-Nummer. */
data class CardCorpusPokemonSpecies(
    val dex: Int,
    val name: String,
    val names: Map<String, String> = emptyMap(),
    val catalogs: List<String> = emptyList(),
    val cardCount: Int = 0,
    val totalCardCount: Int = 0,
    val generation: Int? = null,
    val types: List<String> = emptyList(),
    val pictures: CardCorpusPokemonPictures? = null,
    val forms: List<CardCorpusPokemonForm>? = null
)

/** Eine eigenständige Kartenform innerhalb einer Pokémon-Art, z. B. 38:alola. */
data class CardCorpusPokemonForm(
    val id: String,
    val name: String,
    val category: String? = null,
    val generation: Int? = null,
    val names: Map<String, String>? = null,
    val cardCount: Int = 0,
    val totalCardCount: Int = 0,
    val pictures: CardCorpusPokemonPictures? = null
)

data class CardCorpusPokemonPictures(
    val artwork: String? = null
)

/** Antwort von /v1/pokemon-cards/{catalog}/{dex}.json. */
data class CardCorpusPokemonCardsResponse(
    val dex: Int = 0,
    val name: String = "",
    val catalog: String = "",
    val cards: List<CardCorpusPokemonCardPointer> = emptyList(),
    val forms: List<CardCorpusPokemonFormCards> = emptyList()
)

/** Karten einer eigenständigen Form innerhalb der Antwort einer Pokémon-Art. */
data class CardCorpusPokemonFormCards(
    val form: CardCorpusPokemonFormReference,
    val cards: List<CardCorpusPokemonCardPointer> = emptyList()
)

/** Formzeiger aus pokemon-cards/{catalog}/{dex}.json. */
data class CardCorpusPokemonFormReference(
    val species: Int,
    val id: String,
    val name: String
)

/**
 * Kartenzeiger aus der Pokémon-Kartenliste.
 * Die vollständigen Varianten werden erst aus der jeweiligen Set-Datei geladen.
 */
data class CardCorpusPokemonCardPointer(
    val id: String,
    val set: String,
    val name: String,
    val englishName: String? = null,
    val number: CardCorpusCardNumber? = null,
    val rarity: String? = null,
    val cardType: String? = null,
    val language: String,
    val released: CardCorpusCardRelease? = null,
    val picture: CardCorpusPicture? = null,
    val defaultVariant: String? = null
)

data class CardCorpusCardRelease(
    val date: String? = null,
    val sort: String? = null
)

/** Kartenreferenz inklusive des Sprachkatalogs, aus dem sie stammt. */
data class CardCorpusPokemonCardReference(
    val catalog: String,
    val card: CardCorpusPokemonCardPointer
) {
    val key: String
        get() = "$catalog|${card.set}|${card.id}"
}
