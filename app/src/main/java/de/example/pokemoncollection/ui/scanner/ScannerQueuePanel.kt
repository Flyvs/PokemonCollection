package de.example.pokemoncollection.ui.scanner

import de.example.pokemoncollection.localized

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import de.example.pokemoncollection.ui.common.AppButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import de.example.pokemoncollection.ui.common.OutlinedIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.material3.OutlinedButton

@Composable
fun ScannerQueueOverlay(
    state: ScannerUiState,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onCardClick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRemoveAllCopies: (String) -> Unit,
    onClearAll: () -> Unit,
    onAddAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var itemPendingRemoval by remember { mutableStateOf<ScannerQueueItem?>(null) }
    var showClearQueueConfirmation by remember { mutableStateOf(false) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 3.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !state.isCommitting) {
                        onExpandedChange(!expanded)
                    }
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Warteschlange (${state.queuedCardCount}/$SCAN_QUEUE_LIMIT)".localized(),
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                if (state.queue.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showClearQueueConfirmation = true },
                        enabled = !state.isCommitting,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("Leeren".localized())
                    }
                }

                Icon(
                    imageVector = if (expanded) {
                        Icons.Default.ExpandLess
                    } else {
                        Icons.Default.ExpandMore
                    },
                    contentDescription = if (expanded) {
                        "Warteschlange einklappen".localized()
                    } else {
                        "Warteschlange ausklappen".localized()
                    }
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.queue.isEmpty()) {
                    Text(
                        text = "Warteschlange leer.".localized(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                } else {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(166.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            items = state.queue,
                            key = { it.queueId }
                        ) { item ->
                            QueueImageCard(
                                item = item,
                                enabled = !state.isCommitting,
                                onCardClick = { onCardClick(item.queueId) },
                                onRemoveClick = { itemPendingRemoval = item }
                            )
                        }
                    }
                }

                state.queueMessage
                    ?.takeUnless {
                        it.contains("wurde zur Warteschlange hinzugefügt") ||
                            it.contains("wurden zur Sammlung hinzugefügt")
                    }
                    ?.let { message ->
                        Text(
                            text = message.localized(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (
                                message.startsWith("Die Karten konnten") ||
                                message.startsWith("Fehler")
                            ) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.secondary
                            },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                AppButton(
                    onClick = onAddAll,
                    enabled = state.queue.isNotEmpty() && !state.isCommitting,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isCommitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Wird hinzugefügt ...".localized())
                    } else {
                        Text("Alle zur Sammlung hinzufügen".localized())
                    }
                }
            }
        }
    }

    itemPendingRemoval?.let { item ->
        AlertDialog(
            onDismissRequest = { itemPendingRemoval = null },
            title = { Text("Karte aus der Warteschlange entfernen?".localized()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = {
                            onRemove(item.queueId)
                            itemPendingRemoval = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Ein Exemplar entfernen".localized())
                    }

                    if (item.entry.quantity > 1) {
                        OutlinedButton(
                            onClick = {
                                onRemoveAllCopies(item.queueId)
                                itemPendingRemoval = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Alle ${item.entry.quantity} Exemplare entfernen".localized())
                        }
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { itemPendingRemoval = null }) {
                    Text("Abbrechen".localized())
                }
            }
        )
    }

    if (showClearQueueConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearQueueConfirmation = false },
            title = { Text("Warteschlange leeren?".localized()) },
            text = {
                Text(
                    "Alle ${state.queuedCardCount} Karten aus der Warteschlange entfernen?".localized()
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        onClearAll()
                        showClearQueueConfirmation = false
                    },
                    enabled = !state.isCommitting
                ) {
                    Text("Alle Karten löschen".localized())
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearQueueConfirmation = false }) {
                    Text("Abbrechen".localized())
                }
            }
        )
    }
}

@Composable
private fun QueueImageCard(
    item: ScannerQueueItem,
    enabled: Boolean,
    onCardClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    val imageUrl = item.entry.imageId?.let { imageId ->
        "https://img.cardcorpus.com/s1/240/$imageId.avif"
    }

    Box(
        modifier = Modifier
            .width(112.dp)
            .height(160.dp)
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize()
                .clickable(enabled = enabled, onClick = onCardClick),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp),
                contentAlignment = Alignment.Center
            ) {
                if (imageUrl != null) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = item.entry.cardName,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(7.dp)),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Text(
                        text = "Kein Bild".localized(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedIconButton(
            onClick = onRemoveClick,
            enabled = enabled,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(2.dp)
                .size(30.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f)
            ) {
                Box(
                    modifier = Modifier.size(26.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Ein Exemplar aus der Warteschlange entfernen".localized(),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        if (item.entry.quantity > 1) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary
            ) {
                Text(
                    text = "×${item.entry.quantity}".localized(),
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
