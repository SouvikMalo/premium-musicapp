package com.sonix.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SonixGreen = Color(0xFF1DB954)
val SonixBackground = Color(0xFF121212)
val SonixCard = Color(0xFF282828)
val SonixTextSecondary = Color(0xFFB3B3B3)

private val SonixColors = darkColorScheme(
    primary = SonixGreen,
    onPrimary = Color.Black,
    background = SonixBackground,
    surface = SonixBackground,
    onBackground = Color.White,
    onSurface = Color.White,
    surfaceVariant = SonixCard
)

@Composable
fun SonixTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SonixColors, content = content)
}
