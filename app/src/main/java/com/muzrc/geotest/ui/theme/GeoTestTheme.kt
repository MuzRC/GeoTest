package com.muzrc.geotest.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object GeoTestColors {
    val Primary = Color(0xFF0EA5E9)
    val PrimaryDark = Color(0xFF0284C7)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
    val Background = Color(0xFF0F172A)
    val Surface = Color(0xFF1E293B)
    val SurfaceElevated = Color(0xFF273549)
    val Outline = Color(0xFF334155)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFCBD5E1)
    val TextMuted = Color(0xFF94A3B8)
}

private val DarkPalette = darkColorScheme(
    primary = GeoTestColors.Primary,
    onPrimary = Color(0xFFF8FAFC),
    secondary = GeoTestColors.Emerald,
    onSecondary = Color(0xFF06281C),
    error = GeoTestColors.Danger,
    onError = Color(0xFFFFFFFF),
    background = GeoTestColors.Background,
    onBackground = GeoTestColors.TextPrimary,
    surface = GeoTestColors.Surface,
    onSurface = GeoTestColors.TextPrimary,
    surfaceVariant = GeoTestColors.SurfaceElevated,
    onSurfaceVariant = GeoTestColors.TextSecondary,
    outline = GeoTestColors.Outline
)

@Composable
fun GeoTestTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}
