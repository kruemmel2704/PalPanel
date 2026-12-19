package de.kruemmelmz.palpanel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.kruemmelmz.palpanel.data.WorldOption
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

private fun fmtNum(d: Double): String =
    if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else "%.3f".format(java.util.Locale.ROOT, d).trimEnd('0').trimEnd('.')

private fun show(v: JsonElement?): String = when (v) {
    null, is JsonNull -> "–"
    is JsonArray -> v.joinToString(", ") { (it as? JsonPrimitive)?.content ?: it.toString() }
    is JsonPrimitive -> when {
        !v.isString && v.booleanOrNull != null -> if (v.booleanOrNull == true) "an" else "aus"
        !v.isString && v.doubleOrNull != null -> fmtNum(v.doubleOrNull!!)
        v.content.isBlank() -> "–"
        else -> v.content
    }
    is JsonObject -> v.toString()
}

private fun sameValue(a: JsonElement?, b: JsonElement?): Boolean {
    val da = (a as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    val db = (b as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    if (da != null && db != null) return Math.abs(da - db) < 1e-6
    return show(a) == show(b)
}

/** Bearbeitungswert als Text/Bool/Liste – wird beim Speichern in JSON umgewandelt. */
private sealed interface Draft {
    data class Text(val v: String) : Draft
    data class Bool(val v: Boolean) : Draft
    data class Items(val v: List<String>) : Draft
}

private fun initialDraft(o: WorldOption): Draft = when (o.type) {
    "bool" -> Draft.Bool((o.value as? JsonPrimitive)?.booleanOrNull ?: false)
    "list" -> Draft.Items((o.value as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList())
    "int", "float" -> Draft.Text((o.value as? JsonPrimitive)?.doubleOrNull?.let(::fmtNum) ?: "")
    else -> Draft.Text(if (o.secret) "" else (o.value as? JsonPrimitive)?.content ?: "")
}

private fun toJson(o: WorldOption, d: Draft): JsonElement? = when (d) {
    is Draft.Bool -> JsonPrimitive(d.v)
    is Draft.Items -> JsonArray(d.v.map(::JsonPrimitive))
    is Draft.Text -> when (o.type) {
        "int" -> d.v.toLongOrNull()?.let(::JsonPrimitive)
        "float" -> d.v.replace(',', '.').toDoubleOrNull()?.let(::JsonPrimitive)
        else -> if (o.secret && d.v.isEmpty()) null else JsonPrimitive(d.v)
    }
}

/** Welt-Einstellungen aus PalWorldSettings.ini – anzeigen und bearbeiten. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorldScreen(vm: MainViewModel) {
    val status by vm.status.collectAsState()
    val scope = rememberCoroutineScope()
    var options by remember { mutableStateOf<List<WorldOption>?>(null) }
    var live by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var edit by rememberSaveable { mutableStateOf(false) }
    val drafts = remember { mutableStateMapOf<String, Draft>() }
    var confirm by remember { mutableStateOf(false) }
    var announce by remember { mutableStateOf(10) }
    var busy by remember { mutableStateOf(false) }

    suspend fun load() {
        runCatching { vm.api.worldConfig() }.onSuccess { options = it; error = null }.onFailure { error = it.message }
        live = runCatching { vm.api.worldSettings() }.getOrNull()
    }
    LaunchedEffect(Unit) { load() }

    val byKey = options.orEmpty().associateBy { it.key }
    val changes: Map<String, JsonElement> = drafts.mapNotNull { (k, d) ->
        val o = byKey[k] ?: return@mapNotNull null
        val j = toJson(o, d) ?: return@mapNotNull null
        if (!o.secret && sameValue(j, o.value)) null else k to j
    }.toMap()
    val online = status?.isOnline == true

    Box(Modifier.fillMaxSize()) {
        val groups = run {
            val q = query.trim().lowercase()
            val used = mutableSetOf<String>()
            WORLD_GROUPS.map { g ->
                val keys = options.orEmpty().map { it.key }.filter { g.test(it) && it !in used }
                used += keys
                g.title to keys.filter { k ->
                    q.isEmpty() || k.lowercase().contains(q) || (WORLD_LABELS[k] ?: "").lowercase().contains(q) ||
                        show(byKey[k]?.value).lowercase().contains(q)
                }
            }.filter { it.second.isNotEmpty() }
        }

        LazyColumn(
            Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Aus PalWorldSettings.ini. Läuft der Server, wird er zum Übernehmen kurz neu gestartet (die ini wird vorher gesichert).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Suchen …") })
            }
            error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
            items(groups, key = { it.first }) { (title, keys) ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        keys.forEachIndexed { i, k ->
                            val o = byKey.getValue(k)
                            if (i > 0) HorizontalDivider()
                            val lv = live?.entries?.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value
                            val pending = online && !o.secret && lv != null && !sameValue(lv, o.value)
                            val changed = k in changes
                            Column(
                                Modifier.fillMaxWidth()
                                    .then(if (changed) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)) else Modifier)
                                    .padding(vertical = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(WORLD_LABELS[k] ?: k, style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (pending) Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Schedule, null, Modifier.size(12.dp), tint = WarnAmber)
                                            Text(" nach Neustart (läuft: ${show(lv)})", style = MaterialTheme.typography.labelSmall, color = WarnAmber)
                                        }
                                    }
                                    if (!edit || o.locked || o.type == "list" || o.type == "string") {
                                        if (o.locked) Icon(Icons.Filled.Lock, "gesperrt", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                                        if (!edit || o.locked || (o.type == "list")) {
                                            if (!(edit && !o.locked && o.type == "list")) Text(
                                                if (o.secret) (if (o.isSet) "gesetzt" else "leer") else show(o.value),
                                                Modifier.weight(0.8f), style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End,
                                            )
                                        }
                                    }
                                    if (edit && !o.locked) when (o.type) {
                                        "bool" -> Switch(
                                            checked = (drafts[k] as? Draft.Bool)?.v ?: (initialDraft(o) as Draft.Bool).v,
                                            onCheckedChange = { drafts[k] = Draft.Bool(it) },
                                        )
                                        "int", "float" -> OutlinedTextField(
                                            value = (drafts[k] as? Draft.Text)?.v ?: (initialDraft(o) as Draft.Text).v,
                                            onValueChange = { v -> drafts[k] = Draft.Text(v.filter { it.isDigit() || it in ".,-" }.take(14)) },
                                            modifier = Modifier.width(120.dp), singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = if (o.type == "int") KeyboardType.Number else KeyboardType.Decimal),
                                        )
                                        "enum" -> EnumPicker(o, (drafts[k] as? Draft.Text)?.v ?: (initialDraft(o) as Draft.Text).v) { drafts[k] = Draft.Text(it) }
                                        else -> {}
                                    }
                                }
                                if (edit && !o.locked) when (o.type) {
                                    "string" -> OutlinedTextField(
                                        value = (drafts[k] as? Draft.Text)?.v ?: (initialDraft(o) as Draft.Text).v,
                                        onValueChange = { v -> drafts[k] = Draft.Text(v.filter { it != '"' && it != '\n' && it != '\r' }.take(200)) },
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp), singleLine = true,
                                        placeholder = { if (o.secret) Text(if (o.isSet) "gesetzt – leer = unverändert" else "kein Passwort") },
                                        visualTransformation = if (o.secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                                    )
                                    "list" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                        val cur = (drafts[k] as? Draft.Items)?.v ?: (initialDraft(o) as Draft.Items).v
                                        o.options.orEmpty().forEach { opt ->
                                            FilterChip(selected = opt in cur, onClick = {
                                                drafts[k] = Draft.Items(if (opt in cur) cur - opt else cur + opt)
                                            }, label = { Text(opt) })
                                        }
                                    }
                                    else -> {}
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!edit) {
            ExtendedFloatingActionButton(
                onClick = { drafts.clear(); edit = true },
                icon = { Icon(Icons.Filled.Edit, null) }, text = { Text("Bearbeiten") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        } else {
            BottomAppBar(Modifier.align(Alignment.BottomCenter)) {
                TextButton(onClick = { drafts.clear(); edit = false }) {
                    Icon(Icons.Filled.Close, null); Text(" Abbrechen")
                }
                Text("${changes.size} Änderung(en)", Modifier.weight(1f), textAlign = TextAlign.Center)
                Button(onClick = { confirm = true }, enabled = changes.isNotEmpty() && !busy, modifier = Modifier.padding(end = 12.dp)) {
                    Icon(Icons.Filled.Save, null); Text(if (busy) " Übernehme …" else " Übernehmen")
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("${changes.size} Änderung(en) übernehmen?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(changes.keys.joinToString("\n") { "• " + (WORLD_LABELS[it] ?: it) })
                    if (online) {
                        Text("Der Server wird dafür gestoppt und wieder gestartet. Spieler vorher informieren:")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "sofort", 10 to "10 s", 60 to "1 min", 300 to "5 min").forEach { (s, l) ->
                                FilterChip(selected = announce == s, onClick = { announce = s }, label = { Text(l) })
                            }
                        }
                    } else Text("Der Server ist aus – wirksam beim nächsten Start.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    busy = true
                    val payload = JsonObject(changes)
                    scope.launch {
                        runCatching { vm.api.saveWorldConfig(payload, announce) }
                            .onSuccess { vm.toast(it.message); drafts.clear(); edit = false }
                            .onFailure { vm.toast("Welt-Einstellungen: ${it.message}") }
                        busy = false
                        load()
                        vm.refreshStatus()
                    }
                }) { Text(if (online) "Übernehmen & neu starten" else "Speichern") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun EnumPicker(o: WorldOption, value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text(value); Icon(Icons.Filled.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }) {
            o.options.orEmpty().forEach { opt ->
                DropdownMenuItem(text = { Text(opt) }, onClick = { onChange(opt); open = false })
            }
        }
    }
}
