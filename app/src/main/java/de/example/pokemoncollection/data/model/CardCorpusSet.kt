package de.example.pokemoncollection.data.model



data class CardCorpusSet(
    val id: String,
    val catalog: String,
    val name: String,
    val englishName: String,
    val type: String,
    val language: String,
    val cardCount: Int,
    val actualTotal: Int? = null,
    val printedTotal: Int? = null,
    val code: String? = null,
    val printedCode: String? = null,
    val logo: String? = null,
    val symbol: String? = null,
    val linkCount: Int = 0,
    val released: ReleasedDate? = null,
    val era: CardCorpusEra? = null
)

data class ReleasedDate(
    val date: String? = null,
    val inferred: Boolean? = null
)

data class CardCorpusEra(
    val id: String,
    val name: String,
    val englishName: String? = null
)

data class CardCorpusSetCatalog(
    val catalog: String,
    val setCount: Int,
    val sets: List<CardCorpusSet>
)

data class CardCorpusIndex(
    val pictures: CardCorpusPictureConfig
)

data class CardCorpusPictureConfig(
    val sized: String,
    val widths: List<Int>
)
