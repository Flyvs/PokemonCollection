package de.example.pokemoncollection.ui.scanner

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.example.pokemoncollection.ui.common.InfoIconButton

@Composable
fun OcrEngineInfoCard(
    isPaddleOcr: Boolean,
    modifier: Modifier = Modifier
) {
    val engineName = if (isPaddleOcr) "PaddleOCR" else "ML Kit"
    val advantages = if (isPaddleOcr) {
        listOf(
            "Erkennt die unterstützten Schriftsysteme automatisch.",
            "Keine manuelle Auswahl der Kartensprache erforderlich.",
            "In bisherigen Kartentests zeigte das Modell gute Erkennungsergebnisse."
        )
    } else {
        listOf(
            "Unterstützt lateinische, japanische, koreanische und chinesische Schrift.",
            "Die Sprache kann bei Bedarf manuell ausgewählt werden.",
            "Auch bei Koreanisch kann die Texterkennung eingesetzt werden."
        )
    }
    val disadvantages = if (isPaddleOcr) {
        listOf(
            "Das aktuell verwendete Modell unterstützt kein Koreanisch.",
            "Deutsch und Englisch werden nicht direkt durch PaddleOCR unterschieden; die zusätzliche Spracherkennung kann uneindeutig sein.",
            "Die Erkennungsqualität hängt von Bildqualität, Ausrichtung und Lesbarkeit der Karte ab."
        )
    } else {
        listOf(
            "Bei automatischer Erkennung werden mehrere Schriftsysteme geprüft. Das benötigt zusätzliche Rechenleistung und kann länger dauern.",
            "Die automatische Unterscheidung zwischen Deutsch und Englisch ist nicht immer eindeutig.",
            "Eine manuelle Sprachauswahl kann bei uneindeutigen Ergebnissen helfen."
        )
    }
    val description = buildString {
        appendLine("Vorteile")
        advantages.forEach { appendLine("• $it") }
        appendLine()
        appendLine("Nachteile")
        disadvantages.forEach { appendLine("• $it") }
    }.trim()

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Erkennungsmodell: $engineName",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        InfoIconButton(
            title = "$engineName – Informationen",
            description = description
        )
    }
}
