package com.lia.ai.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun VoiceScreen(vm: LiaViewModel, onMic: () -> Unit, modifier: Modifier = Modifier) {
    val acc = accentFor(vm.settings.theme)
    val state = vm.state
    val lastReply = vm.messages.lastOrNull { it.role == "model" }?.text.orEmpty()
    val lastUser = vm.messages.lastOrNull { it.role == "user" }?.text.orEmpty()

    val label = when (state) {
        AiState.IDLE -> if (!vm.hasKey) "Add your Gemini API key in Settings" else "Tap the mic and talk to me"
        AiState.LISTENING -> "Listening…"
        AiState.THINKING -> "Thinking…"
        AiState.SPEAKING -> "Speaking…"
    }

    Column(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Bg, BgSoft, Bg)))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))
        Text("LIA AI", color = acc.a, fontSize = 22.sp, letterSpacing = 6.sp)
        Text(
            if (vm.online) "online" else "offline – basic commands only",
            color = if (vm.online) TextLo else NeonPink, fontSize = 12.sp
        )

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AiCore(state, vm.settings.theme, size = 300.dp)
            LiaAvatar(vm.settings.theme, speaking = state == AiState.SPEAKING, size = 130.dp)
        }

        Text(label, color = acc.a, fontSize = 16.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))

        val shown = when {
            state == AiState.LISTENING && vm.partial.isNotBlank() -> "“${vm.partial}”"
            state == AiState.THINKING -> lastUser
            else -> lastReply
        }
        Text(
            shown,
            color = TextHi,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().height(110.dp).padding(horizontal = 8.dp)
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = vm.settings.continuousMode,
                onClick = { vm.updateSettings(vm.settings.copy(continuousMode = !vm.settings.continuousMode)) },
                label = { Text("Continuous conversation") }
            )
        }
        Spacer(Modifier.height(14.dp))

        MicButton(state, vm.settings.theme, onMic)
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun MicButton(state: AiState, theme: String, onClick: () -> Unit) {
    val acc = accentFor(theme)
    val t = rememberInfiniteTransition(label = "mic")
    val pulse by t.animateFloat(1f, 1.18f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")
    val active = state != AiState.IDLE
    Box(contentAlignment = Alignment.Center) {
        if (state == AiState.LISTENING) {
            Box(
                Modifier.size(92.dp).scale(pulse).clip(CircleShape)
                    .background(acc.a.copy(alpha = 0.25f))
            )
        }
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(76.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(acc.a, acc.b)))
        ) {
            Icon(if (active) Icons.Filled.Stop else Icons.Filled.Mic, if (active) "Stop" else "Start listening", tint = Bg, modifier = Modifier.size(36.dp))
        }
    }
}
