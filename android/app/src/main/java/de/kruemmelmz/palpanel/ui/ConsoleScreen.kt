package de.kruemmelmz.palpanel.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val QUICK = listOf("ShowPlayers", "Info", "Save")

@Composable
fun ConsoleScreen(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text("RCON") })
            Tab(tab == 1, { tab = 1 }, text = { Text("Server-Protokoll") })
        }
        if (tab == 0) RconPane(vm) else LogPane(vm)
    }
}

@Composable
private fun RconPane(vm: MainViewModel) {
    val lines = remember { mutableStateListOf<String>() }
    var cmd by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()

    fun send(c: String) {
        val command = c.trim(); if (command.isEmpty()) return
        lines += "> $command"
        scope.launch {
            val out = runCatching { vm.api.rcon(command) }
                .fold({ if (it.success) it.output.ifBlank { it.message } else "Fehler: ${it.message}" }, { "Fehler: ${it.message}" })
            lines += out.trimEnd()
            list.animateScrollToItem((lines.size - 1).coerceAtLeast(0))
        }
    }

    Column(Modifier.fillMaxSize().imePadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(Modifier.weight(1f).fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            LazyColumn(Modifier.fillMaxSize().padding(12.dp), state = list) {
                if (lines.isEmpty()) item {
                    Text("Befehle werden per RCON an den Server geschickt.\nPalworld unterstützt per RCON nur wenige Befehle (z. B. Info, ShowPlayers, Save, Broadcast).",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(lines) { l ->
                    Text(l, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        color = if (l.startsWith(">")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QUICK.forEach { q -> SuggestionChip(onClick = { send(q) }, label = { Text(q) }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(cmd, { cmd = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("RCON-Befehl") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(cmd); cmd = "" }))
            IconButton(onClick = { send(cmd); cmd = "" }, enabled = cmd.isNotBlank()) { Icon(Icons.AutoMirrored.Filled.Send, "Senden") }
        }
    }
}

@Composable
private fun LogPane(vm: MainViewModel) {
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { vm.api.logs(200) }
                .onSuccess { lines = it; err = null; if (it.isNotEmpty()) list.scrollToItem(it.size - 1) }
                .onFailure { err = it.message }
            kotlinx.coroutines.delay(5000)
        }
    }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), state = list) {
        err?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        items(lines) { l ->
            // Zeitstempel und Rechnername abschneiden, damit mehr vom Text sichtbar ist
            val short = l.substringAfter("]: ", l)
            Text(short, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 1.dp))
        }
    }
}
