package com.suzzu.kxlive

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val KxBlack = Color(0xFF000000)
val KxSurface = Color(0xFF141518)
val KxSurfaceHigh = Color(0xFF1E2025)
val KxAccent = Color(0xFFE5484D)
val KxAmber = Color(0xFFFFC857)
val KxText = Color(0xFFF2F3F5)
val KxTextDim = Color(0xFF9AA0A6)
val KxGreen = Color(0xFF4CC38A)
val KxBackgroundTop = Color(0xFF121419)
val KxCardBorder = Color(0x1FFFFFFF)
val KxCardBorderStrong = Color(0x33FFFFFF)
val KxGlass = Color(0xCC14161A)

private val KxColors = darkColorScheme(
    primary = KxAccent,
    onPrimary = Color.White,
    background = KxBlack,
    onBackground = KxText,
    surface = KxSurface,
    onSurface = KxText,
    surfaceVariant = KxSurfaceHigh,
    onSurfaceVariant = KxTextDim,
    outline = Color(0xFF33363C),
    error = Color(0xFFFF8A80),
)

@Composable
fun KxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = KxColors, content = content)
}
