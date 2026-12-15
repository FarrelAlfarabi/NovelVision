package com.novelvision.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF0B0B10)
val Night = Color(0xFF15131F)
val Glow = Color(0xFFFFC857)
val Lilac = Color(0xFFB9A6FF)

private val colors = darkColorScheme(
    primary = Glow,
    onPrimary = Color(0xFF231A00),
    secondary = Lilac,
    onSecondary = Color(0xFF1C1238),
    background = Ink,
    onBackground = Color(0xFFEDEAF5),
    surface = Night,
    onSurface = Color(0xFFEDEAF5),
    surfaceVariant = Color(0xFF242133),
    onSurfaceVariant = Color(0xFFC9C3DA),
    error = Color(0xFFFF8A80)
)

/** Reading text: serif, generous line height, sized for one card at a time. */
val ReadingText = TextStyle(
    fontFamily = FontFamily.Serif,
    fontSize = 19.sp,
    lineHeight = 29.sp,
    color = Color(0xFFF4F1FA)
)

@Composable
fun NovelVisionTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colors,
        typography = Typography().let {
            it.copy(
                headlineSmall = it.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                titleLarge = it.titleLarge.copy(fontWeight = FontWeight.SemiBold)
            )
        },
        content = content
    )
}
