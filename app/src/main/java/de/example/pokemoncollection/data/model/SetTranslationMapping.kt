package de.example.pokemoncollection.data.model



object SetTranslationMapping {

    /*
     * Japanische Sets -> wichtigste deutsche Entsprechung.
     *
     * Die Zuordnung beschreibt die Hauptentsprechung.
     * Sie bedeutet nicht, dass sämtliche Karten des
     * japanischen Sets im deutschen Set enthalten sind.
     */

    private val japaneseMappings = mapOf(

        // Sword & Shield
        "s1w" to "Schwert & Schild",
        "s1h" to "Schwert & Schild",
        "s1a" to "Clash der Rebellen",
        "s2" to "Clash der Rebellen",
        "s2a" to "Flammende Finsternis",
        "s3" to "Flammende Finsternis",
        "s3a" to "Farbenschock",
        "s4" to "Farbenschock",
        "s4a" to "Glänzendes Schicksal",
        "s5i" to "Kampfstile",
        "s5r" to "Kampfstile",
        "s5a" to "Schaurige Herrschaft",
        "s6h" to "Schaurige Herrschaft",
        "s6k" to "Schaurige Herrschaft",
        "s6a" to "Drachenwandel",
        "s7d" to "Drachenwandel",
        "s7r" to "Drachenwandel",
        "s8" to "Fusionsangriff",
        "s9" to "Strahlende Sterne",
        "s9a" to "Astralglanz",
        "s10d" to "Astralglanz",
        "s10p" to "Astralglanz",
        "s10a" to "Verlorener Ursprung",
        "s10b" to "Pokémon GO",
        "s11" to "Verlorener Ursprung",
        "s11a" to "Silberne Sturmwinde",
        "s12" to "Silberne Sturmwinde",
        "s12a" to "Zenit der Könige",

        // Scarlet & Violet
        "sv1s" to "Karmesin & Purpur",
        "sv1v" to "Karmesin & Purpur",
        "sv1a" to "Entwicklungen in Paldea",
        "sv2p" to "Entwicklungen in Paldea",
        "sv2d" to "Entwicklungen in Paldea",
        "sv2a" to "Karmesin & Purpur – 151",
        "sv3" to "Obsidianflammen",
        "sv3a" to "Paradoxrift",
        "sv4k" to "Paradoxrift",
        "sv4m" to "Paradoxrift",
        "sv4a" to "Paldeas Schicksale",
        "sv5k" to "Gewalten der Zeit",
        "sv5m" to "Gewalten der Zeit",
        "sv5a" to "Maskerade im Zwielicht",
        "sv6" to "Maskerade im Zwielicht",
        "sv6a" to "Nebel der Sagen",
        "sv7" to "Stellarkrone",
        "sv7a" to "Stürmische Funken",
        "sv8" to "Stürmische Funken",
        "sv8a" to "Prismatische Entwicklungen"
    )

    fun getGermanName(
        languageCode: String,
        setId: String
    ): String? {

        // Deutsche Sets benötigen keine Übersetzung.
        if (languageCode == "de") {
            return null
        }

        // Die japanischen Setcodes werden auch bei
        // anderen Sprachvarianten verwendet, sofern
        // die jeweilige Datenquelle dieselbe ID liefert.
        return when (languageCode) {
            "ja", "zh-tw", "zh-cn", "ko" ->
                japaneseMappings[setId.lowercase()]

            else -> null
        }
    }
}
