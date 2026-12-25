package de.example.pokemoncollection.data.model



object CardCorpusVariantLabels {

    fun finish(value: String?): String? {
        return when (normalize(value)) {
            "holo" -> "Holo"
            "reverse_holo" -> "Reverse Holo"
            "non_holo" -> "Non-Holo"
            "cosmos_holo" -> "Cosmos Holo"
            "cracked_ice_holo" -> "Cracked-Ice-Holo"
            "galaxy_holo" -> "Galaxy Holo"
            "pokeball_holo" -> "Pokéball-Holo"
            "masterball_holo" -> "Meisterball-Holo"
            else -> value?.takeIf { it.isNotBlank() }
                ?.let { humanize(it) }
        }
    }

    fun edition(value: String?): String? {
        return when (normalize(value)) {
            "first_edition" -> "Erste Edition"
            "unlimited" -> "Unlimitiert"
            "shadowless" -> "Shadowless"
            else -> value?.takeIf { it.isNotBlank() }
                ?.let { humanize(it) }
        }
    }

    fun stamp(value: String?): String? {
        return when (normalize(value)) {
            "prerelease" -> "Prerelease-Stempel"
            "staff" -> "Staff-Stempel"
            "winner" -> "Winner-Stempel"
            else -> value?.takeIf { it.isNotBlank() }
                ?.let { humanize(it) }
        }
    }

    fun role(value: String?): String? {
        return when (normalize(value)) {
            "standard" -> "Standardversion"
            "print_run" -> "Druckauflage"
            "promo" -> "Promokarte"
            "error" -> "Fehldruck"
            "test" -> "Testdruck"
            "oversized" -> "Übergröße"
            "serial_code" -> "Seriennummer-Version"
            else -> value?.takeIf { it.isNotBlank() }
                ?.let { humanize(it) }
        }
    }

    private fun normalize(value: String?): String {
        return value?.trim()?.lowercase().orEmpty()
    }

    private fun humanize(value: String): String {
        return value
            .replace('_', ' ')
            .replace('-', ' ')
            .replaceFirstChar { it.uppercase() }
    }
}
