package com.tagaddod.fleet.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Maroon = Color(0xFF6B102E)
val MaroonDark = Color(0xFF4A0A20)
val Sand = Color(0xFFEFE5D7)
val Gold = Color(0xFFD97706)

private val Light = lightColorScheme(
    primary = Maroon,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFDF2F6),
    onPrimaryContainer = MaroonDark,
    secondary = Gold,
    background = Sand,
    onBackground = Color(0xFF1E1A18),
    surface = Color.White,
    onSurface = Color(0xFF1E1A18),
    surfaceVariant = Color(0xFFF0E3D2),
    onSurfaceVariant = Color(0xFF6B625C)
)

private val Dark = darkColorScheme(
    primary = Color(0xFF0E766D),
    onPrimary = Color(0xFFEAF6F4),
    primaryContainer = Color(0xFF132B2F),
    onPrimaryContainer = Color(0xFFD7F2EE),
    secondary = Gold,
    background = Color(0xFF071114),
    onBackground = Color(0xFFEEF1F6),
    surface = Color(0xFF0D1B1F),
    onSurface = Color(0xFFEEF1F6),
    surfaceVariant = Color(0xFF14282C),
    onSurfaceVariant = Color(0xFFB9C9C1)
)

@Composable
fun FleetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content
    )
}
