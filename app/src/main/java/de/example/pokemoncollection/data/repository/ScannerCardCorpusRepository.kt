package de.example.pokemoncollection.data.repository

import android.os.SystemClock
import android.util.Log
import de.example.pokemoncollection.data.model.CardCorpusCard
import de.example.pokemoncollection.data.model.CardCorpusCardIndex
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.model.CardCorpusSet
import de.example.pokemoncollection.data.model.CardCorpusSetDetail
import de.example.pokemoncollection.data.remote.CardCorpusClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.Normalizer
import kotlin.coroutines.CoroutineContext

/**
 * Lädt die schlanken Kartenlisten katalogweise.
 *
 * Netzwerkzugriffe und Katalogfilterung laufen auf Dispatchers.IO.
 * CPU-intensive Suchoperationen laufen auf Dispatchers.Default.
 *
 * Es wird absichtlich nur ein Kartenkatalog gleichzeitig im Speicher gehalten.
 * Die Suche verarbeitet mehrere Kataloge nacheinander.
 */
class ScannerCardCorpusRepository {

    private val api = CardCorpusClient.api

    private val cacheMutex = Mutex()
    private val searchMutex = Mutex()

    private var cachedCatalogId: String? = null
    private var cachedCatalogIncludesAllLanguages: Boolean = false
    private var cachedCatalogCards: List<CardCorpusCardIndex>? = null

    private val setCache = mutableMapOf<String, CardCorpusSetDetail>()
    private val setCatalogCache = mutableMapOf<String, List<CardCorpusSet>>()

    suspend fun searchOcrText(
        text: String,
        catalogIds: List<String>
    ): List<CardCorpusCardIndex> {
        if (text.isBlank() || catalogIds.isEmpty()) {
            return emptyList()
        }

        // Die komplette Suche läuft auf einem Hintergrund-Dispatcher.
        return withContext(Dispatchers.Default) {
            val coroutineContext = currentCoroutineContext()
            val startedAt = SystemClock.elapsedRealtime()

            searchMutex.withLock {
                // Kartennamen stehen bei Pokémon-Karten im oberen Kartenbereich.
                // Der restliche Text kann andere Karten-/Trainernamen erwähnen,
                // z. B. „Nの覚悟“ im GX-Angriff von Reshiram & Zekrom-GX.
                // Solche Erwähnungen dürfen nicht als eigener Kartentitel zählen.
                val titleText = extractTitleText(text)
                val normalizedTitleText = normalize(titleText)

                // Kartennummern können an verschiedenen Stellen der Karte stehen;
                // deshalb wird dafür weiterhin der vollständige OCR-Text verwendet.
                val numberTokens = extractCardNumbers(text)
                val setCodes = extractSetCodes(text)

                Log.d(
                    TAG,
                    "OCR-Titelbereich=${titleText.replace('\n', ' ')}; " +
                            "Kartennummern=${numberTokens.joinToString()}; " +
                            "Setcodes=${setCodes.joinToString()}"
                )

                val matches =
                    mutableListOf<Pair<CardCorpusCardIndex, Int>>()
                val allResolvedSetIds = mutableSetOf<String>()

                val orderedCatalogIds = catalogIds.distinct()
                for ((catalogIndex, catalogId) in orderedCatalogIds.withIndex()) {
                    coroutineContext.ensureActive()

                    val catalogStartedAt = SystemClock.elapsedRealtime()
                    val cards = loadCards(catalogId)

                    val resolvedSetIds = if (setCodes.isNotEmpty()) {
                        resolveSetIds(catalogId, setCodes) +
                            inferSetIdsFromCards(cards, setCodes)
                    } else {
                        emptySet()
                    }

                    allResolvedSetIds.addAll(resolvedSetIds)

                    Log.d(
                        TAG,
                        "Setcode-Auflösung: Katalog=$catalogId, " +
                                "Codes=${setCodes.joinToString()}, " +
                                "Sets=${resolvedSetIds.joinToString()}"
                    )

                    val catalogMatches = searchOcrInCatalog(
                        catalogId = catalogId,
                        catalogPriority = orderedCatalogIds.size - catalogIndex,
                        cards = cards,
                        normalizedText = normalizedTitleText,
                        numberTokens = numberTokens,
                        recognizedSetIds = resolvedSetIds,
                        coroutineContext = coroutineContext
                    )

                    matches.addAll(catalogMatches)

                    val diagnosticMatches = catalogMatches
                        .sortedByDescending { it.second }
                        .take(DIAGNOSTIC_CANDIDATE_COUNT)
                        .joinToString(separator = " | ") { (card, score) ->
                            "${card.name} [${card.number?.printed ?: card.number?.short ?: "?"}]=$score"
                        }

                    Log.d(
                        TAG,
                        "OCR-Suche: Katalog=$catalogId, " +
                                "Karten=${cards.size}, " +
                                "Treffer=${catalogMatches.size}, " +
                                "Top=$diagnosticMatches, " +
                                "Dauer=${SystemClock.elapsedRealtime() - catalogStartedAt} ms"
                    )
                }

                // Sobald ein erkannter Setcode in einem Sprachkatalog aufgelöst wurde,
                // dürfen Nummerntreffer aus anderen Sets/Katalogen nicht als Ersatz
                // erscheinen. Das verhindert z. B. einen englischen Treffer für eine
                // japanische Karte mit demselben numerischen Kartenteil.
                val setScopedMatches = if (setCodes.isNotEmpty() && allResolvedSetIds.isNotEmpty()) {
                    matches.filter { it.first.set in allResolvedSetIds }
                } else {
                    matches
                }

                val result = setScopedMatches
                    .sortedWith(
                        compareByDescending<Pair<CardCorpusCardIndex, Int>> {
                            it.second
                        }.thenBy {
                            it.first.name
                        }
                    )
                    .distinctBy {
                        "${it.first.set}|${it.first.id}"
                    }
                    .take(MAX_OCR_CANDIDATES)
                    .map {
                        it.first
                    }

                Log.d(
                    TAG,
                    "OCR-Suche abgeschlossen: Kataloge=${catalogIds.distinct().size}, " +
                            "Treffer=${result.size}, " +
                            "Gesamtdauer=${SystemClock.elapsedRealtime() - startedAt} ms"
                )

                result
            }
        }
    }

    suspend fun getManualSearchSets(): List<CardCorpusSet> {
        return withContext(Dispatchers.IO) {
            val result = mutableListOf<CardCorpusSet>()

            // Die Setlisten sind deutlich kleiner als die Kartenkataloge und
            // werden erst geladen, wenn der Nutzer den Setfilter öffnet.
            for (catalog in CardCorpusCatalog.entries) {
                try {
                    result += loadSetCatalog(catalog.id)
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    Log.w(
                        TAG,
                        "Setliste für ${catalog.id} konnte nicht geladen werden: ${exception.message}"
                    )
                }
            }

            val catalogOrder = CardCorpusCatalog.entries
                .mapIndexed { index, catalog -> catalog.id to index }
                .toMap()

            result.distinctBy { it.id }.sortedWith(
                compareBy<CardCorpusSet> { catalogOrder[it.catalog] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
        }
    }

    suspend fun searchManually(
        query: String,
        catalogIds: List<String>,
        setId: String? = null
    ): List<CardCorpusCardIndex> {
        val cleanedQuery = query.trim()
        val isShortNumericId = cleanedQuery.matches(SHORT_NUMERIC_REGEX)

        if (
            (cleanedQuery.length < 2 && !isShortNumericId) ||
            catalogIds.isEmpty()
        ) {
            return emptyList()
        }

        // Auch die manuelle Suche wird vollständig im Hintergrund ausgeführt.
        // Sie ist bewusst nicht an die bei der OCR erkannte Sprache gebunden.
        return withContext(Dispatchers.Default) {
            val coroutineContext = currentCoroutineContext()
            val startedAt = SystemClock.elapsedRealtime()

            searchMutex.withLock {
                val queryNormalized = normalize(cleanedQuery)
                val numbers = extractCardNumbers(cleanedQuery)
                val results = mutableListOf<Pair<CardCorpusCardIndex, Int>>()

                for (catalogId in catalogIds.distinct()) {
                    coroutineContext.ensureActive()

                    val catalogStartedAt = SystemClock.elapsedRealtime()
                    val cards = if (!setId.isNullOrBlank()) {
                        // Bei aktivem Setfilter wird nur das ausgewählte Set
                        // geladen, nicht der komplette Sprachkatalog.
                        getSet(setId).cards.map { card -> toCardIndex(card, setId) }
                    } else {
                        // Die manuelle Suche darf alle Sprachen enthalten.
                        loadCards(catalogId, includeAllLanguages = true)
                    }

                    val catalogResults = searchManuallyInCatalog(
                        cards = cards,
                        queryNormalized = queryNormalized,
                        numbers = numbers,
                        coroutineContext = coroutineContext
                    )

                    results.addAll(catalogResults)

                    Log.d(
                        TAG,
                        "Manuelle Suche: Katalog=$catalogId, " +
                                "Set=${setId ?: "alle"}, " +
                                "Karten=${cards.size}, " +
                                "Treffer=${catalogResults.size}, " +
                                "Dauer=${SystemClock.elapsedRealtime() - catalogStartedAt} ms"
                    )
                }

                val result = results
                    .sortedWith(
                        compareByDescending<Pair<CardCorpusCardIndex, Int>> { it.second }
                            .thenBy { it.first.name }
                    )
                    .distinctBy { "${it.first.set}|${it.first.id}" }
                    .map { it.first }

                Log.d(
                    TAG,
                    "Manuelle Suche abgeschlossen: Kataloge=${catalogIds.distinct().size}, " +
                            "Set=${setId ?: "alle"}, " +
                            "Treffer=${result.size}, " +
                            "Gesamtdauer=${SystemClock.elapsedRealtime() - startedAt} ms"
                )

                result
            }
        }
    }

    private fun toCardIndex(
        card: CardCorpusCard,
        fallbackSetId: String
    ): CardCorpusCardIndex =
        CardCorpusCardIndex(
            id = card.id,
            set = card.set.ifBlank { fallbackSetId },
            name = card.name,
            englishName = card.englishName,
            number = card.number,
            rarity = card.rarity,
            cardType = card.cardType,
            language = card.language,
            released = card.released,
            picture = card.picture
        )

    suspend fun getSet(
        setId: String
    ): CardCorpusSetDetail {
        return withContext(Dispatchers.IO) {
            cacheMutex.withLock {
                setCache[setId] ?: api.getSet(setId).also {
                    setCache[setId] = it
                }
            }
        }
    }

    /**
     * Lädt einen Kartenkatalog oder verwendet den zuletzt geladenen.
     *
     * Netzwerkzugriff und Filterung laufen auf Dispatchers.IO.
     */
    private suspend fun loadCards(
        catalogId: String,
        includeAllLanguages: Boolean = false
    ): List<CardCorpusCardIndex> {
        return withContext(Dispatchers.IO) {
            val coroutineContext = currentCoroutineContext()
            val startedAt = SystemClock.elapsedRealtime()

            val result = cacheMutex.withLock {
                val current = cachedCatalogCards

                if (
                    cachedCatalogId == catalogId &&
                    cachedCatalogIncludesAllLanguages == includeAllLanguages &&
                    current != null
                ) {
                    return@withLock current
                }

                val response = api.getCards(catalogId)
                val allowedLanguages = if (includeAllLanguages) {
                    null
                } else {
                    allowedLanguagesForCatalog(catalogId)
                }

                val filteredCards =
                    ArrayList<CardCorpusCardIndex>(response.cards.size)

                // Explizite Schleife mit regelmäßiger Cancellation-Prüfung.
                response.cards.forEachIndexed { index, card ->
                    if (index % CANCELLATION_CHECK_INTERVAL == 0) {
                        coroutineContext.ensureActive()
                    }

                    val language = normalizeCardLanguage(card.language)

                    val isAllowed =
                        includeAllLanguages ||
                                language == null ||
                                allowedLanguages == null ||
                                language in allowedLanguages

                    if (isAllowed) {
                        filteredCards.add(card)
                    }
                }

                // Vorherigen Katalog ersetzen, damit der Speicherbedarf
                // nicht durch mehrere vollständige Sprachkataloge steigt.
                cachedCatalogId = catalogId
                cachedCatalogIncludesAllLanguages = includeAllLanguages
                cachedCatalogCards = filteredCards

                filteredCards
            }

            Log.d(
                TAG,
                "Katalog geladen: $catalogId, " +
                        "Karten=${result.size}, " +
                        "Dauer=${SystemClock.elapsedRealtime() - startedAt} ms"
            )

            result
        }
    }

    private fun searchOcrInCatalog(
        catalogId: String,
        catalogPriority: Int,
        cards: List<CardCorpusCardIndex>,
        normalizedText: String,
        numberTokens: Set<String>,
        recognizedSetIds: Set<String>,
        coroutineContext: CoroutineContext
    ): List<Pair<CardCorpusCardIndex, Int>> {
        val expectedLanguage = expectedLanguageForCatalog(catalogId)

        // Der Katalog kann z. B. Deutsch und Englisch enthalten. Bei erkannter
        // Sprache werden fremdsprachige Datensätze ausgeschlossen; Datensätze ohne
        // Sprachfeld bleiben als schwächerer Fallback erhalten.
        val languageAndSetScopedCards = cards.filter { card ->
            val cardLanguage = normalizeCardLanguage(card.language)
            val languageMatches = expectedLanguage == null ||
                cardLanguage == null ||
                cardLanguage == expectedLanguage
            val setMatches = recognizedSetIds.isEmpty() || card.set in recognizedSetIds
            languageMatches && setMatches
        }

        if (languageAndSetScopedCards.isEmpty()) return emptyList()

        val numberMatches = mutableListOf<Pair<CardCorpusCardIndex, Int>>()
        val nameMatches = mutableListOf<Pair<CardCorpusCardIndex, Int>>()

        languageAndSetScopedCards.forEachIndexed { index, card ->
            if (index % CANCELLATION_CHECK_INTERVAL == 0) {
                coroutineContext.ensureActive()
            }

            val numberScore = if (numberTokens.isNotEmpty()) {
                cardNumberScore(card, numberTokens)
            } else {
                0
            }

            val names = normalizedNameCandidates(card)
            val titleScore = nameScore(normalizedText, names)
            val languageScore = if (
                expectedLanguage != null &&
                normalizeCardLanguage(card.language) == expectedLanguage
            ) {
                LANGUAGE_MATCH_SCORE
            } else {
                0
            }
            val setScore = if (recognizedSetIds.isNotEmpty() && card.set in recognizedSetIds) {
                SET_MATCH_SCORE
            } else {
                0
            }
            // Bei nicht eindeutigem OCR-Schriftsystem wird die erkannte Sprache
            // in der Katalogreihenfolge bevorzugt, ohne andere Sprachen komplett
            // auszuschließen. Ein aufgelöster Setcode hat weiterhin Vorrang.
            val catalogLanguagePriority = catalogPriority * CATALOG_PRIORITY_SCORE

            if (numberScore > 0) {
                // Vollständige Nummern sind das stärkste Signal. Set und Sprache
                // grenzen davor ein; der erkannte Name sortiert gleichwertige
                // Nummerntreffer zusätzlich.
                val score = numberScore * NUMBER_SCORE_BASE +
                    setScore +
                    languageScore +
                    catalogLanguagePriority +
                    titleScore
                numberMatches.add(card to score)
            }

            if (titleScore >= MIN_OCR_NAME_SCORE) {
                // Der Name bleibt ein unabhängiges Rückfallsignal. Bei einer
                // bloßen Einzelzahl kann er einen zufälligen KP-/Schadenswert
                // überstimmen; erkannte Set- und Sprachgrenzen gelten weiter.
                val score = NAME_ONLY_SCORE_BASE +
                    (numberScore * NAME_NUMBER_HINT_SCORE) +
                    setScore +
                    languageScore +
                    catalogLanguagePriority +
                    titleScore
                nameMatches.add(card to score)
            }
        }

        val hasStructuredNumber = numberTokens.any { token ->
            '/' in token || token.any(Char::isLetter)
        }

        return when {
            // Vollständige Kartennummern wie 138/086 haben Vorrang vor Namen.
            hasStructuredNumber && numberMatches.isNotEmpty() -> numberMatches

            // Einzelzahlen sind oft KP oder Angriffsschaden. Bei solchen OCR-
            // Ergebnissen hat ein sicher erkannter Kartentitel Vorrang.
            !hasStructuredNumber && nameMatches.isNotEmpty() -> nameMatches

            // Rückfälle, wenn der stärkere Schlüssel nicht lesbar/zuordenbar war.
            numberMatches.isNotEmpty() -> numberMatches
            nameMatches.isNotEmpty() -> nameMatches
            else -> emptyList()
        }
    }

    private fun expectedLanguageForCatalog(catalogId: String): String? = when (catalogId) {
        "german" -> "de"
        "english" -> "en"
        "japanese" -> "ja"
        "korean" -> "ko"
        "zh-hans" -> "zh-hans"
        "zh-hant" -> "zh-hant"
        else -> null
    }

    private fun normalizeCardLanguage(value: String?): String? {
        val language = value?.trim()?.lowercase()?.replace('_', '-')
            ?: return null
        if (language.isBlank()) return null

        return when {
            language == "de" || language.startsWith("de-") || language == "german" -> "de"
            language == "en" || language.startsWith("en-") || language == "english" -> "en"
            language == "ja" || language.startsWith("ja-") || language == "jp" || language == "japanese" -> "ja"
            language == "ko" || language.startsWith("ko-") || language == "korean" -> "ko"
            language == "zh-hans" || language.startsWith("zh-hans-") ||
                language == "zh-cn" || language == "zh-sg" || language == "zh-hans-cn" -> "zh-hans"
            language == "zh-hant" || language.startsWith("zh-hant-") ||
                language == "zh-tw" || language == "zh-hk" || language == "zh-mo" -> "zh-hant"
            language == "zh" -> null
            else -> language
        }
    }

    private fun searchManuallyInCatalog(
        cards: List<CardCorpusCardIndex>,
        queryNormalized: String,
        numbers: Set<String>,
        coroutineContext: CoroutineContext
    ): List<Pair<CardCorpusCardIndex, Int>> {

        val results =
            mutableListOf<Pair<CardCorpusCardIndex, Int>>()

        cards.forEachIndexed { index, card ->
            if (index % CANCELLATION_CHECK_INTERVAL == 0) {
                coroutineContext.ensureActive()
            }

            val numberMatch =
                numbers.isNotEmpty() &&
                        cardNumberScore(card, numbers) > 0

            val normalizedId = normalize(card.id)

            val exactIdMatch =
                normalizedId.isNotBlank() &&
                        queryNormalized == normalizedId

            val partialIdMatch =
                queryNormalized.length >= 3 &&
                        normalizedId.contains(queryNormalized)

            // Die manuelle Freitextsuche darf auch direkt über die CardCorpus-Set-ID
            // auf ein Set zielen, z. B. DLR. Namen und Kartennummern bleiben daneben
            // weiterhin suchbar; für Setcodes gibt es zusätzlich den Setpicker.
            val normalizedSetId = normalize(card.set)
            val exactSetIdMatch = normalizedSetId.isNotBlank() &&
                    queryNormalized == normalizedSetId
            val partialSetIdMatch = queryNormalized.length >= 2 &&
                    normalizedSetId.contains(queryNormalized)

            // Namen werden nur einmal pro Karte normalisiert.
            val names = normalizedNameCandidates(card)

            val normalizedCardName =
                names.firstOrNull()?.second.orEmpty()

            val normalizedEnglishName =
                names.getOrNull(1)?.second.orEmpty()

            val nameMatch = nameScore(
                queryNormalized,
                names
            )

            val queryContainsName =
                normalizedCardName.isNotEmpty() &&
                        queryNormalized.contains(normalizedCardName)

            val nameContainsQuery =
                queryNormalized.length >= 3 &&
                        (
                                normalizedCardName.contains(queryNormalized) ||
                                        normalizedEnglishName.contains(queryNormalized)
                                )

            val score = when {
                exactIdMatch ->
                    250 + nameMatch

                partialIdMatch ->
                    225 + nameMatch

                exactSetIdMatch ->
                    215 + nameMatch

                numberMatch ->
                    200 + nameMatch

                partialSetIdMatch ->
                    175 + nameMatch

                queryContainsName || nameContainsQuery ->
                    150 + nameMatch

                nameMatch >= MIN_MANUAL_NAME_SCORE ->
                    nameMatch

                else ->
                    null
            }

            if (score != null) {
                results.add(card to score)
            }
        }

        return results
    }

    /**
     * Erstellt normalisierte Namen für eine Karte.
     *
     * Das Ergebnis wird innerhalb eines Kartenvergleichs wiederverwendet,
     * statt die Namen bei mehreren Prüfschritten erneut zu normalisieren.
     */
    private fun normalizedNameCandidates(
        card: CardCorpusCardIndex
    ): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>(2)

        if (card.name.isNotBlank()) {
            result.add(
                card.name to normalize(card.name)
            )
        }

        val englishName = card.englishName

        if (!englishName.isNullOrBlank()) {
            result.add(
                englishName to normalize(englishName)
            )
        }

        return result
    }

    private fun nameScore(
        normalizedText: String,
        names: List<Pair<String, String>>
    ): Int {
        if (normalizedText.isBlank()) return 0

        var best = 0

        names.forEach { (originalName, normalizedName) ->
            // Ein einzelnes Zeichen wie „N“ ist auf einer Pokémon-Karte oft
            // Teil des Fließtexts oder der Illustration. Es ist kein belastbarer
            // OCR-Namens-Treffer und darf keine Trainerkarte auswählen.
            if (normalizedName.length < MIN_CARD_NAME_LENGTH) {
                return@forEach
            }

            if (normalizedText.contains(normalizedName)) {
                best = maxOf(best, 100)
                return@forEach
            }

            val words = WORD_SEPARATOR_REGEX
                .split(originalName)
                .map(::normalize)
                .filter { it.length >= MIN_CARD_NAME_LENGTH }
                .distinct()

            if (words.isNotEmpty()) {
                val matched = words.count { word ->
                    normalizedText.contains(word)
                }

                val score = (matched * 100) / words.size
                best = maxOf(best, score)
            }

            // Japanische Tag-Team-Namen bestehen oft aus mehreren Pokémon-Namen,
            // die mit „＆“ oder „&“ verbunden sind. Erkennt OCR nur einen der beiden
            // Namen (z. B. „ゼクロム“ in „レシラム＆ゼクロムGX“), darf der Treffer
            // nicht wegen einer Wortquote von 50 % knapp unter der Schwelle landen.
            // Ein vollständig erkanntes Teil-Pokémon zählt als starker Teiltreffer,
            // bleibt aber bewusst schwächer als ein vollständig erkannter Kartentitel.
            val componentScore = cjkComponentScore(
                normalizedText = normalizedText,
                originalName = originalName
            )
            best = maxOf(best, componentScore)

            // Zusätzliche Toleranz für unscharfe oder teilweise erkannte CJK-Namen.
            val cjkScore = cjkBigramScore(
                normalizedText = normalizedText,
                normalizedName = normalizedName
            )
            best = maxOf(best, cjkScore)
        }

        return best
    }

    /**
     * Bewertet einzelne Namensbestandteile zusammengesetzter Pokémon-Namen.
     * Beispiel: Ein OCR-Ergebnis „ゼクロム“ soll auch „レシラム＆ゼクロムGX“
     * als plausiblen Teiltreffer erkennen, nicht nur einzelne Zekrom-Karten.
     */
    private fun cjkComponentScore(
        normalizedText: String,
        originalName: String
    ): Int {
        val components = CJK_COMPONENT_SEPARATOR_REGEX
            .split(originalName)
            .map(::normalize)
            .filter { it.isNotBlank() }

        val meaningfulComponents = components.mapNotNull { component ->
            val cjkPart = component.filter(::isCjkOrKana)
            cjkPart.takeIf { it.length >= MIN_CJK_COMPONENT_LENGTH }
        }

        if (meaningfulComponents.isEmpty()) return 0

        // GX/V/VMAX und ähnliche Suffixe dürfen fehlen: Für den eigentlichen
        // japanischen Pokémon-Namen zählen nur die Kana-/Kanji-Bestandteile.
        val matchedComponents = meaningfulComponents.count { component ->
            normalizedText.contains(component)
        }

        return when {
            // Beide Pokémon des TAG TEAM wurden erkannt. Das ist stärker als ein
            // Treffer auf einer einzelnen Reshiram- oder Zekrom-Karte.
            meaningfulComponents.size >= 2 &&
                    matchedComponents == meaningfulComponents.size ->
                FULL_CJK_COMPOSITE_MATCH_SCORE

            // Nur ein Teil des zusammengesetzten Namens wurde erkannt.
            matchedComponents > 0 ->
                CJK_COMPONENT_MATCH_SCORE

            else -> 0
        }
    }

    /**
     * Extrahiert den oberen Titelbereich. OCR liefert je nach Sprache häufig
     * zuerst KP/HP und Entwicklungsstufen. Diese Metadaten werden aus einem
     * etwas größeren Kopfbereich entfernt. Bei lateinischen Karten werden nur
     * die ersten zwei sinnvollen Zeilen verwendet, damit Angriffstexte nicht
     * unnötig in den Namensvergleich gelangen; CJK behält vier Zeilen.
     */
    private fun extractTitleText(text: String): String {
        // OCR-Reihenfolge enthält je nach Sprache häufig zuerst KP/HP und
        // Entwicklungsangaben. Diese Zeilen werden übersprungen, bevor das
        // eigentliche Titellimit angewendet wird, damit der Name nicht aus dem
        // Suchfenster fällt.
        val metadataLines = setOf(
            "たね", "ベイビー", "1進化", "2進化", "進化", "弱点", "抵抗力",
            "にげる", "特性", "ポケパワー", "ポケボディー",
            "trainer", "energy", "energie", "basic", "basis",
            "illus", "illustrator", "illustration", "copyright",
            "stage1", "stage2", "phase1", "phase2", "stufe1", "stufe2", "entwicklung",
            "entwickeltsichaus", "evolvesfrom", "weakness", "schwäche", "schwaeche",
            "resistance", "resistenz", "retreat", "rückzug", "rueckzug"
        )
        val metadataPrefixes = setOf(
            "basic", "basis", "stage1", "stage2", "phase1", "phase2", "stufe1", "stufe2",
            "illus", "illustrator", "illustration", "copyright",
            "entwickeltsichaus", "evolvesfrom", "weakness", "schwäche", "schwaeche",
            "resistance", "resistenz", "retreat", "rückzug", "rueckzug"
        )

        val meaningfulLines = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(MAX_TITLE_SCAN_LINES)
            .filterNot { line ->
                val compact = line
                    .replace(Regex("\\s+"), "")
                    .trim(':', '|', '•')
                val normalized = compact.lowercase()
                compact.matches(
                    Regex("(?:HP|KP|PS)?[0-9０-９]{1,4}(?:HP|KP|PS)?", RegexOption.IGNORE_CASE)
                ) || normalized in metadataLines ||
                    metadataPrefixes.any { prefix -> normalized.startsWith(prefix) }
            }
            .toList()

        val titleLineLimit = if (meaningfulLines.any { line ->
                line.any(::isCjkOrKana)
            }) {
            MAX_TITLE_LINES
        } else {
            MAX_LATIN_TITLE_LINES
        }

        return meaningfulLines
            .take(titleLineLimit)
            .joinToString(" ")
    }

    /**
     * Bewertet teilweise erkannte japanische/chinesische Namen anhand von
     * Zeichenpaaren. Der Fließtext wird dafür nicht verwendet, sondern nur
     * der zuvor extrahierte Titelbereich.
     */
    private fun cjkBigramScore(
        normalizedText: String,
        normalizedName: String
    ): Int {
        if (normalizedName.length < MIN_CJK_NAME_LENGTH) return 0

        val bigrams = normalizedName
            .windowed(size = 2, step = 1)
            .filter { pair -> pair.any(::isCjkOrKana) }
            .distinct()

        if (bigrams.size < MIN_CJK_BIGRAMS) return 0

        val matched = bigrams.count { bigram ->
            normalizedText.contains(bigram)
        }

        return (matched * 100) / bigrams.size
    }

    private fun isCjkOrKana(value: Char): Boolean {
        val code = value.code
        return code in 0x3040..0x30FF || // Hiragana/Katakana
                code in 0x31F0..0x31FF || // Katakana-Erweiterungen
                code in 0x3400..0x4DBF || // CJK Extension A
                code in 0x4E00..0x9FFF || // Han
                code in 0xF900..0xFAFF || // Kompatibilitätszeichen
                code in 0xAC00..0xD7AF || // Hangul-Silben
                code in 0x1100..0x11FF || // Hangul-Jamo
                code in 0x3130..0x318F || // Hangul-Kompatibilitäts-Jamo
                code in 0xA960..0xA97F || // Hangul-Jamo-Erweiterung A
                code in 0xD7B0..0xD7FF    // Hangul-Jamo-Erweiterung B
    }

    private fun allowedLanguagesForCatalog(
        catalogId: String
    ): Set<String>? {
        return when (catalogId) {
            "german" ->
                setOf("de")

            // Bei erkannter Sprache werden sprachfremde Karten ausgeschlossen.
            "english" ->
                setOf("en")

            "japanese" ->
                setOf("ja")

            "korean" ->
                setOf("ko")

            "zh-hans" ->
                setOf("zh-hans")

            "zh-hant" ->
                setOf("zh-hant")

            else ->
                null
        }
    }

    private fun extractSetCodes(text: String): Set<String> {
        return SET_CODE_PATTERN.findAll(text)
            .map { normalizeSetCode(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toSet()
    }

    private suspend fun loadSetCatalog(catalogId: String): List<CardCorpusSet> {
        return withContext(Dispatchers.IO) {
            cacheMutex.withLock {
                setCatalogCache[catalogId] ?: api.getSets(catalogId).sets.also {
                    setCatalogCache[catalogId] = it
                }
            }
        }
    }

    private suspend fun resolveSetIds(
        catalogId: String,
        setCodes: Set<String>
    ): Set<String> {
        val sets = try {
            loadSetCatalog(catalogId)
        } catch (exception: Exception) {
            Log.w(TAG, "Setkatalog $catalogId konnte nicht geladen werden: ${exception.message}")
            return emptySet()
        }

        return sets.asSequence()
            .filter { set ->
                val explicitCodes = listOfNotNull(set.code, set.printedCode)
                    .map(::normalizeSetCode)
                val idPart = set.id.substringAfterLast('/')
                val idCodeCandidates = SET_CODE_PATTERN.findAll(idPart)
                    .map { normalizeSetCode(it.groupValues[1]) }
                    .toSet()
                val normalizedId = normalizeSetCode(idPart)

                explicitCodes.any { it in setCodes } ||
                    idCodeCandidates.any { it in setCodes } ||
                    setCodes.any { code ->
                        // Manche Set-IDs enthalten den Setcode als Präfix,
                        // gefolgt von einem Setnamen. Nur an einer klaren
                        // Trennstelle matchen, um SV1 nicht mit SV11 zu verwechseln.
                        idPart.uppercase().startsWith(code) &&
                            (idPart.length == code.length ||
                                idPart[code.length] == '-' ||
                                idPart[code.length] == '_')
                    } ||
                    normalizedId in setCodes
            }
            .map { it.id }
            .toSet()
    }

    private fun normalizeSetCode(value: String): String =
        value.uppercase().replace(Regex("[^A-Z0-9]"), "")

    private fun inferSetIdsFromCards(
        cards: List<CardCorpusCardIndex>,
        setCodes: Set<String>
    ): Set<String> {
        return cards.asSequence()
            .map { it.set }
            .filter { setId ->
                val idPart = setId.substringAfterLast('/')
                val embeddedCodes = SET_CODE_PATTERN.findAll(idPart)
                    .map { normalizeSetCode(it.groupValues[1]) }
                    .toSet()
                embeddedCodes.any { it in setCodes } || setCodes.any { code ->
                    idPart.uppercase().startsWith(code) &&
                        (idPart.length == code.length ||
                            idPart[code.length] == '-' ||
                            idPart[code.length] == '_')
                }
            }
            .toSet()
    }

    private fun extractCardNumbers(
        text: String
    ): Set<String> {
        val numberSearchText = DECORATED_SLASH_PATTERN.replace(text) { match ->
            match.groupValues[1] + match.groupValues[2]
        }

        val structuredNumbers = linkedSetOf<String>()

        // Vollständige Kartennummern haben Vorrang. Das Seltenheitskürzel wird
        // ausdrücklich getrennt behandelt und nie Teil des Nummernschlüssels.
        SLASH_PATTERN.findAll(numberSearchText).forEach { match ->
            val raw = match.groupValues[1]
            val normalized = numberKey(raw)
            if (normalized.isNotBlank()) structuredNumbers += normalized

            val parts = raw.split('/')
            if (parts.size == 2 && parts[1].trim().firstOrNull()?.isDigit() == true) {
                val numberWithoutSetPrefix = parts[0].replace(SET_PREFIX_REGEX, "")
                if (numberWithoutSetPrefix != parts[0]) {
                    structuredNumbers += numberKey("$numberWithoutSetPrefix/${parts[1]}")
                }
            }
        }

        PROMO_SLASH_PATTERN.findAll(numberSearchText).forEach { match ->
            val token = numberKey(match.groupValues[1])
            if (token.isNotBlank()) structuredNumbers += token
        }

        if (structuredNumbers.isNotEmpty()) {
            return structuredNumbers
        }

        // Nummern mit festem Präfix (z. B. SVP-001) nur dann verwenden,
        // wenn keine vollständige Nummer mit Schrägstrich erkannt wurde.
        val prefixedNumbers = PREFIXED_NUMBER_PATTERN.findAll(numberSearchText)
            .map { numberKey(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toCollection(linkedSetOf())

        if (prefixedNumbers.isNotEmpty()) {
            return prefixedNumbers
        }

        // Reine Einzelzahlen sind die letzte Möglichkeit. So werden bei einer
        // erkannten Nummer 138/086 nicht zusätzlich KP 80 oder 138/086-Teile
        // mit beliebigen Kartennummern verglichen.
        return STANDALONE_NUMBER_PATTERN.findAll(numberSearchText)
            .map { numberKey(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .toCollection(linkedSetOf())
    }

    private fun cardNumberScore(
        card: CardCorpusCardIndex,
        ocrNumbers: Set<String>
    ): Int {
        val printed = card.number?.printed?.let(::numberKey).orEmpty()
        val short = card.number?.short?.let(::numberKey).orEmpty()
        val cardId = numberKey(card.id)

        // Promo-Kennungen wie 001/SV-P sind zusammengesetzte Schlüssel.
        // Der numerische Teil darf niemals allein eine andere Karte treffen.
        val promoTokens = ocrNumbers.filter(::isPromoNumberToken)
        if (promoTokens.isNotEmpty()) {
            return promoTokens.maxOfOrNull { promoToken ->
                promoNumberScore(
                    card = card,
                    promoToken = promoToken,
                    printed = printed,
                    short = short,
                    cardId = cardId
                )
            } ?: 0
        }

        val hasFullSetNumber = ocrNumbers.any { '/' in it }
        return ocrNumbers.maxOfOrNull { token ->
            if (hasFullSetNumber) {
                // Bei 138/086 ausschließlich die vollständige Kombination
                // vergleichen. Ein short=138 darf nicht beliebige Sets treffen.
                when {
                    printed == token -> 100
                    short == token -> 95
                    cardId == token -> 90
                    else -> 0
                }
            } else {
                when {
                    short.isNotBlank() && short == token -> 85
                    printed.isNotBlank() && printed == token -> 80
                    cardId.isNotBlank() && cardId == token -> 70
                    printed.substringBefore('/').isNotBlank() &&
                        printed.substringBefore('/') == token -> 45
                    else -> 0
                }
            }
        } ?: 0
    }

    /**
     * Bewertet eine vollständige Promo-Kennung wie „001/SV-P“.
     * Nummer und Promo-Code müssen gemeinsam im CardCorpus-Datensatz vorkommen.
     */
    private fun promoNumberScore(
        card: CardCorpusCardIndex,
        promoToken: String,
        printed: String,
        short: String,
        cardId: String
    ): Int {
        val promoPrefix = promoToken.substringBefore('/')
        val promoSuffix = promoToken.substringAfter('/')
        if (promoPrefix.isBlank() || promoSuffix.isBlank()) return 0

        if (printed == promoToken || short == promoToken || cardId == promoToken) {
            return 100
        }

        val printedNumericSuffix = card.number?.printed
            ?.let { STANDALONE_NUMBER_PATTERN.findAll(it).lastOrNull()?.groupValues?.get(1) }
            ?.let(::numberKey)
            .orEmpty()

        val hasPromoCode = printed.contains(promoSuffix) ||
            numberKey(card.set).contains(promoSuffix) ||
            cardId.contains(promoSuffix)

        val hasMatchingSequence = printed == promoPrefix ||
            printedNumericSuffix == promoPrefix ||
            short == promoPrefix ||
            cardId == promoPrefix

        return if (hasPromoCode && hasMatchingSequence) 90 else 0
    }

    private fun isPromoNumberToken(token: String): Boolean =
        '/' in token && token.substringAfter('/').any(Char::isLetter)

    private fun numberKey(value: String): String {
        val cleaned = value
            .uppercase()
            .replace(NON_NUMBER_KEY_REGEX, "")

        val parts = cleaned.split('/')
        return parts.mapIndexed { index, part ->
            val withoutRarity = if (index == 1) {
                part.replace(RARITY_SUFFIX_REGEX, "")
            } else {
                part
            }
            if (withoutRarity.all(Char::isDigit)) {
                withoutRarity.trimStart('0').ifEmpty { "0" }
            } else {
                withoutRarity
            }
        }.joinToString("/")
    }

    private fun normalize(value: String): String {
        // NFD trennt koreanische Hangul-Silben in einzelne Jamo-Zeichen.
        // Nach dem Entfernen lateinischer Diakritika deshalb wieder NFC bilden,
        // damit Hangul als Silben erhalten bleibt und CJK-Vergleiche greifen.
        return Normalizer.normalize(
            Normalizer.normalize(value, Normalizer.Form.NFD)
                .replace(DIACRITICS_REGEX, ""),
            Normalizer.Form.NFC
        )
            .lowercase()
            .replace(NON_ALPHANUMERIC_REGEX, "")
    }

    private companion object {
        const val TAG = "ScannerCardSearch"

        const val MAX_OCR_CANDIDATES = 20

        // Muss größer als jeder mögliche Titel-Score sein. Der Titel-Score
        // kann bei einem vollständig erkannten TAG-TEAM-Namen 112 erreichen.
        // Mit 101 wurde 4 * 101 + 112 per Modulo wieder zu 11 und der beste
        // Treffer fälschlich als unzureichend herausgefiltert.
        const val NUMBER_SCORE_BASE = 1000
        const val SET_MATCH_SCORE = 500
        const val LANGUAGE_MATCH_SCORE = 200
        const val CATALOG_PRIORITY_SCORE = 40
        const val NAME_ONLY_SCORE_BASE = 10000
        const val NAME_NUMBER_HINT_SCORE = 50

        const val MIN_OCR_NAME_SCORE = 55
        const val MIN_MANUAL_NAME_SCORE = 65

        const val MIN_CARD_NAME_LENGTH = 2
        const val MIN_CJK_NAME_LENGTH = 3
        const val MIN_CJK_BIGRAMS = 2
        const val MIN_CJK_COMPONENT_LENGTH = 3
        const val CJK_COMPONENT_MATCH_SCORE = 78
        const val FULL_CJK_COMPOSITE_MATCH_SCORE = 112
        const val MAX_TITLE_LINES = 4
        const val MAX_LATIN_TITLE_LINES = 2
        const val MAX_TITLE_SCAN_LINES = 8
        const val DIAGNOSTIC_CANDIDATE_COUNT = 8

        const val CANCELLATION_CHECK_INTERVAL = 128

        val SHORT_NUMERIC_REGEX = Regex("\\d{1,4}")

        // Japanische Setcodes wie SV11B, SV11W, SV6a oder S10P.
        val SET_CODE_PATTERN = Regex(
            "(?i)(?<![A-Z0-9])([A-Z]{2}\\d{1,3}[A-Z]?)(?![A-Z0-9])"
        )

        val DECORATED_SLASH_PATTERN = Regex(
            "(?i)(?<![A-Z0-9])" +
                "([A-Z]{0,5}\\s*[- ]?\\s*\\d{1,4})" +
                "\\s*[^A-Z0-9/]{1,3}\\s*" +
                "(/\\s*[A-Z]{0,5}\\s*[- ]?\\s*\\d{1,4})" +
                "(?![A-Z0-9])"
        )

        val SLASH_PATTERN = Regex(
            "(?i)(?<![A-Z0-9])" +
                    "([A-Z]{0,5}\\s*[- ]?\\s*\\d{1,4}" +
                    "\\s*/\\s*[A-Z]{0,5}\\s*[- ]?\\s*\\d{1,4})" +
                    "\\s*(?:SAR|CSR|SSR|SIR|CHR|ACE|RRR|AR|UR|HR|SR|RR|PR|R|U|C)?" +
                    "(?![A-Z0-9])"
        )

        val PREFIXED_NUMBER_PATTERN = Regex(
            "(?i)(?<![A-Z0-9])" +
                    "([A-Z]{3,6}\\s*[- ]?\\s*\\d{1,4}" +
                    "|[A-Z]{2}[-]\\d{1,4}" +
                    "|[A-Z]{2}\\d{1,4})" +
                    "(?![A-Z0-9])"
        )

        val PROMO_SLASH_PATTERN = Regex(
            "(?i)(?<![A-Z0-9])" +
                "(?:[A-Z]{1,5}\\s+)?" +
                "(\\d{1,4}\\s*/\\s*[A-Z]{1,6}(?:[- ][A-Z]{1,6})?)" +
                "(?![A-Z0-9])"
        )

        val STANDALONE_NUMBER_PATTERN = Regex(
            "(?<![A-Z0-9])(\\d{1,4})(?![A-Z0-9])"
        )

        val SET_PREFIX_REGEX = Regex(
            "(?i)^[A-Z]{2,5}\\s*[- ]?\\s*"
        )

        val NON_NUMBER_KEY_REGEX = Regex("[^A-Z0-9/]")
        val RARITY_SUFFIX_REGEX = Regex("(?:SAR|CSR|SSR|SIR|CHR|ACE|RRR|AR|UR|HR|SR|RR|PR|R|U|C)$")

        val DIACRITICS_REGEX = Regex("\\p{Mn}+")

        val NON_ALPHANUMERIC_REGEX = Regex(
            "[^\\p{L}\\p{N}]"
        )

        val WORD_SEPARATOR_REGEX = Regex(
            "[^\\p{L}\\p{N}]+"
        )

        val CJK_COMPONENT_SEPARATOR_REGEX = Regex(
            "[&＆+＋/／・･、，,\\s]+"
        )
    }
}
