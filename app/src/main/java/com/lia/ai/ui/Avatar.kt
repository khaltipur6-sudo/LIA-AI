package com.lia.ai.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A stylised, vector-drawn female AI avatar (flowing hair, face, glowing eyes). */
@Composable
fun LiaAvatar(theme: String, speaking: Boolean, size: Dp = 120.dp, modifier: Modifier = Modifier) {
    val acc = accentFor(theme)
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f

        // hair (back)
        val hairBack = Path().apply {
            moveTo(cx, h * 0.06f)
            cubicTo(w * 0.05f, h * 0.06f, w * 0.0f, h * 0.55f, w * 0.12f, h * 0.95f)
            lineTo(w * 0.30f, h * 0.80f)
            lineTo(w * 0.70f, h * 0.80f)
            lineTo(w * 0.88f, h * 0.95f)
            cubicTo(w * 1.0f, h * 0.55f, w * 0.95f, h * 0.06f, cx, h * 0.06f)
            close()
        }
        drawPath(hairBack, Brush.verticalGradient(listOf(acc.b, acc.a.copy(alpha = 0.7f))))

        // neck
        drawRect(Color(0xFFFFD9C7), Offset(cx - w * 0.07f, h * 0.62f), Size(w * 0.14f, h * 0.2f))

        // face
        drawOval(Color(0xFFFFE3D4), Offset(cx - w * 0.22f, h * 0.18f), Size(w * 0.44f, h * 0.52f))

        // fringe
        val fringe = Path().apply {
            moveTo(cx - w * 0.24f, h * 0.38f)
            cubicTo(cx - w * 0.22f, h * 0.10f, cx + w * 0.22f, h * 0.10f, cx + w * 0.24f, h * 0.38f)
            cubicTo(cx + w * 0.10f, h * 0.24f, cx - w * 0.06f, h * 0.30f, cx - w * 0.24f, h * 0.38f)
            close()
        }
        drawPath(fringe, Brush.horizontalGradient(listOf(acc.a, acc.b)))

        // eyes (glowing)
        val eyeY = h * 0.45f
        for (dx in listOf(-0.09f, 0.09f)) {
            val ex = cx + w * dx
            drawCircle(acc.a.copy(alpha = 0.25f), radius = w * 0.055f, center = Offset(ex, eyeY))
            drawCircle(acc.a, radius = w * 0.028f, center = Offset(ex, eyeY))
            drawCircle(Color.White, radius = w * 0.01f, center = Offset(ex - w * 0.008f, eyeY - w * 0.008f))
            drawArc(Color(0xFF3B2A4A), 200f, 140f, false, Offset(ex - w * 0.045f, eyeY - w * 0.06f), Size(w * 0.09f, w * 0.07f),
                style = Stroke(3f, cap = StrokeCap.Round))
        }

        // mouth (opens slightly while speaking)
        val mouthY = h * 0.58f
        if (speaking) {
            drawOval(Color(0xFFE0507A), Offset(cx - w * 0.045f, mouthY - h * 0.01f), Size(w * 0.09f, h * 0.035f))
        } else {
            drawArc(Color(0xFFE0507A), 10f, 160f, false, Offset(cx - w * 0.05f, mouthY - h * 0.02f), Size(w * 0.10f, h * 0.045f),
                style = Stroke(4f, cap = StrokeCap.Round))
        }

        // neon outline
        drawOval(acc.a.copy(alpha = 0.6f), Offset(cx - w * 0.22f, h * 0.18f), Size(w * 0.44f, h * 0.52f), style = Stroke(2f))
    }
}
