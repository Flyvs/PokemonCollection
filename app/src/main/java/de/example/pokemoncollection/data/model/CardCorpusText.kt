package de.example.pokemoncollection.data.model



/** Antwort von /v1/text/{set}.json. */
data class CardCorpusSetTextResponse(
    val cards: List<CardCorpusCardTextEntry> = emptyList()
)

/** Gedruckter Text einer einzelnen Karte. */
data class CardCorpusCardTextEntry(
    val id: String,
    val text: CardCorpusPrintedCardText? = null
)

data class CardCorpusPrintedCardText(
    val kind: String? = null,
    val subtype: String? = null
)
