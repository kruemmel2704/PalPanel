package de.kruemmelmz.palpanel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

private fun show(v: JsonElement): String = when (v) {
    is JsonNull -> "–"
    is JsonArray -> v.joinToString(", ") { (it as? JsonPrimitive)?.content ?: it.toString() }
    is JsonPrimitive -> when {
        v.booleanOrNull != null && !v.isString -> if (v.booleanOrNull == true) "an" else "aus"
        !v.isString && v.doubleOrNull != null -> v.doubleOrNull!!.let { d ->
            if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else "%.3f".format(d).trimEnd('0').trimEnd(',', '.')
        }
        v.content.isBlank() -> "–"
        else -> v.content
    }
    is JsonObject -> v.toString()
}

/** Welt-Einstellungen des laufenden Servers (nur lesen), gruppiert und durchsuchbar. */
@Composable
fun WorldScreen(vm: MainViewModel) {
    var settings by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val status = vm.status.value

    LaunchedEffect(Unit) {
        runCatching { vm.api.worldSettings() }.onSuccess { settings = it }.onFailure { error = it.message }
    }

    val groups = remember(settings, query) {
        val s = settings ?: return@remember emptyList()
        val q = query.trim().lowercase()
        val used = mutableSetOf<String>()
        WORLD_GROUPS.map { g ->
            val keys = s.keys.filter { g.test(it) && it !in used }
            used += keys
            g.title to keys.filter { k ->
                q.isEmpty() || k.lowercase().contains(q) || (WORLD_LABELS[k] ?: "").lowercase().contains(q) || show(s[k]!!).lowercase().contains(q)
            }
        }.filter { it.second.isNotEmpty() }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Live vom Server, nur lesen. Ändern in PalWorldSettings.ini, wirksam nach Neustart.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            status?.worldGuid?.takeIf { it.isNotBlank() }?.let {
                Text("Welt-ID: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Suchen …") })
        }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        items(groups, key = { it.first }) { (title, keys) ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold)
                    keys.forEachIndexed { i, k ->
                        if (i > 0) HorizontalDivider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(WORLD_LABELS[k] ?: k, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(show(settings!![k]!!), Modifier.weight(0.8f), style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
}
