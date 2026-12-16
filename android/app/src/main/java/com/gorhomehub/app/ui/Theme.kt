package com.gorhomehub.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Paper = Color(0xFFF4EFE6)
private val Ink = Color(0xFF1C1914)
private val Accent = Color(0xFF9A3B12)
private val Night = Color(0xFF1A1714)
private val NightInk = Color(0xFFF3ECE3)
private val AccentNight = Color(0xFFE08A5C)

private val LightColors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF3D7CC),
    onPrimaryContainer = Color(0xFF6A2410),
    background = Paper,
    onBackground = Ink,
    surface = Color(0xFFFFFDF8),
    onSurface = Ink,
    surfaceVariant = Color(0xFFF3EFE6),
    onSurfaceVariant = Color(0xFF5C564C),
    outline = Color(0xFF8A8378),
    outlineVariant = Color(0xFFE4DDD2),
    surfaceContainer = Color(0xFFFFFDF8),
    surfaceContainerLow = Color(0xFFF3F0EA),
    surfaceContainerHigh = Color(0xFFF7F3EC),
    surfaceContainerLowest = Color.White,
    surfaceContainerHighest = Color(0xFFEDE6DB),
)

private val DarkColors = darkColorScheme(
    primary = AccentNight,
    onPrimary = Color(0xFF2A1208),
    primaryContainer = Color(0xFF5C2A16),
    onPrimaryContainer = Color(0xFFFFD8C8),
    background = Night,
    onBackground = NightInk,
    surface = Color(0xFF26211C),
    onSurface = NightInk,
    surfaceVariant = Color(0xFF3A332C),
    onSurfaceVariant = Color(0xFFB7AEA2),
    outline = Color(0xFF6E665C),
    outlineVariant = Color(0xFF3D362E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    surfaceContainer = Color(0xFF221E1A),
    surfaceContainerLow = Color(0xFF1F1B17),
    surfaceContainerHigh = Color(0xFF2C2722),
    surfaceContainerLowest = Color(0xFF141210),
    surfaceContainerHighest = Color(0xFF38322C),
)

@Composable
fun HubTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
        ),
        content = content,
    )
}
