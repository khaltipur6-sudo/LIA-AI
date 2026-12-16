package com.lia.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lia.ai.data.ChatMessage

@Composable
fun ChatScreen(
    vm: LiaViewModel,
    onMic: () -> Unit,
    onSaveCode: (lang: String, code: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    val acc = accentFor(vm.settings.theme)
    val lastText = vm.messages.lastOrNull()?.text?.length ?: 0

    LaunchedEffect(vm.messages.size, lastText) {
        if (vm.messages.isNotEmpty()) listState.scrollToItem(vm.messages.lastIndex)
    }

    Column(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(vm.messages, key = { it.id }) { m ->
                Bubble(m, vm.state == AiState.THINKING && m == vm.messages.lastOrNull(), acc, vm, onSaveCode)
            }
        }

        vm.pending?.let { action ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .background(Card, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Text("Approve screen action?", color = acc.a, fontSize = 13.sp)
                Text(action.description, color = TextHi, fontSize = 16.sp, modifier = Modifier.padding(vertical = 6.dp))
                Text("LIA will step aside, then perform it once.", color = TextLo, fontSize = 12.sp)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { vm.approvePending() }) { Text("Approve") }
                    OutlinedButton(onClick = { vm.cancelPending() }) { Text("Cancel") }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message LIA…", color = TextLo) },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (input.isNotBlank()) { vm.send(input); input = "" }
                }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = acc.a, unfocusedBorderColor = Color0x33
                )
            )
            val listening = vm.state == AiState.LISTENING
            IconButton(
                onClick = onMic,
                modifier = Modifier.size(48.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(acc.a, acc.b)))
            ) {
                Icon(if (listening || vm.state == AiState.SPEAKING) Icons.Filled.Stop else Icons.Filled.Mic, "Voice", tint = Bg)
            }
            IconButton(
                onClick = { if (input.isNotBlank()) { vm.send(input); input = "" } },
                modifier = Modifier.size(48.dp).clip(CircleShape).background(Card)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = acc.a)
            }
        }
    }
}

private val Color0x33 = androidx.compose.ui.graphics.Color(0x3338BDF8)

@Composable
private fun Bubble(
    m: ChatMessage,
    thinking: Boolean,
    acc: Accent,
    vm: LiaViewModel,
    onSaveCode: (String, String) -> Unit
) {
    val isUser = m.role == "user"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier
                .widthIn(max = 340.dp)
                .clip(RoundedCornerShape(18.dp))
                .then(
                    if (isUser) Modifier.background(Brush.linearGradient(listOf(acc.a.copy(alpha = 0.85f), acc.b.copy(alpha = 0.85f))))
                    else Modifier.background(Card)
                )
                .padding(12.dp)
        ) {
            if (m.text.isEmpty() && thinking) {
                Text("LIA is thinking…", color = TextLo, fontSize = 14.sp)
            } else {
                SelectionContainer {
                    Column {
                        parseSegments(m.text).forEach { seg ->
                            when (seg) {
                                is Segment.Text -> Text(
                                    seg.text.trim(),
                                    color = if (isUser) Bg else TextHi,
                                    fontSize = 15.sp,
                                    lineHeight = 21.sp
                                )
                                is Segment.Code -> CodeBlock(
                                    lang = seg.lang,
                                    code = seg.code,
                                    onCopy = { vm.copyText(seg.code) },
                                    onSave = { onSaveCode(seg.lang, seg.code) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
