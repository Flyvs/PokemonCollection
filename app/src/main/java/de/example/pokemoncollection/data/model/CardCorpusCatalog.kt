package de.example.pokemoncollection.data.model



enum class CardCorpusCatalog(
    val id: String,
    val displayName: String
) {
    GERMAN("german", "Deutsch"),
    ENGLISH("english", "Englisch"),
    JAPANESE("japanese", "Japanisch"),
    KOREAN("korean", "Koreanisch"),
    CHINESE_SIMPLIFIED("zh-hans", "Chinesisch (vereinfacht)"),
    CHINESE_TRADITIONAL("zh-hant", "Chinesisch (traditionell)")
}
