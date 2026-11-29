package com.aikaraoke.studio.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF07050F)
val CardBg = Color(0xFF141026)
val Purple = Color(0xFF9B30FF)
val Violet = Color(0xFF7C3AED)
val ElectricBlue = Color(0xFF2D9CFF)
val Dim = Color(0xFFB5B0C8)
val Brand = Brush.horizontalGradient(listOf(Violet, Purple))

@Composable
fun KaraokeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Purple, secondary = ElectricBlue, background = Bg, surface = CardBg,
            surfaceVariant = CardBg, onSurface = Color.White, onBackground = Color.White
        ),
        content = content
    )
}
