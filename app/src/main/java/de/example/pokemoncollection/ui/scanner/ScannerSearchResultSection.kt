package de.example.pokemoncollection.ui.scanner

import de.example.pokemoncollection.localized
import de.example.pokemoncollection.localizedDisplayName

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import de.example.pokemoncollection.ui.common.AppButton
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import de.example.pokemoncollection.data.model.CardCorpusCatalog
import de.example.pokemoncollection.data.model.CardCorpusSet

@Composable
fun ScannerSearchResultsSection(
    state: ScannerUiState,
    showOcrCandidates: Boolean = true,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onLoadSets: () -> Unit,
    onManualSetSelected: (CardCorpusSet?) -> Unit,
    onCandidateClick: (ScannerCardCandidate) -> Unit,
    onAddCandidate: (ScannerCardCandidate) -> Unit
) {
    var showSetPicker by remember { mutableStateOf(false) }
    var setFilterQuery by remember { mutableStateOf("") }

    Spacer(modifier = Modifier.height(8.dp))

    if (showOcrCandidates) {
        state.matchMessage
            ?.takeUnless { it.contains("zur Warteschlange hinzugefügt") }
            ?.let { message ->
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = message.localized(),
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
            }
    }

    if (showOcrCandidates && state.isSearching) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Abgleich im erkannten Sprachkatalog …".localized(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showOcrCandidates && state.candidates.isNotEmpty()) {
        CandidateResultList(
            title = "Mögliche Treffer".localized(),
            candidates = state.candidates,
            onCandidateClick = onCandidateClick,
            onAddCandidate = onAddCandidate,
            canAdd = state.remainingQueueCapacity > 0 &&
                    !state.isCommitting
        )

        Spacer(modifier = Modifier.height(12.dp))
    }

    Text(
        text = "Manuelle Suche".localized(),
        style = MaterialTheme.typography.titleMedium
    )

    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = {
            Text("Name, Nummer oder Set-ID".localized())
        },
        placeholder = {
            Text("z. B. Pikachu, 025/198".localized())
        }
    )

    Spacer(modifier = Modifier.height(6.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = {
                setFilterQuery = ""
                showSetPicker = true
                onLoadSets()
            },
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = state.selectedManualSet?.let(::manualSetLabel)
                    ?: "Alle Sets / Sprachen".localized(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (state.selectedManualSet != null) {
            OutlinedButton(
                onClick = {
                    onManualSetSelected(null)
                }
            ) {
                Text("Zurücksetzen".localized())
            }
        }
    }

    OutlinedButton(
        onClick = onSearch,
        enabled = (
                searchQuery.trim().length >= 2 ||
                        searchQuery.trim().matches(Regex("\\d{1,4}"))
                ) && !state.isManualSearching,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            if (state.isManualSearching) {
                "Suche läuft ...".localized()
            } else {
                "Karten durchsuchen".localized()
            }
        )
    }

    if (state.isManualSearching) {
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = if (state.selectedManualSet == null) {
                    "Suche in allen Sprachen …".localized()
                } else {
                    "Suche im Set …".localized()
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    state.manualSearchMessage?.let { message ->
        Text(
            text = message.localized(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(6.dp))
    }

    if (state.manualResults.isNotEmpty()) {
        CandidateResultList(
            title = "Suchergebnisse".localized(),
            candidates = state.manualResults,
            onCandidateClick = onCandidateClick,
            onAddCandidate = onAddCandidate,
            canAdd = state.remainingQueueCapacity > 0 &&
                    !state.isCommitting
        )
    }

    if (showSetPicker) {
        val normalizedSetQuery = setFilterQuery.trim().lowercase()
        val filteredSets = remember(state.availableManualSets, normalizedSetQuery) {
            if (normalizedSetQuery.isBlank()) {
                state.availableManualSets
            } else {
                state.availableManualSets.filter { set ->
                    listOfNotNull(
                        set.name,
                        set.englishName,
                        set.id,
                        set.code,
                        set.printedCode
                    ).any { value -> value.lowercase().contains(normalizedSetQuery) }
                }
            }
        }

        AlertDialog(
            onDismissRequest = {
                showSetPicker = false
            },
            title = {
                Text("Set auswählen".localized())
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = setFilterQuery,
                        onValueChange = { setFilterQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Set suchen".localized()) },
                        placeholder = { Text("Name, Set-ID oder Setcode".localized()) }
                    )

                    if (state.isLoadingManualSets) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Sets werden geladen …".localized())
                    }

                    state.manualSetLoadMessage?.let { message ->
                        Text(
                            text = message.localized(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        item(key = "all-sets") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onManualSetSelected(null)
                                        showSetPicker = false
                                    }
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Alle Sets und Sprachen".localized(),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                        }

                        items(
                            items = filteredSets,
                            key = { set -> set.id }
                        ) { set ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onManualSetSelected(set)
                                        showSetPicker = false
                                    }
                                    .padding(vertical = 8.dp, horizontal = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = set.name.ifBlank { set.englishName },
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = "${manualCatalogLabel(set.catalog)} · ${set.cardCount} Karten".localized() +
                                        (set.code?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider()
                        }
                    }

                    if (!state.isLoadingManualSets && filteredSets.isEmpty()) {
                        Text(
                            text = "Keine passenden Sets gefunden.".localized(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { showSetPicker = false }) {
                    Text("Schließen".localized())
                }
            }
        )
    }
}

@Composable
private fun CandidateResultList(
    title: String,
    candidates: List<ScannerCardCandidate>,
    onCandidateClick: (ScannerCardCandidate) -> Unit,
    onAddCandidate: (ScannerCardCandidate) -> Unit,
    canAdd: Boolean
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "$title (${candidates.size})".localized(),
            style = MaterialTheme.typography.titleMedium
        )

        // LazyColumn erstellt nur die tatsächlich sichtbaren Kartenzeilen.
        // Die begrenzte Höhe erlaubt den Einsatz innerhalb der äußeren ScrollView.
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(
                items = candidates,
                key = { candidate -> "${candidate.setId}|${candidate.cardId}" }
            ) { candidate ->
                ScannerCandidateResultRow(
                    candidate = candidate,
                    canAdd = canAdd,
                    onClick = { onCandidateClick(candidate) },
                    onAdd = { onAddCandidate(candidate) }
                )
            }
        }
    }
}

private fun manualSetLabel(set: CardCorpusSet): String =
    "${set.name.ifBlank { set.englishName }} · ${manualCatalogLabel(set.catalog)}"

private fun manualCatalogLabel(catalogId: String): String =
    CardCorpusCatalog.entries.firstOrNull { it.id == catalogId }?.displayName?.localized()
        ?: catalogId.localized()

@Composable
private fun ScannerCandidateResultRow(
    candidate: ScannerCardCandidate,
    canAdd: Boolean,
    onClick: () -> Unit,
    onAdd: () -> Unit
) {
    val imageUrl = candidate.card.picture
        ?.front
        ?.image
        ?.let { imageId ->
            "https://img.cardcorpus.com/s1/240/$imageId.avif"
        }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (imageUrl != null) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = "Kartenbild von ${candidate.card.name}".localized(),
                        modifier = Modifier
                            .size(
                                width = 64.dp,
                                height = 90.dp
                            )
                            .clip(RoundedCornerShape(7.dp)),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Surface(
                        modifier = Modifier.size(
                            width = 64.dp,
                            height = 90.dp
                        ),
                        shape = RoundedCornerShape(7.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Box(
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Kein Bild".localized(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = localizedDisplayName(candidate.card.name, candidate.card.englishName),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = candidate.card.number?.printed
                            ?: candidate.card.number?.short
                            ?: "Nummer unbekannt".localized(),
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Text(
                        text = candidate.displaySetName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    candidate.card.rarity?.let { rarity ->
                        Text(
                            text = rarity,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    candidate.card.language?.let { language ->
                        Text(
                            text = language.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Details".localized())
                }

                AppButton(
                    onClick = onAdd,
                    enabled = canAdd,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Zur Warteschlange".localized())
                }
            }
        }
    }
}
