package de.kruemmelmz.palpanel.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Farben angelehnt an das Web-Panel (Cyan/Dunkelblau)
private val Dark = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF00363F),
    primaryContainer = Color(0xFF0E4A57),
    onPrimaryContainer = Color(0xFFB8F1FF),
    secondary = Color(0xFFF59E0B),
    tertiary = Color(0xFF10B981),
    error = Color(0xFFF43F5E),
    background = Color(0xFF07090E),
    surface = Color(0xFF0D121F),
    surfaceVariant = Color(0xFF172238),
    surfaceContainer = Color(0xFF101828),
    surfaceContainerHigh = Color(0xFF172238),
)

private val Light = lightColorScheme(
    primary = Color(0xFF006876),
    secondary = Color(0xFF8A5100),
    tertiary = Color(0xFF006C4C),
    error = Color(0xFFBA1A1A),
)

@Composable
fun PalPanelTheme(dynamic: Boolean = true, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

val OnlineGreen = Color(0xFF10B981)
val OfflineRed = Color(0xFFF43F5E)
val WarnAmber = Color(0xFFF59E0B)
