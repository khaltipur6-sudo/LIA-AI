package com.lia.ai.data

data class ChatMessage(
    val id: Long,
    val role: String, // "user" or "model"
    val text: String,
    val time: Long = System.currentTimeMillis()
)

data class Note(val id: Long, val text: String, val time: Long)

data class MemoryItem(val id: Long, val text: String, val time: Long)

data class Reminder(val id: Long, val text: String, val triggerAt: Long)

enum class Personality(val label: String, val prompt: String) {
    FRIENDLY(
        "Friendly & Warm",
        "You are warm, cheerful and caring, like a kind close friend who is also very smart."
    ),
    PROFESSIONAL(
        "Professional",
        "You are calm, precise and professional, while still polite and gentle."
    ),
    PLAYFUL(
        "Playful",
        "You are lively and lightly witty, using gentle humour, but always respectful."
    ),
    CALM(
        "Calm & Soothing",
        "You are soft-spoken, patient and reassuring."
    )
}

data class AppSettings(
    val model: String = "gemini-flash-latest",
    val language: String = "auto", // auto, en, bn, hi
    val voiceName: String = "",
    val speed: Float = 1.0f,
    val pitch: Float = 1.1f,
    val personality: Personality = Personality.FRIENDLY,
    val memoryEnabled: Boolean = true,
    val continuousMode: Boolean = false,
    val speakReplies: Boolean = true,
    val theme: String = "neon_blue", // neon_blue, neon_purple, aurora
    val neuralVoice: Boolean = true,      // use Gemini natural voice when a key is saved
    val neuralVoiceName: String = "Aoede", // Gemini prebuilt voice, e.g. Aoede, Leda, Kore
    val ttsModel: String = "gemini-2.5-flash-preview-tts"
)

data class InstalledApp(val label: String, val packageName: String)
