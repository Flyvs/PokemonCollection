package de.example.pokemoncollection.ui.scanner

import android.graphics.Bitmap
import android.util.Log
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Schnelle geometrische Vorprüfung vor der OCR.
 *
 * Es werden zwei Bildaufbereitungen kombiniert:
 * - Canny-Kanten mit morphologischem Schließen für klare Kartenränder
 * - adaptiver Threshold für ungleichmäßige Beleuchtung und schwächeren Kontrast
 *
 * Die Erkennung verlangt kein exakt vierpunktiges Polygon. Abgerundete Ecken,
 * Druckdetails und leichte Perspektivwinkel werden dadurch besser toleriert.
 */
internal object CardOutlineDetector {

    private const val TAG = "CardOutlineDetector"
    private const val DETECTION_MAX_SIDE = 480.0

    // Pokémon-Karten haben ungefähr 0,716 Breite/Höhe. Bei schräger Haltung
    // nähert sich das achsenparallele Begrenzungsrechteck jedoch einem Quadrat.
    private const val MIN_ASPECT_RATIO = 0.40
    private const val MAX_ASPECT_RATIO = 1.00

    private const val MIN_AREA_FRACTION = 0.018
    private const val MAX_AREA_FRACTION = 0.96
    private const val MIN_SHORT_SIDE = 42
    private const val MIN_RECTANGULARITY = 0.30

    private const val EXTRACTION_MAX_DETECTION_SIDE = 640.0
    private const val EXTRACTION_OUTPUT_HEIGHT = 1800
    private const val MIN_EXTRACTION_AREA_FRACTION = 0.07
    private const val MAX_EXTRACTION_AREA_FRACTION = 0.85
    private const val MIN_EXTRACTION_ASPECT = 0.48
    private const val MAX_EXTRACTION_ASPECT = 0.92

    @Volatile
    private var openCvInitialized = false

    @Synchronized
    private fun ensureOpenCvLoaded() {
        if (openCvInitialized) return

        check(OpenCVLoader.initLocal()) {
            "OpenCV konnte nicht initialisiert werden."
        }
        openCvInitialized = true
    }

    fun containsCardOutline(bitmap: Bitmap): Boolean = detect(bitmap).detected

    /**
     * Erkennt einen ausreichend sicheren Karten-Viereckumriss und entzerrt
     * die Karte in ein hochauflösendes Hochformat. Bei unsicherer Erkennung
     * wird null zurückgegeben; der Aufrufer behält dann den bereits auf den
     * sichtbaren Kartenrahmen begrenzten Bildausschnitt.
     */
    fun extractCardPerspective(bitmap: Bitmap): Bitmap? {
        ensureOpenCvLoaded()

        val rgba = Mat()
        val grayOriginal = Mat()
        val gray = Mat()
        val blurred = Mat()
        val edges = Mat()
        val closedEdges = Mat()
        val adaptive = Mat()
        val closedAdaptive = Mat()
        val kernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_RECT,
            Size(5.0, 5.0)
        )

        try {
            Utils.bitmapToMat(bitmap, rgba)
            when (rgba.channels()) {
                4 -> Imgproc.cvtColor(rgba, grayOriginal, Imgproc.COLOR_RGBA2GRAY)
                3 -> Imgproc.cvtColor(rgba, grayOriginal, Imgproc.COLOR_RGB2GRAY)
                1 -> rgba.copyTo(grayOriginal)
                else -> return null
            }

            val scale = min(
                1.0,
                EXTRACTION_MAX_DETECTION_SIDE / max(
                    grayOriginal.cols(),
                    grayOriginal.rows()
                ).toDouble()
            )
            Imgproc.resize(
                grayOriginal,
                gray,
                Size(
                    max(1, (grayOriginal.cols() * scale).toInt()).toDouble(),
                    max(1, (grayOriginal.rows() * scale).toInt()).toDouble()
                ),
                0.0,
                0.0,
                Imgproc.INTER_AREA
            )

            Imgproc.GaussianBlur(gray, blurred, Size(5.0, 5.0), 0.0)

            Imgproc.Canny(blurred, edges, 35.0, 110.0)
            Imgproc.morphologyEx(
                edges,
                closedEdges,
                Imgproc.MORPH_CLOSE,
                kernel,
                Point(-1.0, -1.0),
                2
            )

            Imgproc.adaptiveThreshold(
                blurred,
                adaptive,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                31,
                7.0
            )
            Imgproc.morphologyEx(
                adaptive,
                closedAdaptive,
                Imgproc.MORPH_CLOSE,
                kernel,
                Point(-1.0, -1.0),
                2
            )

            val frameArea = gray.cols().toDouble() * gray.rows().toDouble()
            val best = betterQuadrilateral(
                findBestCardQuadrilateral(closedEdges, frameArea),
                findBestCardQuadrilateral(closedAdaptive, frameArea)
            ) ?: run {
                Log.d(TAG, "Kein sicherer Kartenumriss gefunden; Rahmenausschnitt bleibt unverändert.")
                return null
            }

            val sourcePoints = orderCardCorners(
                best.points.map { point ->
                    Point(point.x / scale, point.y / scale)
                }
            ) ?: run {
                Log.d(TAG, "Kartenumriss konnte nicht eindeutig sortiert werden.")
                return null
            }

            val topWidth = distance(sourcePoints[0], sourcePoints[1])
            val bottomWidth = distance(sourcePoints[3], sourcePoints[2])
            val leftHeight = distance(sourcePoints[0], sourcePoints[3])
            val rightHeight = distance(sourcePoints[1], sourcePoints[2])
            val averageWidth = (topWidth + bottomWidth) / 2.0
            val averageHeight = (leftHeight + rightHeight) / 2.0
            if (averageHeight <= 0.0) return null

            val aspectRatio = averageWidth / averageHeight
            if (aspectRatio !in MIN_EXTRACTION_ASPECT..MAX_EXTRACTION_ASPECT) {
                Log.d(
                    TAG,
                    "Kandidatenumriss verworfen: Seitenverhältnis=${"%.3f".format(aspectRatio)}"
                )
                return null
            }

            val outputHeight = EXTRACTION_OUTPUT_HEIGHT
            val outputWidth = (outputHeight * 0.716f).toInt()
            val source = MatOfPoint2f(*sourcePoints.toTypedArray())
            val destination = MatOfPoint2f(
                Point(0.0, 0.0),
                Point((outputWidth - 1).toDouble(), 0.0),
                Point((outputWidth - 1).toDouble(), (outputHeight - 1).toDouble()),
                Point(0.0, (outputHeight - 1).toDouble())
            )
            val transform = Geometry.getPerspectiveTransform(source, destination)
            val warped = Mat()

            try {
                Imgproc.warpPerspective(
                    rgba,
                    warped,
                    transform,
                    Size(outputWidth.toDouble(), outputHeight.toDouble()),
                    Imgproc.INTER_CUBIC,
                    Core.BORDER_REPLICATE
                )

                val output = Bitmap.createBitmap(
                    outputWidth,
                    outputHeight,
                    Bitmap.Config.ARGB_8888
                )
                Utils.matToBitmap(warped, output)

                Log.d(
                    TAG,
                    "Karte entzerrt: ${bitmap.width}x${bitmap.height} -> " +
                        "${output.width}x${output.height}, " +
                        "Seitenverhältnis=${"%.3f".format(aspectRatio)}"
                )
                return output
            } finally {
                source.release()
                destination.release()
                transform.release()
                warped.release()
            }
        } catch (exception: Exception) {
            Log.e(TAG, "Karten-Zuschnitt fehlgeschlagen; Rahmenausschnitt bleibt unverändert.", exception)
            return null
        } finally {
            rgba.release()
            grayOriginal.release()
            gray.release()
            blurred.release()
            edges.release()
            closedEdges.release()
            adaptive.release()
            closedAdaptive.release()
            kernel.release()
        }
    }

    private data class QuadrilateralCandidate(
        val points: Array<Point>,
        val score: Double
    )

    private fun findBestCardQuadrilateral(
        binary: Mat,
        frameArea: Double
    ): QuadrilateralCandidate? {
        val workingCopy = binary.clone()
        val hierarchy = Mat()
        val contours = mutableListOf<MatOfPoint>()
        var best: QuadrilateralCandidate? = null

        try {
            Imgproc.findContours(
                workingCopy,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            for (contour in contours) {
                val points = contour.toArray()
                if (points.size < 4) continue

                // OpenCV 5 verschiebt contourArea aus Imgproc. Die Fläche
                // berechnen wir direkt mit der bereits vorhandenen Shoelace-Funktion.
                val contourArea = calculatePolygonArea(points)
                val areaFraction = contourArea / frameArea
                if (areaFraction !in MIN_EXTRACTION_AREA_FRACTION..MAX_EXTRACTION_AREA_FRACTION) {
                    continue
                }

                val curve = MatOfPoint2f(*points)
                val approximation = MatOfPoint2f()
                try {
                    val perimeter = calculatePerimeter(points)
                    if (perimeter <= 0.0) continue
                    Geometry.approxPolyDP(
                        curve,
                        approximation,
                        perimeter * 0.035,
                        true
                    )

                    val approximated = approximation.toArray()
                    if (approximated.size != 4 || !isConvexQuadrilateral(approximated)) {
                        continue
                    }

                    val ordered = orderCardCorners(approximated.toList()) ?: continue

                    // Angeschnittene Karten am Bildrand dürfen nicht als Zielkarte
                    // verwendet werden. Sie enthalten häufig nur fremde Textfragmente.
                    val borderMargin = max(
                        3.0,
                        min(binary.cols(), binary.rows()) * 0.015
                    )
                    val touchesImageBorder = ordered.any { point ->
                        point.x < borderMargin ||
                            point.y < borderMargin ||
                            point.x > binary.cols() - borderMargin ||
                            point.y > binary.rows() - borderMargin
                    }
                    if (touchesImageBorder) continue

                    val width = (
                        distance(ordered[0], ordered[1]) +
                            distance(ordered[3], ordered[2])
                        ) / 2.0
                    val height = (
                        distance(ordered[0], ordered[3]) +
                            distance(ordered[1], ordered[2])
                        ) / 2.0
                    if (height <= 0.0) continue

                    val ratio = width / height
                    if (ratio !in MIN_EXTRACTION_ASPECT..MAX_EXTRACTION_ASPECT) continue

                    // Bounding-Box aus den Konturpunkten berechnen, unabhängig
                    // von der zwischen OpenCV-Versionen verschobenen API.
                    val bounds = calculateBounds(points) ?: continue
                    val boundingArea = bounds.width.toDouble() * bounds.height.toDouble()
                    if (boundingArea <= 0.0) continue
                    val rectangularity = (contourArea / boundingArea).coerceIn(0.0, 1.0)

                    val centerX = ordered.map { it.x }.average()
                    val centerY = ordered.map { it.y }.average()
                    val normalizedCenterDistance = hypot(
                        centerX - binary.cols() / 2.0,
                        centerY - binary.rows() / 2.0
                    ) / hypot(binary.cols() / 2.0, binary.rows() / 2.0).coerceAtLeast(1.0)
                    // Die gesuchte Karte liegt durch den mittigen Suchrahmen
                    // normalerweise nahe der Bildmitte. Randnahe Kandidaten sind
                    // eher angeschnittene Zweitkarten.
                    if (normalizedCenterDistance > 0.62) continue

                    val centerScore = (1.0 - normalizedCenterDistance).coerceIn(0.0, 1.0)
                    val aspectScore = (
                        1.0 - abs(ratio - 0.716) / 0.716
                        ).coerceIn(0.0, 1.0)
                    // Eine fast bildfüllende Tisch-/Hintergrundkante soll nicht
                    // gegenüber der zentral platzierten Karte bevorzugt werden.
                    val areaScore = (
                        1.0 - abs(areaFraction - 0.42) / 0.58
                        ).coerceIn(0.0, 1.0)
                    val score = areaScore * 0.10 +
                        rectangularity * 0.25 +
                        aspectScore * 0.30 +
                        centerScore * 0.35

                    if (best == null || score > best.score) {
                        best = QuadrilateralCandidate(approximated, score)
                    }
                } finally {
                    approximation.release()
                    curve.release()
                }
            }

            return best
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            workingCopy.release()
        }
    }

    private fun betterQuadrilateral(
        first: QuadrilateralCandidate?,
        second: QuadrilateralCandidate?
    ): QuadrilateralCandidate? {
        if (first == null) return second
        if (second == null) return first
        return if (second.score > first.score) second else first
    }

    private fun orderCardCorners(points: List<Point>): List<Point>? {
        if (points.size != 4) return null
        val topLeft = points.minByOrNull { it.x + it.y } ?: return null
        val bottomRight = points.maxByOrNull { it.x + it.y } ?: return null
        val topRight = points.maxByOrNull { it.x - it.y } ?: return null
        val bottomLeft = points.minByOrNull { it.x - it.y } ?: return null
        val ordered = listOf(topLeft, topRight, bottomRight, bottomLeft)
        if (ordered.distinctBy { "${it.x.toInt()}:${it.y.toInt()}" }.size != 4) {
            return null
        }
        return ordered
    }

    private fun distance(first: Point, second: Point): Double =
        hypot(second.x - first.x, second.y - first.y)

    fun detect(bitmap: Bitmap): DetectionResult {
        ensureOpenCvLoaded()

        val rgba = Mat()
        val grayOriginal = Mat()
        val gray = Mat()
        val blurred = Mat()
        val edges = Mat()
        val closedEdges = Mat()
        val adaptive = Mat()
        val closedAdaptive = Mat()
        val kernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_RECT,
            Size(5.0, 5.0)
        )

        try {
            Utils.bitmapToMat(bitmap, rgba)

            when (rgba.channels()) {
                4 -> Imgproc.cvtColor(rgba, grayOriginal, Imgproc.COLOR_RGBA2GRAY)
                3 -> Imgproc.cvtColor(rgba, grayOriginal, Imgproc.COLOR_RGB2GRAY)
                1 -> rgba.copyTo(grayOriginal)
                else -> {
                    return DetectionResult(
                        detected = false,
                        diagnostic = "Nicht unterstützte Bildkanäle: ${rgba.channels()}"
                    )
                }
            }

            val scale = min(
                1.0,
                DETECTION_MAX_SIDE / max(grayOriginal.cols(), grayOriginal.rows()).toDouble()
            )
            val targetWidth = max(1, (grayOriginal.cols() * scale).toInt())
            val targetHeight = max(1, (grayOriginal.rows() * scale).toInt())

            Imgproc.resize(
                grayOriginal,
                gray,
                Size(targetWidth.toDouble(), targetHeight.toDouble()),
                0.0,
                0.0,
                Imgproc.INTER_AREA
            )

            val frameArea = gray.cols().toDouble() * gray.rows().toDouble()
            if (frameArea <= 0.0) {
                return DetectionResult(false, "Leeres Kamerabild")
            }

            Imgproc.GaussianBlur(gray, blurred, Size(5.0, 5.0), 0.0)

            // Variante A: Kanten-Erkennung für kontrastreiche Kartenränder.
            Imgproc.Canny(blurred, edges, 35.0, 110.0)
            Imgproc.morphologyEx(
                edges,
                closedEdges,
                Imgproc.MORPH_CLOSE,
                kernel,
                Point(-1.0, -1.0),
                2
            )

            val edgeStats = inspectContours(
                source = closedEdges,
                frameArea = frameArea
            )

            // Variante B: adaptive Thresholding für schwache oder reflektierende Ränder.
            Imgproc.adaptiveThreshold(
                blurred,
                adaptive,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                31,
                7.0
            )
            Imgproc.morphologyEx(
                adaptive,
                closedAdaptive,
                Imgproc.MORPH_CLOSE,
                kernel,
                Point(-1.0, -1.0),
                2
            )

            val adaptiveStats = inspectContours(
                source = closedAdaptive,
                frameArea = frameArea
            )

            val best = betterOf(edgeStats.bestCandidate, adaptiveStats.bestCandidate)
            val detected = best != null && best.rectangularity >= MIN_RECTANGULARITY

            val diagnostic = buildString {
                append("Kanten-Konturen: ").append(edgeStats.contourCount)
                append(" | adaptive Konturen: ").append(adaptiveStats.contourCount)
                append(" | Größenkandidaten: ")
                    .append(edgeStats.sizeCandidateCount + adaptiveStats.sizeCandidateCount)
                best?.let {
                    append(" | Seitenverhältnis: ").append("%.2f".format(it.aspectRatio))
                    append(" | Bildfläche: ").append("%.1f%%".format(it.areaFraction * 100.0))
                    append(" | Rechteckigkeit: ").append("%.2f".format(it.rectangularity))
                }
            }

            Log.d(
                TAG,
                "detected=$detected; $diagnostic; bitmap=${bitmap.width}x${bitmap.height}"
            )

            return DetectionResult(detected, diagnostic)
        } catch (exception: Exception) {
            Log.e(TAG, "Kartenumriss-Erkennung fehlgeschlagen", exception)
            throw exception
        } finally {
            rgba.release()
            grayOriginal.release()
            gray.release()
            blurred.release()
            edges.release()
            closedEdges.release()
            adaptive.release()
            closedAdaptive.release()
            kernel.release()
        }
    }

    data class DetectionResult(
        val detected: Boolean,
        val diagnostic: String
    )

    private data class Candidate(
        val aspectRatio: Double,
        val areaFraction: Double,
        val rectangularity: Double,
        val score: Double
    )

    private data class ContourStats(
        val contourCount: Int,
        val sizeCandidateCount: Int,
        val bestCandidate: Candidate?
    )

    private fun inspectContours(
        source: Mat,
        frameArea: Double
    ): ContourStats {
        val workingCopy = source.clone()
        val hierarchy = Mat()
        val contours = mutableListOf<MatOfPoint>()
        var sizeCandidateCount = 0
        var bestCandidate: Candidate? = null

        try {
            Imgproc.findContours(
                workingCopy,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE
            )

            for (contour in contours) {
                val points = contour.toArray()
                if (points.size < 4) continue

                val bounds = calculateBounds(points) ?: continue
                val longerSide = max(bounds.width, bounds.height).toDouble()
                val shorterSide = min(bounds.width, bounds.height).toDouble()
                if (shorterSide < MIN_SHORT_SIDE || longerSide <= 0.0) continue

                val aspectRatio = shorterSide / longerSide
                if (aspectRatio !in MIN_ASPECT_RATIO..MAX_ASPECT_RATIO) continue

                val boundingArea = bounds.width.toDouble() * bounds.height.toDouble()
                val areaFraction = boundingArea / frameArea
                if (areaFraction !in MIN_AREA_FRACTION..MAX_AREA_FRACTION) continue

                sizeCandidateCount++

                val curve = MatOfPoint2f(*points)
                val approximation = MatOfPoint2f()

                try {
                    val perimeter = calculatePerimeter(points)
                    val approximatedPoints = if (perimeter > 0.0) {
                        Geometry.approxPolyDP(
                            curve,
                            approximation,
                            perimeter * 0.025,
                            true
                        )
                        approximation.toArray()
                    } else {
                        emptyArray()
                    }

                    // Bei einem brauchbaren Polygon bevorzugen wir die vereinfachte
                    // Kontur. Bei stark gerundeten Kanten bleibt die Rohkontur erhalten.
                    val areaPoints = if (approximatedPoints.size >= 4) {
                        approximatedPoints
                    } else {
                        points
                    }
                    val polygonArea = calculatePolygonArea(areaPoints)
                    val rectangularity = (polygonArea / boundingArea).coerceIn(0.0, 1.0)

                    val aspectScore = 1.0 - abs(aspectRatio - 0.72) / 0.72
                    val areaScore = min(1.0, areaFraction / 0.12)
                    val quadrilateralBonus = if (
                        approximatedPoints.size == 4 && isConvexQuadrilateral(approximatedPoints)
                    ) 0.12 else 0.0
                    val score = aspectScore * 0.25 + areaScore * 0.20 +
                        rectangularity * 0.55 + quadrilateralBonus

                    val candidate = Candidate(
                        aspectRatio = aspectRatio,
                        areaFraction = areaFraction,
                        rectangularity = rectangularity,
                        score = score
                    )

                    if (bestCandidate == null || candidate.score > bestCandidate.score) {
                        bestCandidate = candidate
                    }
                } finally {
                    approximation.release()
                    curve.release()
                }
            }

            return ContourStats(
                contourCount = contours.size,
                sizeCandidateCount = sizeCandidateCount,
                bestCandidate = bestCandidate
            )
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            workingCopy.release()
        }
    }

    private fun betterOf(first: Candidate?, second: Candidate?): Candidate? {
        if (first == null) return second
        if (second == null) return first
        return if (second.score > first.score) second else first
    }

    private data class Bounds(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int
    )

    private fun calculatePerimeter(points: Array<Point>): Double {
        if (points.size < 2) return 0.0
        var perimeter = 0.0
        for (index in points.indices) {
            val first = points[index]
            val second = points[(index + 1) % points.size]
            perimeter += hypot(second.x - first.x, second.y - first.y)
        }
        return perimeter
    }

    private fun calculatePolygonArea(points: Array<Point>): Double {
        if (points.size < 3) return 0.0
        var twiceArea = 0.0
        for (index in points.indices) {
            val current = points[index]
            val next = points[(index + 1) % points.size]
            twiceArea += current.x * next.y - next.x * current.y
        }
        return abs(twiceArea) / 2.0
    }

    private fun calculateBounds(points: Array<Point>): Bounds? {
        if (points.isEmpty()) return null
        val minX = floor(points.minOf { it.x }).toInt()
        val minY = floor(points.minOf { it.y }).toInt()
        val maxX = ceil(points.maxOf { it.x }).toInt()
        val maxY = ceil(points.maxOf { it.y }).toInt()
        return Bounds(
            x = minX,
            y = minY,
            width = maxX - minX + 1,
            height = maxY - minY + 1
        )
    }

    private fun isConvexQuadrilateral(points: Array<Point>): Boolean {
        if (points.size != 4) return false
        var sign = 0
        for (index in points.indices) {
            val first = points[index]
            val second = points[(index + 1) % points.size]
            val third = points[(index + 2) % points.size]
            val cross = (second.x - first.x) * (third.y - second.y) -
                (second.y - first.y) * (third.x - second.x)
            if (abs(cross) < 1.0) return false
            val currentSign = if (cross > 0.0) 1 else -1
            if (sign != 0 && currentSign != sign) return false
            sign = currentSign
        }
        return true
    }
}
