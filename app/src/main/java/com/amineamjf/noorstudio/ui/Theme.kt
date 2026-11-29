package com.amineamjf.noorstudio.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Dark = darkColorScheme(
    primary = Color(0xFFFFC857),
    onPrimary = Color(0xFF2B1D00),
    primaryContainer = Color(0xFF4A3600),
    onPrimaryContainer = Color(0xFFFFE3A6),
    secondaryContainer = Color(0xFF2C3A63),
    onSecondaryContainer = Color(0xFFDCE4FF),
    background = Color(0xFF0E1220),
    onBackground = Color(0xFFE8EAF4),
    surface = Color(0xFF0E1220),
    onSurface = Color(0xFFE8EAF4),
    surfaceVariant = Color(0xFF1C2338),
    onSurfaceVariant = Color(0xFFC2C8DC),
    surfaceContainer = Color(0xFF171D30),
    surfaceContainerHigh = Color(0xFF1F263C),
    surfaceContainerHighest = Color(0xFF283049),
)

private val Light = lightColorScheme(
    primary = Color(0xFF7A5400),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDF9E),
    onPrimaryContainer = Color(0xFF261900),
    secondaryContainer = Color(0xFFDCE4FF),
    onSecondaryContainer = Color(0xFF101C45),
    background = Color(0xFFFBF8F2),
    onBackground = Color(0xFF1B1B20),
    surface = Color(0xFFFBF8F2),
    onSurface = Color(0xFF1B1B20),
    surfaceVariant = Color(0xFFEEE9DF),
    onSurfaceVariant = Color(0xFF4C4639),
    surfaceContainer = Color(0xFFF3EFE6),
    surfaceContainerHigh = Color(0xFFEDE9E0),
    surfaceContainerHighest = Color(0xFFE7E3DA),
)

@Composable
fun NoorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
