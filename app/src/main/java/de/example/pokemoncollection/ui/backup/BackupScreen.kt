package de.example.pokemoncollection.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import de.example.pokemoncollection.ui.common.AppButton
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import de.example.pokemoncollection.ui.common.OutlinedIconButton
import de.example.pokemoncollection.ui.common.InfoIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import de.example.pokemoncollection.data.backup.BackupImportMode

@Composable
fun BackupScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    backupViewModel: BackupViewModel = viewModel()
) {
    val uiState by backupViewModel.uiState.collectAsState()
    var showImportConfirmation by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            backupViewModel.exportBackup(uri)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            backupViewModel.inspectBackup(uri)
        }
    }

    val directoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            backupViewModel.setBackupDirectory(uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedIconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Zurück"
                )
            }

            Text(
                text = "Backup & Wiederherstellung",
                style = MaterialTheme.typography.headlineSmall
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Manuelles Backup",
                    style = MaterialTheme.typography.titleMedium
                )

                AppButton(
                    onClick = {
                        exportLauncher.launch("pkmn-scanner-backup.zip")
                    },
                    enabled = !uiState.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Backup erstellen")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Automatische Backups",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium
                    )
                    InfoIconButton(
                        title = "Automatische Backups",
                        description = "Das erste Backup wird nach Ablauf des gewählten Intervalls erstellt. Bei Erreichen des Limits ersetzt das älteste automatische Backup. Die Sicherung läuft, solange Android den App-Prozess aktiv hält; Energiesparmodi können sie verzögern. Nach einem App-Neustart wird sie fortgesetzt."
                    )
                }

                Text(
                    text = "Speicherort",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = uiState.autoBackupSettings.directoryName?.let {
                        "Ordner: $it"
                    } ?: "Kein Speicherort gewählt",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { directoryLauncher.launch(null) },
                    enabled = !uiState.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (uiState.autoBackupSettings.directoryUri == null) {
                            "Ordner wählen"
                        } else {
                            "Ordner ändern"
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.autoBackupSettings.isEnabled) "Ein" else "Aus",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = uiState.autoBackupSettings.isEnabled,
                        onCheckedChange = backupViewModel::setAutoBackupEnabled,
                        enabled = !uiState.isBusy &&
                            uiState.autoBackupSettings.directoryUri != null
                    )
                }

                Text(
                    text = "Intervall: ${uiState.autoBackupSettings.intervalMinutes} Min.",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = uiState.autoBackupSettings.intervalMinutes.toFloat(),
                    onValueChange = { backupViewModel.setAutoBackupInterval(it.toInt()) },
                    valueRange = 1f..30f,
                    steps = 28,
                    enabled = !uiState.isBusy
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("1 Min.", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.weight(1f))
                    Text("30 Min.", style = MaterialTheme.typography.labelSmall)
                }

                Text(
                    text = "Max. Backups: ${uiState.autoBackupSettings.maxBackups}",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = uiState.autoBackupSettings.maxBackups.toFloat(),
                    onValueChange = { backupViewModel.setAutoBackupMaxCount(it.toInt()) },
                    valueRange = 1f..10f,
                    steps = 8,
                    enabled = !uiState.isBusy
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("1 Backup", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.weight(1f))
                    Text("10 Backups", style = MaterialTheme.typography.labelSmall)
                }

                val lastBackupAt = uiState.autoBackupSettings.lastBackupAtMillis
                Text(
                    text = lastBackupAt?.let {
                        "Letztes Backup: " +
                            SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.getDefault()).format(Date(it))
                    } ?: "Noch kein Backup erstellt",
                    style = MaterialTheme.typography.bodySmall
                )
                uiState.autoBackupSettings.lastError?.let { error ->
                    Text(
                        text = "Fehler: $error",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Backup importieren",
                    style = MaterialTheme.typography.titleMedium
                )

                OutlinedButton(
                    onClick = {
                        importLauncher.launch(arrayOf("*/*"))
                    },
                    enabled = !uiState.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Backup auswählen")
                }
            }
        }

        uiState.message?.takeIf { uiState.messageIsError }?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (uiState.isBusy) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()

                Text(
                    text = "Vorgang läuft ...",
                    modifier = Modifier.padding(start = 12.dp)
                )
            }
        }

        uiState.preview?.let { preview ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Backup-Vorschau",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text("Erstellt: ${preview.manifest.createdAt}")
                    Text("Einträge: ${preview.uniqueCardCount}")
                    Text("Karten gesamt: ${preview.totalCardCount}")

                    Text(
                        text = "Importmodus",
                        style = MaterialTheme.typography.titleSmall
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = uiState.importMode == BackupImportMode.MERGE,
                            onClick = {
                                backupViewModel.setImportMode(BackupImportMode.MERGE)
                            },
                            enabled = !uiState.isBusy
                        )

                        Column {
                            Text("Zusammenführen")
                            Text(
                                text = "Neue Einträge ergänzen, vorhandene Mengen addieren.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = uiState.importMode == BackupImportMode.RESTORE,
                            onClick = {
                                backupViewModel.setImportMode(BackupImportMode.RESTORE)
                            },
                            enabled = !uiState.isBusy
                        )

                        Column {
                            Text("Wiederherstellen")
                            Text(
                                text = "Ersetzt die aktuelle Sammlung vollständig.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Text(
                        text = when (uiState.importMode) {
                            BackupImportMode.MERGE ->
                                "Erneuter Import addiert die Mengen erneut."

                            BackupImportMode.RESTORE ->
                                "Die bisherige Sammlung wird unwiderruflich ersetzt."
                        },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    AppButton(
                        onClick = {
                            showImportConfirmation = true
                        },
                        enabled = !uiState.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Importieren")
                    }

                    OutlinedButton(
                        onClick = backupViewModel::clearPreview,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Abbrechen")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }

    if (showImportConfirmation) {
        val isRestore = uiState.importMode == BackupImportMode.RESTORE

        AlertDialog(
            onDismissRequest = {
                showImportConfirmation = false
            },
            title = {
                Text(
                    if (isRestore) {
                        "Sammlung ersetzen?"
                    } else {
                        "Backup importieren?"
                    }
                )
            },
            text = {
                Text(
                    if (isRestore) {
                        "Die bisherige Sammlung wird unwiderruflich durch das Backup ersetzt."
                    } else {
                        "Die Kartenmengen werden zur bestehenden Sammlung addiert."
                    }
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        showImportConfirmation = false
                        backupViewModel.importBackup()
                    }
                ) {
                    Text("Bestätigen")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showImportConfirmation = false
                    }
                ) {
                    Text("Abbrechen")
                }
            }
        )
    }
}
