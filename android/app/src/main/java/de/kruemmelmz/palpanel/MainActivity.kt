package de.kruemmelmz.palpanel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import de.kruemmelmz.palpanel.ui.MainViewModel
import de.kruemmelmz.palpanel.ui.PalPanelApp
import de.kruemmelmz.palpanel.ui.PalPanelTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PalPanelTheme {
                PalPanelApp(vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.startPolling()
    }

    override fun onStop() {
        vm.stopPolling()
        super.onStop()
    }
}
