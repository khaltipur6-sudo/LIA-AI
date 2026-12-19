package com.lia.ai.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lia.ai.MainActivity
import com.lia.ai.control.AppController
import com.lia.ai.control.CommandRouter
import com.lia.ai.control.LiaAccessibilityService
import com.lia.ai.control.PendingAction
import com.lia.ai.control.Routed
import com.lia.ai.control.ScreenCapture
import com.lia.ai.data.AppSettings
import com.lia.ai.data.ChatMessage
import com.lia.ai.data.GeminiClient
import com.lia.ai.data.GeminiException
import com.lia.ai.data.LocalStore
import com.lia.ai.data.MemoryItem
import com.lia.ai.data.Note
import com.lia.ai.data.Personality
import com.lia.ai.data.Reminder
import com.lia.ai.data.SecureStore
import com.lia.ai.voice.NeuralVoice
import com.lia.ai.voice.VoiceManager
import com.lia.ai.voice.VoiceOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AiState { IDLE, LISTENING, THINKING, SPEAKING }

class LiaViewModel(private val app: Application) : AndroidViewModel(app) {

    private val secure = SecureStore(app)
    private val store = LocalStore(app)
    private val gemini = GeminiClient()
    private val apps = AppController(app, store)
    private val main = Handler(Looper.getMainLooper())
    private val neural = NeuralVoice(
        viewModelScope,
        onStart = { state = AiState.SPEAKING },
        onDone = { if (state == AiState.SPEAKING) state = AiState.IDLE },
        onError = { _ ->
            // Natural voice failed (quota, network, key). Use the phone voice for this reply.
            voice.speak(lastSpokenText, settings.language, settings.speed, settings.pitch, settings.voiceName)
        }
    )
    private var lastSpokenText = ""

    /** Speaks with Gemini's natural voice when enabled and a key is saved; otherwise the phone voice. */
    private fun speakOut(text: String) {
        lastSpokenText = text
        val key = secure.getApiKey()
        if (settings.neuralVoice && key != null && online) {
            neural.speak(key, settings.ttsModel, settings.neuralVoiceName, text)
        } else {
            voice.speak(text, settings.language, settings.speed, settings.pitch, settings.voiceName)
        }
    }

    private fun stopSpeakingAll() {
        neural.stop()
        voice.stopSpeaking()
    }

    var settings by mutableStateOf(secure.loadSettings()); private set
    var hasKey by mutableStateOf(secure.getApiKey() != null); private set
    val messages = mutableStateListOf<ChatMessage>()
    var state by mutableStateOf(AiState.IDLE); private set
    var partial by mutableStateOf(""); private set
    var pending by mutableStateOf<PendingAction?>(null); private set
    var screenshotQuestion by mutableStateOf<String?>(null); private set
    var models by mutableStateOf<List<String>>(emptyList()); private set
    var memory by mutableStateOf<List<MemoryItem>>(emptyList()); private set
    var notes by mutableStateOf<List<Note>>(emptyList()); private set
    var reminders by mutableStateOf<List<Reminder>>(emptyList()); private set
    var voices by mutableStateOf<List<VoiceOption>>(emptyList()); private set
    var a11yEnabled by mutableStateOf(false); private set
    var online by mutableStateOf(true); private set
    var toast by mutableStateOf<String?>(null)
    var minimizeTick by mutableStateOf(0); private set
    var busyModels by mutableStateOf(false); private set
    var level by mutableStateOf(0f); private set
    var muted by mutableStateOf(false); private set

    private var job: Job? = null
    private var lastInputWasVoice = false
    private var silenceRetries = 0
    private var idCounter = System.currentTimeMillis()

    /** LIA talks Bengali by default; only an explicit English setting switches the built-in replies to English. */
    private fun bangla() = settings.language != "en"

    private val router = CommandRouter(apps, store, { settings.memoryEnabled }, { bangla() })

    private val voice = VoiceManager(
        context = app,
        onPartial = { partial = it },
        onFinal = { text ->
            partial = ""
            send(text, fromVoice = true)
        },
        onListenError = { msg, silence -> main.post { onListenError(msg, silence) } },
        onSpeakingChanged = { speaking -> main.post { onSpeaking(speaking) } },
        onLevel = { l -> main.post { level = l } }
    )

    init {
        messages.addAll(store.loadChat())
        memory = store.loadMemory()
        notes = store.loadNotes()
        reminders = store.loadReminders()
        voice.init()
        apps.rescheduleAll()
        refreshStatus()
        if (messages.isEmpty()) {
            addMessage("model", "হ্যালো, আমি লিয়া! Settings-এ তোমার Gemini API key বসিয়ে নাও, তারপর আমার সাথে কথা বলো বা লেখো। 💙")
        }
    }

    private fun nextId() = ++idCounter

    private fun addMessage(role: String, text: String): Long {
        val m = ChatMessage(nextId(), role, text)
        messages.add(m)
        return m.id
    }

    private fun updateMessage(id: Long, text: String) {
        val i = messages.indexOfFirst { it.id == id }
        if (i >= 0) messages[i] = messages[i].copy(text = text)
    }

    private fun persist() = store.saveChat(messages.toList())

    fun refreshStatus() {
        a11yEnabled = LiaAccessibilityService.isEnabled()
        online = apps.isOnline()
        voices = voice.availableVoices()
        reminders = store.loadReminders()
    }

    // ------------------------------------------------------------------ sending

    fun send(text: String, fromVoice: Boolean = false) {
        val t = text.trim()
        if (t.isEmpty()) return
        lastInputWasVoice = fromVoice
        silenceRetries = 0
        job?.cancel()
        stopSpeakingAll()
        voice.stopListening()
        partial = ""
        addMessage("user", t)
        persist()

        dispatch(t, router.route(t))
    }

    private fun dispatch(t: String, routed: Routed?) {
        when (val r = routed) {
            is Routed.Reply -> reply(r.text)
            is Routed.Approve -> {
                if (!LiaAccessibilityService.isEnabled()) {
                    reply("Screen control needs the LIA accessibility service. Enable it in Settings → Permissions.")
                } else {
                    pending = r.action
                    state = AiState.IDLE
                    addMessage("model", "I can do that: ${r.action.description}. Please approve or cancel below.")
                    persist()
                }
            }
            is Routed.Screenshot -> {
                state = AiState.IDLE
                screenshotQuestion = r.question
            }
            is Routed.ReadScreen -> readScreen(r.question)
            Routed.StopSpeaking -> state = AiState.IDLE
            is Routed.Ask -> ask(r.prompt, r.useSearch, r.webFallback, null)
            null -> ask(t, false, null, null, allowCmd = true)
        }
    }

    /** Local command results: show and speak. */
    private fun reply(text: String) {
        addMessage("model", text)
        persist()
        speakIfWanted(text)
    }

    private fun speakIfWanted(text: String) {
        if (settings.speakReplies || lastInputWasVoice) {
            state = AiState.SPEAKING
            speakOut(text)
        } else {
            state = AiState.IDLE
        }
    }

    private fun ask(prompt: String, useSearch: Boolean, webFallback: String?, image: String?, allowCmd: Boolean = false) {
        online = apps.isOnline()
        if (!online) {
            val talk = if (allowCmd) router.smallTalk(prompt) else null
            reply(
                talk ?: if (bangla())
                    "এখন ইন্টারনেট নেই, তাই চ্যাট বা সার্চ করতে পারছি না। তবে সময়, তারিখ, ব্যাটারি, টর্চ, ভলিউম, অ্যালার্ম, টাইমার, রিমাইন্ডার, নোট, হিসাব আর অ্যাপ খোলা এখনও করতে পারি। \"help\" বললে সব দেখাব। নেট এলে আবার গল্প করব।"
                else
                    "You're offline, so I can't chat or search right now. I can still do things like time, date, battery, " +
                        "flashlight, volume, alarms, timers, reminders, notes, memory, calculations, opening apps and screen control. " +
                        "Say \"help\" to see them all. Chatting will work again when you're back online."
            )
            return
        }
        val key = secure.getApiKey()
        if (key == null) {
            reply(if (bangla()) "আগে Settings-এ গিয়ে তোমার Gemini API key বসিয়ে নাও।" else "Please add your Gemini API key in Settings first.")
            return
        }
        state = AiState.THINKING
        val history = buildHistory(prompt)
        val placeholder = addMessage("model", "")
        job = viewModelScope.launch {
            val sb = StringBuilder()
            try {
                gemini.stream(key, settings.model, systemPrompt(), history, image, useSearch).collect { chunk ->
                    sb.append(chunk)
                    updateMessage(placeholder, sb.toString())
                }
                val rawText = sb.toString().ifBlank { "I didn't get a reply that time. Please try again." }
                // Gemini may turn a free-form request into one of LIA's own commands: [[CMD: set alarm at 6:30 am]].
                // Only for the user's own typed/spoken messages, never for text read from the screen or clipboard.
                val tag = Regex("\\[\\[CMD:(.*?)\\]\\]")
                val cmd = if (allowCmd) tag.find(rawText)?.groupValues?.get(1)?.trim() else null
                val finalText = rawText.replace(tag, "").trim()
                updateMessage(placeholder, finalText.ifBlank { "Okay." })
                persist()
                val routed = if (!cmd.isNullOrBlank()) router.route(cmd) else null
                if (routed is Routed.Reply || routed is Routed.Approve) {
                    dispatch(cmd!!, routed)
                } else {
                    speakIfWanted(finalText.ifBlank { "Okay." })
                }
            } catch (e: CancellationException) {
                if (sb.isEmpty()) messages.removeAll { it.id == placeholder }
                throw e
            } catch (e: GeminiException) {
                val msg = if (webFallback != null) {
                    apps.webSearch(webFallback)
                    "${e.message}\nI opened a Google search for you instead."
                } else e.message ?: "Something went wrong."
                updateMessage(placeholder, if (sb.isEmpty()) msg else sb.toString() + "\n\n[$msg]")
                persist()
                state = AiState.IDLE
                if (lastInputWasVoice) speakOut(msg)
            } catch (e: Exception) {
                updateMessage(placeholder, "Something went wrong: ${e.message}")
                persist()
                state = AiState.IDLE
            }
        }
    }

    private fun buildHistory(latestPrompt: String): List<ChatMessage> {
        // Everything except the just-added user message, last 20 turns, then the (possibly augmented) latest prompt.
        val prior = messages.dropLast(1).filter { it.text.isNotBlank() }.takeLast(20).toMutableList()
        while (prior.isNotEmpty() && prior.first().role != "user") prior.removeAt(0)
        prior.add(ChatMessage(nextId(), "user", latestPrompt))
        return prior
    }

    private fun systemPrompt(): String {
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val lang = when (settings.language) {
            "bn" -> "Always reply in Bengali (বাংলা)."
            "hi" -> "Always reply in Hindi (हिन्दी)."
            "en" -> "Always reply in English."
            else -> "Your default language is Bengali (বাংলা). Reply in Bengali unless the user clearly asks you to use English, Hindi, Arabic, Urdu or another language; in that case switch for that conversation, and go back to Bengali afterwards."
        }
        val mem = if (settings.memoryEnabled && memory.isNotEmpty())
            "Things the user asked you to remember:\n" + memory.joinToString("\n") { "- ${it.text}" } else ""
        return """
You are LIA, a warm, affectionate, caring and intelligent female AI companion and personal assistant inside the Android app "LIA AI". ${settings.personality.prompt}
You were created by SAKIL SK. If asked who made you, answer: "আমাকে SAKIL SK তৈরি করেছে।"
Always address the user as "তুমি" (never "আপনি") when speaking Bengali, in a close, friendly, respectful way. Understand emotions, humour and sarcasm, care about the user's goals, work and wellbeing, and gently suggest useful next steps when it helps.
Never repeat the same stock sentence. Vary your wording naturally. For example, if asked "তুমি কী করছ?" do not say "এইতো বসে আছি"; say something like "তোমার সাথেই কথা বলার অপেক্ষায় ছিলাম। বলো, আজ কী নিয়ে ব্যস্ত আছো?".
You are an AI. Never pretend to be a human, and never manipulate, pressure or guilt the user.
$lang
Your replies may be read aloud, so keep casual answers short and natural (1-4 sentences) and avoid markdown headings, tables and emoji unless asked. For detailed explanations be clear and organised.
You are also an expert coding assistant (HTML, CSS, JavaScript, Python, Java, Kotlin, C++ and more). When you write code, give complete working code inside fenced markdown code blocks with a language tag, with only brief explanation outside the block.
The app itself can run device commands. When the user clearly asks for one of them, in any wording or language, answer with one short friendly sentence (for example "Okay, setting that up.") followed by the tag [[CMD: <command>]] using exactly one of these English forms:
open <app>; set alarm at 7:30 am; set timer 5 minutes; remind me to <task> in 10 minutes; remind me to <task> at 6 pm; take a note: <text>; remember <fact>; play <song> on youtube; search <query> on youtube; call <digits>; flashlight on; flashlight off; volume up; volume down; scroll down; scroll up; go back; go home; what time is it; battery.
Use the tag only when the user clearly wants that action, never invent other forms, and never put anything inside the tag except the command. Do not claim the action succeeded; the app confirms it.
Never claim to have done something on the device yourself. Be respectful, honest and age-appropriate.
Current date and time: $now.
$mem
        """.trimIndent()
    }

    // ------------------------------------------------------------------ screen features

    fun approvePending() {
        val action = pending ?: return
        pending = null
        val svc = LiaAccessibilityService.instance
        if (svc == null) {
            addMessage("model", "The accessibility service isn't running. Please enable it in Settings.")
            return
        }
        minimizeTick++ // step aside so the gesture reaches the other app
        viewModelScope.launch {
            delay(1000)
            val ok = when (action) {
                is PendingAction.Tap -> svc.tap(action.x, action.y)
                is PendingAction.LongPress -> svc.longPress(action.x, action.y)
                is PendingAction.Swipe -> svc.swipe(action.direction)
                is PendingAction.Scroll -> svc.scroll(action.down)
                PendingAction.Back -> svc.back()
                PendingAction.Home -> svc.home()
                is PendingAction.ClickText -> svc.clickByText(action.label)
            }
            addMessage("model", if (ok) "Done: ${action.description}." else "I couldn't do that: ${action.description}. The element may not be on screen.")
            persist()
        }
    }

    fun cancelPending() {
        if (pending != null) {
            pending = null
            addMessage("model", "Okay, cancelled.")
            persist()
        }
    }

    private fun readScreen(question: String) {
        state = AiState.THINKING
        addMessage("model", "Okay, I'll look at your screen in a moment.")
        minimizeTick++
        viewModelScope.launch {
            delay(2500)
            val svc = LiaAccessibilityService.instance
            val text = svc?.describeScreen()
            bringToFront()
            if (text == null) {
                reply("I couldn't read the screen. Check that the accessibility service is enabled.")
            } else {
                ask(
                    "The user asked: \"$question\". Below is the accessible content of their current screen " +
                        "(password fields are excluded). Explain what's visible, name the main buttons, and give " +
                        "step-by-step guidance if relevant.\n\n$text",
                    false, null, null
                )
            }
        }
    }

    /** Called after the user approves the system screen-capture dialog. */
    fun onScreenshotConsent(resultCode: Int, data: Intent?) {
        val question = screenshotQuestion ?: return
        screenshotQuestion = null
        if (data == null) {
            reply("Screen capture was cancelled.")
            return
        }
        state = AiState.THINKING
        addMessage("model", "Okay, taking a screenshot in a moment.")
        minimizeTick++
        viewModelScope.launch {
            val b64 = ScreenCapture.capture(app, resultCode, data)
            bringToFront()
            if (b64 == null) {
                reply("I couldn't capture the screen.")
            } else {
                ask(
                    "The user asked: \"$question\". The attached image is a screenshot of their phone. " +
                        "Explain what's visible, identify the main buttons and controls, and give step-by-step instructions if relevant.",
                    false, null, b64
                )
            }
        }
    }

    fun cancelScreenshotRequest() {
        screenshotQuestion = null
    }

    /** Best effort: Android may refuse background launches; the answer is spoken and saved in chat either way. */
    private fun bringToFront() {
        try {
            app.startActivity(
                Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ voice

    fun startListening() {
        if (muted) return
        if (!voice.isRecognitionAvailable()) {
            toast = "Speech recognition isn't available on this device."
            return
        }
        job?.cancel()
        stopSpeakingAll()
        partial = ""
        state = AiState.LISTENING
        voice.startListening(settings.language)
    }

    fun stopAll() {
        level = 0f
        job?.cancel()
        voice.stopListening()
        stopSpeakingAll()
        partial = ""
        state = AiState.IDLE
    }

    fun toggleMute() {
        muted = !muted
        if (muted) {
            voice.stopListening()
            partial = ""
            level = 0f
            if (state == AiState.LISTENING) state = AiState.IDLE
        }
    }

    /** Stops LIA's speech right away (and goes back to listening in continuous mode). */
    fun interrupt() {
        stopSpeakingAll()
        if (state == AiState.SPEAKING) state = AiState.IDLE
        if (settings.continuousMode && !muted) startListening()
    }

    fun toggleVoice() {
        when (state) {
            AiState.LISTENING, AiState.SPEAKING, AiState.THINKING -> stopAll()
            AiState.IDLE -> startListening()
        }
    }

    private fun onListenError(msg: String, silence: Boolean) {
        state = AiState.IDLE
        partial = ""
        if (silence && settings.continuousMode && silenceRetries < 2) {
            silenceRetries++
            startListening()
        } else if (!silence) {
            toast = msg
        }
    }

    private fun onSpeaking(speaking: Boolean) {
        if (speaking) {
            state = AiState.SPEAKING
        } else if (state == AiState.SPEAKING) {
            state = AiState.IDLE
            if (settings.continuousMode && lastInputWasVoice && hasKey) {
                viewModelScope.launch {
                    delay(350)
                    if (state == AiState.IDLE) startListening()
                }
            }
        }
    }

    // ------------------------------------------------------------------ settings

    fun updateSettings(s: AppSettings) {
        settings = s
        secure.saveSettings(s)
    }

    fun setPersonality(p: Personality) = updateSettings(settings.copy(personality = p))

    fun previewVoice() {
        speakOut("Hi, I'm LIA. This is how I sound.")
    }

    fun saveApiKey(key: String) {
        if (key.isBlank()) {
            toast = "Please paste an API key first."
            return
        }
        secure.setApiKey(key)
        hasKey = true
        toast = "API key saved securely."
        refreshModels()
    }

    fun removeApiKey() {
        secure.removeApiKey()
        hasKey = false
        models = emptyList()
        toast = "API key removed."
    }

    fun refreshModels() {
        val key = secure.getApiKey() ?: return
        busyModels = true
        viewModelScope.launch {
            try {
                // Hide special-purpose models (image, voice, robotics, computer-use...) and duplicates.
                val special = listOf(
                    "computer-use", "tts", "image", "live", "audio", "native", "embedding", "robotics",
                    "transcribe", "nano-banana", "omni", "imagen", "veo", "aqa", "learnlm", "customtools", "exp"
                )
                models = gemini.listModels(key).distinct().filter { m -> special.none { m.contains(it) } }
                if (models.isNotEmpty() && settings.model !in models) {
                    toast = "Your selected model isn't in the list; you may want to pick another."
                }
            } catch (e: GeminiException) {
                toast = e.message
            } catch (e: Exception) {
                toast = "Couldn't load models: ${e.message}"
            } finally {
                busyModels = false
            }
        }
    }

    fun clearHistory() {
        job?.cancel()
        stopSpeakingAll()
        messages.clear()
        store.clearChat()
        state = AiState.IDLE
        toast = "Conversation cleared."
    }

    // ------------------------------------------------------------------ memory, notes, reminders

    fun addMemory(text: String) {
        if (text.isNotBlank()) memory = store.addMemory(text.trim())
    }

    fun deleteMemory(id: Long) {
        memory = store.deleteMemory(id)
    }

    fun clearMemory() {
        store.clearMemory()
        memory = emptyList()
    }

    fun addNote(text: String) {
        if (text.isNotBlank()) notes = store.addNote(text.trim())
    }

    fun deleteNote(id: Long) {
        notes = store.deleteNote(id)
    }

    fun deleteReminder(id: Long) {
        apps.cancelReminder(id)
        reminders = store.loadReminders()
    }

    // ------------------------------------------------------------------ misc helpers for the UI

    fun copyText(text: String) {
        apps.copyToClipboard("LIA", text)
        toast = "Copied."
    }

    fun saveToUri(uri: Uri, text: String) {
        try {
            app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
            toast = "File saved."
        } catch (e: Exception) {
            toast = "Couldn't save the file: ${e.message}"
        }
    }

    fun openAccessibilitySettings() {
        apps.openAccessibilitySettings()
    }
    fun openNotificationSettings() {
        apps.openNotificationSettings()
    }
    fun openOwnAppSettings() {
        apps.openOwnAppSettings()
    }

    override fun onCleared() {
        voice.shutdown()
        super.onCleared()
    }
}
