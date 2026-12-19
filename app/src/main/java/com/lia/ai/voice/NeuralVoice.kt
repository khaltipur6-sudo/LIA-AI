package com.lia.ai.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * LIA's natural voice: asks Gemini's text-to-speech model for audio, then plays it.
 * Uses the user's own Gemini key. Reply text is split into short pieces so speech starts quickly
 * and can be stopped at once. Errors are passed to [onError] so the caller can fall back to the phone's voice.
 */
class NeuralVoice(
    private val scope: CoroutineScope,
    private val onStart: () -> Unit,
    private val onDone: () -> Unit,
    private val onError: (String) -> Unit
) {
    private var job: Job? = null
    private var track: AudioTrack? = null

    @Volatile
    private var stopped = false

    fun speak(apiKey: String, ttsModel: String, voiceName: String, text: String) {
        stop()
        stopped = false
        val pieces = splitForSpeech(text)
        if (pieces.isEmpty()) return
        job = scope.launch {
            withContext(Dispatchers.Main) { onStart() }
            try {
                withContext(Dispatchers.IO) {
                    for (piece in pieces) {
                        if (stopped) break
                        val pcm = synthesize(apiKey, ttsModel, voiceName, piece)
                        if (stopped) break
                        play(pcm)
                    }
                }
                withContext(Dispatchers.Main) { onDone() }
            } catch (e: CancellationException) {
                throw e // stopped on purpose, do not fall back
            } catch (e: Exception) {
                if (!stopped) withContext(Dispatchers.Main) { onError(e.message ?: "voice failed") }
            }
        }
    }

    /** Stops speech right away. Safe to call from the main thread. */
    fun stop() {
        stopped = true
        job?.cancel()
        job = null
        // pause + flush frees the audio buffer so a blocked write() returns; the track is released by play().
        track?.let {
            runCatching { it.pause() }
            runCatching { it.flush() }
        }
    }

    private fun synthesize(apiKey: String, model: String, voiceName: String, text: String): ByteArray {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))
            .put(
                "generationConfig", JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put(
                        "speechConfig", JSONObject().put(
                            "voiceConfig", JSONObject().put(
                                "prebuiltVoiceConfig", JSONObject().put("voiceName", voiceName)
                            )
                        )
                    )
            )
        val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException(
                    when (code) {
                        429 -> "Voice quota reached for today. Using the phone voice."
                        401, 403 -> "Your key can't use the voice model. Using the phone voice."
                        else -> "Voice service error ($code). Using the phone voice."
                    }
                )
            }
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val parts = json.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
            val inline = (0 until (parts?.length() ?: 0))
                .asSequence()
                .mapNotNull { parts!!.optJSONObject(it)?.optJSONObject("inlineData") }
                .firstOrNull()
                ?: throw IOException("No audio came back. Using the phone voice.")
            return Base64.decode(inline.getString("data"), Base64.DEFAULT)
        } finally {
            conn.disconnect()
        }
    }

    private fun play(pcm: ByteArray) {
        val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuf, 16384))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        try {
            t.play()
            var off = 0
            while (off < pcm.size && !stopped) {
                val n = t.write(pcm, off, minOf(4096, pcm.size - off))
                if (n <= 0) break
                off += n
            }
        } finally {
            runCatching { t.release() }
            if (track === t) track = null
        }
    }

    /** Groups sentences into pieces of about 400 characters, so each request is short and quick. */
    private fun splitForSpeech(text: String): List<String> {
        val clean = text.replace(Regex("```[\\s\\S]*?```"), " ").replace(Regex("[*_`#>]"), "")
            .replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return emptyList()
        val sentences = clean.split(Regex("(?<=[।.!?])\\s+"))
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        for (s in sentences) {
            if (cur.isNotEmpty() && cur.length + s.length > 400) {
                out += cur.toString()
                cur.clear()
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(s)
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    companion object {
        const val RATE = 24000
    }
}
