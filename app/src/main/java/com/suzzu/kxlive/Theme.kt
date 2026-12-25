package com.suzzu.kxlive

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val KxBlack = Color(0xFF0A0C10)
val KxSurface = Color(0xFF14171D)
val KxSurfaceHigh = Color(0xFF1C2028)
val KxSurfaceHighest = Color(0xFF252A34)
val KxStroke = Color(0x14FFFFFF)
val KxStrokeStrong = Color(0x24FFFFFF)
val KxAccent = Color(0xFF4FD3F7)
val KxAccentBright = Color(0xFF8BE6FF)
val KxAccentSoft = Color(0x264FD3F7)
val KxAccentInk = Color(0xFF04202B)
val KxAmber = Color(0xFFFFB86B)
val KxText = Color(0xFFF4F6F9)
val KxTextDim = Color(0xFF9AA3AF)
val KxTextFaint = Color(0xFF6B7480)
val KxGreen = Color(0xFF3DDC84)

// 以前の名前 (参照が残っていても動くように)
val KxBackgroundTop = KxBlack
val KxCardBorder = KxStroke
val KxCardBorderStrong = KxStrokeStrong
val KxGlass = Color(0xCC14171D)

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
    surfaceContainer = Color(0xFF1A1E26),
    surfaceContainerLow = KxSurface,
    surfaceContainerHigh = KxSurfaceHigh,
    surfaceContainerHighest = KxSurfaceHighest,
    outline = Color(0xFF323843),
    outlineVariant = Color(0xFF262B34),
    error = Color(0xFFFF8A80),
)

@Composable
fun KxTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = KxColors, content = content)
}
