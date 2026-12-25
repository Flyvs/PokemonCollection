package de.example.pokemoncollection.ui.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.paddle.ocr.EngineConfig
import com.paddle.ocr.PaddleOCR
import com.paddle.ocr.PaddleOCRConfig
import com.paddle.ocr.model.OCRRunResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.Normalizer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hält genau eine PaddleOCR-Instanz im Speicher. Die normale PP-OCRv6-Instanz
 * erkennt Japanisch sowie vereinfachtes/traditionelles Chinesisch. Optional
 * kann eine separate koreanische PP-OCRv5-Recognition-Datei geladen werden.
 *
 * Bei schwachen Vollkarten-Ergebnissen werden Kartenkopf und Nummernbereich
 * zusätzlich vergrößert erkannt. Die Mutex verhindert parallele ONNX-Aufrufe
 * und Modelwechsel während einer laufenden Erkennung.
 */
class PaddleOcrService(context: Context) {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private var paddleOCR: PaddleOCR? = null
    private var loadedModel: RecognitionModel? = null
    private var koreanAssetsAvailable: Boolean? = null

    /** Bestehende Datei-API, z. B. für den OCR-Testbereich. */
    suspend fun recognize(
        photoFile: File,
        preferKoreanModel: Boolean = false
    ): PaddleOcrRecognition {
        if (!photoFile.exists() || photoFile.length() == 0L) {
            throw IllegalArgumentException(
                "Die aufgenommene Bilddatei ist leer oder nicht vorhanden."
            )
        }

        val imageBounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(photoFile.absolutePath, imageBounds)

        val imageBytes = withContext(Dispatchers.IO) {
            photoFile.readBytes()
        }

        return recognize(
            imageBytes = imageBytes,
            imageWidth = imageBounds.outWidth,
            imageHeight = imageBounds.outHeight,
            preferKoreanModel = preferKoreanModel
        )
    }

    /**
     * Verarbeitet ein bereits komprimiertes Kamerabild direkt aus dem ImageAnalysis-Frame.
     * Es wird keine temporäre Datei auf dem Gerätespeicher benötigt.
     */
    suspend fun recognize(
        imageBytes: ByteArray,
        imageWidth: Int,
        imageHeight: Int,
        preferKoreanModel: Boolean = false
    ): PaddleOcrRecognition = mutex.withLock {
        if (imageBytes.isEmpty()) {
            throw IllegalArgumentException("Das Kamerabild enthält keine Bilddaten.")
        }

        try {
            val hasKoreanModel = hasKoreanModelAssets()
            val initialModel = if (preferKoreanModel && hasKoreanModel) {
                RecognitionModel.KOREAN
            } else {
                RecognitionModel.DEFAULT
            }

            if (preferKoreanModel && !hasKoreanModel) {
                Log.w(
                    TAG,
                    "Koreanisches PaddleOCR-Modell wurde angefordert, aber " +
                        "models/korean/inference.onnx und inference.yml fehlen. " +
                        "Es wird PP-OCRv6 verwendet; dieses Modell erkennt Hangul nicht."
                )
            }

            val initialEngine = getEngine(initialModel)
            val initialResult = runRecognitionWithFocusedRetry(
                engine = initialEngine,
                imageBytes = imageBytes,
                imageWidth = imageWidth,
                imageHeight = imageHeight
            )

            // PP-OCRv6 besitzt keine Hangul-Zeichen. Wenn der normale Durchlauf
            // praktisch nur lateinische Fragmente oder sehr wenig Text liefert,
            // wird optional die koreanische Recognition-Variante ausprobiert.
            // Bei klar erkanntem Japanisch/Chinesisch wird dieser Zusatzlauf vermieden.
            if (
                initialModel == RecognitionModel.DEFAULT &&
                hasKoreanModel &&
                shouldTryKoreanFallback(initialResult)
            ) {
                val koreanEngine = getEngine(RecognitionModel.KOREAN)
                val koreanResult = runRecognitionWithFocusedRetry(
                    engine = koreanEngine,
                    imageBytes = imageBytes,
                    imageWidth = imageWidth,
                    imageHeight = imageHeight
                )

                if (looksLikeKoreanResult(koreanResult)) {
                    Log.d(
                        TAG,
                        "Koreanischer PaddleOCR-Fallback gewählt: " +
                            "${countHangul(koreanResult.text)} Hangul-Zeichen, " +
                            "${koreanResult.lineCount} Zeilen."
                    )
                    return@withLock koreanResult
                }

                Log.d(
                    TAG,
                    "Koreanischer PaddleOCR-Fallback verworfen: " +
                        "${countHangul(koreanResult.text)} Hangul-Zeichen; " +
                        "PP-OCRv6-Ergebnis bleibt erhalten."
                )
            }

            initialResult
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            val dimensions = if (imageWidth > 0 && imageHeight > 0) {
                "$imageWidth × $imageHeight Pixel"
            } else {
                "unbekannte Bildabmessungen"
            }
            throw IllegalStateException(
                "PaddleOCR konnte das Kamerabild ($dimensions) nicht verarbeiten.\n" +
                    exception.toDiagnosticChain(),
                exception
            )
        }
    }

    private suspend fun getEngine(model: RecognitionModel): PaddleOCR {
        val existing = paddleOCR
        if (existing != null && loadedModel == model) return existing

        if (existing != null) {
            existing.release()
            paddleOCR = null
            loadedModel = null
        }

        val config = createOcrConfig()
        val engine = withContext(Dispatchers.Default) {
            when (model) {
                RecognitionModel.DEFAULT -> PaddleOCR.create(
                    context = appContext,
                    config = config
                )

                RecognitionModel.KOREAN -> PaddleOCR.create(
                    context = appContext,
                    config = config,
                    engineConfig = EngineConfig(),
                    detModelAssetPath = DETECTION_MODEL_ASSET,
                    recModelAssetPath = KOREAN_RECOGNITION_MODEL_ASSET,
                    recConfigAssetPath = KOREAN_RECOGNITION_CONFIG_ASSET
                )
            }
        }

        paddleOCR = engine
        loadedModel = model
        Log.i(TAG, "PaddleOCR-Modell geladen: $model")
        return engine
    }

    private fun createOcrConfig(): PaddleOCRConfig = PaddleOCRConfig(
        // Karten enthalten deutlich kleinere und dichter gesetzte Schrift
        // als übliche Dokument-OCR-Testbilder.
        detLimitSideLen = DETECTION_MAX_SIDE,
        detLimitType = "max",
        detMaxSideLimit = DETECTION_MAX_SIDE,

        // Tolerantere Textdetektion: schwache/schmal gedruckte CJK-Zeilen
        // sollen nicht bereits vor der Texterkennung aussortiert werden.
        detThresh = 0.25f,
        detBoxThresh = 0.48f,
        detMaxCandidates = 5000,
        detUseDilation = true,

        // Kontur-Score statt des schnellen umgebenden Rechtecks. Dadurch
        // beeinflusst die Kartenillustration den Score einer Textzeile weniger.
        detScoreMode = "slow",
        detUnclipRatio = 1.6f,
        recScoreThresh = 0.0f,
        recBatchSize = 1
    )

    private suspend fun runRecognitionWithFocusedRetry(
        engine: PaddleOCR,
        imageBytes: ByteArray,
        imageWidth: Int,
        imageHeight: Int
    ): PaddleOcrRecognition {
        val primary = withContext(Dispatchers.Default) {
            engine.recognize(imageBytes)
        }.toPaddleOcrRecognition(imageWidth, imageHeight)

        if (!requiresFocusedRetry(primary)) {
            Log.d(
                TAG,
                "PaddleOCR: ${primary.lineCount} Zeilen, ${primary.text.length} Zeichen, " +
                    "Konfidenz=${primary.averageConfidence ?: 0f}; kein Zoom-Fallback."
            )
            return primary
        }

        val focusedCrops = withContext(Dispatchers.Default) {
            createFocusedCropImages(imageBytes)
        }
        if (focusedCrops.isEmpty()) return primary

        val focusedResults = mutableListOf<PaddleOcrRecognition>()
        for (crop in focusedCrops) {
            val result = withContext(Dispatchers.Default) {
                engine.recognize(crop.bytes)
            }.toPaddleOcrRecognition(crop.width, crop.height)
            focusedResults += result
        }

        val merged = mergeFocusedResults(
            primary = primary,
            header = focusedResults.getOrNull(0),
            footer = focusedResults.getOrNull(1)
        )
        Log.d(
            TAG,
            "PaddleOCR Zoom-Fallback: Basis=${primary.lineCount} Zeilen, " +
                "Kopf/Fuß=${focusedResults.sumOf { it.lineCount }} Zeilen, " +
                "Ergebnis=${merged.lineCount} eindeutige Zeilen."
        )
        return merged
    }

    private fun hasKoreanModelAssets(): Boolean {
        koreanAssetsAvailable?.let { return it }
        val available = assetExists(KOREAN_RECOGNITION_MODEL_ASSET) &&
            assetExists(KOREAN_RECOGNITION_CONFIG_ASSET)
        koreanAssetsAvailable = available
        return available
    }

    private fun assetExists(path: String): Boolean = try {
        appContext.assets.open(path).use { true }
    } catch (_: Exception) {
        false
    }

    private fun shouldTryKoreanFallback(result: PaddleOcrRecognition): Boolean {
        val hasAsianScript = result.text.any(::isAsianScriptCharacter)
        val usefulCharacters = result.text.count { char ->
            char.isLetterOrDigit() || isAsianScriptCharacter(char)
        }
        val confidence = result.averageConfidence

        return !hasAsianScript && (
            result.lineCount < MIN_FULL_CARD_LINES ||
                usefulCharacters < MIN_USEFUL_CHARACTERS ||
                (confidence != null && confidence < LOW_CONFIDENCE_THRESHOLD)
            )
    }

    private fun looksLikeKoreanResult(result: PaddleOcrRecognition): Boolean {
        val hangulCount = countHangul(result.text)
        val confidence = result.averageConfidence ?: 0f
        return hangulCount >= MIN_HANGUL_FOR_KOREAN_RESULT &&
            confidence >= MIN_KOREAN_CONFIDENCE
    }

    private fun requiresFocusedRetry(result: PaddleOcrRecognition): Boolean {
        val usefulCharacters = result.text.count { char ->
            char.isLetterOrDigit() || isAsianScriptCharacter(char)
        }
        val confidence = result.averageConfidence
        val containsAsianScript = result.text.any(::isAsianScriptCharacter)
        val containsLatinScript = result.text.any { char ->
            char.isLetter() && (
                char.code in 0x0041..0x024F ||
                    char.code in 0x1E00..0x1EFF
                )
        }

        // Die bisherigen Mindestwerte sind auf den sehr dichten CJK-Text
        // abgestimmt. Deutsche und englische Karten haben deutlich weniger
        // erkannte Zeichen. Mit den CJK-Grenzwerten wurde deshalb fast jede
        // lateinische Karte unnötig zweimal zusätzlich (Kopf/Fuß) erkannt.
        // Für reine lateinische Ergebnisse genügt ein gezielter Retry nur bei
        // wirklich schwachen Resultaten. Asiatische Ergebnisse behalten
        // unverändert die bisherige, sensitivere Retry-Logik.
        if (containsLatinScript && !containsAsianScript) {
            return result.lineCount < MIN_LATIN_FULL_CARD_LINES ||
                usefulCharacters < MIN_LATIN_USEFUL_CHARACTERS ||
                (confidence != null && confidence < LOW_LATIN_CONFIDENCE_THRESHOLD)
        }

        return result.lineCount < MIN_FULL_CARD_LINES ||
            usefulCharacters < MIN_USEFUL_CHARACTERS ||
            (confidence != null && confidence < LOW_CONFIDENCE_THRESHOLD)
    }

    /**
     * Liefert zwei gezielte, hochskalierte Ausschnitte. Sie bleiben vollständig
     * innerhalb des vom Kartenrahmen freigegebenen OCR-Bildes.
     */
    private fun createFocusedCropImages(imageBytes: ByteArray): List<FocusedCrop> {
        val source = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            ?: return emptyList()

        try {
            if (source.width < MIN_SOURCE_WIDTH || source.height < MIN_SOURCE_HEIGHT) {
                return emptyList()
            }

            val regions = listOf(
                // Kartenname, KP und häufig die erste Zeile des Kartentyps.
                CropRegion(topFraction = 0.02f, bottomFraction = 0.32f),
                // Setcode, Sammlernummer, Promo-Code und Copyright-Zeile.
                CropRegion(topFraction = 0.80f, bottomFraction = 0.995f)
            )

            return regions.mapNotNull { region ->
                val top = (source.height * region.topFraction)
                    .roundToInt()
                    .coerceIn(0, source.height - 1)
                val bottom = (source.height * region.bottomFraction)
                    .roundToInt()
                    .coerceIn(top + 1, source.height)
                val cropHeight = bottom - top
                if (cropHeight < MIN_FOCUS_CROP_HEIGHT) return@mapNotNull null

                var crop: Bitmap? = null
                var scaled: Bitmap? = null
                try {
                    val cropBitmap = Bitmap.createBitmap(
                        source,
                        0,
                        top,
                        source.width,
                        cropHeight
                    )
                    crop = cropBitmap

                    val scale = max(
                        1f,
                        FOCUS_TARGET_HEIGHT.toFloat() / cropHeight.toFloat()
                    )
                    val targetWidth = (source.width * scale)
                        .roundToInt()
                        .coerceAtMost(FOCUS_MAX_WIDTH)
                        .coerceAtLeast(1)
                    val targetHeight = (cropHeight * targetWidth.toFloat() / source.width)
                        .roundToInt()
                        .coerceAtLeast(1)

                    val scaledBitmap = Bitmap.createScaledBitmap(
                        cropBitmap,
                        targetWidth,
                        targetHeight,
                        true
                    )
                    scaled = scaledBitmap

                    val outputBytes = ByteArrayOutputStream().use { output ->
                        check(
                            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 96, output)
                        ) {
                            "Der vergrößerte Kartenausschnitt konnte nicht komprimiert werden."
                        }
                        output.toByteArray()
                    }

                    FocusedCrop(
                        bytes = outputBytes,
                        width = scaledBitmap.width,
                        height = scaledBitmap.height
                    )
                } finally {
                    if (scaled != null && scaled !== crop && !scaled.isRecycled) {
                        scaled.recycle()
                    }
                    crop?.recycle()
                }
            }
        } finally {
            source.recycle()
        }
    }

    private fun mergeFocusedResults(
        primary: PaddleOcrRecognition,
        header: PaddleOcrRecognition?,
        footer: PaddleOcrRecognition?
    ): PaddleOcrRecognition {
        // Kopf zuerst, damit der Kartentitel bei der anschließenden Suche in den
        // ersten OCR-Zeilen steht. Die Vollkarte bleibt vollständig enthalten.
        val orderedTexts = listOfNotNull(header?.text, primary.text, footer?.text)
        val lines = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        orderedTexts.asSequence()
            .flatMap { it.lineSequence() }
            .map(String::trim)
            .filter(String::isNotBlank)
            .forEach { line ->
                val key = normalizeLineForDeduplication(line)
                if (key.isNotBlank() && seen.add(key)) {
                    lines += line
                }
            }

        val allResults = listOfNotNull(header, primary, footer)
        val weightedConfidence = allResults.mapNotNull { result ->
            result.averageConfidence?.let { confidence ->
                confidence to result.lineCount.coerceAtLeast(1)
            }
        }
        val confidence = weightedConfidence
            .takeIf { it.isNotEmpty() }
            ?.let { values ->
                val weight = values.sumOf { it.second }
                values.sumOf { it.first.toDouble() * it.second } / weight
            }
            ?.toFloat()

        return primary.copy(
            text = lines.joinToString("\n"),
            lineCount = lines.size,
            totalTimeMs = allResults.sumOf { it.totalTimeMs },
            averageConfidence = confidence
        )
    }

    suspend fun release() {
        mutex.withLock {
            val engine = paddleOCR
            paddleOCR = null
            loadedModel = null
            withContext(Dispatchers.Default) {
                engine?.release()
            }
        }
    }

    private enum class RecognitionModel {
        DEFAULT,
        KOREAN
    }

    private data class CropRegion(
        val topFraction: Float,
        val bottomFraction: Float
    )

    private data class FocusedCrop(
        val bytes: ByteArray,
        val width: Int,
        val height: Int
    )

    private companion object {
        const val TAG = "PaddleOcrService"
        const val DETECTION_MAX_SIDE = 2304
        const val FOCUS_TARGET_HEIGHT = 960
        const val FOCUS_MAX_WIDTH = 4096
        const val MIN_SOURCE_WIDTH = 600
        const val MIN_SOURCE_HEIGHT = 900
        const val MIN_FOCUS_CROP_HEIGHT = 120
        const val MIN_FULL_CARD_LINES = 10
        const val MIN_USEFUL_CHARACTERS = 85
        const val LOW_CONFIDENCE_THRESHOLD = 0.68f
        const val MIN_LATIN_FULL_CARD_LINES = 5
        const val MIN_LATIN_USEFUL_CHARACTERS = 38
        const val LOW_LATIN_CONFIDENCE_THRESHOLD = 0.50f
        const val MIN_HANGUL_FOR_KOREAN_RESULT = 2
        const val MIN_KOREAN_CONFIDENCE = 0.35f
        const val DETECTION_MODEL_ASSET = "models/det/inference.onnx"
        const val KOREAN_RECOGNITION_MODEL_ASSET = "models/korean/inference.onnx"
        const val KOREAN_RECOGNITION_CONFIG_ASSET = "models/korean/inference.yml"
    }
}

/** Auf die für den Scanner relevanten Werte reduziertes PaddleOCR-Ergebnis. */
data class PaddleOcrRecognition(
    val text: String,
    val lineCount: Int,
    val totalTimeMs: Long,
    val modelLoadTimeMs: Long,
    val averageConfidence: Float?,
    val imageWidth: Int,
    val imageHeight: Int,
)

private fun OCRRunResult.toPaddleOcrRecognition(
    imageWidth: Int,
    imageHeight: Int
): PaddleOcrRecognition {
    val recognizedLines = results.map { it.text.trim() }.filter { it.isNotEmpty() }
    val confidenceValues = results.map { it.confidence }

    return PaddleOcrRecognition(
        text = recognizedLines.joinToString(separator = "\n"),
        lineCount = lineCount,
        totalTimeMs = totalTimeMs,
        modelLoadTimeMs = coldLoadTimeMs,
        averageConfidence = confidenceValues.takeIf { it.isNotEmpty() }
            ?.average()
            ?.toFloat(),
        imageWidth = imageWidth,
        imageHeight = imageHeight
    )
}

private fun normalizeLineForDeduplication(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFC)
        .lowercase()
        .filter { it.isLetterOrDigit() || isAsianScriptCharacter(it) }

private fun countHangul(text: String): Int = text.count { char ->
    val code = char.code
    code in 0xAC00..0xD7AF ||
        code in 0x1100..0x11FF ||
        code in 0x3130..0x318F ||
        code in 0xA960..0xA97F ||
        code in 0xD7B0..0xD7FF
}

private fun isAsianScriptCharacter(char: Char): Boolean {
    val code = char.code
    return code in 0x3040..0x30FF ||
        code in 0x31F0..0x31FF ||
        code in 0x3400..0x4DBF ||
        code in 0x4E00..0x9FFF ||
        code in 0xF900..0xFAFF ||
        code in 0xAC00..0xD7AF ||
        code in 0x1100..0x11FF ||
        code in 0x3130..0x318F ||
        code in 0xA960..0xA97F ||
        code in 0xD7B0..0xD7FF
}

/** Gibt die komplette Exception-Ursachenkette aus, nicht nur die äußere SDK-Meldung. */
private fun Throwable.toDiagnosticChain(): String {
    val messages = mutableListOf<String>()
    var current: Throwable? = this
    var depth = 0

    while (current != null && depth < 8) {
        val detail = current.message
            ?.takeIf { it.isNotBlank() }
            ?: current.javaClass.simpleName
        if (messages.lastOrNull() != detail) {
            messages += detail
        }
        val next = current.cause
        if (next === current) break
        current = next
        depth++
    }

    return messages.joinToString(separator = "\n→ ")
}
