package de.example.pokemoncollection.ui.carddetail

import de.example.pokemoncollection.localized

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import de.example.pokemoncollection.ui.common.OutlinedIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import de.example.pokemoncollection.AppCurrency
import de.example.pokemoncollection.AppCurrencyState
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.price.CardPriceEntity
import kotlinx.coroutines.withTimeoutOrNull
import java.text.NumberFormat
import java.util.Locale
import androidx.compose.material3.OutlinedButton
import de.example.pokemoncollection.ui.common.AppButton
import de.example.pokemoncollection.ui.common.InfoIconButton

/** Gemeinsamer Seitenrahmen für jede Karten-Detailansicht der App. */
@Composable
fun CardDetailPage(
    title: String,
    onBack: () -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Zurück".localized()
                )
            }

            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(contentModifier)
                .padding(horizontal = 16.dp, vertical = 0.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** Einheitliche Kartenbühne; der Kartenname steht bereits in der fixierten Kopfzeile. */
@Composable
fun CardDetailHero(
    imageContent: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .aspectRatio(0.72f),
            contentAlignment = Alignment.Center,
            content = imageContent
        )
    }
}

/** Ein normaler Tap ändert um 1; beim Gedrückthalten wird wiederholt um 10 geändert. */
@Composable
fun QuantityStepButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onStep: (Int) -> Unit
) {
    val latestOnStep by rememberUpdatedState(onStep)
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
                if (!enabled) disabled()
                onClick(label = contentDescription) {
                    if (enabled) latestOnStep(1)
                    enabled
                }
            }
            .pointerInput(enabled) {
                if (enabled) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val releasedBeforeLongPress = withTimeoutOrNull(
                            viewConfiguration.longPressTimeoutMillis
                        ) {
                            waitForUpOrCancellation()
                        }

                        if (releasedBeforeLongPress != null) {
                            latestOnStep(1)
                        } else if (currentEvent.changes.any { it.pressed }) {
                            latestOnStep(10)
                            while (true) {
                                val event = withTimeoutOrNull(120L) {
                                    awaitPointerEvent()
                                }
                                if (event != null && event.changes.none { it.pressed }) {
                                    break
                                }
                                if (event == null) {
                                    latestOnStep(10)
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            }
        )
    }
}

/** Einheitlicher Abschnittscontainer für Bestandsaktionen und scannerbezogene Aktionen. */
@Composable
fun CardDetailSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    contentPadding: Dp = 12.dp,
    trailingText: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                trailingText?.takeIf { it.isNotBlank() }?.let { value ->
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}

/** Kartendaten werden in allen Aufrufkontexten identisch und zunächst eingeklappt dargestellt. */
@Composable
fun CardDetailInfoCard(
    contentKey: Any?,
    rows: List<Pair<String, String>>,
    title: String = "Kartendetails"
) {
    var expanded by remember(contentKey) { mutableStateOf(false) }

    Card(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title.localized(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Details einklappen".localized() else "Details ausklappen".localized()
                )
            }

            if (expanded) {
                rows.forEach { (label, value) ->
                    CardDetailInfoRow(label = label.localized(), value = value)
                }
            }
        }
    }
}

@Composable
fun CardDetailInfoRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

/** Einheitliche Preisbox inklusive Preisstand, Quell-Sprache und Lade-/Leerzustand. */
@Composable
fun CardDetailPriceSection(
    currentPrice: CardPriceEntity?,
    manualPrice: Double? = null,
    isExcludedFromValuation: Boolean = false,
    showApiPriceAvailableNotice: Boolean = false,
    isLoading: Boolean,
    onManualPriceChanged: (Double?) -> Unit = {},
    onIncludeInValuationChanged: (Boolean) -> Unit = {},
    onDismissApiPriceNotice: () -> Unit = {}
) {
    var showManualPriceDialog by rememberSaveable { mutableStateOf(false) }
    var manualPriceInput by rememberSaveable(manualPrice, AppCurrencyState.current, AppCurrencyState.usdPerEur) {
        mutableStateOf(manualPrice?.let(AppCurrencyState::formatInput).orEmpty())
    }
    var manualPriceError by rememberSaveable { mutableStateOf<String?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Kartenpreis".localized(),
                style = MaterialTheme.typography.titleMedium
            )

            when {
                manualPrice != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = formatCardDetailPrice(manualPrice),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                            Text(
                                text = "Manuell · gültig für die Bewertung".localized(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = "Original-Preis".localized(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = currentPrice?.let { formatCardDetailPrice(it.price) }
                                    ?: "Nicht verfügbar".localized(),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            currentPrice?.let { apiPrice ->
                                Text(
                                    text = "Preisstand: ${apiPrice.priceDay}".localized(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    textAlign = TextAlign.End
                                )
                            }
                        }
                    }
                }

                currentPrice != null -> {
                    Text(
                        text = formatCardDetailPrice(currentPrice.price),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Preisstand: ${currentPrice.priceDay}".localized(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                isLoading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Text("Preis wird geladen …".localized())
                    }
                }

                else -> {
                    Text(
                        text = "Keine Preisdaten für diese Variante.".localized(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = {
                    manualPriceInput = manualPrice?.let(AppCurrencyState::formatInput).orEmpty()
                    manualPriceError = null
                    showManualPriceDialog = true
                }) {
                    Text(if (manualPrice == null) "Manuellen Preis festlegen".localized() else "Manuellen Preis ändern".localized())
                }

                if (manualPrice != null) {
                    OutlinedButton(onClick = { onManualPriceChanged(null) }) {
                        Text("Entfernen".localized())
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "In Preisübersicht einbeziehen".localized(),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Switch(
                    checked = !isExcludedFromValuation,
                    onCheckedChange = onIncludeInValuationChanged
                )
            }
        }
    }

    if (showManualPriceDialog) {
        AlertDialog(
            onDismissRequest = { showManualPriceDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Manuellen Preis festlegen".localized(), modifier = Modifier.weight(1f))
                    InfoIconButton(
                        title = "Manueller Preis".localized(),
                        description = "Der manuelle Preis ersetzt den Original-Preis für die Sammlungsbewertung, bis du ihn entfernst.".localized()
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualPriceInput,
                        onValueChange = { value ->
                            manualPriceInput = value.filter { it.isDigit() || it == ',' || it == '.' }
                            manualPriceError = null
                        },
                        label = {
                            Text(
                                if (AppCurrencyState.current == AppCurrency.USD) {
                                    "Preis in US-Dollar".localized()
                                } else {
                                    "Preis in Euro".localized()
                                }
                            )
                        },
                        suffix = { Text(if (AppCurrencyState.current == AppCurrency.USD) "$" else "€") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = manualPriceError != null
                    )
                    manualPriceError?.let { error ->
                        Text(
                            text = error.localized(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = {
                    val parsed = manualPriceInput.trim()
                        .replace(',', '.')
                        .toDoubleOrNull()
                    val priceInEur = parsed?.let(AppCurrencyState::toEur)
                    if (parsed == null || !parsed.isFinite() || parsed < 0.0 || priceInEur == null || !priceInEur.isFinite()) {
                        manualPriceError = "Gib einen gültigen Preis ein.".localized()
                    } else {
                        onManualPriceChanged(priceInEur)
                        showManualPriceDialog = false
                    }
                }) {
                    Text("Speichern".localized())
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showManualPriceDialog = false }) {
                    Text("Abbrechen".localized())
                }
            }
        )
    }

    if (showApiPriceAvailableNotice && manualPrice != null && !isLoading) {
        AlertDialog(
            onDismissRequest = onDismissApiPriceNotice,
            title = { Text("Neuer Original-Preis verfügbar".localized()) },
            text = {
                Text(
                    (currentPrice?.let {
                        "Für diese Karte wurde erstmals ein Cardmarket-Preis gefunden: " +
                                formatCardDetailPrice(it.price) + "."
                    } ?: "Für diese Karte wurde erstmals ein Cardmarket-Preis gefunden.").localized()
                )
            },
            confirmButton = {
                OutlinedButton(onClick = onDismissApiPriceNotice) {
                    Text("OK".localized())
                }
            }
        )
    }
}

@Composable
fun CardDetailVariantsHeading(count: Int) {
    Text(
        text = "Druckvarianten ($count)".localized(),
        style = MaterialTheme.typography.titleMedium
    )
}

/** Einheitliche Variante mit identischer Bildgröße, Auswahlhervorhebung und Detailzeilen. */
@Composable
fun CardDetailVariantRow(
    title: String,
    details: List<String>,
    selected: Boolean,
    enabled: Boolean = true,
    selectedLabel: String = "Ausgewählt",
    image: @Composable (Modifier) -> Unit,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            image(
                Modifier
                    .size(width = 64.dp, height = 88.dp)
                    .clip(MaterialTheme.shapes.small)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                details.filter(String::isNotBlank).forEach { detail ->
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (selected) {
                Text(
                    text = selectedLabel.localized(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun CardDetailVariantImage(
    url: String?,
    contentDescription: String,
    modifier: Modifier,
    fallbackText: String = "Kein Bild"
) {
    CardDetailAssetImage(
        url = url,
        contentDescription = contentDescription,
        modifier = modifier,
        fallbackText = fallbackText
    )
}

@Composable
fun CardDetailAssetImage(
    url: String?,
    contentDescription: String,
    modifier: Modifier,
    fallbackText: String
) {
    if (url.isNullOrBlank()) {
        CardDetailImagePlaceholder(modifier = modifier, label = fallbackText)
    } else {
        SubcomposeAsyncImage(
            model = url,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit,
            loading = {
                CardDetailImagePlaceholder(
                    modifier = Modifier.fillMaxSize(),
                    label = "…".localized()
                )
            },
            error = {
                CardDetailImagePlaceholder(
                    modifier = Modifier.fillMaxSize(),
                    label = fallbackText
                )
            }
        )
    }
}

@Composable
fun CardDetailImagePlaceholder(
    modifier: Modifier,
    label: String
) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.localized(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatCardDetailPrice(value: Double): String = AppCurrencyState.format(value)

fun cardPriceSourceLanguage(sourceCatalog: String): String? {
    if (sourceCatalog.isBlank()) return null
    val languageName = when (sourceCatalog.lowercase(Locale.ROOT)) {
        "de", "german", "deutsch" -> "Deutsch"
        "en", "english", "englisch" -> "Englisch"
        "ja", "ja-hrkt", "japanese", "japanisch" -> "Japanisch"
        "ko", "korean", "koreanisch" -> "Koreanisch"
        "zh-hans" -> "Chinesisch (vereinfacht)"
        "zh-hant" -> "Chinesisch (traditionell)"
        "fr", "french", "französisch" -> "Französisch"
        "it", "italian", "italienisch" -> "Italienisch"
        "es", "spanish", "spanisch" -> "Spanisch"
        "pt", "portuguese", "portugiesisch" -> "Portugiesisch"
        "nl", "dutch", "niederländisch" -> "Niederländisch"
        "ru", "russian", "russisch" -> "Russisch"
        "pl", "polish", "polnisch" -> "Polnisch"
        "id", "indonesian", "indonesisch" -> "Indonesisch"
        "th", "thai", "thailändisch" -> "Thailändisch"
        else -> CardCorpusCatalog.values().firstOrNull { catalog ->
            catalog.id.equals(sourceCatalog, ignoreCase = true)
        }?.displayName ?: sourceCatalog.replace('-', ' ')
            .split(' ')
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }
    return languageName.localized()
}
