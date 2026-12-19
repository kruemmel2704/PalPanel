package de.kruemmelmz.palpanel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExperimentalMaterial3Api
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(vm: MainViewModel) {
    val s by vm.status.collectAsState()
    val err by vm.error.collectAsState()
    val busy by vm.busy.collectAsState()
    val upd by vm.update.collectAsState()
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var broadcast by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.loadUpdate() }

    val online = s?.isOnline == true

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { scope.launch { refreshing = true; vm.refreshStatus(); vm.loadUpdate(); refreshing = false } },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            err?.let {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }

            // Kopf: Name, Status, Steuerung
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(online)
                        Spacer(Modifier.width(10.dp))
                        Text(s?.serverName?.ifBlank { null } ?: "Palworld-Server", style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(if (online) "Online" else "Offline") })
                    }
                    Text(
                        buildString {
                            append("Version ${s?.serverVersion?.ifBlank { null } ?: "–"}")
                            if (online && (s?.serverFps ?: 0) > 0) append(" · ${s?.serverFps} FPS")
                            if (online && (s?.inGameDays ?: 0) > 0) append(" · Tag ${s?.inGameDays}")
                        },
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!online) {
                            Button(onClick = { vm.run("Start") { vm.api.start().message } }, enabled = !busy && s != null,
                                colors = ButtonDefaults.buttonColors(containerColor = OnlineGreen)) {
                                Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Starten")
                            }
                        } else {
                            Button(onClick = { confirm = "stop" }, enabled = !busy,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                                Icon(Icons.Filled.Stop, null); Spacer(Modifier.width(6.dp)); Text("Stoppen")
                            }
                            FilledTonalButton(onClick = { confirm = "restart" }, enabled = !busy) {
                                Icon(Icons.Filled.RestartAlt, null); Spacer(Modifier.width(6.dp)); Text("Neustart")
                            }
                        }
                        OutlinedButton(onClick = { vm.run("Speichern") { vm.api.saveWorld().message } }, enabled = !busy && online) {
                            Icon(Icons.Filled.Save, null); Spacer(Modifier.width(6.dp)); Text("Welt speichern")
                        }
                        if (online) OutlinedButton(onClick = { confirm = "shutdown" }, enabled = !busy) {
                            Icon(Icons.Filled.PowerSettingsNew, null); Spacer(Modifier.width(6.dp)); Text("Herunterfahren …")
                        }
                    }
                }
            }

            // Kennzahlen
            val st = s
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("Spieler", if (online) "${st?.playerCount ?: 0} / ${st?.maxPlayers ?: 32}" else "–", Icons.Filled.Group,
                    Modifier.weight(1f), subtitle = if (online) "${(st?.maxPlayers ?: 0) - (st?.playerCount ?: 0)} frei" else "Server aus",
                    progress = if (online) (st?.playerCount ?: 0).toFloat() / (st?.maxPlayers ?: 32).coerceAtLeast(1) else null)
                MetricCard("Laufzeit", if (online) st?.uptimeFormatted ?: "–" else "Offline", Icons.Filled.Schedule, Modifier.weight(1f),
                    accent = if (online) OnlineGreen else OfflineRed)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("CPU (Palworld)", if (online) "%.1f %%".format(st?.cpuPercent ?: 0.0) else "–", Icons.Filled.Memory,
                    Modifier.weight(1f), progress = if (online) ((st?.cpuPercent ?: 0.0) / 100).toFloat() else null, accent = WarnAmber)
                MetricCard("RAM", if (online) "%.1f GB".format((st?.memoryUsedMb ?: 0.0) / 1024) else "–", Icons.Filled.Storage,
                    Modifier.weight(1f), subtitle = if (online) "%.0f %% von %.0f GB".format(st?.memoryPercent ?: 0.0, (st?.memoryTotalMb ?: 0.0) / 1024) else null,
                    progress = if (online) ((st?.memoryPercent ?: 0.0) / 100).toFloat() else null)
            }
            if (online) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("Server-FPS", "${st?.serverFps ?: 0}", Icons.Filled.Speed, Modifier.weight(1f),
                    accent = if ((st?.serverFps ?: 0) in 1..29) OfflineRed else OnlineGreen)
                MetricCard("Ingame-Tag", "${st?.inGameDays ?: 0}", Icons.Filled.WbSunny, Modifier.weight(1f), accent = WarnAmber)
            }
            if (online) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("Ø Server-FPS", "%.1f".format(st?.serverFpsAverage ?: 0.0), Icons.Filled.Timeline, Modifier.weight(1f),
                    subtitle = "%.1f ms pro Frame".format(st?.serverFrameTimeMs ?: 0.0),
                    accent = if ((st?.serverFpsAverage ?: 60.0) < 30) OfflineRed else OnlineGreen)
                MetricCard("Basen", if ((st?.baseCampCount ?: -1) >= 0) "${st?.baseCampCount}" else "–", Icons.Filled.Home,
                    Modifier.weight(1f), subtitle = "auf dem Server")
            }

            // Nachricht an alle
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Nachricht an alle Spieler", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = broadcast, onValueChange = { broadcast = it }, singleLine = true,
                            placeholder = { Text("z. B. Neustart in 10 Minuten") }, modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                val m = broadcast.trim(); if (m.isNotEmpty()) { vm.run("Nachricht") { vm.api.broadcast(m).message }; broadcast = "" }
                            }),
                        )
                        IconButton(onClick = {
                            val m = broadcast.trim(); if (m.isNotEmpty()) { vm.run("Nachricht") { vm.api.broadcast(m).message }; broadcast = "" }
                        }, enabled = online && broadcast.isNotBlank()) { Icon(Icons.AutoMirrored.Filled.Send, "Senden") }
                    }
                }
            }

            // Update
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Server-Update (steamcmd)", style = MaterialTheme.typography.titleSmall)
                    Text("Installierter Build: ${upd?.installedBuildId ?: "unbekannt"}", style = MaterialTheme.typography.bodyMedium)
                    upd?.lastMessage?.takeIf { upd?.running != true }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall,
                            color = if (upd?.lastSuccess == true) OnlineGreen else MaterialTheme.colorScheme.error)
                    }
                    if (upd?.running == true) {
                        Text("Läuft: ${upd?.phase}", color = MaterialTheme.colorScheme.primary)
                        Text(upd?.log?.takeLast(6)?.joinToString("\n").orEmpty(), fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.heightIn(max = 140.dp))
                    }
                    Button(onClick = { confirm = "update" }, enabled = !busy && upd?.running != true) {
                        Icon(Icons.Filled.Download, null); Spacer(Modifier.width(6.dp)); Text("Auf Updates prüfen & installieren")
                    }
                }
            }
        }
    }

    if (confirm == "shutdown") ShutdownDialog(vm) { confirm = null }

    when (confirm) {
        "stop" -> ConfirmDialog("Server stoppen?", "Die Welt wird vorher gespeichert. Alle Spieler werden getrennt.", "Stoppen",
            { vm.run("Stopp") { vm.api.stop().message } }, { confirm = null }, destructive = true)
        "restart" -> ConfirmDialog("Server neu starten?", "Spieler werden kurz getrennt.", "Neustart",
            { vm.run("Neustart") { vm.api.restart().message } }, { confirm = null })
        "update" -> ConfirmDialog("Server aktualisieren?",
            "Läuft der Server, werden die Spieler 60 s vorher informiert, die Welt gesichert und der Server danach neu gestartet.",
            "Aktualisieren", { vm.run("Update") { vm.api.startUpdate().message.also { vm.loadUpdate() } } }, { confirm = null })
    }
}
