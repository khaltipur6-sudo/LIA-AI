package com.lia.ai.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The animated circular AI core. Behaviour changes with [state]:
 * idle = slow breathing rings, listening = pulsing waves, thinking = fast spinning arcs, speaking = audio-style bars.
 */
@Composable
fun AiCore(state: AiState, theme: String, size: Dp = 260.dp, modifier: Modifier = Modifier) {
    val acc = accentFor(theme)
    val t = rememberInfiniteTransition(label = "core")
    val spinSlow by t.animateFloat(0f, 360f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "slow")
    val spinFast by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "fast")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")
    val wave by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "wave")
    val bars by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(700, easing = LinearEasing)), label = "bars")

    Box(modifier.size(size)) {
        Canvas(Modifier.size(size)) {
            val c = center
            val r = this.size.minDimension / 2f

            // glow
            val glowStrength = when (state) {
                AiState.IDLE -> 0.18f + 0.06f * pulse
                AiState.LISTENING -> 0.28f + 0.2f * pulse
                AiState.THINKING -> 0.3f
                AiState.SPEAKING -> 0.3f + 0.15f * pulse
            }
            drawCircle(
                Brush.radialGradient(
                    listOf(acc.a.copy(alpha = glowStrength), acc.b.copy(alpha = glowStrength * 0.4f), Color.Transparent),
                    center = c, radius = r
                ),
                radius = r, center = c
            )

            // outer dotted ring
            rotate(spinSlow, c) { dottedRing(c, r * 0.95f, acc.a.copy(alpha = 0.55f), 48) }
            // ring 2
            rotate(-spinSlow * 1.6f, c) {
                drawArc(acc.b.copy(alpha = 0.8f), 20f, 110f, false, topLeft = c - Offset(r * 0.82f, r * 0.82f),
                    size = Size(r * 1.64f, r * 1.64f), style = Stroke(5f, cap = StrokeCap.Round))
                drawArc(acc.b.copy(alpha = 0.8f), 200f, 110f, false, topLeft = c - Offset(r * 0.82f, r * 0.82f),
                    size = Size(r * 1.64f, r * 1.64f), style = Stroke(5f, cap = StrokeCap.Round))
            }
            // ring 3
            val spin3 = if (state == AiState.THINKING) spinFast else spinSlow * 2.2f
            rotate(spin3, c) {
                drawArc(acc.a, 0f, 80f, false, topLeft = c - Offset(r * 0.66f, r * 0.66f),
                    size = Size(r * 1.32f, r * 1.32f), style = Stroke(7f, cap = StrokeCap.Round))
                drawArc(acc.a, 180f, 80f, false, topLeft = c - Offset(r * 0.66f, r * 0.66f),
                    size = Size(r * 1.32f, r * 1.32f), style = Stroke(7f, cap = StrokeCap.Round))
            }

            // state-specific
            when (state) {
                AiState.LISTENING -> {
                    for (i in 0..2) {
                        val p = (wave + i / 3f) % 1f
                        drawCircle(acc.a.copy(alpha = (1f - p) * 0.55f), radius = r * (0.3f + 0.65f * p), center = c, style = Stroke(3f))
                    }
                }
                AiState.SPEAKING -> speakingBars(c, r * 0.5f, acc, bars)
                else -> {}
            }

            // inner core
            val coreR = r * when (state) {
                AiState.LISTENING -> 0.26f + 0.04f * pulse
                AiState.SPEAKING -> 0.24f + 0.03f * pulse
                else -> 0.25f
            }
            drawCircle(
                Brush.radialGradient(listOf(Color.White, acc.a, acc.b), center = c, radius = coreR * 1.2f),
                radius = coreR, center = c
            )
        }
    }
}

private fun DrawScope.dottedRing(c: Offset, radius: Float, color: Color, count: Int) {
    for (i in 0 until count) {
        val a = 2 * PI * i / count
        val big = i % 4 == 0
        drawCircle(color, radius = if (big) 4.5f else 2.5f, center = Offset(c.x + radius * cos(a).toFloat(), c.y + radius * sin(a).toFloat()))
    }
}

private fun DrawScope.speakingBars(c: Offset, rad: Float, acc: Accent, phase: Float) {
    val n = 28
    for (i in 0 until n) {
        val a = 2 * PI * i / n
        val h = (0.25f + 0.75f * ((sin(phase + i * 0.7f) + 1f) / 2f)) * rad * 0.55f
        val s = Offset(c.x + (rad * 0.62f) * cos(a).toFloat(), c.y + (rad * 0.62f) * sin(a).toFloat())
        val e = Offset(c.x + (rad * 0.62f + h) * cos(a).toFloat(), c.y + (rad * 0.62f + h) * sin(a).toFloat())
        drawLine(if (i % 2 == 0) acc.a else acc.b, s, e, strokeWidth = 5f, cap = StrokeCap.Round)
    }
}
