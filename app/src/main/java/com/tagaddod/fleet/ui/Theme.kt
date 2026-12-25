package com.tagaddod.fleet.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Maroon = Color(0xFF8A1538)
val MaroonDark = Color(0xFF5E0E26)
val Sand = Color(0xFFFBF6F2)
val Gold = Color(0xFFC9A227)

private val Light = lightColorScheme(
    primary = Maroon,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF6E4E9),
    onPrimaryContainer = MaroonDark,
    secondary = Gold,
    background = Sand,
    onBackground = Color(0xFF1C1B1F),
    surface = Color.White,
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFF1E8E4),
    onSurfaceVariant = Color(0xFF5A4A50)
)

private val Dark = darkColorScheme(
    primary = Color(0xFFE9A7BC),
    onPrimary = Color(0xFF3A0716),
    primaryContainer = Color(0xFF5E0E26),
    onPrimaryContainer = Color(0xFFFFD9E3),
    secondary = Gold,
    background = Color(0xFF15100F),
    onBackground = Color(0xFFF2E6E3),
    surface = Color(0xFF201917),
    onSurface = Color(0xFFF2E6E3),
    surfaceVariant = Color(0xFF2B2220),
    onSurfaceVariant = Color(0xFFD6C4C6)
)

@Composable
fun FleetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content
    )
}
