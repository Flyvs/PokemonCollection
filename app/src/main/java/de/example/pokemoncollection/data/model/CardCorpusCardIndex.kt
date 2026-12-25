package de.example.pokemoncollection.data.model



/**
 * Schlanker Datensatz aus /v1/cards/{catalog}.json.
 * Er enthält nur die Felder, die für die Suche und die Kandidatenliste benötigt werden.
 */
data class CardCorpusCardIndexResponse(
    val catalog: String? = null,
    val cardCount: Int = 0,
    val cards: List<CardCorpusCardIndex> = emptyList()
)

data class CardCorpusCardIndex(
    val id: String,
    val set: String,
    val name: String,
    val englishName: String? = null,
    val number: CardCorpusCardNumber? = null,
    val rarity: String? = null,
    val cardType: String? = null,
    val language: String? = null,
    val released: CardCorpusCardRelease? = null,
    val picture: CardCorpusPicture? = null
)
