package de.example.pokemoncollection.data.repository

import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.model.CardCorpusIndex
import de.example.pokemoncollection.data.model.CardCorpusSet
import de.example.pokemoncollection.data.remote.CardCorpusApi
import de.example.pokemoncollection.data.remote.CardCorpusClient
import de.example.pokemoncollection.data.model.CardCorpusSetDetail
import de.example.pokemoncollection.data.model.CardCorpusPokemonCardReference
import de.example.pokemoncollection.data.model.CardCorpusPokemonSpecies
import de.example.pokemoncollection.data.model.CardCorpusPainting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CardCorpusRepository(
    private val api: CardCorpusApi = CardCorpusClient.api
) {

    private val pokemonCacheMutex = Mutex()
    private val pokemonCardsCacheMutex = Mutex()
    private val setCacheMutex = Mutex()
    private val paintingCacheMutex = Mutex()
    private val paintingCache = mutableMapOf<String, CardCorpusPainting>()
    private var cachedPokemonSpecies: List<CardCorpusPokemonSpecies>? = null
    private val pokemonCardsCache = mutableMapOf<String, List<CardCorpusPokemonCardReference>>()
    private val setCache = mutableMapOf<String, CardCorpusSetDetail>()

    suspend fun getSets(
        catalog: CardCorpusCatalog
    ): List<CardCorpusSet> {
        return api.getSets(catalog.id)
            .sets
            .reversed()
    }

    suspend fun getIndex(): CardCorpusIndex {
        return api.getIndex()
    }

    fun getImageUrl(
        imageId: String,
        index: CardCorpusIndex,
        width: Int = 240
    ): String {
        val supportedWidth = index.pictures.widths
            .filter { it <= width }
            .maxOrNull()
            ?: index.pictures.widths.min()

        return index.pictures.sized
            .replace("{width}", supportedWidth.toString())
            .replace("{id}", imageId)
    }

    suspend fun getSet(setId: String): CardCorpusSetDetail {
        return setCacheMutex.withLock {
            setCache[setId] ?: api.getSet(setId).also {
                setCache[setId] = it
            }
        }
    }


    /** Lädt die sprachübergreifenden Druck-Entsprechungen einer Kartenillustration. */
    suspend fun getPainting(paintingId: String): CardCorpusPainting {
        val cached = paintingCacheMutex.withLock { paintingCache[paintingId] }
        if (cached != null) return cached

        val loaded = api.getPainting(paintingId)
        return paintingCacheMutex.withLock {
            paintingCache.getOrPut(paintingId) { loaded }
        }
    }

    /**
     * Lädt den vollständigen Pokémon-Index einmalig.
     * Namen in allen gelieferten Sprachen werden danach lokal durchsucht.
     */
    suspend fun getPokemonSpecies(): List<CardCorpusPokemonSpecies> {
        return pokemonCacheMutex.withLock {
            cachedPokemonSpecies ?: api.getPokemonIndex()
                .species
                .also { cachedPokemonSpecies = it }
        }
    }

    /** Sucht eine einzelne Pokémon-Art über ihre sprachunabhängige Dex-Nummer. */
    suspend fun getPokemonSpecies(dex: Int): CardCorpusPokemonSpecies {
        return getPokemonSpecies().firstOrNull { it.dex == dex }
            ?: throw IllegalArgumentException(
                "Das Pokémon mit Pokédex-Nummer $dex wurde nicht gefunden."
            )
    }

    /**
     * Lädt Karten einer Pokémon-Art oder einer konkreten Form aus allen von
     * CardCorpus gemeldeten Sprachkatalogen. CardCorpus erwartet im URL-Pfad
     * immer die numerische Pokédex-Nummer; Sonderformen stehen in der Antwort
     * unter forms[].form.id und forms[].cards.
     * Nicht erreichbare Einzelkataloge werden übersprungen; ein Fehler wird
     * nur geworfen, wenn kein Katalog Daten liefern konnte.
     */
    suspend fun getPokemonCards(
        species: CardCorpusPokemonSpecies,
        pokemonId: String = species.dex.toString()
    ): List<CardCorpusPokemonCardReference> = pokemonCardsCacheMutex.withLock {
        pokemonCardsCache[pokemonId] ?: coroutineScope {
            if (species.catalogs.isEmpty()) {
                return@coroutineScope emptyList()
            }

            val failures = java.util.Collections.synchronizedList(
                mutableListOf<Exception>()
            )

            val results = species.catalogs.distinct().map { requestedCatalog ->
                async {
                    try {
                        val response = api.getPokemonCards(
                            catalog = requestedCatalog,
                            dex = species.dex
                        )

                        val selectedCards = if (pokemonId == species.dex.toString()) {
                            response.cards
                        } else {
                            response.forms
                                .firstOrNull { formCards -> formCards.form.id == pokemonId }
                                ?.cards
                                .orEmpty()
                        }

                        selectedCards.map { card ->
                            CardCorpusPokemonCardReference(
                                catalog = response.catalog.ifBlank { requestedCatalog },
                                card = card
                            )
                        }
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        failures.add(exception)
                        emptyList()
                    }
                }
            }.awaitAll()

            val cards = results.flatten()
                .distinctBy { it.key }
                .sortedWith(
                    compareBy<CardCorpusPokemonCardReference> {
                        it.card.released?.sort.orEmpty()
                    }.thenBy {
                        it.catalog
                    }.thenBy {
                        it.card.number?.short.orEmpty()
                    }
                )

            if (cards.isEmpty() && failures.isNotEmpty()) {
                throw failures.first()
            }

            pokemonCardsCache[pokemonId] = cards
            cards
        }
    }

    /** Bezeichnung der im CardCorpus-Datensatz verwendeten Sprachcodes. */
    fun getLanguageDisplayName(languageCode: String, catalog: String): String {
        return when (languageCode.lowercase(java.util.Locale.ROOT)) {
            "de" -> "Deutsch"
            "en" -> "Englisch"
            "ja", "ja-hrkt" -> "Japanisch"
            "ko" -> "Koreanisch"
            "zh-hans" -> "Chinesisch (vereinfacht)"
            "zh-hant" -> "Chinesisch (traditionell)"
            "fr" -> "Französisch"
            "es" -> "Spanisch"
            "es-419" -> "Spanisch (Lateinamerika)"
            "nl" -> "Niederländisch"
            "it" -> "Italienisch"
            "pt" -> "Portugiesisch"
            "ru" -> "Russisch"
            "pl" -> "Polnisch"
            "sv" -> "Schwedisch"
            "da" -> "Dänisch"
            "no" -> "Norwegisch"
            "fi" -> "Finnisch"
            "vi" -> "Vietnamesisch"
            "th" -> "Thailändisch"
            "id" -> "Indonesisch"
            else -> CardCorpusCatalog.entries
                .firstOrNull { it.id == catalog }
                ?.displayName
                ?: catalog.replace('-', ' ')
                    .replaceFirstChar { it.uppercase() }
        }
    }
}
