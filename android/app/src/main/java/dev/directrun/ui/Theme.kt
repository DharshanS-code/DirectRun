package dev.directrun.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B6B58),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB8F2E2),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF4A635C),
    background = Color(0xFFF6F8F7),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFDCE5E1),
    outline = Color(0xFF6F7B76),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4CC2A6),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF005141),
    onPrimaryContainer = Color(0xFFB8F2E2),
    secondary = Color(0xFFB1CCC3),
    background = Color(0xFF101412),
    surface = Color(0xFF161B19),
    surfaceVariant = Color(0xFF3F4945),
    outline = Color(0xFF89938E),
)

@Composable
fun DirectRunTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
