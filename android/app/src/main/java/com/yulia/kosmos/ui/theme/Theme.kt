package com.yulia.kosmos.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Builds a dark Material3 scheme from the chosen [CosmosTheme] preset so the
 *  whole app (and the floating overlay) re-skins together when the user picks
 *  a different theme in Settings. */
@Composable
fun KosmosTheme(theme: CosmosTheme, content: @Composable () -> Unit) {
    val start = Color(theme.colorStart)
    val end = Color(theme.colorEnd)
    val scheme = darkColorScheme(
        primary = start,
        secondary = end,
        tertiary = end,
        background = Color(0xFF0B0B14),
        surface = Color(0xFF14141F),
        onPrimary = Color.White,
        onSecondary = Color.White,
        onBackground = Color(0xFFEDEBFF),
        onSurface = Color(0xFFEDEBFF),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun rememberSystemIsDark(): Boolean = isSystemInDarkTheme()
