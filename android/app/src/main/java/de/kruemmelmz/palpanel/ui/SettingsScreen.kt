package de.kruemmelmz.palpanel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import de.kruemmelmz.palpanel.data.Diagnostics
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun SettingsScreen(vm: MainViewModel, onOpenWorld: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var cfg by remember { mutableStateOf<JsonObject?>(null) }
    var diag by remember { mutableStateOf<Diagnostics?>(null) }
    var autoRestart by remember { mutableStateOf(false) }
    var backupHours by remember { mutableStateOf("") }
    var backupKeep by remember { mutableStateOf("") }
    var maxPlayers by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(vm.settings.refreshSeconds.toString()) }

    fun applyCfg(c: JsonObject) {
        cfg = c
        autoRestart = c["autoRestartOnCrash"]?.jsonPrimitive?.booleanOrNull ?: false
        backupHours = c["autoBackupIntervalHours"]?.jsonPrimitive?.intOrNull?.toString() ?: ""
        backupKeep = c["autoBackupKeep"]?.jsonPrimitive?.intOrNull?.toString() ?: ""
        maxPlayers = c["maxPlayers"]?.jsonPrimitive?.intOrNull?.toString() ?: ""
    }

    LaunchedEffect(Unit) {
        runCatching { vm.api.config() }.onSuccess { applyCfg(it) }.onFailure { vm.toast("Einstellungen: ${it.message}") }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ElevatedCard(onClick = onOpenWorld, modifier = Modifier.fillMaxWidth()) {
            ListItem(
                leadingContent = { Icon(Icons.Filled.Public, null, tint = MaterialTheme.colorScheme.primary) },
                headlineContent = { Text("Welt-Einstellungen") },
                supportingContent = { Text("Alle Raten und Regeln des Servers (live, nur lesen)") },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            )
        }

        SectionTitle("Server-Automatik")
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Neustart bei Absturz")
                        Text("Panel startet den Server neu, wenn er unerwartet endet", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(autoRestart, { autoRestart = it })
                }
                OutlinedTextField(backupHours, { backupHours = it.filter(Char::isDigit) }, label = { Text("Automatische Sicherung alle … Stunden (0 = aus)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(backupKeep, { backupKeep = it.filter(Char::isDigit) }, label = { Text("Automatische Sicherungen aufbewahren") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(maxPlayers, { maxPlayers = it.filter(Char::isDigit) }, label = { Text("Max. Spieler (Anzeige)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Button(
                    enabled = cfg != null,
                    onClick = {
                        val c = cfg ?: return@Button
                        val updated = JsonObject(c.toMutableMap().apply {
                            put("autoRestartOnCrash", JsonPrimitive(autoRestart))
                            backupHours.toIntOrNull()?.let { put("autoBackupIntervalHours", JsonPrimitive(it)) }
                            backupKeep.toIntOrNull()?.let { put("autoBackupKeep", JsonPrimitive(it)) }
                            maxPlayers.toIntOrNull()?.let { put("maxPlayers", JsonPrimitive(it)) }
                        })
                        vm.run("Einstellungen") { applyCfg(vm.api.saveConfig(updated)); "Einstellungen gespeichert" }
                    },
                ) { Text("Speichern") }
            }
        }

        SectionTitle("Verbindungstest")
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(8.dp)) {
                diag?.let { d ->
                    DiagRow("Server-Prozess", d.processRunning, d.processDetails)
                    HorizontalDivider()
                    DiagRow("REST-API", d.restApiReachable, d.restApiDetails)
                    HorizontalDivider()
                    DiagRow("RCON", d.rconReachable, d.rconDetails)
                }
                OutlinedButton(onClick = {
                    scope.launch { runCatching { vm.api.diagnostics() }.onSuccess { diag = it }.onFailure { vm.toast("Test: ${it.message}") } }
                }, modifier = Modifier.padding(8.dp)) { Text("Verbindung prüfen") }
            }
        }

        SectionTitle("App")
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Panel: ${vm.settings.serverUrl}", style = MaterialTheme.typography.bodyMedium)
                Text("Anmeldung: ${if (vm.settings.useToken) "API-Token" else "Passwort (Sitzung 7 Tage, verlängert sich bei Nutzung)"}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(refresh, { refresh = it.filter(Char::isDigit); it.toIntOrNull()?.let { s -> vm.settings.refreshSeconds = s } },
                    label = { Text("Aktualisierung alle … Sekunden (2–60)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedButton(onClick = vm::logout) { Text("Abmelden") }
            }
        }

        if (!vm.settings.useToken) {
            SectionTitle("Panel-Passwort ändern")
            PasswordCard(vm)
        }
    }
}

@Composable
private fun DiagRow(title: String, ok: Boolean, details: String) {
    ListItem(
        leadingContent = {
            Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error, null, tint = if (ok) OnlineGreen else OfflineRed)
        },
        headlineContent = { Text(title) },
        supportingContent = { Text(details, style = MaterialTheme.typography.bodySmall) },
    )
}

@Composable
private fun PasswordCard(vm: MainViewModel) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("Aktuelles Passwort", current) { v: String -> current = v },
                Triple("Neues Passwort (min. 10 Zeichen)", new) { v: String -> new = v },
                Triple("Neues Passwort wiederholen", repeat) { v: String -> repeat = v },
            ).forEach { (label, value, set) ->
                OutlinedTextField(value, set, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            }
            Button(enabled = current.isNotBlank() && new.length >= 10 && new == repeat, onClick = {
                val c = current; val n = new
                current = ""; new = ""; repeat = ""
                vm.run("Passwort") { vm.api.changePassword(c, n).message }
            }) { Text("Passwort ändern") }
        }
    }
}
