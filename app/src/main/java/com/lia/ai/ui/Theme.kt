package com.lia.ai.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF05060F)
val BgSoft = Color(0xFF0B0E22)
val Card = Color(0xFF12162E)
val NeonBlue = Color(0xFF38BDF8)
val NeonPurple = Color(0xFFA855F7)
val NeonPink = Color(0xFFF472B6)
val TextHi = Color(0xFFE8ECFF)
val TextLo = Color(0xFF8E96B8)

data class Accent(val a: Color, val b: Color)

fun accentFor(theme: String) = when (theme) {
    "neon_purple" -> Accent(NeonPurple, NeonPink)
    "aurora" -> Accent(Color(0xFF34D399), NeonBlue)
    else -> Accent(NeonBlue, NeonPurple)
}

@Composable
fun LiaTheme(theme: String, content: @Composable () -> Unit) {
    val acc = accentFor(theme)
    val scheme = darkColorScheme(
        primary = acc.a,
        secondary = acc.b,
        tertiary = NeonPink,
        background = Bg,
        surface = Card,
        surfaceVariant = BgSoft,
        onPrimary = Bg,
        onSecondary = Bg,
        onBackground = TextHi,
        onSurface = TextHi,
        onSurfaceVariant = TextLo,
        error = Color(0xFFFB7185)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
