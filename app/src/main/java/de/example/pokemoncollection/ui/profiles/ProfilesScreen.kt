package de.example.pokemoncollection.ui.profiles

import de.example.pokemoncollection.localized

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import de.example.pokemoncollection.ui.common.AppButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import de.example.pokemoncollection.ui.common.OutlinedIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.SubcomposeAsyncImage
import de.example.pokemoncollection.AppCurrencyState
import de.example.pokemoncollection.data.local.WishlistEntryEntity
import de.example.pokemoncollection.data.local.WishlistSummary
import kotlinx.coroutines.launch
import java.util.Locale
import java.text.NumberFormat
import androidx.compose.runtime.rememberCoroutineScope

@Composable
fun ProfilesScreen(
    onProfileContextChanged: () -> Unit = {},
    onWishlistCardSelected: (WishlistEntryEntity) -> Unit = {},
    profilesViewModel: ProfilesViewModel = viewModel()
) {
    var selectedSection by rememberSaveable { mutableStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedSection == 0,
                onClick = { selectedSection = 0 },
                label = { Text("Profile".localized()) }
            )
            FilterChip(
                selected = selectedSection == 1,
                onClick = { selectedSection = 1 },
                label = { Text("Wunschlisten".localized()) }
            )
        }

        when (selectedSection) {
            0 -> ProfileManagementScreen(
                onProfileContextChanged = onProfileContextChanged,
                modifier = Modifier.weight(1f).padding(horizontal = 20.dp),
                profilesViewModel = profilesViewModel
            )
            else -> WishlistsContent(
                modifier = Modifier.weight(1f).padding(horizontal = 20.dp),
                profilesViewModel = profilesViewModel,
                onCardSelected = onWishlistCardSelected
            )
        }
    }
}

@Composable
private fun WishlistsContent(
    modifier: Modifier,
    profilesViewModel: ProfilesViewModel,
    onCardSelected: (WishlistEntryEntity) -> Unit,
    wishlistsViewModel: WishlistsViewModel = viewModel()
) {
    val uiState by wishlistsViewModel.uiState.collectAsState()
    val nearbyState by profilesViewModel.nearbyState.collectAsState()
    val context = LocalContext.current

    var selectedWishlistId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var editingWishlist by remember { mutableStateOf<WishlistSummary?>(null) }
    var deletingWishlist by remember { mutableStateOf<WishlistSummary?>(null) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    var pendingNearbyAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val denied = results.filterValues { granted -> !granted }.keys
        if (denied.isNotEmpty()) {
            permissionMessage = "Berechtigungen nicht erteilt."
            pendingNearbyAction = null
        } else {
            permissionMessage = null
            pendingNearbyAction?.invoke()
            pendingNearbyAction = null
        }
    }

    fun startNearbyAction(action: () -> Unit) {
        val requiredPermissions = wishlistNearbyRuntimePermissions()
        val missingPermissions = requiredPermissions.filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }
        if (missingPermissions.isNotEmpty()) {
            pendingNearbyAction = action
            permissionLauncher.launch(missingPermissions.toTypedArray())
            return
        }
        if (!wishlistNearbyRadiosEnabled(context)) {
            permissionMessage = "Bluetooth und WLAN in den Android-Schnelleinstellungen aktivieren."
            return
        }
        permissionMessage = null
        action()
    }

    val selectedWishlist = uiState.wishlists.firstOrNull { it.wishlistId == selectedWishlistId }
    if (selectedWishlistId != null && selectedWishlist == null && !uiState.isLoading) {
        selectedWishlistId = null
    }

    BackHandler(enabled = selectedWishlist != null) {
        selectedWishlistId = null
    }

    if (selectedWishlist != null) {
        val wishlist = selectedWishlist
        val entries by remember(wishlist.wishlistId) {
            wishlistsViewModel.observeEntries(wishlist.wishlistId)
        }.collectAsState(initial = emptyList())
        val displayData by remember(wishlist.wishlistId, entries) {
            wishlistsViewModel.observeDisplayData(entries)
        }.collectAsState(initial = WishlistDisplayData())
        WishlistDetailContent(
            modifier = modifier,
            wishlist = wishlist,
            entries = entries,
            displayData = displayData,
            onBack = { selectedWishlistId = null },
            onCardSelected = onCardSelected
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Wunschlisten".localized(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            if (uiState.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else if (uiState.wishlists.isEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Noch keine Wunschlisten vorhanden.".localized(),
                        modifier = Modifier.padding(16.dp),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                uiState.wishlists.forEach { wishlist ->
                    WishlistOverviewCard(
                        wishlist = wishlist,
                        onView = { selectedWishlistId = wishlist.wishlistId },
                        onSend = { startNearbyAction { profilesViewModel.startSendingWishlist(wishlist.wishlistId) } },
                        onRename = { editingWishlist = wishlist },
                        onDelete = { deletingWishlist = wishlist }
                    )
                }
            }

            OutlinedButton(
                onClick = { showCreateDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Neue Wunschliste".localized())
            }

            uiState.message?.takeIf { uiState.messageIsError }?.let { message ->
                Text(
                    text = message.localized(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            HorizontalDivider()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Wunschliste empfangen".localized(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedButton(
                    onClick = { startNearbyAction { profilesViewModel.startReceiving() } },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !nearbyState.isActive && !nearbyState.isConnecting && !nearbyState.isTransferring
                ) {
                    Text("Empfangen".localized())
                }
                permissionMessage?.let { message ->
                    Text(message.localized(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                NearbyTransferStatus(
                    nearbyState = nearbyState,
                    onConnect = profilesViewModel::connectToDevice,
                    onAccept = profilesViewModel::acceptNearbyConnection,
                    onReject = profilesViewModel::rejectNearbyConnection,
                    onStop = profilesViewModel::stopNearbyTransfer
                )
            }
        }
    }

    if (showCreateDialog) {
        WishlistNameDialog(
            title = "Neue Wunschliste".localized(),
            initialName = "",
            confirmLabel = "Erstellen".localized(),
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                wishlistsViewModel.createWishlist(name)
                showCreateDialog = false
            }
        )
    }

    editingWishlist?.let { wishlist ->
        WishlistNameDialog(
            title = "Wunschliste umbenennen".localized(),
            initialName = wishlist.name,
            confirmLabel = "Speichern".localized(),
            onDismiss = { editingWishlist = null },
            onConfirm = { name ->
                wishlistsViewModel.renameWishlist(wishlist.wishlistId, name)
                editingWishlist = null
            }
        )
    }

    deletingWishlist?.let { wishlist ->
        AlertDialog(
            onDismissRequest = { deletingWishlist = null },
            title = { Text("Wunschliste löschen?".localized()) },
            text = {
                Text("Die Wunschliste '${wishlist.name}' und alle darin gespeicherten Karteneinträge werden endgültig gelöscht.".localized())
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        wishlistsViewModel.deleteWishlist(wishlist.wishlistId)
                        deletingWishlist = null
                    }
                ) {
                    Text("Löschen".localized(), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingWishlist = null }) { Text("Abbrechen".localized()) }
            }
        )
    }
}

@Composable
private fun WishlistOverviewCard(
    wishlist: WishlistSummary,
    onView: () -> Unit,
    onSend: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(wishlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${wishlist.totalCardCount} Karten · ${wishlist.uniqueCardCount} Varianten".localized(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedIconButton(onClick = onView, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.Visibility,
                        contentDescription = "Wunschliste ansehen".localized()
                    )
                }
                OutlinedIconButton(onClick = onSend, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.Send,
                        contentDescription = "Wunschliste senden".localized()
                    )
                }
                OutlinedIconButton(onClick = onRename, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Wunschliste umbenennen".localized()
                    )
                }
                OutlinedIconButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Wunschliste löschen".localized(),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun WishlistDetailContent(
    modifier: Modifier,
    wishlist: WishlistSummary,
    entries: List<WishlistEntryEntity>,
    displayData: WishlistDisplayData,
    onBack: () -> Unit,
    onCardSelected: (WishlistEntryEntity) -> Unit
) {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var expandedSetKeys by rememberSaveable(wishlist.wishlistId) {
        mutableStateOf<List<String>>(emptyList())
    }
    var searchQuery by rememberSaveable(wishlist.wishlistId) { mutableStateOf("") }
    var selectedLanguage by rememberSaveable(wishlist.wishlistId) { mutableStateOf("") }
    var selectedVariant by rememberSaveable(wishlist.wishlistId) { mutableStateOf("") }
    var languageMenuExpanded by remember { mutableStateOf(false) }
    var variantMenuExpanded by remember { mutableStateOf(false) }

    val availableLanguages = remember(entries) {
        entries.map { it.language.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    val availableVariants = remember(entries) {
        entries.map { wishlistVariantFilterLabel(it) }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    val filteredEntries = remember(entries, searchQuery, selectedLanguage, selectedVariant) {
        val query = searchQuery.trim()
        entries.filter { entry ->
            val matchesQuery = query.isBlank() || listOfNotNull(
                entry.cardName,
                entry.englishName,
                entry.setName,
                entry.setId,
                entry.cardNumber,
                entry.rarity
            ).any { it.contains(query, ignoreCase = true) }
            val matchesLanguage = selectedLanguage.isBlank() ||
                entry.language.equals(selectedLanguage, ignoreCase = true)
            val matchesVariant = selectedVariant.isBlank() ||
                wishlistVariantFilterLabel(entry) == selectedVariant
            matchesQuery && matchesLanguage && matchesVariant
        }
    }

    val filteredSetGroups = remember(filteredEntries, displayData) {
        filteredEntries
            .groupBy { entry -> wishlistSetKey(entry.catalog, entry.setId) }
            .map { (key, setEntries) ->
                val firstEntry = setEntries.first()
                val uniqueCardCount = setEntries.map { it.cardId }.distinct().size
                val entryPrices = setEntries.mapNotNull { entry ->
                    displayData.entryPrices[wishlistEntryPriceKey(entry)]?.let { entry to it }
                }
                val includedPrices = entryPrices.filterNot { it.second.excludedFromValuation }
                val pricedValues = includedPrices.mapNotNull { (entry, price) ->
                    price.unitPrice?.times(entry.quantity)
                }
                val excludedEntryCount = entryPrices.count { it.second.excludedFromValuation }
                WishlistSetGroup(
                    key = key,
                    catalog = firstEntry.catalog,
                    setId = firstEntry.setId,
                    setName = firstEntry.setName.ifBlank { "Unbekanntes Set".localized() },
                    logoUrl = displayData.setAssets[key]?.logoUrl,
                    symbolUrl = displayData.setAssets[key]?.symbolUrl,
                    releaseYear = displayData.setAssets[key]?.releaseYear,
                    setNumber = displayData.setAssets[key]?.setNumber,
                    uniqueCardCount = uniqueCardCount,
                    estimatedValue = pricedValues.takeIf { it.isNotEmpty() }?.sum(),
                    pricedEntryCount = includedPrices.count { it.second.unitPrice != null },
                    eligibleEntryCount = setEntries.size - excludedEntryCount,
                    excludedEntryCount = excludedEntryCount,
                    entries = setEntries.sortedWith { first, second ->
                        compareWishlistEntriesByNumber(first, second)
                    }
                )
            }
            .sortedBy { it.setName.lowercase(Locale.ROOT) }
    }

    val activeFilterCount = listOf(
        searchQuery.isNotBlank(),
        selectedLanguage.isNotBlank(),
        selectedVariant.isNotBlank()
    ).count { it }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedIconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Zurück zu den Wunschlisten".localized())
            }
            Text(
                text = wishlist.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedIconButton(
                onClick = { coroutineScope.launch { listState.scrollToItem(0) } },
                enabled = listState.canScrollBackward
            ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = "Ganz nach oben springen".localized())
            }
            OutlinedIconButton(
                onClick = {
                    coroutineScope.launch {
                        val lastIndex = listState.layoutInfo.totalItemsCount - 1
                        if (lastIndex >= 0) listState.scrollToItem(lastIndex)
                    }
                },
                enabled = listState.canScrollForward
            ) {
                Icon(Icons.Default.ArrowDownward, contentDescription = "Ganz nach unten springen".localized())
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "wishlist_summary") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1.25f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                "Geschätzte Gesamtkosten".localized(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                displayData.estimatedTotalCost?.let(::formatWishlistCurrency)
                                    ?: if (entries.isEmpty()) "—" else "Keine Preisdaten".localized(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            if (displayData.eligibleEntryCount > 0 &&
                                displayData.pricedEntryCount < displayData.eligibleEntryCount
                            ) {
                                Text(
                                    "Preis für ${displayData.pricedEntryCount} von ${displayData.eligibleEntryCount} Varianten vorhanden".localized(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (displayData.excludedEntryCount > 0) {
                                Text(
                                    "${displayData.excludedEntryCount} Varianten ausgeschlossen".localized(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(0.85f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                "Gewünschte Karten".localized(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                entries.sumOf { it.quantity }.toString(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            item(key = "wishlist_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Filteroptionen".localized(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (activeFilterCount > 0) {
                            Text(
                                "($activeFilterCount aktiv)",
                                modifier = Modifier.padding(start = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Karte, Set oder Nummer".localized()) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            FilterChip(
                                modifier = Modifier.fillMaxWidth(),
                                selected = selectedLanguage.isNotBlank(),
                                onClick = { languageMenuExpanded = true },
                                label = {
                                    Text(
                                        if (selectedLanguage.isBlank()) "Sprache: Alle".localized() else "Sprache: $selectedLanguage".localized(),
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
                                        text = { Text(language) },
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
                                selected = selectedVariant.isNotBlank(),
                                onClick = { variantMenuExpanded = true },
                                label = {
                                    Text(
                                        if (selectedVariant.isBlank()) "Variante: Alle".localized() else selectedVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                            DropdownMenu(
                                expanded = variantMenuExpanded,
                                onDismissRequest = { variantMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Alle Varianten".localized()) },
                                    onClick = {
                                        selectedVariant = ""
                                        variantMenuExpanded = false
                                    }
                                )
                                availableVariants.forEach { variant ->
                                    DropdownMenuItem(
                                        text = { Text(variant) },
                                        onClick = {
                                            selectedVariant = variant
                                            variantMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "wishlist_cards_heading") {
                Text(
                    "Karten (${filteredEntries.sumOf { it.quantity }})".localized(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (filteredEntries.isEmpty()) {
                item(key = "wishlist_empty") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (entries.isEmpty()) "Noch keine Karten.".localized() else "Keine Karten gefunden.".localized(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                filteredSetGroups.forEach { group ->
                    val isExpanded = group.key in expandedSetKeys
                    val groupSubtitle = buildString {
                        append("${group.uniqueCardCount} Karten".localized())
                        append(" · ${group.releaseYear?.toString() ?: "Jahr unbekannt".localized()}")
                        if (group.entries.size > group.uniqueCardCount) {
                            append(" · ${group.entries.size} Varianten".localized())
                        }
                    }
                    val groupPriceText = when {
                        group.estimatedValue != null -> buildString {
                            append("Kartenwert: ")
                            append(formatWishlistCurrency(group.estimatedValue))
                            if (group.pricedEntryCount < group.eligibleEntryCount) {
                                append(" · ${group.pricedEntryCount}/${group.eligibleEntryCount} Varianten bewertet")
                            }
                            if (group.excludedEntryCount > 0) {
                                append(" · ${group.excludedEntryCount} ausgeschlossen")
                            }
                        }.localized()
                        group.excludedEntryCount == group.entries.size -> "Alle Karten ausgeschlossen".localized()
                        else -> "Keine Preisdaten".localized()
                    }

                    item(
                        key = "wishlist_set_header_${group.key}",
                        contentType = "wishlist_set_header"
                    ) {
                        WishlistSetHeader(
                            setName = group.setName,
                            subtitle = groupSubtitle,
                            priceText = groupPriceText,
                            logoUrl = group.logoUrl,
                            symbolUrl = group.symbolUrl,
                            expanded = isExpanded,
                            onClick = {
                                expandedSetKeys = if (isExpanded) {
                                    expandedSetKeys.filterNot { it == group.key }
                                } else {
                                    expandedSetKeys + group.key
                                }
                            }
                        )
                    }

                    if (isExpanded) {
                        group.entries.chunked(2).forEachIndexed { rowIndex, rowEntries ->
                            item(
                                key = "wishlist_row_${group.key}_$rowIndex",
                                contentType = "wishlist_card_row"
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    rowEntries.forEach { entry ->
                                        WishlistEntryRow(
                                            entry = entry,
                                            setNumber = group.setNumber,
                                            modifier = Modifier.weight(1f),
                                            onOpenDetails = { onCardSelected(entry) }
                                        )
                                    }
                                    if (rowEntries.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class WishlistSetGroup(
    val key: String,
    val catalog: String,
    val setId: String,
    val setName: String,
    val logoUrl: String?,
    val symbolUrl: String?,
    val releaseYear: Int?,
    val setNumber: String?,
    val uniqueCardCount: Int,
    val estimatedValue: Double?,
    val pricedEntryCount: Int,
    val eligibleEntryCount: Int,
    val excludedEntryCount: Int,
    val entries: List<WishlistEntryEntity>
)

private fun formatWishlistCurrency(value: Double): String =
    AppCurrencyState.format(value)

private fun compareWishlistEntriesByNumber(
    first: WishlistEntryEntity,
    second: WishlistEntryEntity
): Int {
    val firstNumber = first.cardNumber?.trim().orEmpty()
    val secondNumber = second.cardNumber?.trim().orEmpty()

    if (firstNumber.isBlank() || secondNumber.isBlank()) {
        return when {
            firstNumber.isBlank() && secondNumber.isBlank() ->
                first.cardName.compareTo(second.cardName, ignoreCase = true)
            firstNumber.isBlank() -> 1
            else -> -1
        }
    }

    fun prefix(value: String): String {
        val firstDigit = value.indexOfFirst { it.isDigit() }
        return if (firstDigit < 0) value.trim() else value.substring(0, firstDigit).trim()
    }

    val prefixComparison = prefix(firstNumber).compareTo(prefix(secondNumber), ignoreCase = true)
    if (prefixComparison != 0) return prefixComparison

    val firstDigits = Regex("""\d+""")
        .findAll(firstNumber)
        .map { it.value.toLongOrNull() ?: Long.MAX_VALUE }
        .toList()
    val secondDigits = Regex("""\d+""")
        .findAll(secondNumber)
        .map { it.value.toLongOrNull() ?: Long.MAX_VALUE }
        .toList()

    for (index in 0 until minOf(firstDigits.size, secondDigits.size)) {
        val comparison = firstDigits[index].compareTo(secondDigits[index])
        if (comparison != 0) return comparison
    }

    if (firstDigits.size != secondDigits.size) {
        return firstDigits.size.compareTo(secondDigits.size)
    }

    return firstNumber.compareTo(secondNumber, ignoreCase = true)
}

@Composable
private fun WishlistSetHeader(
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
            if (!logoUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = logoUrl,
                    contentDescription = "Logo von $setName".localized(),
                    modifier = Modifier.size(width = 72.dp, height = 44.dp),
                    contentScale = ContentScale.Fit,
                    loading = {
                        WishlistSetImagePlaceholder("…")
                    },
                    error = {
                        WishlistSetImagePlaceholder("Kein Logo")
                    }
                )
            } else {
                WishlistSetImagePlaceholder("Kein Logo")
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
                    text = priceText.localized(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!symbolUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = symbolUrl,
                    contentDescription = "Symbol von $setName".localized(),
                    modifier = Modifier.size(30.dp),
                    contentScale = ContentScale.Fit,
                    loading = { WishlistSetImagePlaceholder("…", Modifier.size(30.dp)) },
                    error = { WishlistSetImagePlaceholder("—", Modifier.size(30.dp)) }
                )
            }

            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Set einklappen".localized() else "Set ausklappen".localized(),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WishlistSetImagePlaceholder(
    label: String,
    modifier: Modifier = Modifier.size(width = 72.dp, height = 44.dp)
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.localized(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun wishlistVariantFilterLabel(entry: WishlistEntryEntity): String =
    listOfNotNull(
        entry.variantName.takeIf { it.isNotBlank() },
        entry.finish?.takeIf { it.isNotBlank() },
        entry.edition?.let { "Edition: $it" },
        entry.stamp?.let { "Stempel: $it" }
    ).distinct().joinToString(" · ").localized()

@Composable
private fun WishlistEntryRow(
    entry: WishlistEntryEntity,
    setNumber: String?,
    modifier: Modifier = Modifier,
    onOpenDetails: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onOpenDetails)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (!entry.imageId.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = "https://img.cardcorpus.com/s1/480/${entry.imageId}.avif",
                    contentDescription = entry.cardName,
                    modifier = Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(6.dp)),
                    contentScale = ContentScale.Fit
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth().aspectRatio(0.72f)
                        .clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) { Text("Kein Bild".localized(), style = MaterialTheme.typography.labelSmall) }
            }
            Text(
                entry.cardName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val cardNumberIsSetCode = !setNumber.isNullOrBlank() &&
                entry.cardNumber?.trim()?.equals(setNumber.trim(), ignoreCase = true) == true
            if (!cardNumberIsSetCode) {
                Text(
                    "Nr. ${entry.cardNumber?.takeIf { it.isNotBlank() } ?: "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                listOfNotNull(entry.variantName, entry.finish, entry.edition, entry.stamp)
                    .filter { it.isNotBlank() }.distinct().joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Menge: ${entry.quantity}".localized(),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End
            )
        }
    }
}

@Composable
private fun NearbyTransferStatus(
    nearbyState: de.example.pokemoncollection.data.profile.NearbyTransferUiState,
    onConnect: (String) -> Unit,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onStop: () -> Unit
) {
    nearbyState.statusMessage
        ?.takeUnless { it.contains("importiert.") || it.contains("erfolgreich gesendet.") || it == "Übertragung beendet." }
        ?.let {
            Text(it.localized(), style = MaterialTheme.typography.bodyMedium)
        }
    nearbyState.errorMessage?.let {
        Text(it.localized(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    if (nearbyState.pendingEndpointId != null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Verbindung mit ${nearbyState.connectedDeviceName ?: "anderem Gerät"}".localized(), fontWeight = FontWeight.SemiBold)
                Text("Code auf beiden Geräten vergleichen:".localized())
                Text(nearbyState.authenticationDigits ?: "------", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton(onClick = onAccept, modifier = Modifier.weight(1f)) { Text("Code stimmt".localized()) }
                    OutlinedButton(onClick = onReject, modifier = Modifier.weight(1f)) { Text("Ablehnen".localized()) }
                }
            }
        }
    }
    nearbyState.progressPercent?.takeIf { nearbyState.isTransferring }?.let { percent ->
        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        Text("$percent%", style = MaterialTheme.typography.labelSmall)
    }
    if (nearbyState.discoveredDevices.isNotEmpty()) {
        Text("Gefundene Geräte".localized(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        nearbyState.discoveredDevices.forEach { device ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onConnect(device.endpointId) }
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(device.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text("Verbinden ›".localized(), color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    if (nearbyState.isActive || nearbyState.isConnecting || nearbyState.isTransferring) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = onStop) {
                Text("Übertragung beenden".localized())
            }
        }
    }
}

@Composable
private fun WishlistNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Name der Wunschliste".localized()) }
            )
        },
        confirmButton = {
            OutlinedButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Abbrechen".localized()) } }
    )
}

private fun wishlistNearbyRuntimePermissions(): List<String> {
    val permissions = mutableListOf<String>()
    if (Build.VERSION.SDK_INT <= 32) {
        permissions += Manifest.permission.ACCESS_COARSE_LOCATION
        if (Build.VERSION.SDK_INT >= 29) permissions += Manifest.permission.ACCESS_FINE_LOCATION
    }
    if (Build.VERSION.SDK_INT >= 31) {
        permissions += Manifest.permission.BLUETOOTH_SCAN
        permissions += Manifest.permission.BLUETOOTH_ADVERTISE
        permissions += Manifest.permission.BLUETOOTH_CONNECT
    }
    if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.NEARBY_WIFI_DEVICES
    return permissions
}

private fun wishlistNearbyRadiosEnabled(context: Context): Boolean {
    val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    val bluetoothEnabled = bluetoothManager?.adapter?.isEnabled == true
    val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val wifiEnabled = wifiManager?.isWifiEnabled == true
    return bluetoothEnabled && wifiEnabled
}
