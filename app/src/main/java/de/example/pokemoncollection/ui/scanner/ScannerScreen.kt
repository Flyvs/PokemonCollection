package de.example.pokemoncollection.ui.scanner

import de.example.pokemoncollection.localized

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import de.example.pokemoncollection.ui.common.AppButton
import de.example.pokemoncollection.ui.common.OutlinedIconButton

private enum class OcrEngine(val label: String) {
    PADDLE_OCR("PaddleOCR"),
    ML_KIT("ML Kit")
}

private enum class OcrLanguage(val label: String) {
    AUTO("Automatisch erkennen"),
    GERMAN("Deutsch"),
    ENGLISH("Englisch"),
    JAPANESE("Japanisch"),
    KOREAN("Koreanisch"),
    CHINESE_SIMPLIFIED("Chinesisch (vereinfacht)"),
    CHINESE_TRADITIONAL("Chinesisch (traditionell)")
}

private enum class OcrScript {
    LATIN,
    JAPANESE,
    KOREAN,
    CHINESE
}

private enum class DetectedOcrScript {
    LATIN,
    JAPANESE,
    KOREAN,
    AMBIGUOUS_CJK
}

private data class ScriptEvidence(
    val latin: Int,
    val kana: Int,
    val hangul: Int,
    val han: Int
)

private data class OcrCandidate(
    val script: OcrScript,
    val text: String
)

private data class OcrRecognitionResult(
    val text: String,
    val languageLabel: String,
    val wasCorrected: Boolean
)

private data class OcrTextNormalization(
    val text: String,
    val wasCorrected: Boolean
)

@Composable
fun ScannerScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scannerViewModel: ScannerViewModel = viewModel()
    val scannerState by scannerViewModel.uiState.collectAsState()
    val currentPrices by scannerViewModel.currentPrices.collectAsState()
    val priceSettings by scannerViewModel.priceSettings.collectAsState()
    val loadingPriceCardKeys by scannerViewModel.loadingPriceCardKeys.collectAsState()
    val collectionEntries by scannerViewModel.collectionEntries.collectAsState()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var capturedPhoto by remember {
        mutableStateOf<File?>(null)
    }

    // Der sichtbare Kartenrahmen wird relativ zur PreviewView gespeichert.
    // Beim Auslösen wird dieser Zustand unverändert an das Foto gebunden.
    var previewViewBoundsInWindow by remember {
        mutableStateOf<Rect?>(null)
    }
    var frameBoundsInWindow by remember {
        mutableStateOf<Rect?>(null)
    }
    var previewFrameCrop by remember {
        mutableStateOf<PreviewFrameCrop?>(null)
    }
    var capturedPhotoFrameCrop by remember {
        mutableStateOf<PreviewFrameCrop?>(null)
    }

    var imageCaptureUseCase by remember {
        mutableStateOf<ImageCapture?>(null)
    }

    var cameraError by remember {
        mutableStateOf<String?>(null)
    }

    var ocrError by remember {
        mutableStateOf<String?>(null)
    }

    var recognizedText by remember {
        mutableStateOf<String?>(null)
    }

    var detectedLanguageLabel by remember {
        mutableStateOf<String?>(null)
    }

    var wasTextCorrected by remember {
        mutableStateOf(false)
    }

    var ocrCompleted by remember {
        mutableStateOf(false)
    }

    var isCapturing by remember {
        mutableStateOf(false)
    }

    var isRecognizing by remember {
        mutableStateOf(false)
    }

    // Der entzerrte Kartenausschnitt wird für erneute OCR-Läufe desselben Fotos wiederverwendet.
    var preparedOcrFile by remember {
        mutableStateOf<File?>(null)
    }

    // Prüfvorschau zeigt denselben unverzerrten Rahmenausschnitt, der später
    // auch als Ausgangsbild für die OCR verwendet wird.
    var preparedFramePreviewFile by remember {
        mutableStateOf<File?>(null)
    }

    var preparedOcrSourcePath by remember {
        mutableStateOf<String?>(null)
    }

    var selectedLanguage by remember {
        mutableStateOf(OcrLanguage.AUTO)
    }

    var selectedOcrEngine by remember {
        mutableStateOf(OcrEngine.PADDLE_OCR)
    }

    var showOcrEngineInfo by remember {
        mutableStateOf(false)
    }

    // Öffnet eine eigenständige manuelle Suche direkt aus dem Live-Scanner.
    // Die Kamera wird in diesem Zustand vollständig pausiert.
    var showManualSearchScreen by remember {
        mutableStateOf(false)
    }

    // Suchtreffer-Details müssen wissen, ob sie aus der manuellen Suche
    // stammen, weil dort kein Foto-Schlüssel existiert.
    var candidateDetailFromManualSearch by remember {
        mutableStateOf(false)
    }

    // Erkannter Text ist standardmäßig eingeklappt.
    var recognizedTextExpanded by remember(capturedPhoto?.absolutePath) {
        mutableStateOf(false)
    }

    // Die Queue wird beim Öffnen des Scanners zunächst minimiert.
    var queueExpanded by remember {
        mutableStateOf(false)
    }

    // Geöffneter Queue-Eintrag.
    var selectedQueueItemId by remember {
        mutableStateOf<String?>(null)
    }

    // Verhindert, dass dieselbe Fotoaufnahme mehrfach verarbeitet wird.
    var handledQueuedPhotoKey by remember {
        mutableStateOf<String?>(null)
    }

    var manualSearchQuery by remember(capturedPhoto?.absolutePath) {
        mutableStateOf("")
    }

    val coroutineScope = rememberCoroutineScope()

    val paddleOcrService = remember(context) {
        PaddleOcrService(context.applicationContext)
    }

    // ONNX-Sessions beim Verlassen des Scanners sauber freigeben.
    LaunchedEffect(paddleOcrService) {
        try {
            awaitCancellation()
        } finally {
            withContext(NonCancellable) {
                paddleOcrService.release()
            }
        }
    }

    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // SurfaceView vermeidet, sofern das Gerät es unterstützt, den
            // zusätzlichen TextureView-Compositing-Pfad der Kameravorschau.
            // Das beeinflusst nur die Live-Vorschau, nicht das aufgenommene Foto.
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
    }

    // Compose-Rahmenkoordinaten in den sichtbaren PreviewView-Bereich umrechnen.
    // Beide Rechtecke stammen aus onGloballyPositioned und verwenden daher
    // denselben Fenster-Koordinatenraum.
    fun updatePreviewFrameCrop(
        previewBounds: Rect? = previewViewBoundsInWindow,
        frameBounds: Rect? = frameBoundsInWindow
    ) {
        if (previewBounds == null || frameBounds == null) return
        if (previewBounds.width <= 0f || previewBounds.height <= 0f) return

        val left = (
            (frameBounds.left - previewBounds.left) / previewBounds.width
            ).coerceIn(0f, 1f)
        val top = (
            (frameBounds.top - previewBounds.top) / previewBounds.height
            ).coerceIn(0f, 1f)
        val right = (
            (frameBounds.right - previewBounds.left) / previewBounds.width
            ).coerceIn(0f, 1f)
        val bottom = (
            (frameBounds.bottom - previewBounds.top) / previewBounds.height
            ).coerceIn(0f, 1f)

        val crop = PreviewFrameCrop(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            previewAspectRatio = previewBounds.width / previewBounds.height
        )
        previewFrameCrop = crop.takeIf { it.isValid() }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    // Kameraberechtigung erneut prüfen, wenn die App aus
    // den Android-Einstellungen zurückkehrt.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission =
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Die Kamera wird nicht benötigt, solange eine modale Detailansicht oder
    // der OCR-Info-Dialog den Scanner verdeckt. In diesen Zuständen wird die
    // Kamerasitzung vollständig beendet statt im Hintergrund weiterzulaufen.
    val isCameraObscuredByOverlay =
        selectedQueueItemId != null ||
            scannerState.selectedCandidateDetail != null ||
            scannerState.isLoadingCandidateDetail ||
            scannerState.candidateDetailError != null ||
            showOcrEngineInfo ||
            showManualSearchScreen

    // Kamera starten, sobald die Berechtigung vorliegt und die Live-Vorschau
    // tatsächlich sichtbar und nutzbar ist.
    DisposableEffect(
        hasCameraPermission,
        lifecycleOwner,
        capturedPhoto == null,
        isCameraObscuredByOverlay
    ) {
        if (
            hasCameraPermission &&
            capturedPhoto == null &&
            !isCameraObscuredByOverlay
        ) {
            var disposed = false
            var cameraProvider: ProcessCameraProvider? = null

            val cameraProviderFuture =
                ProcessCameraProvider.getInstance(context)

            val listener = Runnable {
                if (!disposed) {
                    try {
                        val provider = cameraProviderFuture.get()
                        cameraProvider = provider

                        val preview = Preview.Builder()
                            .build()
                            .also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }

                        val imageCapture = ImageCapture.Builder()
                            .setCaptureMode(
                                ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                            )
                            .build()

                        provider.unbindAll()

                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageCapture
                        )

                        imageCaptureUseCase = imageCapture
                        cameraError = null

                    } catch (exception: Exception) {
                        cameraError =
                            exception.localizedMessage
                                ?: "Die Kamera konnte nicht gestartet werden."

                        imageCaptureUseCase = null
                    }
                }
            }

            cameraProviderFuture.addListener(
                listener,
                ContextCompat.getMainExecutor(context)
            )

            onDispose {
                disposed = true
                imageCaptureUseCase = null
                cameraProvider?.unbindAll()
            }
        } else {
            imageCaptureUseCase = null

            onDispose {
                // Keine Kamera aktiv.
            }
        }
    }

    fun clearPreparedOcrFile() {
        preparedOcrFile?.delete()
        preparedOcrFile = null
        preparedFramePreviewFile?.delete()
        preparedFramePreviewFile = null
        preparedOcrSourcePath = null
    }

    // Aufnahmezustand vollständig zurücksetzen.
    fun resetCurrentPhoto() {
        clearPreparedOcrFile()
        capturedPhoto?.delete()
        capturedPhoto = null
        capturedPhotoFrameCrop = null

        recognizedText = null
        detectedLanguageLabel = null
        ocrError = null
        ocrCompleted = false
        wasTextCorrected = false
        recognizedTextExpanded = false
        manualSearchQuery = ""

        handledQueuedPhotoKey = null

        scannerViewModel.clearPhotoMatchState()
    }

    /*
     * Zurücknavigation:
     * 1. Queue-Detail schließen.
     * 2. Suchergebnis-Detail schließen.
     * 3. Foto-Prüfung verlassen.
     *
     * So wird immer nur die oberste Ansicht geschlossen.
     */
    BackHandler(
        enabled = selectedQueueItemId != null ||
                scannerState.selectedCandidateDetail != null ||
                scannerState.isLoadingCandidateDetail ||
                scannerState.candidateDetailError != null ||
                showManualSearchScreen ||
                capturedPhoto != null
    ) {
        when {
            selectedQueueItemId != null -> {
                selectedQueueItemId = null
            }

            scannerState.selectedCandidateDetail != null ||
                    scannerState.isLoadingCandidateDetail ||
                    scannerState.candidateDetailError != null -> {
                scannerViewModel.closeCandidateDetail()
                candidateDetailFromManualSearch = false
            }

            showManualSearchScreen -> {
                showManualSearchScreen = false
            }

            capturedPhoto != null -> {
                resetCurrentPhoto()
                queueExpanded = false
            }
        }
    }

    // Falls ein Queue-Eintrag zwischenzeitlich entfernt wurde,
    // wird dessen Detailansicht automatisch geschlossen.
    LaunchedEffect(selectedQueueItemId, scannerState.queue) {
        val selectedId =
            selectedQueueItemId ?: return@LaunchedEffect

        if (scannerState.queue.none { it.queueId == selectedId }) {
            selectedQueueItemId = null
        }
    }

    // Foto aufnehmen und im App-Cache speichern.
    fun takePhoto() {
        val imageCapture = imageCaptureUseCase ?: return

        if (isCapturing) return

        val frameCropAtCapture = previewFrameCrop
        if (frameCropAtCapture == null || !frameCropAtCapture.isValid()) {
            cameraError = "Kartenrahmen noch nicht bereit. Bitte erneut versuchen."
            return
        }

        isCapturing = true
        cameraError = null
        clearPreparedOcrFile()

        recognizedText = null
        detectedLanguageLabel = null
        ocrError = null
        ocrCompleted = false
        wasTextCorrected = false
        recognizedTextExpanded = false
        manualSearchQuery = ""

        scannerViewModel.clearPhotoMatchState()

        val photoFile = File(
            context.cacheDir,
            "pokemon_scan_${System.currentTimeMillis()}.jpg"
        )

        val outputOptions =
            ImageCapture.OutputFileOptions.Builder(photoFile).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(
                    outputFileResults: ImageCapture.OutputFileResults
                ) {
                    isCapturing = false
                    capturedPhotoFrameCrop = frameCropAtCapture
                    capturedPhoto = photoFile
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    photoFile.delete()

                    cameraError =
                        exception.localizedMessage
                            ?: "Das Foto konnte nicht aufgenommen werden."
                }
            }
        )
    }

    // Texterkennung für ein aufgenommenes Foto starten.
    // Alle OCR-Engines erhalten ausschließlich den zuvor erfassten Rahmenausschnitt.
    // Innerhalb dieses Ausschnitts wird die Karte bei sicherem Umriss perspektivisch entzerrt.
    fun recognizeText(photoFile: File) {
        if (isRecognizing) return

        isRecognizing = true
        recognizedText = null
        detectedLanguageLabel = null
        ocrError = null
        ocrCompleted = false
        wasTextCorrected = false
        recognizedTextExpanded = false

        val engineAtStart = selectedOcrEngine
        val languageAtStart = selectedLanguage

        coroutineScope.launch {
            try {
                val frameCropAtCapture = capturedPhotoFrameCrop
                    ?: throw IllegalStateException(
                        "Kartenrahmen fehlt. Foto erneut aufnehmen."
                    )

                val preparedImages = if (
                    preparedOcrSourcePath == photoFile.absolutePath &&
                    preparedOcrFile?.exists() == true &&
                    preparedFramePreviewFile?.exists() == true
                ) {
                    PreparedCardImages(
                        framePreviewFile = preparedFramePreviewFile!!,
                        ocrFile = preparedOcrFile!!
                    )
                } else {
                    clearPreparedOcrFile()
                    val newPreparedImages = withContext(Dispatchers.IO) {
                        CardImagePreprocessor.createImages(
                            source = photoFile,
                            cacheDir = context.cacheDir,
                            previewFrameCrop = frameCropAtCapture
                        )
                    } ?: throw IllegalStateException(
                        "Kartenausschnitt konnte nicht vorbereitet werden. Foto erneut aufnehmen."
                    )

                    preparedOcrSourcePath = photoFile.absolutePath
                    preparedOcrFile = newPreparedImages.ocrFile
                    preparedFramePreviewFile = newPreparedImages.framePreviewFile
                    newPreparedImages
                }

                val ocrFile = preparedImages.ocrFile

                if (engineAtStart == OcrEngine.PADDLE_OCR) {
                    val result = paddleOcrService.recognize(
                        photoFile = ocrFile,
                        preferKoreanModel = languageAtStart == OcrLanguage.KOREAN
                    )

                    // Asiatische Karten behalten den bisherigen PaddleOCR-Pfad.
                    // Bei lateinischer Schrift wird dagegen zusätzlich das dafür
                    // spezialisierte ML-Kit-Latin-Modell als unabhängige Zweitmeinung
                    // ausgeführt. Das verhindert, dass die CJK-lastige Paddle-
                    // Erkennung bei deutschen/englischen Namen und Regeltexten
                    // allein entscheidet.
                    val paddleScript = detectOcrScript(result.text)
                    val mlKitLatinText = if (
                        paddleScript == DetectedOcrScript.LATIN && result.text.isNotBlank()
                    ) {
                        recognizeLatinMlKitFallback(
                            context = context,
                            photoFile = ocrFile
                        )
                    } else {
                        ""
                    }

                    val preferredLatinText = if (
                        paddleScript == DetectedOcrScript.LATIN
                    ) {
                        selectPreferredLatinOcrText(
                            paddleText = result.text,
                            mlKitText = mlKitLatinText,
                            paddleConfidence = result.averageConfidence
                        )
                    } else {
                        result.text
                    }
                    val secondaryLatinText = when {
                        mlKitLatinText.isBlank() -> ""
                        preferredLatinText == mlKitLatinText -> result.text
                        else -> mlKitLatinText
                    }
                    val westernText = appendMissingCardIdentifierLines(
                        primaryText = preferredLatinText,
                        secondaryText = secondaryLatinText
                    )

                    val preDetectedLanguageCode = if (
                        languageAtStart == OcrLanguage.AUTO &&
                        detectOcrScript(westernText) == DetectedOcrScript.LATIN &&
                        westernText.isNotBlank()
                    ) {
                        identifyLanguageCode(westernText)
                    } else {
                        null
                    }

                    val mlKitFallbackText = if (
                        shouldRunAsianMlKitFallback(
                            result = result.copy(
                                text = westernText,
                                lineCount = westernText.lineSequence().count { it.isNotBlank() }
                            ),
                            language = languageAtStart,
                            detectedWesternLanguageCode = preDetectedLanguageCode
                        )
                    ) {
                        recognizeAsianMlKitFallback(
                            context = context,
                            photoFile = ocrFile,
                            language = languageAtStart,
                            paddleText = result.text
                        )
                    } else {
                        ""
                    }

                    val mergedText = mergeRecognizedOcrText(
                        primaryText = westernText,
                        additionalText = mlKitFallbackText
                    )
                    val normalization =
                        normalizeLikelyCardNumberErrors(mergedText)
                    val cleanedText = normalization.text

                    recognizedText = cleanedText.takeIf { it.isNotBlank() }
                    wasTextCorrected = normalization.wasCorrected

                    if (cleanedText.isBlank()) {
                        detectedLanguageLabel =
                            "Sprache nicht erkannt – Sprachfilter wird ignoriert"
                        ocrCompleted = true
                        isRecognizing = false
                    } else {
                        val detectedScript = detectOcrScript(cleanedText)
                        detectLanguageLabel(
                            script = detectedScript,
                            text = cleanedText,
                            preDetectedLanguageCode = preDetectedLanguageCode,
                            allowUnverifiedLatinIdentification = false
                        ) { languageLabel ->
                            detectedLanguageLabel = languageLabel
                            ocrCompleted = true
                            isRecognizing = false
                        }
                    }
                    return@launch
                }

                val inputImage = InputImage.fromFilePath(
                    context,
                    Uri.fromFile(ocrFile)
                )

                if (languageAtStart == OcrLanguage.AUTO) {
                    recognizeAutomatically(
                        inputImage = inputImage,
                        onSuccess = { result ->
                            recognizedText = result.text
                            detectedLanguageLabel = result.languageLabel
                            wasTextCorrected = result.wasCorrected
                            ocrCompleted = true
                            isRecognizing = false
                        },
                        onFailure = { error ->
                            ocrError = error
                            ocrCompleted = true
                            isRecognizing = false
                        }
                    )
                } else {
                    val script = languageAtStart.toScript()
                    val recognizer = createTextRecognizer(script)

                    recognizer.process(inputImage)
                        .addOnSuccessListener { result ->
                            val normalization =
                                normalizeLikelyCardNumberErrors(result.text)

                            recognizedText = normalization.text
                                .takeIf { it.isNotBlank() }

                            detectedLanguageLabel =
                                "Manuell ausgewählt: ${languageAtStart.label}"

                            wasTextCorrected = normalization.wasCorrected
                            ocrCompleted = true
                        }
                        .addOnFailureListener { exception ->
                            ocrError = exception.localizedMessage
                                ?: "Die Texterkennung ist fehlgeschlagen."
                            ocrCompleted = true
                        }
                        .addOnCompleteListener {
                            recognizer.close()
                            isRecognizing = false
                        }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                ocrError = exception.message
                    ?: exception.localizedMessage
                    ?: "Die Texterkennung ist fehlgeschlagen."
                ocrCompleted = true
                isRecognizing = false
            }
        }
    }

    // Nach erfolgreicher Fotoaufnahme die Texterkennung automatisch starten.
    LaunchedEffect(
        capturedPhoto?.absolutePath,
        selectedOcrEngine,
        selectedLanguage
    ) {
        val photoFile = capturedPhoto ?: return@LaunchedEffect
        recognizeText(photoFile)
    }

    val catalogsForMatching = remember(
        selectedOcrEngine,
        selectedLanguage,
        recognizedText,
        detectedLanguageLabel
    ) {
        resolveCatalogIds(
            engine = selectedOcrEngine,
            language = selectedLanguage,
            text = recognizedText.orEmpty(),
            detectedLanguageLabel = detectedLanguageLabel
        )
    }

    // Sobald OCR fertig ist, automatisch nach passenden Karten suchen.
    LaunchedEffect(
        capturedPhoto?.absolutePath,
        recognizedText,
        ocrCompleted,
        selectedOcrEngine,
        selectedLanguage,
        detectedLanguageLabel
    ) {
        val photoKey =
            capturedPhoto?.absolutePath ?: return@LaunchedEffect

        val text = recognizedText ?: return@LaunchedEffect

        if (ocrCompleted && text.isNotBlank()) {
            scannerViewModel.matchRecognizedText(
                photoKey = photoKey,
                text = text,
                catalogIds = catalogsForMatching,
                recognitionSource =
                    "${selectedOcrEngine.name}:${selectedLanguage.name}"
            )
        }
    }

    // Sobald eine Karte erfolgreich in die Queue aufgenommen wurde:
    // Foto schließen und Kamera wieder anzeigen.
    LaunchedEffect(scannerState.lastQueuedPhotoKey) {
        val queuedPhotoKey =
            scannerState.lastQueuedPhotoKey ?: return@LaunchedEffect

        val currentPhoto = capturedPhoto ?: return@LaunchedEffect

        if (
            currentPhoto.absolutePath == queuedPhotoKey &&
            handledQueuedPhotoKey != queuedPhotoKey
        ) {
            handledQueuedPhotoKey = queuedPhotoKey

            clearPreparedOcrFile()
            currentPhoto.delete()
            capturedPhoto = null
            capturedPhotoFrameCrop = null

            recognizedText = null
            detectedLanguageLabel = null
            ocrError = null
            ocrCompleted = false
            wasTextCorrected = false
            recognizedTextExpanded = false
            manualSearchQuery = ""

            scannerViewModel.clearPhotoMatchState()
        }
    }

    // Nach dem Sammelimport die Queue wieder minimieren.
    LaunchedEffect(scannerState.queueMessage) {
        if (
            scannerState.queueMessage?.contains(
                "wurden zur Sammlung hinzugefügt"
            ) == true
        ) {
            queueExpanded = false
        }
    }

    // Aktuell geöffneter Queue-Eintrag.
    val selectedQueueItem = remember(
        scannerState.queue,
        selectedQueueItemId
    ) {
        scannerState.queue.firstOrNull {
            it.queueId == selectedQueueItemId
        }
    }

    // Bei einem Suchergebnis prüfen, ob die ausgewählte Variante
    // bereits in der Queue liegt.
    val candidateDetailItem = scannerState.selectedCandidateDetail


    // Preise für Queue-Karten und Suchtreffer-Details laden und beobachten.
    val activeDetailEntry = selectedQueueItem?.entry ?: candidateDetailItem?.entry
    LaunchedEffect(activeDetailEntry?.setId, activeDetailEntry?.cardId) {
        val entry = activeDetailEntry ?: return@LaunchedEffect
        scannerViewModel.ensurePriceLoaded(entry.setId, entry.cardId)
    }

    val currentDetailPrice = remember(
        currentPrices,
        activeDetailEntry?.setId,
        activeDetailEntry?.cardId,
        activeDetailEntry?.variantId
    ) {
        activeDetailEntry?.let { entry ->
            currentPrices.firstOrNull { price ->
                price.setId == entry.setId &&
                    price.cardId == entry.cardId &&
                    price.variantId == entry.variantId
            }
        }
    }
    val currentDetailPriceSettings = remember(
        priceSettings,
        activeDetailEntry?.catalog,
        activeDetailEntry?.setId,
        activeDetailEntry?.cardId,
        activeDetailEntry?.variantId
    ) {
        activeDetailEntry?.let { entry ->
            priceSettings.firstOrNull { setting ->
                setting.catalog == entry.catalog &&
                        setting.setId == entry.setId &&
                        setting.cardId == entry.cardId &&
                        setting.variantId == entry.variantId
            }
        }
    }
    val currentDetailPriceLoading = activeDetailEntry?.let { entry ->
        "${entry.setId}|${entry.cardId}" in loadingPriceCardKeys
    } == true

    val candidateQueuedQuantity = remember(
        scannerState.queue,
        candidateDetailItem
    ) {
        candidateDetailItem?.let { detail ->
            scannerState.queue.firstOrNull { queued ->
                queued.entry.catalog == detail.entry.catalog &&
                        queued.entry.setId == detail.entry.setId &&
                        queued.entry.cardId == detail.entry.cardId &&
                        queued.entry.variantId == detail.entry.variantId
            }?.entry?.quantity ?: 0
        } ?: 0
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        when {
            // -------------------------------------------------------------
            // MANUELLE SUCHE OHNE FOTO
            // -------------------------------------------------------------
            showManualSearchScreen -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedIconButton(
                            onClick = { showManualSearchScreen = false }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Zurück".localized()
                            )
                        }

                        Text(
                            text = "Kartensuche".localized(),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = if (queueExpanded) 380.dp else 120.dp
                            )
                    ) {
                        ScannerSearchResultsSection(
                            state = scannerState,
                            showOcrCandidates = false,
                            searchQuery = manualSearchQuery,
                            onSearchQueryChange = { manualSearchQuery = it },
                            onSearch = {
                                scannerViewModel.searchManually(manualSearchQuery)
                            },
                            onLoadSets = scannerViewModel::loadManualSearchSets,
                            onManualSetSelected = scannerViewModel::selectManualSearchSet,
                            onCandidateClick = { candidate ->
                                candidateDetailFromManualSearch = true
                                scannerViewModel.openCandidateDetail(candidate)
                            },
                            onAddCandidate = scannerViewModel::addCandidateFromManualSearch
                        )
                    }
                }
            }

            // -------------------------------------------------------------
            // AUFNAHME PRÜFEN
            // -------------------------------------------------------------
            capturedPhoto != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 16.dp,
                                bottom = if (queueExpanded) 380.dp else 90.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Aufnahme prüfen".localized(),
                            style = MaterialTheme.typography.headlineSmall
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Gleiche kompakte OCR-Steuerung wie im Live-Scanner:
                        // Sprache und Modell bleiben in einer gemeinsamen Zeile.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedIconButton(
                                onClick = { showOcrEngineInfo = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = "Erkennungsmodell".localized(),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            LanguageSelector(
                                selectedLanguage = selectedLanguage,
                                onLanguageSelected = {
                                    selectedLanguage = it
                                },
                                enabled = selectedOcrEngine == OcrEngine.ML_KIT && !isRecognizing,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp),
                                compact = true
                            )

                            OcrEngineSelector(
                                selectedEngine = selectedOcrEngine,
                                onEngineSelected = {
                                    selectedOcrEngine = it
                                },
                                enabled = !isRecognizing,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp),
                                compact = true
                            )

                            OutlinedIconButton(
                                onClick = { showManualSearchScreen = true },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Manuelle Kartensuche öffnen".localized(),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // In der Prüfansicht wird ausschließlich der Bereich
                        // innerhalb des Kartenrahmens angezeigt. Das vollständige
                        // Originalfoto bleibt im Cache und wird nicht eingeblendet.
                        preparedFramePreviewFile?.let { framePreviewFile ->
                            ZoomablePhotoPreview(
                                photoFile = framePreviewFile,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(300.dp)
                            )
                        } ?: Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(8.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRecognizing) {
                                CircularProgressIndicator()
                            } else {
                                Text(
                                    text = "Rahmenausschnitt konnte nicht vorbereitet werden.".localized(),
                                    modifier = Modifier.padding(16.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        detectedLanguageLabel?.let { language ->
                            Card(
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Sprache: $language".localized(),
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        if (isRecognizing) {
                            CircularProgressIndicator()

                            Spacer(modifier = Modifier.height(8.dp))

                            Text("Karte wird erkannt …".localized())
                        }

                        if (recognizedText != null) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    recognizedTextExpanded =
                                        !recognizedTextExpanded
                                }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Erkannter Text".localized(),
                                            modifier = Modifier.weight(1f),
                                            style = MaterialTheme.typography.titleMedium
                                        )

                                        Text(
                                            text = if (recognizedTextExpanded) {
                                                "Ausblenden".localized()
                                            } else {
                                                "Anzeigen".localized()
                                            },
                                            color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }

                                    if (recognizedTextExpanded) {
                                        Spacer(modifier = Modifier.height(8.dp))

                                        Text(
                                            text = recognizedText.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium
                                        )

                                        if (wasTextCorrected) {
                                            Spacer(modifier = Modifier.height(8.dp))

                                            Text(
                                                text = "Hinweis: OCR-Verwechslungen in zahlenähnlichen Gruppen wurden automatisch korrigiert (O/o → 0).".localized(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (
                            ocrCompleted &&
                            recognizedText == null &&
                            ocrError == null
                        ) {
                            Text(
                                text = "Es konnte kein Text erkannt werden.".localized(),
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        ocrError?.let { error ->
                            Text(
                                text = error.localized(),
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        // OCR- und manuelle Suchergebnisse.
                        ScannerSearchResultsSection(
                            state = scannerState,
                            searchQuery = manualSearchQuery,
                            onSearchQueryChange = {
                                manualSearchQuery = it
                            },
                            onSearch = {
                                scannerViewModel.searchManually(manualSearchQuery)
                            },
                            onLoadSets = {
                                scannerViewModel.loadManualSearchSets()
                            },
                            onManualSetSelected = { set ->
                                scannerViewModel.selectManualSearchSet(set)
                            },
                            onCandidateClick = { candidate ->
                                candidateDetailFromManualSearch = false
                                scannerViewModel.openCandidateDetail(candidate)
                            },
                            onAddCandidate = { candidate ->
                                capturedPhoto?.absolutePath?.let { photoKey ->
                                    scannerViewModel.addCandidateDirectly(
                                        candidate = candidate,
                                        photoKey = photoKey
                                    )
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        if (ocrCompleted || ocrError != null) {
                            OutlinedButton(
                                onClick = {
                                    capturedPhoto?.let {
                                        recognizeText(it)
                                    }
                                },
                                enabled = !isRecognizing,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Erneut erkennen".localized())
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                resetCurrentPhoto()
                                queueExpanded = false
                            },
                            enabled = !isRecognizing,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Neue Karte scannen".localized())
                        }
                    }
                }
            }

            // -------------------------------------------------------------
            // NORMALER KAMERAMODUS
            // -------------------------------------------------------------
            hasCameraPermission -> {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    val queueMaxHeight = (maxHeight - 260.dp)
                        .coerceAtLeast(100.dp)
                        .coerceAtMost(360.dp)
                    // BoxWithConstraints-Werte hier erfassen, bevor ein innerer
                    // BoxScope den impliziten Receiver überschreibt.
                    val frameWidth = minOf(
                        maxWidth * 0.86f,
                        maxHeight * 0.64f * 0.70f
                    )

                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { coordinates ->
                                    val position = coordinates.positionInWindow()
                                    val bounds = Rect(
                                        left = position.x,
                                        top = position.y,
                                        right = position.x + coordinates.size.width,
                                        bottom = position.y + coordinates.size.height
                                    )
                                    previewViewBoundsInWindow = bounds
                                    updatePreviewFrameCrop(previewBounds = bounds)
                                }
                        )

                        // Kartenrahmen und eventuelle Kamerafehler.
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(frameWidth)
                                    .aspectRatio(0.70f)
                                    .border(
                                        width = 2.dp,
                                        color = Color.White,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .onGloballyPositioned { coordinates ->
                                        val position = coordinates.positionInWindow()
                                        val bounds = Rect(
                                            left = position.x,
                                            top = position.y,
                                            right = position.x + coordinates.size.width,
                                            bottom = position.y + coordinates.size.height
                                        )
                                        frameBoundsInWindow = bounds
                                        updatePreviewFrameCrop(frameBounds = bounds)
                                    }
                            )

                            cameraError?.let { error ->
                                Text(
                                    text = error.localized(),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(16.dp)
                                        .background(
                                            Color.Black.copy(alpha = 0.8f),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .padding(12.dp),
                                    color = Color.White
                                )
                            }
                        }

                        // Texterkennung oben; der Rahmenhinweis steht direkt darunter.
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedIconButton(
                                    onClick = { showOcrEngineInfo = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = "Erkennungsmodell".localized(),
                                        tint = Color.White
                                    )
                                }

                                LanguageSelector(
                                    selectedLanguage = selectedLanguage,
                                    onLanguageSelected = {
                                        selectedLanguage = it
                                    },
                                    enabled = selectedOcrEngine == OcrEngine.ML_KIT,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp),
                                    compact = true
                                )

                                OcrEngineSelector(
                                    selectedEngine = selectedOcrEngine,
                                    onEngineSelected = {
                                        selectedOcrEngine = it
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp),
                                    compact = true
                                )

                                OutlinedIconButton(
                                    onClick = { showManualSearchScreen = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "Manuelle Kartensuche öffnen".localized(),
                                        tint = Color.White
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Karte innerhalb des Rahmens platzieren".localized(),
                                    modifier = Modifier
                                        .background(
                                            Color.Black.copy(alpha = 0.65f),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .padding(
                                            horizontal = 12.dp,
                                            vertical = 8.dp
                                        ),
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        // Kamerasteuerung: alle Bedienelemente haben dieselbe Breite.
                        // Die Warteschlange sitzt zwischen Modellauswahl und Foto-Button.
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ScannerQueueOverlay(
                                state = scannerState,
                                expanded = queueExpanded,
                                onExpandedChange = {
                                    queueExpanded = it
                                },
                                onCardClick = { queueId ->
                                    selectedQueueItemId = queueId
                                },
                                onRemove = scannerViewModel::removeQueueItem,
                                onRemoveAllCopies = scannerViewModel::removeAllCopiesFromQueue,
                                onClearAll = scannerViewModel::clearQueue,
                                onAddAll = scannerViewModel::addAllToCollection,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = queueMaxHeight)
                            )

                            AppButton(
                                onClick = {
                                    takePhoto()
                                },
                                enabled = imageCaptureUseCase != null && !isCapturing,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (isCapturing) {
                                        "Aufnahme läuft ...".localized()
                                    } else {
                                        "Foto aufnehmen".localized()
                                    }
                                )
                            }
                        }

                    }
                }
            }

            // -------------------------------------------------------------
            // KAMERABERECHTIGUNG FEHLT
            // -------------------------------------------------------------
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Kamerazugriff erforderlich".localized(),
                        style = MaterialTheme.typography.headlineSmall
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    AppButton(
                        onClick = {
                            permissionLauncher.launch(
                                Manifest.permission.CAMERA
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Kamerazugriff erlauben".localized())
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                            ).apply {
                                data = Uri.fromParts(
                                    "package",
                                    context.packageName,
                                    null
                                )
                            }

                            context.startActivity(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Einstellungen öffnen".localized())
                    }
                }
            }
        }

        if (showOcrEngineInfo) {
            OcrEngineInfoDialog(
                selectedEngine = selectedOcrEngine,
                onDismiss = { showOcrEngineInfo = false }
            )
        }

        // Im Aufnahme-prüfen-Modus erhält die Queue einen deckenden Hintergrund,
        // damit sie sich klar vom darunterliegenden Inhalt abhebt.
        if (hasCameraPermission && (capturedPhoto != null || showManualSearchScreen)) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                ScannerQueueOverlay(
                    state = scannerState,
                    expanded = queueExpanded,
                    onExpandedChange = {
                        queueExpanded = it
                    },
                    onCardClick = { queueId ->
                        selectedQueueItemId = queueId
                    },
                    onRemove = scannerViewModel::removeQueueItem,
                    onRemoveAllCopies = scannerViewModel::removeAllCopiesFromQueue,
                    onClearAll = scannerViewModel::clearQueue,
                    onAddAll = scannerViewModel::addAllToCollection,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                )
            }
        }

        /*
         * Die Detailansichten liegen über der vorherigen Ansicht.
         * Die darunterliegende Kamera oder Foto-Prüfung bleibt erhalten.
         */

        selectedQueueItem?.let { item ->
            ScannerQueueDetailScreen(
                item = item,
                queuedQuantity = item.entry.quantity,
                collectionQuantity = collectionEntries
                    .filter { it.catalog == item.entry.catalog && it.setId == item.entry.setId && it.cardId == item.entry.cardId && it.variantId == item.entry.variantId }
                    .sumOf { it.quantity },
                maxAddQuantity = scannerState.remainingQueueCapacity,
                currentPrice = currentDetailPrice,
                priceSettings = currentDetailPriceSettings,
                isPriceLoading = currentDetailPriceLoading,
                onManualPriceChanged = { amount ->
                    activeDetailEntry?.let { scannerViewModel.setManualPrice(it, amount) }
                },
                onIncludeInValuationChanged = { included ->
                    activeDetailEntry?.let { scannerViewModel.setIncludedInValuation(it, included) }
                },
                onDismissApiPriceNotice = {
                    activeDetailEntry?.let(scannerViewModel::dismissFirstApiPriceNotice)
                },
                onBack = {
                    selectedQueueItemId = null
                },
                onVariantSelected = { variantId ->
                    scannerViewModel.changeVariant(
                        queueId = item.queueId,
                        variantId = variantId
                    )
                },
                onAddToQueue = { quantity ->
                    scannerViewModel.addCopiesToQueue(
                        queueId = item.queueId,
                        quantity = quantity
                    )
                },
                enabled = !scannerState.isCommitting
            )
        }

        if (
            selectedQueueItem == null &&
            scannerState.isLoadingCandidateDetail
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("Kartendetails werden geladen …".localized())
                    }
                }
            }
        }

        if (
            selectedQueueItem == null &&
            !scannerState.isLoadingCandidateDetail
        ) {
            candidateDetailItem?.let { item ->
                ScannerQueueDetailScreen(
                    item = item,
                    queuedQuantity = candidateQueuedQuantity,
                    collectionQuantity = collectionEntries
                        .filter { it.catalog == item.entry.catalog && it.setId == item.entry.setId && it.cardId == item.entry.cardId && it.variantId == item.entry.variantId }
                        .sumOf { it.quantity },
                    maxAddQuantity = scannerState.remainingQueueCapacity,
                    currentPrice = currentDetailPrice,
                    priceSettings = currentDetailPriceSettings,
                    isPriceLoading = currentDetailPriceLoading,
                    onManualPriceChanged = { amount ->
                        activeDetailEntry?.let { scannerViewModel.setManualPrice(it, amount) }
                    },
                    onIncludeInValuationChanged = { included ->
                        activeDetailEntry?.let { scannerViewModel.setIncludedInValuation(it, included) }
                    },
                    onDismissApiPriceNotice = {
                        activeDetailEntry?.let(scannerViewModel::dismissFirstApiPriceNotice)
                    },
                    onBack = {
                        scannerViewModel.closeCandidateDetail()
                        candidateDetailFromManualSearch = false
                    },
                    onVariantSelected = { variantId ->
                        scannerViewModel.changeCandidateDetailVariant(variantId)
                    },
                    onAddToQueue = { quantity ->
                        if (candidateDetailFromManualSearch) {
                            scannerViewModel.addCandidateDetailToQueueManually(quantity)
                        } else {
                            capturedPhoto?.absolutePath?.let { photoKey ->
                                scannerViewModel.addCandidateDetailToQueue(
                                    photoKey = photoKey,
                                    quantity = quantity
                                )
                            }
                        }
                    },
                    enabled = !scannerState.isCommitting
                )
            }
        }

        if (
            selectedQueueItem == null &&
            !scannerState.isLoadingCandidateDetail &&
            scannerState.selectedCandidateDetail == null
        ) {
            scannerState.candidateDetailError?.let { error ->
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Kartendetails konnten nicht geladen werden.".localized(),
                            style = MaterialTheme.typography.titleMedium
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = error.localized(),
                            color = MaterialTheme.colorScheme.error
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        AppButton(
                            onClick = {
                                scannerViewModel.closeCandidateDetail()
                            }
                        ) {
                            Text("Zurück".localized())
                        }
                    }
                }
            }
        }
    }
}

/**
 * Bestimmt, welche Kataloge durchsucht werden.
 *
 * Eine erkannte Sprache wird bevorzugt.
 * Ist sie nicht eindeutig erkennbar, wird die Suche nicht eingeschränkt.
 */
private fun resolveCatalogIds(
    engine: OcrEngine,
    language: OcrLanguage,
    text: String,
    detectedLanguageLabel: String?
): List<String> {
    if (language != OcrLanguage.AUTO) {
        return listOf(
            when (language) {
                OcrLanguage.GERMAN -> "german"
                OcrLanguage.ENGLISH -> "english"
                OcrLanguage.JAPANESE -> "japanese"
                OcrLanguage.KOREAN -> "korean"
                OcrLanguage.CHINESE_SIMPLIFIED -> "zh-hans"
                OcrLanguage.CHINESE_TRADITIONAL -> "zh-hant"
                OcrLanguage.AUTO -> "english"
            }
        )
    }

    val label = detectedLanguageLabel.orEmpty().lowercase()
    val languagePreferredCatalog = when {
        label.startsWith("deutsch (automatisch erkannt)") ||
            label.contains("manuell ausgewählt: deutsch") -> "german"
        label.startsWith("englisch (automatisch erkannt)") ||
            label.contains("manuell ausgewählt: englisch") -> "english"
        label.startsWith("japanisch (automatisch erkannt)") ||
            label.contains("manuell ausgewählt: japanisch") -> "japanese"
        label.startsWith("koreanisch (automatisch erkannt)") ||
            label.contains("manuell ausgewählt: koreanisch") -> "korean"
        label.contains("chinesisch – vereinfacht") ||
            label.contains("manuell ausgewählt: chinesisch (vereinfacht)") -> "zh-hans"
        label.contains("chinesisch – traditionell") ||
            label.contains("manuell ausgewählt: chinesisch (traditionell)") -> "zh-hant"
        else -> null
    }

    val detectedScript = detectOcrScript(text)

    // Bei einer belastbaren DE-/EN-Erkennung wird nicht mehr vorsorglich in
    // allen sechs Katalogen gesucht. Das war besonders teuer, weil die Karten-
    // listen nacheinander geladen werden, und begünstigte sprachfremde Treffer.
    // Nur wenn lateinische OCR-Zeichen nicht wie lesbarer westlicher Kartentext
    // aussehen, bleiben die asiatischen Kataloge als Sicherheitsnetz aktiv.
    if (engine == OcrEngine.PADDLE_OCR && detectedScript == DetectedOcrScript.LATIN) {
        if (languagePreferredCatalog == "german" || languagePreferredCatalog == "english") {
            return listOf(languagePreferredCatalog)
        }

        if (looksLikeReadableWesternCardText(text)) {
            return listOf("german", "english")
        }

        return listOf("german", "english", "japanese", "korean", "zh-hans", "zh-hant")
    }

    // Bei eindeutiger Sprache wird nur der passende Sprachkatalog durchsucht.
    if (languagePreferredCatalog != null) {
        return listOf(languagePreferredCatalog)
    }

    return when (detectedScript) {
        DetectedOcrScript.JAPANESE -> listOf("japanese")
        DetectedOcrScript.KOREAN -> listOf("korean")
        DetectedOcrScript.AMBIGUOUS_CJK -> listOf("japanese", "zh-hans", "zh-hant")
        DetectedOcrScript.LATIN -> listOf("german", "english")
    }
}

/**
 * Unterscheidet lesbaren lateinischen Kartentext von Paddle-Ausgaben, die
 * asiatische Schrift fälschlich als zufällige lateinische Zeichen darstellen.
 */
private fun looksLikeReadableWesternCardText(text: String): Boolean {
    val words = Regex("""[\p{L}]{3,}""")
        .findAll(text)
        .map { it.value.lowercase() }
        .toList()
    val latinLetters = text.count { char ->
        char.isLetter() && (
            char.code in 0x0041..0x024F ||
                char.code in 0x1E00..0x1EFF
            )
    }
    val vowelWords = words.count { word ->
        word.any { it in "aeiouyäöü" }
    }

    return latinLetters >= 28 &&
        words.size >= 5 &&
        vowelWords >= 4 &&
        vowelWords.toFloat() / words.size.toFloat() >= 0.55f
}

private fun scriptEvidence(text: String): ScriptEvidence {
    val latin = text.count { char ->
        val code = char.code
        char.isLetter() && (
            code in 0x0041..0x024F ||
                code in 0x1E00..0x1EFF
            )
    }

    val kana = text.count { char ->
        char.code in 0x3040..0x30FF ||
            char.code in 0x31F0..0x31FF ||
            char.code in 0xFF66..0xFF9D
    }

    val hangul = text.count { char ->
        char.code in 0xAC00..0xD7AF ||
            char.code in 0x1100..0x11FF ||
            char.code in 0x3130..0x318F ||
            char.code in 0xA960..0xA97F ||
            char.code in 0xD7B0..0xD7FF
    }

    val han = text.count { char ->
        char.code in 0x3400..0x4DBF ||
            char.code in 0x4E00..0x9FFF ||
            char.code in 0xF900..0xFAFF
    }

    return ScriptEvidence(
        latin = latin,
        kana = kana,
        hangul = hangul,
        han = han
    )
}

private fun detectOcrScript(text: String): DetectedOcrScript {
    val evidence = scriptEvidence(text)

    // Hangul ist ein starker Hinweis, aber ein einzelnes Fehlzeichen reicht nicht.
    if (
        evidence.hangul >= 2 ||
        (evidence.hangul == 1 && evidence.latin < 3 && evidence.han == 0)
    ) {
        return DetectedOcrScript.KOREAN
    }

    // Kana ist im Gegensatz zu Kanji eindeutig japanisch.
    if (
        evidence.kana >= 2 ||
        (evidence.kana == 1 && evidence.han >= 2 && evidence.latin < 3)
    ) {
        return DetectedOcrScript.JAPANESE
    }

    // Lateinischer Kartenname bzw. Setcode hat Vorrang vor einzelnen CJK-Artefakten.
    if (
        evidence.hangul == 0 &&
        evidence.kana == 0 &&
        evidence.han == 0
    ) {
        return DetectedOcrScript.LATIN
    }

    if (
        evidence.latin >= 2 &&
        evidence.hangul == 0 &&
        evidence.kana == 0 &&
        (
            evidence.han <= 1 ||
                evidence.latin >= evidence.han * 3
            )
    ) {
        return DetectedOcrScript.LATIN
    }

    if (evidence.han > 0) {
        // Kanji und Hanzi teilen sich große Teile des Zeichensatzes.
        // Ohne Kana oder weitere Sprachmerkmale ist eine automatische
        // Unterscheidung nicht belastbar – beide Sprachen werden durchsucht.
        return DetectedOcrScript.AMBIGUOUS_CJK
    }

    return if (evidence.hangul > 0) {
        DetectedOcrScript.KOREAN
    } else {
        DetectedOcrScript.LATIN
    }
}

@Composable
private fun OcrEngineSelector(
    selectedEngine: OcrEngine,
    onEngineSelected: (OcrEngine) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    var expanded by remember {
        mutableStateOf(false)
    }

    Box(
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedButton(
            onClick = {
                expanded = true
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (compact) selectedEngine.label.localized() else "Texterkennung: ${selectedEngine.label}".localized(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
            }
        ) {
            OcrEngine.values().forEach { engine ->
                DropdownMenuItem(
                    text = {
                        Text(engine.label)
                    },
                    onClick = {
                        onEngineSelected(engine)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun LanguageSelector(
    selectedLanguage: OcrLanguage,
    onLanguageSelected: (OcrLanguage) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    var expanded by remember {
        mutableStateOf(false)
    }

    Box(
        modifier = if (compact) modifier else modifier.fillMaxWidth()
    ) {
        OutlinedButton(
            onClick = {
                expanded = true
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (compact) selectedLanguage.label.localized() else "Kartensprache: ${selectedLanguage.label}".localized(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
            }
        ) {
            OcrLanguage.values().forEach { language ->
                DropdownMenuItem(
                    text = {
                        Text(language.label.localized())
                    },
                    onClick = {
                        onLanguageSelected(language)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun OcrEngineInfoDialog(
    selectedEngine: OcrEngine,
    onDismiss: () -> Unit
) {
    val isPaddleOcr = selectedEngine == OcrEngine.PADDLE_OCR
    val advantages = if (isPaddleOcr) {
        listOf(
            "Unterstützt japanische sowie vereinfachte und traditionelle chinesische Schrift.",
            "Lateinische Ergebnisse werden zusätzlich mit ML Kit geprüft.",
            "Bei unsicherer asiatischer Erkennung ergänzt ML Kit die Ergebnisse.",
            "Koreanisch bei Bedarf manuell auswählen.",
            "Bei schwachen Ergebnissen werden Kartenkopf und Nummer vergrößert."
        )
    } else {
        listOf(
            "Unterstützt lateinische, japanische, koreanische und chinesische Schrift.",
            "Sprache manuell auswählbar.",
            "Erkennt auch koreanische Karten."
        )
    }
    val disadvantages = if (isPaddleOcr) {
        listOf(
            "Kein Hangul: Koreanisch wird bei Bedarf mit ML Kit erkannt.",
            "Deutsch und Englisch lassen sich nicht immer sicher unterscheiden.",
            "Kleine, kontrastarme oder verdeckte Texte können die Erkennung erschweren."
        )
    } else {
        listOf(
            "Die automatische Erkennung mehrerer Schriftsysteme dauert länger.",
            "Deutsch und Englisch lassen sich nicht immer sicher unterscheiden.",
            "Bei Unsicherheit Sprache manuell wählen."
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Erkennungsmodell".localized()) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = selectedEngine.label.localized(),
                    style = MaterialTheme.typography.titleSmall
                )

                Text(
                    text = "Vorteile".localized(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                advantages.forEach { item ->
                    Text("•  ${item.localized()}", style = MaterialTheme.typography.bodySmall)
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Nachteile".localized(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error
                )
                disadvantages.forEach { item ->
                    Text("•  ${item.localized()}", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Schließen".localized())
            }
        }
    )
}

/**
 * Aktiviert die CJK-Modelle ergänzend, wenn PaddleOCR wahrscheinlich wichtige
 * asiatische Zeichen übersehen hat. Lateinische Ergebnisse werden vorher separat
 * mit ML-Kit-Latin geprüft und bei lesbarem westlichem Text nicht unnötig durch
 * drei asiatische Erkenner geschickt.
 */
private fun shouldRunAsianMlKitFallback(
    result: PaddleOcrRecognition,
    language: OcrLanguage,
    detectedWesternLanguageCode: String?
): Boolean {
    if (language == OcrLanguage.GERMAN || language == OcrLanguage.ENGLISH) {
        return false
    }

    val evidence = scriptEvidence(result.text)
    val usefulCharacters = result.text.count { char ->
        char.isLetterOrDigit() || isCjkCharacter(char)
    }
    val weakResult = result.lineCount < 7 ||
        usefulCharacters < 70 ||
        (result.averageConfidence != null && result.averageConfidence < 0.55f)

    return when (language) {
        OcrLanguage.JAPANESE ->
            weakResult || (evidence.kana == 0 && evidence.han == 0)

        OcrLanguage.KOREAN ->
            weakResult || evidence.hangul == 0

        OcrLanguage.CHINESE_SIMPLIFIED,
        OcrLanguage.CHINESE_TRADITIONAL ->
            weakResult || evidence.han == 0

        OcrLanguage.AUTO -> {
            // Eindeutig deutsches/englisches OCR-Ergebnis unverändert lassen.
            // Bei lateinisch aussehenden, nicht zuordenbaren Ergebnissen CJK
            // ergänzend prüfen. Han-only-Ergebnisse sind ohne Kana/Hangul
            // sprachlich mehrdeutig und bekommen ebenfalls einen zweiten Durchlauf.
            when (detectOcrScript(result.text)) {
                DetectedOcrScript.LATIN ->
                    detectedWesternLanguageCode != "de" &&
                        detectedWesternLanguageCode != "en" &&
                        !looksLikeReadableWesternCardText(result.text)

                DetectedOcrScript.AMBIGUOUS_CJK -> true
                DetectedOcrScript.JAPANESE,
                DetectedOcrScript.KOREAN -> weakResult
            }
        }

        OcrLanguage.GERMAN,
        OcrLanguage.ENGLISH -> false
    }
}

/**
 * Nutzt bei Bedarf die bereits eingebundenen ML-Kit-CJK-Modelle als zweite,
 * unabhängige Erkennungsquelle. Die Ergebnisse werden nicht gegeneinander
 * ausgetauscht: PaddleOCR-Text bleibt erhalten und ML-Kit ergänzt nur neue Zeilen.
 */
private suspend fun recognizeAsianMlKitFallback(
    context: Context,
    photoFile: File,
    language: OcrLanguage,
    paddleText: String
): String {
    val scripts = when (language) {
        OcrLanguage.JAPANESE -> listOf(OcrScript.JAPANESE)
        OcrLanguage.KOREAN -> listOf(OcrScript.KOREAN)
        OcrLanguage.CHINESE_SIMPLIFIED,
        OcrLanguage.CHINESE_TRADITIONAL -> listOf(OcrScript.CHINESE)
        OcrLanguage.AUTO -> when (detectOcrScript(paddleText)) {
            DetectedOcrScript.JAPANESE -> listOf(
                OcrScript.JAPANESE,
                OcrScript.CHINESE
            )
            DetectedOcrScript.KOREAN -> listOf(OcrScript.KOREAN)
            DetectedOcrScript.AMBIGUOUS_CJK -> listOf(
                OcrScript.JAPANESE,
                OcrScript.KOREAN,
                OcrScript.CHINESE
            )
            DetectedOcrScript.LATIN -> listOf(
                OcrScript.JAPANESE,
                OcrScript.KOREAN,
                OcrScript.CHINESE
            )
        }
        OcrLanguage.GERMAN,
        OcrLanguage.ENGLISH -> emptyList()
    }

    if (scripts.isEmpty()) return ""

    val image = InputImage.fromFilePath(context, Uri.fromFile(photoFile))
    val additionalTexts = mutableListOf<String>()

    for (script in scripts) {
        val recognizer = createTextRecognizer(script)
        try {
            val result = recognizer.processAwait(image)
            if (result.text.isNotBlank()) {
                additionalTexts += result.text
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            android.util.Log.w(
                "ScannerOCR",
                "ML-Kit-$script-Fallback ist fehlgeschlagen.",
                exception
            )
        } finally {
            recognizer.close()
        }
    }

    return additionalTexts.joinToString("\n")
}

/** Führt den auf lateinische Schrift ausgelegten ML-Kit-Erkenner aus. */
private suspend fun recognizeLatinMlKitFallback(
    context: Context,
    photoFile: File
): String {
    val image = InputImage.fromFilePath(context, Uri.fromFile(photoFile))
    val recognizer = createTextRecognizer(OcrScript.LATIN)
    return try {
        recognizer.processAwait(image).text
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        android.util.Log.w(
            "ScannerOCR",
            "ML-Kit-Latin-Zweitprüfung ist fehlgeschlagen; PaddleOCR bleibt erhalten.",
            exception
        )
        ""
    } finally {
        recognizer.close()
    }
}

private data class LatinOcrQuality(
    val score: Int,
    val letterCount: Int,
    val wordCount: Int,
    val plausibleWordCount: Int,
    val lineCount: Int
)

/**
 * Wählt anhand der Lesbarkeit die plausiblere lateinische Erkennung. ML Kit
 * erhält bei ähnlicher Qualität den Vorrang, weil es den lateinischen Schriftsatz
 * nutzt. Eine fehlende Kartennummer oder Setkennung wird anschließend gezielt
 * aus dem jeweils anderen OCR-Ergebnis ergänzt.
 */
private fun selectPreferredLatinOcrText(
    paddleText: String,
    mlKitText: String,
    paddleConfidence: Float?
): String {
    if (mlKitText.isBlank()) return paddleText
    if (paddleText.isBlank()) return mlKitText

    val paddleQuality = evaluateLatinOcrQuality(paddleText, paddleConfidence)
    val mlKitQuality = evaluateLatinOcrQuality(mlKitText, null)

    // Die Kartennummer wird nicht in die Textqualitätsentscheidung eingerechnet:
    // sie kann anschließend gezielt aus der jeweils anderen Erkennung ergänzt
    // werden. So gewinnt ein schlechter Text nicht nur deshalb, weil er zufällig
    // die Nummer erkannt hat.
    val selected = if (
        mlKitQuality.score >= paddleQuality.score - LATIN_MLKIT_PREFERENCE_MARGIN
    ) {
        mlKitText
    } else {
        paddleText
    }

    android.util.Log.d(
        "ScannerOCR",
        "Latin-Vergleich: Paddle=${paddleQuality.score} " +
            "(Zeichen=${paddleQuality.letterCount}, Wörter=${paddleQuality.wordCount}, " +
            "plausible Wörter=${paddleQuality.plausibleWordCount}, Zeilen=${paddleQuality.lineCount}), " +
            "ML-Kit=${mlKitQuality.score} " +
            "(Zeichen=${mlKitQuality.letterCount}, Wörter=${mlKitQuality.wordCount}, " +
            "plausible Wörter=${mlKitQuality.plausibleWordCount}, Zeilen=${mlKitQuality.lineCount}), " +
            "gewählt=${if (selected == mlKitText) "ML-Kit" else "PaddleOCR"}"
    )
    return selected
}

private fun evaluateLatinOcrQuality(
    text: String,
    confidence: Float?
): LatinOcrQuality {
    val words = Regex("""[\p{L}]{2,}""")
        .findAll(text)
        .map { it.value.lowercase() }
        .toList()
    val plausibleWords = words.count { word ->
        word.length >= 3 && word.any { it in "aeiouyäöü" }
    }
    val letterCount = text.count { char ->
        char.isLetter() && (
            char.code in 0x0041..0x024F ||
                char.code in 0x1E00..0x1EFF
            )
    }
    val lineCount = text.lineSequence().count { it.isNotBlank() }
    // Paddle-Konfidenz ist für lateinische Karten weniger aussagekräftig,
    // weil das hier primär für asiatische Schrift ausgelegte Rec-Modell läuft.
    val confidenceBonus = ((confidence ?: 0f).coerceIn(0f, 1f) * 4f).toInt()

    val score =
        plausibleWords * 8 +
            letterCount.coerceAtMost(180) / 2 +
            lineCount.coerceAtMost(14) * 3 +
            confidenceBonus

    return LatinOcrQuality(
        score = score,
        letterCount = letterCount,
        wordCount = words.size,
        plausibleWordCount = plausibleWords,
        lineCount = lineCount
    )
}

/** Ergänzt nur fehlende Karten-ID-/Setcode-Zeilen aus dem zweiten OCR-Ergebnis. */
private fun appendMissingCardIdentifierLines(
    primaryText: String,
    secondaryText: String
): String {
    if (primaryText.isBlank()) return secondaryText
    if (secondaryText.isBlank()) return primaryText

    val numberPattern = Regex(
        """(?i)(?<![A-Z0-9])\d{1,4}\s*/\s*(?:\d{1,4}|[A-Z]{1,6}(?:[- ][A-Z]{1,6})?)(?:SAR|CSR|SSR|SIR|CHR|ACE|RRR|AR|UR|HR|SR|RR|PR|R|U|C)?(?![A-Z0-9])"""
    )
    val setPattern = Regex("""(?i)(?<![A-Z0-9])[A-Z]{2}\d{1,3}[A-Z]?(?![A-Z0-9])""")
    val needsNumber = !numberPattern.containsMatchIn(primaryText)
    val needsSetCode = !setPattern.containsMatchIn(primaryText)
    if (!needsNumber && !needsSetCode) return primaryText

    val supplementalLines = secondaryText.lineSequence()
        .map { it.trim() }
        .filter { line ->
            line.isNotBlank() &&
                ((needsNumber && numberPattern.containsMatchIn(line)) ||
                    (needsSetCode && setPattern.containsMatchIn(line)))
        }
        .toList()

    if (supplementalLines.isEmpty()) return primaryText
    return (primaryText.lineSequence().toList() + supplementalLines)
        .distinctBy { line ->
            line.lowercase().filter { it.isLetterOrDigit() }
        }
        .joinToString("\n")
}

/** Erkennt DE/EN nur bei ausreichend Text und klarer ML-Kit-Konfidenz. */
private suspend fun identifyLanguageCode(text: String): String? {
    val latinLetters = text.count { char ->
        char.isLetter() && (
            char.code in 0x0041..0x024F ||
                char.code in 0x1E00..0x1EFF
            )
    }
    val wordCount = Regex("""[\p{L}]{2,}""").findAll(text).count()
    if (latinLetters < 24 || wordCount < 4) return null

    val identifier = LanguageIdentification.getClient()
    return try {
        val candidates = identifier.identifyPossibleLanguages(text).awaitTaskResult()
        val best = candidates.maxByOrNull { it.confidence } ?: return null
        val secondBestConfidence = candidates
            .filter { it.languageTag != best.languageTag }
            .maxOfOrNull { it.confidence }
            ?: 0f

        if (
            best.languageTag in setOf("de", "en") &&
            best.confidence >= MIN_WESTERN_LANGUAGE_CONFIDENCE &&
            best.confidence - secondBestConfidence >= MIN_WESTERN_LANGUAGE_MARGIN
        ) {
            best.languageTag
        } else {
            null
        }
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        android.util.Log.w("ScannerOCR", "DE/EN-Spracherkennung war nicht eindeutig.", exception)
        null
    } finally {
        identifier.close()
    }
}

private const val LATIN_MLKIT_PREFERENCE_MARGIN = 18
private const val MIN_WESTERN_LANGUAGE_CONFIDENCE = 0.55f
private const val MIN_WESTERN_LANGUAGE_MARGIN = 0.12f

/** Wartet coroutine-freundlich auf einen Google-ML-Kit-Task. */
private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTaskResult(): T =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result ->
            if (continuation.isActive) continuation.resume(result)
        }
        addOnFailureListener { exception ->
            if (continuation.isActive) continuation.resumeWithException(exception)
        }
    }

/** Wartet coroutine-freundlich auf den ML-Kit-OCR-Task. */
private suspend fun TextRecognizer.processAwait(
    image: InputImage
): com.google.mlkit.vision.text.Text = process(image).awaitTaskResult()

/** Fügt zusätzliche OCR-Zeilen an, ohne identische Paddle-/ML-Kit-Zeilen zu duplizieren. */
private fun mergeRecognizedOcrText(
    primaryText: String,
    additionalText: String
): String {
    val lines = mutableListOf<String>()
    val seen = mutableSetOf<String>()

    sequenceOf(primaryText, additionalText)
        .flatMap { it.lineSequence() }
        .map(String::trim)
        .filter(String::isNotBlank)
        .forEach { line ->
            val key = line
                .lowercase()
                .filter { it.isLetterOrDigit() || isCjkCharacter(it) }
            if (key.isNotBlank() && seen.add(key)) {
                lines += line
            }
        }

    return lines.joinToString("\n")
}

private fun isCjkCharacter(char: Char): Boolean {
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

// Erstellt das passende ML-Kit-Texterkennungsmodell.
private fun createTextRecognizer(
    script: OcrScript
): TextRecognizer {
    return when (script) {
        OcrScript.LATIN ->
            TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS
            )

        OcrScript.JAPANESE ->
            TextRecognition.getClient(
                JapaneseTextRecognizerOptions.Builder().build()
            )

        OcrScript.KOREAN ->
            TextRecognition.getClient(
                KoreanTextRecognizerOptions.Builder().build()
            )

        OcrScript.CHINESE ->
            TextRecognition.getClient(
                ChineseTextRecognizerOptions.Builder().build()
            )
    }
}

private fun OcrLanguage.toScript(): OcrScript {
    return when (this) {
        OcrLanguage.AUTO,
        OcrLanguage.GERMAN,
        OcrLanguage.ENGLISH -> OcrScript.LATIN

        OcrLanguage.JAPANESE -> OcrScript.JAPANESE
        OcrLanguage.KOREAN -> OcrScript.KOREAN

        OcrLanguage.CHINESE_SIMPLIFIED,
        OcrLanguage.CHINESE_TRADITIONAL -> OcrScript.CHINESE
    }
}

// Führt die Texterkennung mit allen vier Schriftsystemen aus.
// Das Ergebnis mit den meisten passenden Schriftzeichen wird ausgewählt.
private fun recognizeAutomatically(
    inputImage: InputImage,
    onSuccess: (OcrRecognitionResult) -> Unit,
    onFailure: (String) -> Unit
) {
    val scripts = listOf(
        OcrScript.LATIN,
        OcrScript.JAPANESE,
        OcrScript.KOREAN,
        OcrScript.CHINESE
    )

    val candidates = mutableListOf<OcrCandidate>()
    var completedCount = 0
    var firstError: String? = null

    scripts.forEach { script ->
        val recognizer = createTextRecognizer(script)

        recognizer.process(inputImage)
            .addOnSuccessListener { result ->
                if (result.text.isNotBlank()) {
                    candidates.add(
                        OcrCandidate(
                            script = script,
                            text = result.text
                        )
                    )
                }
            }
            .addOnFailureListener { exception ->
                if (firstError == null) {
                    firstError = exception.localizedMessage
                }
            }
            .addOnCompleteListener {
                recognizer.close()
                completedCount++

                if (completedCount == scripts.size) {
                    val bestCandidate = candidates.maxByOrNull { candidate ->
                        scriptScore(candidate.text, candidate.script)
                    }

                    if (bestCandidate == null) {
                        onFailure(
                            firstError
                                ?: "Es konnte kein Text erkannt werden."
                        )
                        return@addOnCompleteListener
                    }

                    val normalization =
                        normalizeLikelyCardNumberErrors(
                            bestCandidate.text
                        )

                    detectLanguageLabel(
                        script = detectOcrScript(normalization.text),
                        text = normalization.text
                    ) { languageLabel ->
                        onSuccess(
                            OcrRecognitionResult(
                                text = normalization.text,
                                languageLabel = languageLabel,
                                wasCorrected = normalization.wasCorrected
                            )
                        )
                    }
                }
            }
    }
}

// Bewertet die Zeichenverteilung statt die Länge des Modell-Outputs.
// Ein falsches einzelnes Han-Zeichen macht eine lateinische Karte dadurch nicht chinesisch.
private fun scriptScore(
    text: String,
    script: OcrScript
): Int {
    val evidence = scriptEvidence(text)

    return when (script) {
        OcrScript.LATIN ->
            evidence.latin * 4 - evidence.kana * 8 - evidence.hangul * 8 -
                (evidence.han - evidence.latin).coerceAtLeast(0) * 2

        OcrScript.JAPANESE -> evidence.kana * 8 + evidence.han * 2

        OcrScript.KOREAN -> evidence.hangul * 10

        OcrScript.CHINESE -> evidence.han
    }
}

// Erkennt das Schriftsystem des OCR-Textes. Kanji/Han allein unterscheiden Japanisch
// und Chinesisch nicht zuverlässig; in diesem Fall werden mehrere Kataloge durchsucht.
private fun detectLanguageLabel(
    script: DetectedOcrScript,
    text: String,
    preDetectedLanguageCode: String? = null,
    allowUnverifiedLatinIdentification: Boolean = true,
    onResult: (String) -> Unit
) {
    when (script) {
        DetectedOcrScript.JAPANESE ->
            onResult("Japanisch (automatisch erkannt)")

        DetectedOcrScript.KOREAN ->
            onResult("Koreanisch (automatisch erkannt)")

        DetectedOcrScript.AMBIGUOUS_CJK ->
            onResult("Japanisch / Chinesisch nicht eindeutig – mehrere Kataloge werden durchsucht")

        DetectedOcrScript.LATIN -> {
            if (preDetectedLanguageCode != null) {
                val label = when (preDetectedLanguageCode) {
                    "de" -> "Deutsch (automatisch erkannt)"
                    "en" -> "Englisch (automatisch erkannt)"
                    "ja" -> "Japanisch (automatisch erkannt)"
                    "ko" -> "Koreanisch (automatisch erkannt)"
                    "zh-Hans" -> "Chinesisch – vereinfacht (automatisch erkannt)"
                    "zh-Hant" -> "Chinesisch – traditionell (automatisch erkannt)"
                    else -> "Lateinische Schrift – Deutsch/Englisch nicht eindeutig"
                }
                onResult(label)
            } else if (!allowUnverifiedLatinIdentification) {
                // Der Paddle-Pfad hat Deutsch/Englisch bereits mit einer
                // Konfidenz- und Abstandsschwelle geprüft. Ein zweiter, weniger
                // strenger identifyLanguage()-Aufruf würde diese Entscheidung
                // wieder aufheben und bei unklarem Text den falschen Katalog
                // erzwingen. In diesem Fall bleibt die Sprache bewusst offen.
                onResult("Lateinische Schrift – Deutsch/Englisch nicht eindeutig")
            } else {
                val languageIdentifier = LanguageIdentification.getClient()
                languageIdentifier.identifyLanguage(text)
                    .addOnSuccessListener { languageCode ->
                        val label = when (languageCode) {
                            "de" -> "Deutsch (automatisch erkannt)"
                            "en" -> "Englisch (automatisch erkannt)"
                            "ja" -> "Japanisch (automatisch erkannt)"
                            "ko" -> "Koreanisch (automatisch erkannt)"
                            "zh-Hans" -> "Chinesisch – vereinfacht (automatisch erkannt)"
                            "zh-Hant" -> "Chinesisch – traditionell (automatisch erkannt)"
                            else -> "Lateinische Schrift – Deutsch/Englisch nicht eindeutig"
                        }
                        onResult(label)
                    }
                    .addOnFailureListener {
                        onResult("Lateinische Schrift – Deutsch/Englisch nicht eindeutig")
                    }
                    .addOnCompleteListener {
                        languageIdentifier.close()
                    }
            }
        }
    }
}

// Korrigiert O/o nur in klar zahlenähnlichen Textgruppen.
private fun normalizeLikelyCardNumberErrors(
    text: String
): OcrTextNormalization {
    val numberLikeToken = Regex(
        """(?<![A-Za-z0-9])[Oo0-9]{2,8}(?![A-Za-z0-9])"""
    )

    val correctedText = numberLikeToken.replace(text) { match ->
        val token = match.value

        val containsDigit = token.any {
            it.isDigit()
        }

        val containsLetterO = token.any {
            it == 'O' || it == 'o'
        }

        if (containsDigit && containsLetterO) {
            token
                .replace('O', '0')
                .replace('o', '0')
        } else {
            token
        }
    }

    return OcrTextNormalization(
        text = correctedText,
        wasCorrected = correctedText != text
    )
}
