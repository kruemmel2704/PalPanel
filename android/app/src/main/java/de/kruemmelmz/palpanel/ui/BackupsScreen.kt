package de.kruemmelmz.palpanel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.kruemmelmz.palpanel.data.BackupInfo
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

private fun when_(b: BackupInfo): String {
    // Zeitpunkt aus dem Dateinamen (UTC) – zuverlässiger als das Dateidatum
    val m = Regex("""palworld_backup_(\d{8})_(\d{6})""").find(b.id)
    return runCatching {
        val (d, t) = m!!.destructured
        OffsetDateTime.parse("${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6, 8)}T${t.substring(0, 2)}:${t.substring(2, 4)}:${t.substring(4, 6)}Z")
            .atZoneSameInstant(ZoneId.systemDefault()).format(FMT)
    }.getOrDefault(b.createdAt)
}

private fun label(b: BackupInfo): String {
    val tag = b.id.replace(Regex("""^palworld_backup_\d{8}_\d{6}_"""), "")
    return when (tag) {
        "auto" -> "Automatisch"
        "manuell" -> "Manuell"
        "vor-update" -> "Vor Update"
        "vor-wiederherstellung" -> "Vor Wiederherstellung"
        else -> tag.replace('_', ' ')
    }
}

@Composable
fun BackupsScreen(vm: MainViewModel) {
    val backups by vm.backups.collectAsState()
    val busy by vm.busy.collectAsState()
    var restore by remember { mutableStateOf<BackupInfo?>(null) }
    var delete by remember { mutableStateOf<BackupInfo?>(null) }
    var create by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.loadBackups() }
    LaunchedEffect(busy) { if (!busy) vm.loadBackups() }

    Box(Modifier.fillMaxSize()) {
        if (backups.isEmpty()) {
            Text("Noch keine Sicherungen.", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(backups, key = { it.id }) { b ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Archive, null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(when_(b)) },
                        supportingContent = { Text("${label(b)} · ${b.sizeFormatted}") },
                        trailingContent = {
                            Column {
                                IconButton(onClick = { restore = b }, enabled = !busy) { Icon(Icons.Filled.Restore, "Wiederherstellen") }
                                IconButton(onClick = { delete = b }, enabled = !busy) {
                                    Icon(Icons.Filled.Delete, "Löschen", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        },
                    )
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { create = true },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("Sicherung erstellen") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            expanded = !busy,
        )
    }

    restore?.let { b ->
        ConfirmDialog("Sicherung wiederherstellen?",
            "${when_(b)} (${label(b)})\n\nEin laufender Server wird gestoppt, der aktuelle Stand vorher gesichert und der Server danach wieder gestartet.",
            "Wiederherstellen", { vm.run("Wiederherstellung") { vm.api.restoreBackup(b.id).message } }, { restore = null }, destructive = true)
    }
    delete?.let { b ->
        ConfirmDialog("Sicherung löschen?", "${when_(b)} (${label(b)}, ${b.sizeFormatted}) wird endgültig gelöscht.", "Löschen",
            { vm.run("Löschen") { vm.api.deleteBackup(b.id).message } }, { delete = null }, destructive = true)
    }
    if (create) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { create = false },
            title = { Text("Sicherung erstellen") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Name (optional)") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    create = false
                    vm.run("Sicherung") { "Sicherung erstellt (${vm.api.createBackup(name).sizeFormatted})" }
                }) { Text("Erstellen") }
            },
            dismissButton = { TextButton(onClick = { create = false }) { Text("Abbrechen") } },
        )
    }
}
