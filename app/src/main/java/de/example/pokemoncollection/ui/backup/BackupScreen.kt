package de.example.pokemoncollection.ui.backup

import de.example.pokemoncollection.localized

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
                    contentDescription = "Zurück".localized()
                )
            }

            Text(
                text = "Backup & Wiederherstellung".localized(),
                style = MaterialTheme.typography.headlineSmall
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Manuelles Backup".localized(),
                    style = MaterialTheme.typography.titleMedium
                )

                AppButton(
                    onClick = {
                        exportLauncher.launch("pkmn-scanner-backup.zip")
                    },
                    enabled = !uiState.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Backup erstellen".localized())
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
                        text = "Automatische Backups".localized(),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium
                    )
                    InfoIconButton(
                        title = "Automatische Backups".localized(),
                        description = "Das erste Backup wird nach Ablauf des gewählten Intervalls erstellt. Bei Erreichen des Limits ersetzt das älteste automatische Backup. Die Sicherung läuft, solange Android den App-Prozess aktiv hält; Energiesparmodi können sie verzögern. Nach einem App-Neustart wird sie fortgesetzt.".localized()
                    )
                }

                Text(
                    text = "Speicherort".localized(),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = uiState.autoBackupSettings.directoryName?.let {
                        val displayName = if (it == "Ausgewählter Ordner") it.localized() else it
                        "Ordner: $displayName".localized()
                    } ?: "Kein Speicherort gewählt".localized(),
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
                            "Ordner wählen".localized()
                        } else {
                            "Ordner ändern".localized()
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.autoBackupSettings.isEnabled) "Ein".localized() else "Aus".localized(),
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
                    text = "Intervall: ${uiState.autoBackupSettings.intervalMinutes} Min.".localized(),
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
                    Text("1 Min.".localized(), style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.weight(1f))
                    Text("30 Min.".localized(), style = MaterialTheme.typography.labelSmall)
                }

                Text(
                    text = "Max. Backups: ${uiState.autoBackupSettings.maxBackups}".localized(),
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
                    Text("1 Backup".localized(), style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.weight(1f))
                    Text("10 Backups".localized(), style = MaterialTheme.typography.labelSmall)
                }

                val lastBackupAt = uiState.autoBackupSettings.lastBackupAtMillis
                Text(
                    text = lastBackupAt?.let {
                        ("Letztes Backup: " +
                            SimpleDateFormat(
                                if (de.example.pokemoncollection.AppLanguageState.current == de.example.pokemoncollection.AppLanguage.GERMAN) {
                                    "dd.MM.yyyy, HH:mm"
                                } else {
                                    "MMM d, yyyy, h:mm a"
                                },
                                if (de.example.pokemoncollection.AppLanguageState.current == de.example.pokemoncollection.AppLanguage.GERMAN) Locale.GERMANY else Locale.US
                            ).format(Date(it))).localized()
                    } ?: "Noch kein Backup erstellt".localized(),
                    style = MaterialTheme.typography.bodySmall
                )
                uiState.autoBackupSettings.lastError?.let { error ->
                    Text(
                        text = "Fehler: $error".localized(),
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
                    text = "Backup importieren".localized(),
                    style = MaterialTheme.typography.titleMedium
                )

                OutlinedButton(
                    onClick = {
                        importLauncher.launch(arrayOf("*/*"))
                    },
                    enabled = !uiState.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Backup auswählen".localized())
                }
            }
        }

        uiState.message?.takeIf { uiState.messageIsError }?.let { message ->
            Text(
                text = message.localized(),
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
                    text = "Vorgang läuft ...".localized(),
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
                        text = "Backup-Vorschau".localized(),
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text("Erstellt: ${preview.manifest.createdAt}".localized())
                    Text("${"Profile".localized()}: ${preview.profiles.size}")
                    Text("${"Wunschlisten".localized()}: ${preview.wishlists.wishlists.size}")
                    Text("Einträge: ${preview.uniqueCardCount}".localized())
                    Text("Karten gesamt: ${preview.totalCardCount}".localized())

                    Text(
                        text = "Importmodus".localized(),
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
                            Text("Zusammenführen".localized())
                            Text(
                                text = "Neue Profile und Wunschlisten ergänzen; bei gleichen Kartenvarianten gilt die höhere Menge.".localized(),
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
                            Text("Wiederherstellen".localized())
                            Text(
                                text = "Ersetzt alle Profile, Wunschlisten und Preiseinstellungen vollständig.".localized(),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Text(
                        text = when (uiState.importMode) {
                            BackupImportMode.MERGE ->
                                "Wiederholter Import derselben Sicherung erhöht die Mengen nicht erneut.".localized()

                            BackupImportMode.RESTORE ->
                                "Alle vorhandenen Profile, Wunschlisten und Preiseinstellungen werden unwiderruflich ersetzt.".localized()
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
                        Text("Importieren".localized())
                    }

                    OutlinedButton(
                        onClick = backupViewModel::clearPreview,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Abbrechen".localized())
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
                        "Sammlung ersetzen?".localized()
                    } else {
                        "Backup importieren?".localized()
                    }
                )
            },
            text = {
                Text(
                    if (isRestore) {
                        "Alle vorhandenen Profile, Wunschlisten und Preiseinstellungen werden unwiderruflich durch das Backup ersetzt.".localized()
                    } else {
                        "Profile und Wunschlisten werden zusammengeführt; bei gleichen Kartenvarianten gilt die höhere Menge.".localized()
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
                    Text("Bestätigen".localized())
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showImportConfirmation = false
                    }
                ) {
                    Text("Abbrechen".localized())
                }
            }
        )
    }
}
