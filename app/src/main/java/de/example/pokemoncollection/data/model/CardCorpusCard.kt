package de.example.pokemoncollection.data.model



data class CardCorpusSetDetail(
    val id: String,
    val name: String,
    val englishName: String,
    val catalog: String,
    val cardCount: Int,
    val printedTotal: Int? = null,
    val actualTotal: Int? = null,
    val cards: List<CardCorpusCard> = emptyList()
)

data class CardCorpusCard(
    val id: String,
    val set: String,
    val name: String,
    val language: String? = null,
    val released: CardCorpusCardRelease? = null,
    val englishName: String? = null,
    val number: CardCorpusCardNumber? = null,
    val rarity: String? = null,
    val cardType: String? = null,
    val defaultVariant: String? = null,
    val picture: CardCorpusPicture? = null,
    val painting: CardCorpusPaintingReference? = null,
    val variants: List<CardCorpusVariant> = emptyList(),
    val species: List<CardCorpusCardSpeciesReference>? = null
)

data class CardCorpusCardNumber(
    val printed: String? = null,
    val short: String? = null
)

data class CardCorpusPicture(
    val front: CardCorpusPictureFront? = null
)

data class CardCorpusPictureFront(
    val image: String? = null
)

data class CardCorpusVariant(
    val id: String,
    val name: String,
    val role: String,
    val finish: String? = null,
    val edition: String? = null,
    val stamp: String? = null,
    val picture: CardCorpusPicture? = null
)

/** Pointer auf den CardCorpus-Datensatz mit allen Sprachfassungen einer Kartenillustration. */
data class CardCorpusPaintingReference(
    val id: String
)

/** Sprachübergreifende Kartenverknüpfungen einer Illustration. */
data class CardCorpusPainting(
    // Jede innere Liste beschreibt dieselbe Karte in allen Sprachen,
    // einschließlich ihrer Reprints und Paralleldrucke.
    val cards: List<List<CardCorpusCardPointer>> = emptyList(),
    val prints: Map<String, Map<String, CardCorpusPaintingPrint>> = emptyMap()
)

data class CardCorpusPaintingPrint(
    val language: String? = null,
    val links: CardCorpusPaintingLinks? = null
)

data class CardCorpusPaintingLinks(
    val counterparts: Map<String, CardCorpusCardPointer> = emptyMap()
)

data class CardCorpusCardPointer(
    val set: String,
    val id: String
)

/** Pokémon-Art, die auf einer Karte abgebildet ist. */
data class CardCorpusCardSpeciesReference(
    val id: Int,
    val name: String
)
