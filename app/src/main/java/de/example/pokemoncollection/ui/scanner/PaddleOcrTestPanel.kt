package de.example.pokemoncollection.ui.scanner

import de.example.pokemoncollection.localized

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import de.example.pokemoncollection.ui.common.AppButton
import de.example.pokemoncollection.ui.common.InfoIconButton
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Separater PaddleOCR-Test auf demselben Foto, das bereits mit ML Kit erkannt
 * werden kann. So lassen sich beide Engines direkt miteinander vergleichen.
 */
@Composable
fun PaddleOcrTestPanel(photoFile: File) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val service = remember(context) {
        PaddleOcrService(context.applicationContext)
    }

    var isRecognizing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<PaddleOcrRecognition?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Gibt die ONNX-Sessions frei, sobald dieser Foto-Testbereich geschlossen wird.
    LaunchedEffect(service) {
        try {
            awaitCancellation()
        } finally {
            withContext(NonCancellable) {
                service.release()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Text(
                text = "PaddleOCR-Vergleich".localized(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge
            )
            InfoIconButton(
                title = "PaddleOCR-Vergleich".localized(),
                description = "Das gleiche Foto wird zusätzlich mit PaddleOCR verarbeitet. Das Modell erkennt lateinische, japanische und chinesische Zeichen, aber keine koreanischen Hangul-Zeichen.".localized()
            )
        }

        AppButton(
            onClick = {
                if (isRecognizing) return@AppButton

                isRecognizing = true
                errorMessage = null
                result = null

                coroutineScope.launch {
                    try {
                        result = service.recognize(photoFile)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        errorMessage = exception.message
                            ?: exception.localizedMessage
                            ?: "Die PaddleOCR-Erkennung ist fehlgeschlagen."
                    } finally {
                        isRecognizing = false
                    }
                }
            },
            enabled = !isRecognizing,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                when {
                    isRecognizing -> "PaddleOCR läuft ...".localized()
                    result != null || errorMessage != null -> "PaddleOCR erneut testen".localized()
                    else -> "Mit PaddleOCR erkennen".localized()
                }
            )
        }

        if (isRecognizing) {
            CircularProgressIndicator()
            Text("PaddleOCR-Modell wird geladen bzw. das Bild wird erkannt ...".localized())
        }

        errorMessage?.let { message ->
            Text(
                text = message.localized(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        result?.let { recognition ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "PaddleOCR-Ergebnis".localized(),
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        text = recognition.text.ifBlank { "Es wurde kein Text erkannt.".localized() },
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Text(
                        text = "Foto: ${recognition.imageWidth} × ${recognition.imageHeight} Pixel".localized(),
                        style = MaterialTheme.typography.bodySmall
                    )

                    Text(
                        text = "Erkannte Textzeilen: ${recognition.lineCount}".localized(),
                        style = MaterialTheme.typography.bodySmall
                    )

                    Text(
                        text = "Erkennungszeit: ${recognition.totalTimeMs} ms".localized(),
                        style = MaterialTheme.typography.bodySmall
                    )

                    if (recognition.modelLoadTimeMs > 0L) {
                        Text(
                            text = "Modell-Ladezeit beim ersten Start: ${recognition.modelLoadTimeMs} ms".localized(),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    recognition.averageConfidence?.let { confidence ->
                        Text(
                            text = "Durchschnittliche Erkennungssicherheit: ${(confidence * 100).roundToInt()} %".localized(),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
