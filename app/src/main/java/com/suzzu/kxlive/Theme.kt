package com.suzzu.kxlive

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val KxBlack = Color(0xFF0A0A0C)
val KxSurface = Color(0xFF141416)
val KxSurfaceHigh = Color(0xFF1C1C1F)
val KxAccent = Color(0xFFE5484D)
val KxAmber = Color(0xFFFFB74D)
val KxText = Color(0xFFF5F5F7)
val KxTextDim = Color(0xFF98989F)
val KxGreen = Color(0xFF30D158)
val KxBackgroundTop = Color(0xFF0A0A0C)
val KxCardBorder = Color(0x12FFFFFF)
val KxCardBorderStrong = Color(0x24FFFFFF)
val KxGlass = Color(0xCC141416)

private val KxColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color(0xFF0A0A0C),
    secondary = KxTextDim,
    onSecondary = Color(0xFF0A0A0C),
    background = KxBlack,
    onBackground = KxText,
    surface = KxSurface,
    onSurface = KxText,
    surfaceTint = KxSurfaceHigh,
    surfaceVariant = KxSurfaceHigh,
    onSurfaceVariant = KxTextDim,
    surfaceContainer = KxSurfaceHigh,
    surfaceContainerLow = KxSurface,
    surfaceContainerHigh = KxSurfaceHigh,
    surfaceContainerHighest = Color(0xFF232327),
    outline = Color(0xFF2C2C30),
    outlineVariant = Color(0xFF232327),
    error = Color(0xFFFF8A80),
)

@Composable
fun KxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = KxColors, content = content)
}
