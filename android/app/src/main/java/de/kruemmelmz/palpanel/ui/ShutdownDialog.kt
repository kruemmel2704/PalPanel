package de.kruemmelmz.palpanel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private val PRESETS = listOf(10, 60, 300, 600)

/** Geordnetes Herunterfahren mit Countdown oder – nach Rückfrage – Sofort-Stopp ohne Speichern. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShutdownDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    var seconds by remember { mutableStateOf("60") }
    var message by remember { mutableStateOf("") }
    var force by remember { mutableStateOf(false) }

    if (force) {
        ConfirmDialog(
            "Sofort-Stopp?",
            "Der Server wird ohne Speichern beendet. Fortschritt seit dem letzten Speichern geht verloren. Nur für einen hängenden Server gedacht.",
            "Sofort beenden",
            { vm.run("Sofort-Stopp") { vm.api.forceStop().message } },
            { force = false; onDismiss() },
            destructive = true,
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Server herunterfahren") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Die Spieler bekommen die Nachricht, nach Ablauf der Zeit speichert der Server und beendet sich. Er bleibt danach aus.",
                    style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRESETS.forEach { p ->
                        FilterChip(selected = seconds == p.toString(), onClick = { seconds = p.toString() },
                            label = { Text(if (p < 60) "$p s" else "${p / 60} min") })
                    }
                }
                OutlinedTextField(seconds, { seconds = it.filter(Char::isDigit).take(4) }, label = { Text("Sekunden (0–3600)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(message, { message = it }, label = { Text("Nachricht an die Spieler") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), placeholder = { Text("Server fährt in ${seconds.ifBlank { "0" }} s herunter") })
                HorizontalDivider()
                TextButton(onClick = { force = true }) {
                    Text("Sofort-Stopp (ohne Speichern) …", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val s = (seconds.toIntOrNull() ?: 60).coerceIn(0, 3600)
                val m = message.trim().ifBlank { "Server faehrt in $s Sekunden herunter" }
                onDismiss()
                vm.run("Herunterfahren") { vm.api.shutdown(s, m).message }
            }) { Text("Herunterfahren") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
