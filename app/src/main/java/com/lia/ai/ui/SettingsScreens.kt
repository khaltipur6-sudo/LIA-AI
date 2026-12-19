package com.lia.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lia.ai.data.Personality

enum class Screen { VOICE, CHAT, MEMORY, SETTINGS, API, PERMISSIONS }

@Composable
private fun SectionTitle(text: String) {
    Text(text.uppercase(), color = NeonBlue, fontSize = 12.sp, letterSpacing = 2.sp, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextHi, fontSize = 16.sp)
            Text(subtitle, color = TextLo, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextLo)
    }
}

@Composable
private fun Dropdown(current: String, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(current, maxLines = 1, color = TextHi)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(text = { Text(label, maxLines = 2) }, onClick = { onSelect(value); open = false })
            }
        }
    }
}

@Composable
private fun ScreenScaffold(title: String, onBack: (() -> Unit)?, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) TextButton(onClick = onBack) { Text("‹ Back", color = NeonBlue) }
            Text(title, color = TextHi, fontSize = 20.sp, modifier = Modifier.padding(start = if (onBack == null) 12.dp else 0.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 24.dp)) {
            content()
        }
    }
}

// =====================================================================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: LiaViewModel, go: (Screen) -> Unit) {
    val s = vm.settings
    var confirmClear by remember { mutableStateOf(false) }

    ScreenScaffold("Settings", null) {
        SectionTitle("Gemini")
        NavRow("API key", if (vm.hasKey) "Key saved securely" else "Not set – tap to add", { go(Screen.API) })
        Spacer(Modifier.height(8.dp))
        Panel {
            Text("Model", color = TextHi)
            val list = (listOf(s.model) + vm.models).distinct()
            Dropdown(s.model, list.map { it to it }) { vm.updateSettings(s.copy(model = it)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { vm.refreshModels() }, enabled = vm.hasKey && !vm.busyModels) {
                    Text(if (vm.busyModels) "Loading…" else "Refresh model list")
                }
            }
            Text("Models marked for generateContent are fetched from your key. If the list is empty, type a model name in the API screen.", color = TextLo, fontSize = 12.sp)
        }

        SectionTitle("Voice")
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Natural voice (Gemini)", color = TextHi)
                    Text("Uses your Gemini key to speak. Falls back to the phone voice if it fails.", color = TextLo, fontSize = 12.sp)
                }
                Switch(checked = s.neuralVoice, onCheckedChange = { vm.updateSettings(s.copy(neuralVoice = it)) })
            }
            if (s.neuralVoice) {
                val natural = listOf("Aoede", "Leda", "Kore", "Zephyr", "Autonoe", "Callirrhoe", "Sulafat", "Vindemiatrix")
                Text("Natural voice style", color = TextHi, modifier = Modifier.padding(top = 4.dp))
                Dropdown(s.neuralVoiceName, natural.map { it to it }) { vm.updateSettings(s.copy(neuralVoiceName = it)) }
                Text("Voice model", color = TextHi, modifier = Modifier.padding(top = 4.dp))
                OutlinedTextField(
                    value = s.ttsModel,
                    onValueChange = { vm.updateSettings(s.copy(ttsModel = it.trim())) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("TTS model name") }
                )
                Text("If this model isn't on your key, type another TTS model name from the list in Settings → Model.", color = TextLo, fontSize = 12.sp)
            }

            Text("Phone voice (fallback)", color = TextHi, modifier = Modifier.padding(top = 8.dp))
            val voiceOptions = listOf("" to "Automatic (female-sounding if available)") + vm.voices.map { it.name to it.label }
            val currentLabel = voiceOptions.firstOrNull { it.first == s.voiceName }?.second ?: "Automatic"
            Dropdown(currentLabel, voiceOptions) { vm.updateSettings(s.copy(voiceName = it)) }
            Text(
                "Android doesn't label voices by gender, so \"female\" is a best guess from the voice name. " +
                    "Install more voices in Android Settings → Text-to-speech.",
                color = TextLo, fontSize = 12.sp
            )

            Text("Language", color = TextHi, modifier = Modifier.padding(top = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("auto" to "Auto", "en" to "English", "bn" to "বাংলা", "hi" to "हिन्दी").forEach { (k, l) ->
                    FilterChip(selected = s.language == k, onClick = { vm.updateSettings(s.copy(language = k)) }, label = { Text(l) })
                }
            }

            Text("Speaking speed: %.2fx".format(s.speed), color = TextHi, modifier = Modifier.padding(top = 8.dp))
            Slider(value = s.speed, onValueChange = { vm.updateSettings(s.copy(speed = it)) }, valueRange = 0.5f..2.0f)
            Text("Voice pitch: %.2f".format(s.pitch), color = TextHi)
            Slider(value = s.pitch, onValueChange = { vm.updateSettings(s.copy(pitch = it)) }, valueRange = 0.7f..1.6f)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Read replies aloud", color = TextHi, modifier = Modifier.weight(1f))
                Switch(checked = s.speakReplies, onCheckedChange = { vm.updateSettings(s.copy(speakReplies = it)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Continuous conversation", color = TextHi, modifier = Modifier.weight(1f))
                Switch(checked = s.continuousMode, onCheckedChange = { vm.updateSettings(s.copy(continuousMode = it)) })
            }
            OutlinedButton(onClick = { vm.previewVoice() }) { Text("Preview voice") }
        }

        SectionTitle("Personality")
        Panel {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Personality.values().forEach { p ->
                    FilterChip(selected = s.personality == p, onClick = { vm.setPersonality(p) }, label = { Text(p.label) })
                }
            }
        }

        SectionTitle("Memory")
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use saved memory", color = TextHi)
                    Text("LIA only saves things when you say \"remember that…\" or add them yourself.", color = TextLo, fontSize = 12.sp)
                }
                Switch(checked = s.memoryEnabled, onCheckedChange = { vm.updateSettings(s.copy(memoryEnabled = it)) })
            }
        }
        Spacer(Modifier.height(8.dp))
        NavRow("Manage memory, notes & reminders", "${vm.memory.size} memories · ${vm.notes.size} notes · ${vm.reminders.size} reminders") { go(Screen.MEMORY) }

        SectionTitle("Permissions")
        NavRow(
            "Accessibility, screen capture, microphone, notifications",
            "Screen control is ${if (vm.a11yEnabled) "enabled" else "off"}"
        ) { go(Screen.PERMISSIONS) }

        SectionTitle("Theme")
        Panel {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("neon_blue" to "Neon Blue", "neon_purple" to "Neon Purple", "aurora" to "Aurora").forEach { (k, l) ->
                    FilterChip(selected = s.theme == k, onClick = { vm.updateSettings(s.copy(theme = k)) }, label = { Text(l) })
                }
            }
        }

        SectionTitle("Data")
        OutlinedButton(onClick = { confirmClear = true }, modifier = Modifier.fillMaxWidth()) { Text("Clear conversation history") }

        SectionTitle("About")
        Panel {
            Text("LIA AI – Your Personal Female AI Assistant", color = TextHi, fontSize = 16.sp)
            Text("Version 1.0.0", color = TextLo, fontSize = 12.sp)
            Text(
                "Powered by Google Gemini through your own API key. Your key is stored encrypted on this device. " +
                    "Chats are sent to Google's Gemini API to generate replies. Screen control only runs after you enable the accessibility service and approve each action.",
                color = TextLo, fontSize = 12.sp
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear conversation?") },
            text = { Text("This deletes the chat history on this device. Memory and notes are kept.") },
            confirmButton = { TextButton(onClick = { vm.clearHistory(); confirmClear = false }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}

// =====================================================================================

@Composable
fun ApiScreen(vm: LiaViewModel, back: () -> Unit) {
    var key by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(vm.settings.model) }

    ScreenScaffold("Gemini API", back) {
        Panel {
            Text(
                if (vm.hasKey) "A key is saved (hidden for safety). Paste a new one to replace it." else "No key saved yet.",
                color = TextHi
            )
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("Gemini API key") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = show, onCheckedChange = { show = it })
                Text("  Show key", color = TextLo)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { vm.saveApiKey(key); key = "" }, enabled = key.isNotBlank()) {
                    Text(if (vm.hasKey) "Update key" else "Save key")
                }
                OutlinedButton(onClick = { vm.removeApiKey() }, enabled = vm.hasKey) { Text("Remove key") }
            }
        }
        SectionTitle("Get a free key")
        Panel {
            Text("1. Open aistudio.google.com/apikey in your browser.\n2. Sign in and create an API key.\n3. Paste it above.", color = TextHi, fontSize = 14.sp)
            Text("The free tier has usage limits that Google can change. If you hit them LIA will tell you.", color = TextLo, fontSize = 12.sp)
        }
        SectionTitle("Model name")
        Panel {
            Text("Pick from the list in Settings, or type any Gemini model name:", color = TextLo, fontSize = 12.sp)
            OutlinedTextField(value = model, onValueChange = { model = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Model") })
            Button(onClick = { vm.updateSettings(vm.settings.copy(model = model.trim())) }, enabled = model.isNotBlank()) { Text("Use this model") }
        }
    }
}

// =====================================================================================

@Composable
fun PermissionsScreen(
    vm: LiaViewModel,
    micGranted: Boolean,
    notifGranted: Boolean,
    requestMic: () -> Unit,
    requestNotif: () -> Unit,
    back: () -> Unit
) {
    ScreenScaffold("Permissions", back) {
        PermRow(
            "Microphone", micGranted,
            "Needed for voice commands. Speech is processed by your phone's speech recognition service.",
            if (micGranted) "Open app settings" else "Allow",
            if (micGranted) ({ vm.openOwnAppSettings() }) else requestMic
        )
        PermRow(
            "Accessibility (screen control)", vm.a11yEnabled,
            "Lets LIA read on-screen text and tap, swipe and scroll – only after you approve each action. " +
                "Android requires you to turn this on yourself: Settings → Accessibility → Installed apps → LIA AI Screen Control. " +
                "(If Android blocks it, open App info → ⋮ → Allow restricted settings first.)",
            "Open Accessibility settings", { vm.openAccessibilitySettings() }
        )
        PermRow(
            "Notifications", notifGranted,
            "Needed to show reminders when they go off.",
            if (notifGranted) "Notification settings" else "Allow",
            if (notifGranted) ({ vm.openNotificationSettings() }) else requestNotif
        )
        PermRow(
            "Screen capture", null,
            "Android asks for your consent every time LIA takes a screenshot to understand your screen. Nothing is recorded. " +
                "Say \"look at my screen\" to try it.",
            "Try it now", { vm.send("look at my screen") }
        )
        PermRow(
            "Saving code to files", null,
            "No storage permission is needed. When you tap Save on a code block, Android's file picker lets you choose where to save.",
            null, {}
        )
    }
}

@Composable
private fun PermRow(title: String, granted: Boolean?, text: String, action: String?, onAction: () -> Unit) {
    Spacer(Modifier.height(10.dp))
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextHi, fontSize = 16.sp, modifier = Modifier.weight(1f))
            if (granted != null) Text(if (granted) "ON" else "OFF", color = if (granted) NeonBlue else NeonPink, fontSize = 12.sp)
        }
        Text(text, color = TextLo, fontSize = 13.sp)
        if (action != null) OutlinedButton(onClick = onAction) { Text(action) }
    }
}

// =====================================================================================

@Composable
fun MemoryScreen(vm: LiaViewModel, back: () -> Unit) {
    var newMemory by remember { mutableStateOf("") }
    var newNote by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    ScreenScaffold("Memory & notes", back) {
        SectionTitle("What LIA remembers")
        Panel {
            if (vm.memory.isEmpty()) Text("Nothing saved yet. Say \"remember that I like jazz\" or add something below.", color = TextLo, fontSize = 13.sp)
            vm.memory.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.text, color = TextHi, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.deleteMemory(m.id) }) { Icon(Icons.Filled.Delete, "Delete memory", tint = NeonPink) }
                }
            }
            OutlinedTextField(value = newMemory, onValueChange = { newMemory = it }, label = { Text("Add a memory") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { vm.addMemory(newMemory); newMemory = "" }, enabled = newMemory.isNotBlank()) { Text("Add") }
                OutlinedButton(onClick = { confirmClear = true }, enabled = vm.memory.isNotEmpty()) { Text("Forget everything") }
            }
        }

        SectionTitle("Notes")
        Panel {
            if (vm.notes.isEmpty()) Text("No notes. Say \"take a note: buy milk\".", color = TextLo, fontSize = 13.sp)
            vm.notes.forEach { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(n.text, color = TextHi, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.deleteNote(n.id) }) { Icon(Icons.Filled.Delete, "Delete note", tint = NeonPink) }
                }
            }
            OutlinedTextField(value = newNote, onValueChange = { newNote = it }, label = { Text("New note") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { vm.addNote(newNote); newNote = "" }, enabled = newNote.isNotBlank()) { Text("Save note") }
        }

        SectionTitle("Reminders")
        Panel {
            if (vm.reminders.isEmpty()) Text("No upcoming reminders. Say \"remind me to call mom in 30 minutes\".", color = TextLo, fontSize = 13.sp)
            val fmt = java.text.SimpleDateFormat("EEE d MMM, hh:mm a", java.util.Locale.getDefault())
            vm.reminders.sortedBy { it.triggerAt }.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.text, color = TextHi)
                        Text(fmt.format(java.util.Date(r.triggerAt)), color = TextLo, fontSize = 12.sp)
                    }
                    IconButton(onClick = { vm.deleteReminder(r.id) }) { Icon(Icons.Filled.Delete, "Delete reminder", tint = NeonPink) }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Forget everything?") },
            text = { Text("All saved memories will be deleted.") },
            confirmButton = { TextButton(onClick = { vm.clearMemory(); confirmClear = false }) { Text("Forget") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}
