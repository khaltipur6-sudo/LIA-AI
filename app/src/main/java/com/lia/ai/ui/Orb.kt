package com.lia.ai.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * LIA's glowing orb. [level] (0..1) is the live microphone volume while listening,
 * so the orb reacts to the user's voice. Other states use their own animation.
 */
@Composable
fun LiaOrb(state: AiState, theme: String, level: Float, size: Dp = 300.dp, modifier: Modifier = Modifier) {
    val acc = accentFor(theme)
    val t = rememberInfiniteTransition(label = "orb")
    val breathe by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val think by t.animateFloat(0f, 1f, infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse), label = "t")
    val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "p")
    val smooth by animateFloatAsState(level, tween(90), label = "lvl")

    Box(modifier.size(size)) {
        Canvas(Modifier.size(size)) {
            val c = center
            val r = this.size.minDimension / 2f

            // how big and how bright the orb is right now
            val energy = when (state) {
                AiState.IDLE -> 0.25f + 0.1f * breathe
                AiState.LISTENING -> 0.35f + 0.65f * smooth
                AiState.THINKING -> 0.5f + 0.25f * think
                AiState.SPEAKING -> 0.55f + 0.3f * ((sin(phase * 2f) + 1f) / 2f)
            }
            val body = r * (0.42f + 0.1f * energy)

            // outer halo
            drawCircle(
                Brush.radialGradient(
                    listOf(acc.a.copy(alpha = 0.10f + 0.28f * energy), acc.b.copy(alpha = 0.05f + 0.12f * energy), Color.Transparent),
                    center = c, radius = r
                ),
                radius = r, center = c
            )

            // soft wobbling rings give the orb a 3D, liquid feel
            for (i in 0 until 3) {
                val wob = sin(phase + i * 2.1f)
                val rr = body * (1.12f + 0.1f * i) + wob * body * 0.04f * (0.5f + energy)
                drawCircle(
                    (if (i % 2 == 0) acc.a else acc.b).copy(alpha = 0.22f - 0.05f * i),
                    radius = rr, center = c, style = Stroke(width = 3f + 2f * energy)
                )
            }

            // speaking: ripples travelling outwards
            if (state == AiState.SPEAKING) {
                for (i in 0 until 3) {
                    val p = ((phase / (2 * PI).toFloat()) + i / 3f) % 1f
                    drawCircle(acc.a.copy(alpha = (1f - p) * 0.4f), radius = body * (1f + 0.8f * p), center = c, style = Stroke(3f))
                }
            }

            // thinking: orbiting spark
            if (state == AiState.THINKING) {
                val ang = phase * 1.6f
                drawCircle(Color.White.copy(alpha = 0.9f), radius = 7f, center = Offset(c.x + body * 1.25f * cos(ang), c.y + body * 1.25f * sin(ang)))
            }

            // the orb itself, lit from the top-left
            drawCircle(
                Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.95f), acc.a, acc.b, acc.b.copy(alpha = 0.55f)),
                    center = Offset(c.x - body * 0.3f, c.y - body * 0.35f),
                    radius = body * 1.55f
                ),
                radius = body, center = c
            )
            // glossy highlight
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.55f), Color.Transparent),
                    center = Offset(c.x - body * 0.35f, c.y - body * 0.4f), radius = body * 0.55f
                ),
                radius = body * 0.55f, center = Offset(c.x - body * 0.35f, c.y - body * 0.4f)
            )

            // mic activity bars around the orb while listening
            if (state == AiState.LISTENING) {
                val n = 36
                for (i in 0 until n) {
                    val a = 2 * PI * i / n
                    val h = body * 0.5f * smooth * (0.35f + 0.65f * ((sin(phase * 3f + i * 0.9f) + 1f) / 2f))
                    val s = Offset(c.x + body * 1.32f * cos(a).toFloat(), c.y + body * 1.32f * sin(a).toFloat())
                    val e = Offset(c.x + (body * 1.32f + 6f + h) * cos(a).toFloat(), c.y + (body * 1.32f + 6f + h) * sin(a).toFloat())
                    drawLine(acc.a.copy(alpha = 0.85f), s, e, strokeWidth = 4f, cap = StrokeCap.Round)
                }
            }
        }
    }
}
