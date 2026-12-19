package de.kruemmelmz.palpanel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

private data class Tab(val route: String, val title: String, val icon: ImageVector, val iconSelected: ImageVector)

private val tabs = listOf(
    Tab("dashboard", "Übersicht", Icons.Outlined.Dashboard, Icons.Filled.Dashboard),
    Tab("players", "Spieler", Icons.Outlined.Group, Icons.Filled.Group),
    Tab("console", "Konsole", Icons.Outlined.Terminal, Icons.Filled.Terminal),
    Tab("backups", "Sicherungen", Icons.Outlined.Backup, Icons.Filled.Backup),
    Tab("settings", "Einstellungen", Icons.Outlined.Settings, Icons.Filled.Settings),
)

@Composable
fun PalPanelApp(vm: MainViewModel) {
    val loggedIn by vm.loggedIn.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }
    if (!loggedIn) LoginScreen(vm, snackbar) else MainScaffold(vm, snackbar)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScaffold(vm: MainViewModel, snackbar: SnackbarHostState) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination
    val status by vm.status.collectAsState()
    val busy by vm.busy.collectAsState()
    val title = if (current?.route == "world") "Welt-Einstellungen"
        else tabs.firstOrNull { t -> current?.hierarchy?.any { it.route == t.route } == true }?.title ?: "PalPanel"

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(title)
                        status?.serverName?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    if (current?.route == "world") IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück")
                    } else if (busy) CircularProgressIndicator(Modifier.padding(start = 16.dp).size(22.dp), strokeWidth = 2.dp)
                    else StatusDot(status?.isOnline == true, Modifier.padding(start = 20.dp))
                },
                actions = {
                    IconButton(onClick = vm::logout) { Icon(Icons.AutoMirrored.Filled.Logout, "Abmelden") }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(),
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    val selected = current?.hierarchy?.any { it.route == t.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            nav.navigate(t.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(if (selected) t.iconSelected else t.icon, t.title) },
                        label = { Text(t.title, maxLines = 1) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        NavHost(nav, startDestination = "dashboard", modifier = Modifier.padding(pad)) {
            composable("dashboard") { DashboardScreen(vm) }
            composable("players") { PlayersScreen(vm) }
            composable("console") { ConsoleScreen(vm) }
            composable("backups") { BackupsScreen(vm) }
            composable("settings") { SettingsScreen(vm, onOpenWorld = { nav.navigate("world") }) }
            composable("world") { WorldScreen(vm) }
        }
    }
}

@Composable
private fun LoginScreen(vm: MainViewModel, snackbar: SnackbarHostState) {
    val busy by vm.busy.collectAsState()
    var url by rememberSaveable { mutableStateOf(vm.settings.serverUrl) }
    var useToken by rememberSaveable { mutableStateOf(vm.settings.useToken) }
    var secret by rememberSaveable { mutableStateOf("") }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("PalPanel", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                Text("Palworld-Server verwalten", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url, onValueChange = { url = it }, label = { Text("Panel-Adresse") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    supportingText = { Text("z. B. https://palpanel.kruemmelmz.de oder http://192.168.8.152:5000") },
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!useToken, { useToken = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Passwort") }
                    SegmentedButton(useToken, { useToken = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("API-Token") }
                }
                OutlinedTextField(
                    value = secret, onValueChange = { secret = it },
                    label = { Text(if (useToken) "API-Token" else "Panel-Passwort") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(
                        onClick = { vm.login(url, useToken, secret); secret = "" },
                        enabled = !busy && secret.isNotBlank() && url.startsWith("http"),
                    ) { Text(if (busy) "Prüfe …" else "Anmelden") }
                }
            }
        }
    }
}
