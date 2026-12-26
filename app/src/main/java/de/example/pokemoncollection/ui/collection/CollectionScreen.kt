package de.example.pokemoncollection.ui.collection

import de.example.pokemoncollection.localized

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import de.example.pokemoncollection.ui.common.OutlinedIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.SubcomposeAsyncImage
import de.example.pokemoncollection.AppCurrencyState
import de.example.pokemoncollection.data.local.CollectionEntryEntity
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.launch

private enum class CollectionReleaseYearFilterMode(
    val key: String,
    val label: String
) {
    ALL("ALL", "Alle Jahre"),
    EXACT("EXACT", "Genaues Jahr"),
    BEFORE("BEFORE", "Vor Jahr"),
    AFTER("AFTER", "Nach Jahr");

    companion object {
        fun fromKey(key: String): CollectionReleaseYearFilterMode =
            values().firstOrNull { it.key == key } ?: ALL
    }
}

@Composable
fun CollectionScreen(
    onCardSelected: (CollectionEntryEntity) -> Unit,
    viewModel: CollectionViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var expandedSetKeys by rememberSaveable {
        mutableStateOf<List<String>>(emptyList())
    }

    val collectionListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var setNameQuery by rememberSaveable { mutableStateOf("") }
    var selectedLanguage by rememberSaveable { mutableStateOf("") }
    var languageMenuExpanded by remember { mutableStateOf(false) }
    var releaseYearFilterModeKey by rememberSaveable {
        mutableStateOf(CollectionReleaseYearFilterMode.ALL.key)
    }
    var releaseYearInput by rememberSaveable { mutableStateOf("") }
    var releaseYearMenuExpanded by remember { mutableStateOf(false) }
    val releaseYearFilterMode =
        CollectionReleaseYearFilterMode.fromKey(releaseYearFilterModeKey)
    val selectedReleaseYear = releaseYearInput
        .takeIf { it.length == 4 }
        ?.toIntOrNull()

    val availableLanguages = remember(uiState.entries) {
        uiState.entries
            .map { it.language.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    val filteredSetGroups = remember(
        uiState.setGroups,
        setNameQuery,
        selectedLanguage,
        releaseYearFilterMode,
        selectedReleaseYear
    ) {
        uiState.setGroups.mapNotNull { group ->
            val normalizedSetQuery = setNameQuery.trim()
            val nameMatches = normalizedSetQuery.isBlank() ||
                    listOf(group.setName, group.setId)
                        .plus(group.setSearchAliases)
                        .any { searchableValue ->
                            searchableValue.contains(normalizedSetQuery, ignoreCase = true)
                        }

            val yearMatches = if (
                releaseYearFilterMode == CollectionReleaseYearFilterMode.ALL
            ) {
                true
            } else {
                selectedReleaseYear?.let { filterYear ->
                    group.releaseYear?.let { groupYear ->
                        when (releaseYearFilterMode) {
                            CollectionReleaseYearFilterMode.ALL -> true
                            CollectionReleaseYearFilterMode.EXACT -> groupYear == filterYear
                            CollectionReleaseYearFilterMode.BEFORE -> groupYear < filterYear
                            CollectionReleaseYearFilterMode.AFTER -> groupYear > filterYear
                        }
                    } ?: false
                } ?: true
            }

            val matchingEntries = group.entries.filter { entry ->
                selectedLanguage.isBlank() || entry.language.equals(
                    selectedLanguage,
                    ignoreCase = true
                )
            }

            if (nameMatches && yearMatches && matchingEntries.isNotEmpty()) {
                group.copy(entries = matchingEntries)
            } else {
                null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Meine Sammlung".localized(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            OutlinedIconButton(
                onClick = {
                    coroutineScope.launch {
                        collectionListState.scrollToItem(0)
                    }
                },
                enabled = collectionListState.canScrollBackward
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = "Ganz nach oben springen".localized()
                )
            }

            OutlinedIconButton(
                onClick = {
                    coroutineScope.launch {
                        val lastIndex = collectionListState.layoutInfo.totalItemsCount - 1
                        if (lastIndex >= 0) {
                            collectionListState.scrollToItem(lastIndex)
                        }
                    }
                },
                enabled = collectionListState.canScrollForward
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowDownward,
                    contentDescription = "Ganz nach unten springen".localized()
                )
            }
        }

        LazyColumn(
            state = collectionListState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.entries.isEmpty()) {
                item(key = "collection_empty_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillParentMaxHeight()
                            .padding(bottom = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Noch keine Karten in deiner Sammlung.".localized(),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Füge sie im Kartenkatalog hinzu.".localized(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                item(
                    key = "collection_stats",
                    contentType = "collection_stats"
                ) {
                    CollectionStatsCard(
                        totalCardCount = uiState.totalCardCount,
                        uniqueCardCount = uiState.uniqueCardCount
                    )
                }

                item(
                    key = "collection_filters",
                    contentType = "collection_filters"
                ) {
                    val activeFilterCount = listOf(
                        setNameQuery.isNotBlank(),
                        selectedLanguage.isNotBlank(),
                        releaseYearFilterMode != CollectionReleaseYearFilterMode.ALL
                    ).count { it }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Filteroptionen".localized(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (activeFilterCount > 0) {
                                Text(
                                    text = "($activeFilterCount aktiv)".localized(),
                                    modifier = Modifier.padding(start = 6.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedTextField(
                            value = setNameQuery,
                            onValueChange = { setNameQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Setname oder ID".localized()) }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                FilterChip(
                                    modifier = Modifier.fillMaxWidth(),
                                    selected = selectedLanguage.isNotBlank(),
                                    onClick = { languageMenuExpanded = true },
                                    label = {
                                        Text(
                                            text = if (selectedLanguage.isBlank()) {
                                                "Sprache: Alle".localized()
                                            } else {
                                                "Sprache: $selectedLanguage".localized()
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )

                                DropdownMenu(
                                    expanded = languageMenuExpanded,
                                    onDismissRequest = { languageMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Alle Sprachen".localized()) },
                                        onClick = {
                                            selectedLanguage = ""
                                            languageMenuExpanded = false
                                        }
                                    )
                                    availableLanguages.forEach { language ->
                                        DropdownMenuItem(
                                            text = { Text(language.localized()) },
                                            onClick = {
                                                selectedLanguage = language
                                                languageMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                FilterChip(
                                    modifier = Modifier.fillMaxWidth(),
                                    selected = releaseYearFilterMode != CollectionReleaseYearFilterMode.ALL,
                                    onClick = { releaseYearMenuExpanded = true },
                                    label = {
                                        Text(
                                            text = "Jahr: ".localized() + releaseYearFilterMode.label.localized(),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )

                                DropdownMenu(
                                    expanded = releaseYearMenuExpanded,
                                    onDismissRequest = { releaseYearMenuExpanded = false }
                                ) {
                                    CollectionReleaseYearFilterMode.values().forEach { mode ->
                                        DropdownMenuItem(
                                            text = { Text(mode.label.localized()) },
                                            onClick = {
                                                releaseYearFilterModeKey = mode.key
                                                releaseYearMenuExpanded = false
                                                if (mode == CollectionReleaseYearFilterMode.ALL) {
                                                    releaseYearInput = ""
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (releaseYearFilterMode != CollectionReleaseYearFilterMode.ALL) {
                            OutlinedTextField(
                                value = releaseYearInput,
                                onValueChange = { value ->
                                    releaseYearInput = value.filter(Char::isDigit).take(4)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("Jahr".localized()) },
                                placeholder = { Text("z. B. 2016".localized()) },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number
                                ),
                                trailingIcon = {
                                    if (releaseYearInput.isNotBlank()) {
                                        OutlinedIconButton(onClick = { releaseYearInput = "" }) {
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = "Jahresfilter zurücksetzen".localized()
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                item(
                    key = "collection_sets_heading",
                    contentType = "collection_sets_heading"
                ) {
                    Text(
                        text = "Sets (${filteredSetGroups.size})".localized(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (filteredSetGroups.isEmpty()) {
                    item(key = "collection_filter_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Keine Karten gefunden.".localized())
                        }
                    }
                }

                filteredSetGroups.forEach { group ->
                    val isExpanded = group.key in expandedSetKeys

                    item(
                        key = "set_header_${group.key}",
                        contentType = "collection_set_header"
                    ) {
                        CollectionSetHeader(
                            setName = group.setName,
                            subtitle = buildString {
                                append("${group.entries.size} Karten".localized())
                                group.releaseYear?.let { append(" · $it") }
                            },
                            priceText = group.collectionValue?.let { value ->
                                buildString {
                                    append("Sammlungswert: ")
                                    append(AppCurrencyState.format(value))
                                    val includedCount = group.totalEntryCount - group.excludedEntryCount
                                    if (group.pricedEntryCount < includedCount) {
                                        append(" · ${group.pricedEntryCount}/$includedCount Varianten bewertet")
                                    }
                                    if (group.excludedEntryCount > 0) {
                                        append(" · ${group.excludedEntryCount} ausgeschlossen")
                                    }
                                }.localized()
                            } ?: if (group.excludedEntryCount == group.totalEntryCount) {
                                "Alle Karten ausgeschlossen".localized()
                            } else {
                                "Keine Preisdaten".localized()
                            },
                            logoUrl = group.logoUrl,
                            symbolUrl = group.symbolUrl,
                            expanded = isExpanded,
                            onClick = {
                                if (!isExpanded) {
                                    viewModel.loadSetCardOrder(
                                        catalogId = group.catalog,
                                        setId = group.setId
                                    )
                                }
                                expandedSetKeys = if (isExpanded) {
                                    expandedSetKeys.filterNot { it == group.key }
                                } else {
                                    expandedSetKeys + group.key
                                }
                            }
                        )
                    }

                    if (isExpanded) {
                        items(
                            items = group.entries.chunked(2),
                            key = { row ->
                                "collection_row_${group.key}_${row.first().cardId}_${row.first().variantId}"
                            },
                            contentType = { "collection_card_row" }
                        ) { rowEntries ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                rowEntries.forEach { entry ->
                                    CollectionCardItem(
                                        entry = entry,
                                        modifier = Modifier.weight(1f),
                                        onClick = { onCardSelected(entry) }
                                    )
                                }
                                if (rowEntries.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionStatsCard(
    totalCardCount: Int,
    uniqueCardCount: Int
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Karten gesamt".localized(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = totalCardCount.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(34.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp)
            ) {
                Text(
                    text = "Unterschiedliche Karten".localized(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = uniqueCardCount.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun CollectionSetHeader(
    setName: String,
    subtitle: String,
    priceText: String,
    logoUrl: String?,
    symbolUrl: String?,
    expanded: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (logoUrl != null) {
                SubcomposeAsyncImage(
                    model = logoUrl,
                    contentDescription = "Logo von $setName".localized(),
                    modifier = Modifier.size(width = 72.dp, height = 44.dp),
                    contentScale = ContentScale.Fit,
                    loading = {
                        SetImagePlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "…".localized()
                        )
                    },
                    error = {
                        SetImagePlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "Kein Logo".localized()
                        )
                    }
                )
            } else {
                SetImagePlaceholder(
                    modifier = Modifier.size(width = 72.dp, height = 44.dp),
                    label = "Kein Logo".localized()
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = setName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = priceText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (symbolUrl != null) {
                SubcomposeAsyncImage(
                    model = symbolUrl,
                    contentDescription = "Symbol von $setName".localized(),
                    modifier = Modifier.size(30.dp),
                    contentScale = ContentScale.Fit,
                    loading = {
                        SetImagePlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "…".localized()
                        )
                    },
                    error = {
                        SetImagePlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            label = "—".localized()
                        )
                    }
                )
            }

            Icon(
                imageVector = if (expanded) {
                    Icons.Default.ExpandLess
                } else {
                    Icons.Default.ExpandMore
                },
                contentDescription = if (expanded) {
                    "Set einklappen".localized()
                } else {
                    "Set ausklappen".localized()
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CollectionCardItem(
    entry: CollectionEntryEntity,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!entry.imageId.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = "https://img.cardcorpus.com/s1/480/${entry.imageId}.avif",
                    contentDescription = entry.cardName,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .clip(RoundedCornerShape(6.dp)),
                    contentScale = ContentScale.Fit,
                    loading = {
                        CollectionCardImagePlaceholder(
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    error = {
                        CollectionCardImagePlaceholder(
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                )
            } else {
                CollectionCardImagePlaceholder(
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = entry.cardName,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "Nr. ${entry.cardNumber?.takeIf { it.isNotBlank() } ?: "—"}".localized(),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CollectionCardImagePlaceholder(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(0.72f)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Kein Bild".localized(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SetImagePlaceholder(
    modifier: Modifier,
    label: String
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
