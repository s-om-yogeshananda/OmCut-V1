package com.omcut.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AppBg = Color(0xFF0E0F12)
val PanelBg = Color(0xFF16181D)
val CardBg = Color(0xFF22252B)
val Accent = Color(0xFF2EE6C5)

private val OmCutColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color.Black,
    secondary = Accent,
    secondaryContainer = Color(0xFF16423C),
    onSecondaryContainer = Color.White,
    background = AppBg,
    onBackground = Color(0xFFECEDEF),
    surface = PanelBg,
    onSurface = Color(0xFFECEDEF),
    surfaceVariant = CardBg,
    onSurfaceVariant = Color(0xFFA6ABB3),
    error = Color(0xFFFF6B6B)
)

@Composable
fun OmCutTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OmCutColors, content = content)
}
