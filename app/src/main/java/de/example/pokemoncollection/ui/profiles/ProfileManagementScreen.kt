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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import de.example.pokemoncollection.ui.common.AppButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import de.example.pokemoncollection.ui.common.OutlinedIconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import de.example.pokemoncollection.data.local.ProfileSummary
import de.example.pokemoncollection.data.profile.NearbyDevice

@Composable
fun ProfileManagementScreen(
    onProfileContextChanged: () -> Unit = {},
    modifier: Modifier = Modifier,
    profilesViewModel: ProfilesViewModel = viewModel()
) {
    val uiState by profilesViewModel.uiState.collectAsState()
    val nearbyState by profilesViewModel.nearbyState.collectAsState()
    val context = LocalContext.current


    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ProfileSummary?>(null) }
    var deletingProfile by remember { mutableStateOf<ProfileSummary?>(null) }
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
        val requiredPermissions = nearbyRuntimePermissions()
        val missingPermissions = requiredPermissions.filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            pendingNearbyAction = action
            permissionLauncher.launch(missingPermissions.toTypedArray())
            return
        }

        if (!areNearbyRadiosEnabled(context)) {
            permissionMessage = "Bluetooth und WLAN in den Android-Schnelleinstellungen aktivieren. Die App kann sie nicht selbst einschalten."
            return
        }

        permissionMessage = null
        action()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Profile".localized(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        if (uiState.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            uiState.profiles.forEach { profile ->
                ProfileCard(
                    profile = profile,
                    isActive = profile.profileId == uiState.activeProfileId,
                    onSend = { startNearbyAction { profilesViewModel.startSending(profile.profileId) } },
                    canSend = !nearbyState.isActive && !nearbyState.isConnecting && !nearbyState.isTransferring,
                    onActivate = {
                        profilesViewModel.activateProfile(profile.profileId) {
                            onProfileContextChanged()
                        }
                    },
                    onRename = { editingProfile = profile },
                    onDelete = { deletingProfile = profile },
                    canDelete = uiState.profiles.size > 1 && profile.profileId != uiState.activeProfileId
                )
            }
        }

        OutlinedButton(
            onClick = { showCreateDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Neues Profil erstellen".localized())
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Profil empfangen".localized(),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedButton(
                onClick = { startNearbyAction { profilesViewModel.startReceiving() } },
                modifier = Modifier.fillMaxWidth(),
                enabled = !nearbyState.isActive && !nearbyState.isConnecting && !nearbyState.isTransferring
            ) {
                Text("Empfangen".localized())
            }

            permissionMessage?.let { message ->
                Text(
                    text = message.localized(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            nearbyState.statusMessage
                ?.takeUnless { it.contains("importiert.") || it.contains("erfolgreich gesendet.") || it == "Übertragung beendet." }
                ?.let { message ->
                    Text(
                        text = message.localized(),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            nearbyState.errorMessage?.let { message ->
                Text(
                    text = message.localized(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (nearbyState.pendingEndpointId != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Verbindung mit ${nearbyState.connectedDeviceName ?: "anderem Gerät"}".localized(),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text("Code auf beiden Geräten vergleichen:".localized())
                        Text(
                            text = nearbyState.authenticationDigits ?: "------",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppButton(
                                onClick = profilesViewModel::acceptNearbyConnection,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Code stimmt".localized())
                            }
                            OutlinedButton(
                                onClick = profilesViewModel::rejectNearbyConnection,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Ablehnen".localized())
                            }
                        }
                    }
                }
            }

            nearbyState.progressPercent
                ?.takeIf { nearbyState.isTransferring }
                ?.let { progressPercent ->
                    LinearProgressIndicator(
                        progress = { progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "$progressPercent%",
                        style = MaterialTheme.typography.labelSmall
                    )
                }

            if (nearbyState.discoveredDevices.isNotEmpty()) {
                Text(
                    text = "Gefundene Geräte".localized(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                nearbyState.discoveredDevices.forEach { device ->
                    NearbyDeviceRow(
                        device = device,
                        enabled = !nearbyState.isConnecting,
                        onClick = { profilesViewModel.connectToDevice(device.endpointId) }
                    )
                }
            }

            if (nearbyState.isActive || nearbyState.isConnecting || nearbyState.isTransferring) {
                OutlinedButton(
                    onClick = profilesViewModel::stopNearbyTransfer,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Übertragung beenden".localized())
                }
            }

        }
    }

    if (showCreateDialog) {
        ProfileNameDialog(
            title = "Neues Profil".localized(),
            initialName = "",
            confirmLabel = "Erstellen".localized(),
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                profilesViewModel.createProfile(name)
                showCreateDialog = false
            }
        )
    }

    editingProfile?.let { profile ->
        ProfileNameDialog(
            title = "Profil umbenennen".localized(),
            initialName = profile.name,
            confirmLabel = "Speichern".localized(),
            onDismiss = { editingProfile = null },
            onConfirm = { name ->
                profilesViewModel.renameProfile(profile.profileId, name)
                editingProfile = null
            }
        )
    }

    deletingProfile?.let { profile ->
        AlertDialog(
            onDismissRequest = { deletingProfile = null },
            title = { Text("Profil löschen?".localized()) },
            text = {
                Text(
                    "Das Profil '${profile.name}' und alle darin gespeicherten Karten werden endgültig gelöscht.".localized()
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        profilesViewModel.deleteProfile(profile.profileId) {
                            if (profile.profileId == uiState.activeProfileId) {
                                onProfileContextChanged()
                            }
                        }
                        deletingProfile = null
                    }
                ) {
                    Text("Löschen".localized(), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingProfile = null }) {
                    Text("Abbrechen".localized())
                }
            }
        )
    }
}

@Composable
private fun ProfileCard(
    profile: ProfileSummary,
    isActive: Boolean,
    onSend: () -> Unit,
    canSend: Boolean,
    onActivate: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    canDelete: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${profile.totalCardCount} Karten · ${profile.uniqueCardCount} verschiedene Einträge".localized(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isActive) {
                    Text(
                        text = "Aktiv".localized(),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedIconButton(
                    onClick = onActivate,
                    enabled = !isActive,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isActive) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.RadioButtonUnchecked
                        },
                        contentDescription = if (isActive) {
                            "Ausgewähltes Profil".localized()
                        } else {
                            "Profil auswählen".localized()
                        }
                    )
                }
                OutlinedIconButton(onClick = onSend, enabled = canSend, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Profil senden".localized()
                    )
                }
                OutlinedIconButton(onClick = onRename, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Profil umbenennen".localized()
                    )
                }
                OutlinedIconButton(
                    onClick = onDelete,
                    enabled = canDelete,
                    modifier = Modifier.weight(1f)
                ) {
                    val deleteIconTint = if (canDelete) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Profil löschen".localized(),
                            tint = deleteIconTint,
                            modifier = Modifier.size(24.dp)
                        )
                        if (!canDelete) {
                            Canvas(Modifier.size(30.dp)) {
                                drawLine(
                                    color = deleteIconTint,
                                    start = Offset(0f, size.height),
                                    end = Offset(size.width, 0f),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyDeviceRow(
    device: NearbyDevice,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = device.name,
                modifier = Modifier.weight(1f),
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Verbinden ›".localized(),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun ProfileNameDialog(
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
                label = { Text("Profilname".localized()) }
            )
        },
        confirmButton = {
            OutlinedButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Abbrechen".localized())
            }
        }
    )
}

private fun nearbyRuntimePermissions(): List<String> {
    val permissions = mutableListOf<String>()

    if (Build.VERSION.SDK_INT <= 32) {
        permissions += Manifest.permission.ACCESS_COARSE_LOCATION
        if (Build.VERSION.SDK_INT >= 29) {
            permissions += Manifest.permission.ACCESS_FINE_LOCATION
        }
        permissions += Manifest.permission.READ_EXTERNAL_STORAGE
    }

    if (Build.VERSION.SDK_INT >= 31) {
        permissions += "android.permission.BLUETOOTH_ADVERTISE"
        permissions += "android.permission.BLUETOOTH_CONNECT"
        permissions += "android.permission.BLUETOOTH_SCAN"
    }

    if (Build.VERSION.SDK_INT >= 33) {
        permissions += "android.permission.NEARBY_WIFI_DEVICES"
    }

    if (Build.VERSION.SDK_INT >= 37) {
        permissions += "android.permission.ACCESS_LOCAL_NETWORK"
    }

    return permissions.distinct()
}

private fun areNearbyRadiosEnabled(context: Context): Boolean {
    return try {
        val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
        val bluetoothEnabled = bluetoothManager?.adapter?.isEnabled == true
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiEnabled = wifiManager?.isWifiEnabled == true
        bluetoothEnabled && wifiEnabled
    } catch (_: SecurityException) {
        false
    } catch (_: Exception) {
        false
    }
}
