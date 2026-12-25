package com.suzzu.kxlive

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val KxBlack = Color(0xFF0A0B0F)
val KxSurface = Color(0xFF15161B)
val KxSurfaceHigh = Color(0xFF1E2027)
val KxAccent = Color(0xFF4FD3F7)
val KxAccentBright = Color(0xFF8BE6FF)
val KxAccentDeep = Color(0xFF22B4E8)
val KxAccentInk = Color(0xFF04202B)
val KxAmber = Color(0xFFFFB86B)
val KxText = Color(0xFFF7F7FA)
val KxTextDim = Color(0xFF9B9EA8)
val KxTextFaint = Color(0xFF6E717C)
val KxGreen = Color(0xFF3DDC84)
val KxBackgroundTop = Color(0xFF14161E)
val KxCardBorder = Color(0x1FFFFFFF)
val KxCardBorderStrong = Color(0x2EFFFFFF)
val KxGlass = Color(0xCC15171D)

private val KxColors = darkColorScheme(
    primary = KxAccent,
    onPrimary = KxAccentInk,
    secondary = KxTextDim,
    onSecondary = KxBlack,
    background = KxBlack,
    onBackground = KxText,
    surface = KxSurface,
    onSurface = KxText,
    surfaceTint = KxSurfaceHigh,
    surfaceVariant = KxSurfaceHigh,
    onSurfaceVariant = KxTextDim,
    surfaceContainer = Color(0xFF1A1C23),
    surfaceContainerLow = KxSurface,
    surfaceContainerHigh = KxSurfaceHigh,
    surfaceContainerHighest = Color(0xFF262832),
    outline = Color(0xFF32343E),
    outlineVariant = Color(0xFF262832),
    error = Color(0xFFFF8A80),
)

@Composable
fun KxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = KxColors, content = content)
}
