package de.kruemmelmz.palpanel.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.kruemmelmz.palpanel.data.BanEntry
import de.kruemmelmz.palpanel.data.PlayerInfo
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
fun PlayersScreen(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text("Online") })
            Tab(tab == 1, { tab = 1 }, text = { Text("Karte") })
            Tab(tab == 2, { tab = 2 }, text = { Text("Gebannt") })
        }
        when (tab) {
            0 -> OnlinePlayers(vm)
            1 -> MapScreen(vm)
            else -> BannedPlayers(vm)
        }
    }
}

@Composable
private fun BannedPlayers(vm: MainViewModel) {
    val s by vm.status.collectAsState()
    val busy by vm.busy.collectAsState()
    var bans by remember { mutableStateOf<List<BanEntry>>(emptyList()) }
    var manual by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(busy) { if (!busy) runCatching { vm.api.bans() }.onSuccess { bans = it } }
    val online = s?.isOnline == true

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!online) item {
            Text("Entbannen geht nur, solange der Server läuft.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        }
        if (bans.isEmpty()) item { Text("Niemand gebannt.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(bans, key = { it.steamId }) { b ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Block, null, tint = MaterialTheme.colorScheme.error) },
                    headlineContent = { Text(b.name.ifBlank { b.steamId }) },
                    supportingContent = {
                        Column {
                            if (b.name.isNotBlank()) Text(b.steamId, style = MaterialTheme.typography.bodySmall)
                            Text(if (b.source == "server") "aus banlist.txt des Servers" else "gebannt ${b.bannedAt?.take(16)?.replace('T', ' ') ?: ""} (UTC)",
                                style = MaterialTheme.typography.bodySmall)
                            if (b.reason.isNotBlank()) Text("Grund: ${b.reason}", style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    trailingContent = {
                        TextButton(onClick = { confirm = b.steamId }, enabled = online && !busy) { Text("Entbannen") }
                    },
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                OutlinedTextField(manual, { manual = it.trim() }, Modifier.weight(1f), singleLine = true,
                    label = { Text("Steam-ID manuell entbannen") }, placeholder = { Text("steam_7656119…") })
                TextButton(onClick = { confirm = manual }, enabled = online && !busy && manual.isNotBlank()) { Text("Entbannen") }
            }
        }
    }
    confirm?.let { id ->
        ConfirmDialog("$id entbannen?", "Der Spieler kann danach wieder beitreten.", "Entbannen",
            { vm.run("Entbannen") { vm.api.unban(id).message.also { if (id == manual) manual = "" } } }, { confirm = null })
    }
}

@Composable
private fun OnlinePlayers(vm: MainViewModel) {
    val s by vm.status.collectAsState()
    val players = s?.players.orEmpty().sortedBy { it.name.lowercase() }
    var action by remember { mutableStateOf<Pair<String, PlayerInfo>?>(null) }
    val ctx = LocalContext.current

    if (s?.isOnline != true || players.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(if (s?.isOnline == true) "Zurzeit ist niemand online." else "Der Server ist offline.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("${players.size} von ${s?.maxPlayers ?: 32} Spielern online", style = MaterialTheme.typography.titleSmall)
            }
            items(players, key = { it.playerId.ifBlank { it.name } }) { p ->
                var menu by remember { mutableStateOf(false) }
                ElevatedCard(Modifier.fillMaxWidth()) {
                    ListItem(
                        leadingContent = { Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(p.name.ifBlank { "?" }) },
                        supportingContent = {
                            Column {
                                Text("Level ${p.level} · Ping ${p.ping} ms" + if (p.buildingCount > 0) " · ${p.buildingCount} Bauten" else "")
                                if (p.accountName.isNotBlank()) Text("Konto: ${p.accountName}", style = MaterialTheme.typography.bodySmall)
                                if (p.location.isNotBlank()) Text(p.location, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        trailingContent = {
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Aktionen") }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem(text = { Text("Steam-ID kopieren") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                                        onClick = { menu = false; copy(ctx, p.steamId.ifBlank { p.playerId }); vm.toast("Kopiert") })
                                    DropdownMenuItem(text = { Text("Kicken") }, leadingIcon = { Icon(Icons.Filled.Logout, null) },
                                        onClick = { menu = false; action = "kick" to p })
                                    DropdownMenuItem(text = { Text("Bannen", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Filled.Block, null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = { menu = false; action = "ban" to p })
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    action?.let { (kind, p) ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { action = null },
            title = { Text(if (kind == "ban") "${p.name} bannen?" else "${p.name} kicken?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (kind == "ban") Text("Der Spieler kann danach nicht mehr beitreten.")
                    OutlinedTextField(reason, { reason = it }, label = { Text("Grund (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    action = null
                    vm.run(if (kind == "ban") "Bann" else "Kick") {
                        (if (kind == "ban") vm.api.ban(p, reason.ifBlank { "Gebannt vom Admin" })
                        else vm.api.kick(p, reason.ifBlank { "Vom Admin gekickt" })).message
                    }
                }) { Text(if (kind == "ban") "Bannen" else "Kicken", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { action = null }) { Text("Abbrechen") } },
        )
    }
}

private fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("ID", text))
}
