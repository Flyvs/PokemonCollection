package de.example.pokemoncollection.ui.scanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * Rechteck des sichtbaren Kartenrahmens innerhalb der PreviewView.
 * Die Kanten sind auf 0f..1f normalisiert; previewAspectRatio beschreibt
 * das Seitenverhältnis der PreviewView (Breite / Höhe).
 */
internal data class PreviewFrameCrop(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val previewAspectRatio: Float
) {
    fun isValid(): Boolean =
        left.isFinite() && top.isFinite() &&
            right.isFinite() && bottom.isFinite() &&
            previewAspectRatio.isFinite() && previewAspectRatio > 0f &&
            left >= 0f && top >= 0f && right <= 1f && bottom <= 1f &&
            right > left && bottom > top
}

/** Die zwei Bilddateien, die aus einer Aufnahme erzeugt werden. */
internal data class PreparedCardImages(
    val framePreviewFile: File,
    val ocrFile: File
)

/**
 * Bereitet ausschließlich den Bildbereich innerhalb des sichtbaren
 * Kartenrahmens für Vorschau und OCR auf. Das Originalfoto bleibt unverändert.
 *
 * Zuerst wird die Rahmenposition unter Berücksichtigung von
 * PreviewView.ScaleType.FILL_CENTER auf das aufgenommene Foto übertragen.
 * Erst innerhalb dieses Ausschnitts wird optional eine perspektivische
 * Entzerrung versucht. Bei unsicherer Kantenerkennung bleibt der exakte
 * Rahmenausschnitt erhalten; das Gesamtfoto wird niemals als OCR-Fallback
 * verwendet.
 */
internal object CardImagePreprocessor {

    private const val TAG = "CardImagePreprocessor"
    private const val MAX_DECODE_SIDE = 3600
    private const val JPEG_QUALITY = 96
    private const val OCR_OUTPUT_HEIGHT = 2100

    /**
     * Erzeugt Vorschau und OCR-Bild aus demselben, exakt auf den sichtbaren
     * Kartenrahmen begrenzten Fotoausschnitt. Die Prüfvorschau zeigt bewusst
     * noch keine perspektivische Entzerrung, sondern exakt den Rahmeninhalt.
     */
    fun createImages(
        source: File,
        cacheDir: File,
        previewFrameCrop: PreviewFrameCrop
    ): PreparedCardImages? {
        if (!source.exists() || source.length() <= 0L) {
            Log.w(TAG, "OCR-Vorbereitung übersprungen: Quelldatei fehlt oder ist leer.")
            return null
        }
        if (!previewFrameCrop.isValid()) {
            Log.e(TAG, "OCR-Vorbereitung abgebrochen: Ungültige Kartenrahmen-Koordinaten.")
            return null
        }

        var decoded: Bitmap? = null
        var oriented: Bitmap? = null
        var frameCrop: Bitmap? = null
        var perspectiveCrop: Bitmap? = null
        var scaledOutput: Bitmap? = null
        val framePreviewOutput = File(
            cacheDir,
            "${source.nameWithoutExtension}_frame_preview.jpg"
        )
        val ocrOutput = File(
            cacheDir,
            "${source.nameWithoutExtension}_ocr.jpg"
        )

        try {
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                Log.w(TAG, "OCR-Vorbereitung übersprungen: Bildabmessungen ungültig.")
                return null
            }

            var sampleSize = 1
            while (
                max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) >
                MAX_DECODE_SIDE
            ) {
                sampleSize *= 2
            }

            decoded = BitmapFactory.decodeFile(
                source.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            ) ?: return null

            oriented = applyExifOrientation(decoded!!, source)
            frameCrop = cropToPreviewFrame(oriented!!, previewFrameCrop)
            if (frameCrop == null) {
                Log.e(
                    TAG,
                    "OCR-Vorbereitung abgebrochen: Der Kartenrahmen konnte nicht " +
                        "auf das gespeicherte Foto übertragen werden."
                )
                return null
            }

            // Prüfvorschau: exakt der Bereich innerhalb des weißen Rahmens.
            // Keine automatische Entzerrung, Erweiterung oder Außenpixel.
            FileOutputStream(framePreviewOutput, false).use { stream ->
                check(
                    frameCrop!!.compress(
                        Bitmap.CompressFormat.JPEG,
                        JPEG_QUALITY,
                        stream
                    )
                ) {
                    "Der Vorschau-Ausschnitt innerhalb des Kartenrahmens konnte nicht gespeichert werden."
                }
                stream.flush()
            }

            // Die Kantenerkennung darf nur noch den zuvor begrenzten Rahmeninhalt sehen.
            perspectiveCrop = try {
                CardOutlineDetector.extractCardPerspective(frameCrop!!)
            } catch (exception: Exception) {
                Log.w(
                    TAG,
                    "Perspektivische Entzerrung innerhalb des Kartenrahmens " +
                        "fehlgeschlagen; der Rahmenausschnitt bleibt erhalten.",
                    exception
                )
                null
            }

            val ocrSource = perspectiveCrop ?: frameCrop!!
            val outputHeight = OCR_OUTPUT_HEIGHT
            // Seitenverhältnis beibehalten. Der Rahmen selbst definiert den
            // Ausschnitt; es wird kein zusätzlicher Inhalt außerhalb ergänzt.
            val outputWidth = max(
                1,
                (outputHeight * (ocrSource.width.toFloat() / ocrSource.height)).toInt()
            )

            scaledOutput = Bitmap.createScaledBitmap(
                ocrSource,
                outputWidth,
                outputHeight,
                true
            )

            FileOutputStream(ocrOutput, false).use { stream ->
                check(
                    scaledOutput!!.compress(
                        Bitmap.CompressFormat.JPEG,
                        JPEG_QUALITY,
                        stream
                    )
                ) {
                    "Der Kartenrahmen-Ausschnitt konnte nicht gespeichert werden."
                }
                stream.flush()
            }

            Log.d(
                TAG,
                "Rahmenbilder erstellt: ${source.name} -> " +
                    "Vorschau=${framePreviewOutput.name}, OCR=${ocrOutput.name}, " +
                    "${scaledOutput!!.width}x${scaledOutput!!.height}, " +
                    "RahmenCrop=${frameCrop!!.width}x${frameCrop!!.height}, " +
                    "entzerrt=${perspectiveCrop != null}, " +
                    "PreviewAspect=${previewFrameCrop.previewAspectRatio}, " +
                    "Quelle=${bounds.outWidth}x${bounds.outHeight}, " +
                    "SampleSize=$sampleSize"
            )
            return PreparedCardImages(
                framePreviewFile = framePreviewOutput,
                ocrFile = ocrOutput
            )
        } catch (exception: Exception) {
            framePreviewOutput.delete()
            ocrOutput.delete()
            Log.e(
                TAG,
                "Rahmenvorschau oder OCR-Bild konnte nicht erstellt werden. " +
                    "Das vollständige Foto wird ausdrücklich nicht als Fallback verwendet.",
                exception
            )
            return null
        } finally {
            if (scaledOutput != null &&
                scaledOutput !== perspectiveCrop &&
                scaledOutput !== frameCrop &&
                !scaledOutput!!.isRecycled
            ) {
                scaledOutput!!.recycle()
            }
            perspectiveCrop?.recycle()
            frameCrop?.recycle()
            if (oriented != null && oriented !== decoded) {
                oriented?.recycle()
            }
            decoded?.recycle()
        }
    }

    /**
     * Überträgt den sichtbaren Rahmen auf das orientierte Kamera-JPEG.
     * PreviewView verwendet FILL_CENTER: Das Kamerabild wird mittig so skaliert,
     * dass die View vollständig gefüllt ist. Die dabei abgeschnittenen Bereiche
     * werden in der Rückrechnung berücksichtigt.
     */
    private fun cropToPreviewFrame(
        bitmap: Bitmap,
        frame: PreviewFrameCrop
    ): Bitmap? {
        if (bitmap.width <= 0 || bitmap.height <= 0 || !frame.isValid()) return null

        // Die Preview-Höhe wird als 1 normiert; nur ihr Seitenverhältnis ist relevant.
        val viewWidth = frame.previewAspectRatio.toDouble()
        val viewHeight = 1.0
        val scale = max(
            viewWidth / bitmap.width.toDouble(),
            viewHeight / bitmap.height.toDouble()
        )
        if (!scale.isFinite() || scale <= 0.0) return null

        val displayedWidth = bitmap.width * scale
        val displayedHeight = bitmap.height * scale
        val offsetX = (displayedWidth - viewWidth) / 2.0
        val offsetY = (displayedHeight - viewHeight) / 2.0

        // Nach innen runden, damit keine Bildpixel außerhalb des Rahmens einfließen.
        val left = ceil((frame.left * viewWidth + offsetX) / scale)
            .toInt()
            .coerceIn(0, bitmap.width - 1)
        val top = ceil((frame.top * viewHeight + offsetY) / scale)
            .toInt()
            .coerceIn(0, bitmap.height - 1)
        val right = floor((frame.right * viewWidth + offsetX) / scale)
            .toInt()
            .coerceIn(left + 1, bitmap.width)
        val bottom = floor((frame.bottom * viewHeight + offsetY) / scale)
            .toInt()
            .coerceIn(top + 1, bitmap.height)

        val cropWidth = right - left
        val cropHeight = bottom - top
        if (cropWidth < 32 || cropHeight < 48) {
            Log.w(
                TAG,
                "Rahmenausschnitt zu klein: ${cropWidth}x${cropHeight}; " +
                    "OCR wird nicht mit dem Gesamtfoto fortgesetzt."
            )
            return null
        }

        Log.d(
            TAG,
            "Preview-Rahmen auf Foto abgebildet: " +
                "x=$left..$right, y=$top..$bottom, " +
                "Foto=${bitmap.width}x${bitmap.height}"
        )

        return Bitmap.createBitmap(
            bitmap,
            left,
            top,
            cropWidth,
            cropHeight
        )
    }

    private fun applyExifOrientation(bitmap: Bitmap, source: File): Bitmap {
        val orientation = try {
            ExifInterface(source.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (exception: Exception) {
            Log.w(TAG, "EXIF-Ausrichtung konnte nicht gelesen werden.", exception)
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }

        return Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true
        )
    }
}
