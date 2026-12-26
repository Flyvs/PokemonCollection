package de.example.pokemoncollection.ui.scanner

import de.example.pokemoncollection.localized
import de.example.pokemoncollection.localizedDisplayName

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import de.example.pokemoncollection.ui.common.AppButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.example.pokemoncollection.data.price.CardPriceEntity
import de.example.pokemoncollection.data.price.CardPriceSettingsEntity
import de.example.pokemoncollection.ui.carddetail.CardDetailAssetImage
import de.example.pokemoncollection.ui.carddetail.CardDetailHero
import de.example.pokemoncollection.ui.carddetail.CardDetailInfoCard
import de.example.pokemoncollection.ui.carddetail.CardDetailPage
import de.example.pokemoncollection.ui.carddetail.CardDetailPriceSection
import de.example.pokemoncollection.ui.carddetail.CardDetailSectionCard
import de.example.pokemoncollection.ui.carddetail.CardDetailVariantImage
import de.example.pokemoncollection.ui.carddetail.CardDetailVariantRow
import de.example.pokemoncollection.ui.carddetail.CardDetailVariantsHeading
import de.example.pokemoncollection.ui.carddetail.QuantityStepButton
import de.example.pokemoncollection.ui.carddetail.cardPriceSourceLanguage
import de.example.pokemoncollection.ui.sets.HoloCard
import java.util.Locale

@Composable
fun ScannerQueueDetailScreen(
    item: ScannerQueueItem,
    queuedQuantity: Int,
    collectionQuantity: Int,
    maxAddQuantity: Int,
    currentPrice: CardPriceEntity? = null,
    priceSettings: CardPriceSettingsEntity? = null,
    isPriceLoading: Boolean = false,
    onManualPriceChanged: (Double?) -> Unit = {},
    onIncludeInValuationChanged: (Boolean) -> Unit = {},
    onDismissApiPriceNotice: () -> Unit = {},
    onBack: () -> Unit,
    onVariantSelected: (String) -> Unit,
    onAddToQueue: (Int) -> Unit,
    enabled: Boolean = true
) {
    val entry = item.entry
    val listState = rememberLazyListState()

    var quantityToAdd by remember(item.queueId) {
        mutableIntStateOf(if (maxAddQuantity > 0) 1 else 0)
    }

    LaunchedEffect(maxAddQuantity) {
        quantityToAdd = when {
            maxAddQuantity <= 0 -> 0
            quantityToAdd <= 0 -> 1
            else -> quantityToAdd.coerceAtMost(maxAddQuantity)
        }
    }

    val imageUrl = entry.imageId?.let { imageId ->
        "https://img.cardcorpus.com/s1/480/$imageId.avif"
    }

    CardDetailPage(
        title = localizedDisplayName(entry.cardName, entry.englishName),
        onBack = onBack,
        listState = listState
    ) {
        this.item {
            CardDetailHero {
                HoloCard(
                    modifier = Modifier.fillMaxSize(),
                    rarity = entry.rarity,
                    finish = entry.finish,
                    enableTilt = false
                ) {
                    CardDetailAssetImage(
                        url = imageUrl,
                        contentDescription = entry.cardName,
                        modifier = Modifier.fillMaxSize(),
                        fallbackText = "Kein Kartenbild vorhanden"
                    )
                }
            }
        }

        this.item {
            CardDetailPriceSection(
                currentPrice = currentPrice,
                manualPrice = priceSettings?.manualPrice,
                isExcludedFromValuation = priceSettings?.excludedFromValuation == true,
                showApiPriceAvailableNotice = priceSettings?.firstApiPriceNoticePending == true,
                isLoading = isPriceLoading,
                onManualPriceChanged = onManualPriceChanged,
                onIncludeInValuationChanged = onIncludeInValuationChanged,
                onDismissApiPriceNotice = onDismissApiPriceNotice
            )
        }

        this.item {
            CardDetailSectionCard(
                title = "Warteschlange".localized(),
                contentPadding = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppButton(
                        onClick = { onAddToQueue(quantityToAdd) },
                        enabled = enabled && quantityToAdd > 0 && maxAddQuantity > 0,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "Hinzufügen".localized(),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QuantityStepButton(
                                icon = Icons.Default.Remove,
                                contentDescription = "Hinzuzufügende Menge verringern".localized(),
                                enabled = enabled && quantityToAdd > 1
                            ) { step ->
                                quantityToAdd = (quantityToAdd - step).coerceAtLeast(1)
                            }
                            Text(
                                text = quantityToAdd.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            QuantityStepButton(
                                icon = Icons.Default.Add,
                                contentDescription = "Hinzuzufügende Menge erhöhen".localized(),
                                enabled = enabled && quantityToAdd < maxAddQuantity
                            ) { step ->
                                quantityToAdd = (quantityToAdd + step)
                                    .coerceAtMost(maxAddQuantity)
                            }
                        }
                    }
                }

                Text(
                    text = when {
                        maxAddQuantity <= 0 -> "Warteschlange voll.".localized()
                        maxAddQuantity == 1 -> "Noch 1 Platz frei.".localized()
                        else -> "Noch $maxAddQuantity Plätze frei.".localized()
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        this.item {
            CardDetailInfoCard(
                contentKey = item.queueId,
                rows = buildList {
                    add("Set" to entry.setName)
                    add("Kartensprache".localized() to entry.language.localized())
                    add(
                        "Preisquelle".localized() to when {
                            isPriceLoading -> "Wird geladen …".localized()
                            currentPrice != null -> {
                                cardPriceSourceLanguage(currentPrice.sourceCatalog)
                                    ?.let { "$it (Cardmarket)".localized() }
                                    ?: "Unbekannt (Cardmarket)".localized()
                            }
                            else -> "Nicht verfügbar".localized()
                        }
                    )
                    add("Kartennummer".localized() to (entry.cardNumber ?: "Unbekannt".localized()))
                    add("Seltenheit".localized() to (entry.rarity ?: "Unbekannt".localized()))
                    add(
                        "In der Warteschlange".localized() to if (queuedQuantity == 1) {
                            "1 Exemplar".localized()
                        } else {
                            "$queuedQuantity Exemplare".localized()
                        }
                    )
                    add(
                        "In deiner Sammlung".localized() to if (collectionQuantity == 1) {
                            "1 Exemplar".localized()
                        } else {
                            "$collectionQuantity Exemplare".localized()
                        }
                    )
                }
            )
        }

        this.item {
            CardDetailVariantsHeading(item.variants.size)
        }

        items(
            items = item.variants,
            key = { it.id }
        ) { variant ->
            CardDetailVariantRow(
                title = formatScannerVariant(variant.name),
                details = listOfNotNull(
                    variant.finish?.let(::formatScannerVariant),
                    variant.edition?.let { "Edition: ${formatScannerVariant(it)}" },
                    variant.stamp?.let { "Stempel: ${formatScannerVariant(it)}".localized() }
                ),
                selected = variant.id == entry.variantId,
                enabled = enabled,
                image = { imageModifier ->
                    val variantImageUrl = variant.imageId?.let {
                        "https://img.cardcorpus.com/s1/240/$it.avif"
                    }
                    CardDetailVariantImage(
                        url = variantImageUrl,
                        contentDescription = variant.name,
                        modifier = imageModifier
                    )
                },
                onClick = {
                    if (enabled && variant.id != entry.variantId) {
                        onVariantSelected(variant.id)
                    }
                }
            )
        }
    }
}

private fun formatScannerVariant(value: String): String =
    value
        .replace('_', ' ')
        .replace('-', ' ')
        .trim()
        .lowercase(Locale.ROOT)
        .replaceFirstChar { it.uppercase(Locale.ROOT) }
