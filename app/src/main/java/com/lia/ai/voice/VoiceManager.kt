package com.lia.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

data class VoiceOption(val name: String, val label: String, val locale: String)

/**
 * Wraps Android SpeechRecognizer (speech-to-text) and TextToSpeech.
 * All calls must be made on the main thread.
 */
class VoiceManager(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onListenError: (String, Boolean) -> Unit, // message, isSilenceTimeout
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onLevel: (Float) -> Unit = {}
) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var pendingSpeech: Pair<String, Triple<String, Float, Float>>? = null
    private var queueCount = 0

    fun init() {
        if (tts == null) {
            tts = TextToSpeech(context) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (!ttsReady) {
                    pendingSpeech = null
                    onSpeakingChanged(false)
                } else tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakingChanged(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        queueCount = (queueCount - 1).coerceAtLeast(0)
                        if (queueCount == 0) onSpeakingChanged(false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        queueCount = (queueCount - 1).coerceAtLeast(0)
                        if (queueCount == 0) onSpeakingChanged(false)
                    }
                })
                pendingSpeech?.let { (text, cfg) ->
                    pendingSpeech = null
                    speak(text, cfg.first, cfg.second, cfg.third)
                }
            }
        }
    }

    fun isRecognitionAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /** Female-sounding voices are preferred; Android doesn't expose gender, so we use name hints. */
    fun availableVoices(): List<VoiceOption> {
        val t = tts ?: return emptyList()
        if (!ttsReady) return emptyList()
        val supported = listOf("en", "bn", "hi")
        val voices = try {
            t.voices?.toList().orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
        return voices
            .filter { v -> supported.any { v.locale.language == it } && !v.isNetworkConnectionRequired }
            .sortedWith(compareByDescending<Voice> { looksFemale(it.name) }.thenBy { it.locale.toString() })
            .map { VoiceOption(it.name, "${it.locale.displayName}${if (looksFemale(it.name)) " (female)" else ""} – ${it.name}", it.locale.toString()) }
    }

    private fun looksFemale(name: String): Boolean {
        val n = name.lowercase()
        // Google TTS: "-iob-", "-iof-", "-sfg-", "-tpf-" etc. Pattern: letter before "-network"/"-local" is often gender.
        return Regex("-(iob|iof|tpf|tpc|sfg|iog|bnd|hia|hic)-").containsMatchIn(n) ||
            n.contains("female") || n.contains("-f-") || n.endsWith("-f")
    }

    fun speak(text: String, language: String, speed: Float, pitch: Float, voiceName: String = "") {
        val t = tts
        if (t == null || !ttsReady) {
            pendingSpeech = text to Triple(language, speed, pitch)
            init()
            return
        }
        val clean = cleanForSpeech(text)
        if (clean.isBlank()) return

        t.setSpeechRate(speed)
        t.setPitch(pitch)

        var voiceSet = false
        if (voiceName.isNotBlank()) {
            val v = t.voices?.firstOrNull { it.name == voiceName }
            if (v != null) {
                t.voice = v
                voiceSet = true
            }
        }
        if (!voiceSet) {
            val locale = when (language) {
                "bn" -> Locale("bn", "IN")
                "hi" -> Locale("hi", "IN")
                "en" -> Locale("en", "IN")
                else -> detectLocale(clean)
            }
            val r = t.setLanguage(locale)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                t.setLanguage(Locale.US)
            } else {
                // Prefer a female-sounding voice in this language if one exists.
                t.voices?.filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
                    ?.firstOrNull { looksFemale(it.name) }
                    ?.let { t.voice = it }
            }
        }

        // Split long replies so interruption is quick and no utterance exceeds the engine limit.
        val chunks = clean.chunked(3500)
        chunks.forEachIndexed { i, c ->
            queueCount++
            t.speak(c, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "lia-${System.nanoTime()}")
        }
    }

    private fun detectLocale(text: String): Locale {
        val bengali = text.count { it in 'ঀ'..'৿' }
        val devanagari = text.count { it in 'ऀ'..'ॿ' }
        return when {
            bengali > 2 && bengali >= devanagari -> Locale("bn", "IN")
            devanagari > 2 -> Locale("hi", "IN")
            else -> Locale("en", "IN")
        }
    }

    private fun cleanForSpeech(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), " (code shown on screen) ")
            .replace(Regex("[*_`#>]"), "")
            .replace(Regex("\\[(.*?)]\\(.*?\\)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun stopSpeaking() {
        tts?.stop()
        queueCount = 0
        onSpeakingChanged(false)
    }

    fun startListening(language: String) {
        stopListening()
        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.let(onPartial)
            }

            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (text.isNullOrBlank()) onListenError("I didn't catch that.", true) else onFinal(text)
            }

            override fun onError(error: Int) {
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        onListenError("I didn't hear anything.", true)
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        onListenError("Microphone permission is needed.", false)
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        onListenError("Speech recognition needs a network connection.", false)
                    SpeechRecognizer.ERROR_CLIENT -> {}
                    else -> onListenError("Speech recognition error ($error).", false)
                }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            val tag = when (language) {
                "bn" -> "bn-IN"
                "hi" -> "hi-IN"
                "en" -> "en-IN"
                else -> Locale.getDefault().toLanguageTag()
            }
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
        }
        sr.startListening(intent)
    }

    fun stopListening() {
        recognizer?.let {
            try {
                it.cancel()
                it.destroy()
            } catch (_: Exception) {
            }
        }
        recognizer = null
    }

    fun shutdown() {
        stopListening()
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }
}
