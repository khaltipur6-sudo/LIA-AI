package com.lia.ai.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Stores the Gemini API key encrypted with a key held in the Android Keystore,
 * and keeps the ordinary app settings in regular private preferences.
 * The API key is never hardcoded; the user enters it in Settings.
 */
class SecureStore(private val context: Context) {

    private val secure: SharedPreferences by lazy { openSecure() }
    private val plain: SharedPreferences =
        context.getSharedPreferences("lia_settings", Context.MODE_PRIVATE)

    private fun openSecure(): SharedPreferences {
        fun create(): SharedPreferences {
            val key = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                "lia_secure",
                key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        return try {
            create()
        } catch (e: Exception) {
            // Keystore state can become unreadable (e.g. after restore). Reset and ask for the key again.
            context.deleteSharedPreferences("lia_secure")
            create()
        }
    }

    fun getApiKey(): String? = secure.getString("gemini_api_key", null)?.takeIf { it.isNotBlank() }

    fun setApiKey(key: String) {
        secure.edit().putString("gemini_api_key", key.trim()).apply()
    }

    fun removeApiKey() {
        secure.edit().remove("gemini_api_key").apply()
    }

    fun loadSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            model = plain.getString("model", d.model) ?: d.model,
            language = plain.getString("language", d.language) ?: d.language,
            voiceName = plain.getString("voiceName", d.voiceName) ?: d.voiceName,
            speed = plain.getFloat("speed", d.speed),
            pitch = plain.getFloat("pitch", d.pitch),
            personality = runCatching {
                Personality.valueOf(plain.getString("personality", d.personality.name)!!)
            }.getOrDefault(d.personality),
            memoryEnabled = plain.getBoolean("memoryEnabled", d.memoryEnabled),
            continuousMode = plain.getBoolean("continuousMode", d.continuousMode),
            speakReplies = plain.getBoolean("speakReplies", d.speakReplies),
            theme = plain.getString("theme", d.theme) ?: d.theme,
            neuralVoice = plain.getBoolean("neuralVoice", d.neuralVoice),
            neuralVoiceName = plain.getString("neuralVoiceName", d.neuralVoiceName) ?: d.neuralVoiceName,
            ttsModel = plain.getString("ttsModel", d.ttsModel) ?: d.ttsModel
        )
    }

    fun saveSettings(s: AppSettings) {
        plain.edit()
            .putString("model", s.model)
            .putString("language", s.language)
            .putString("voiceName", s.voiceName)
            .putFloat("speed", s.speed)
            .putFloat("pitch", s.pitch)
            .putString("personality", s.personality.name)
            .putBoolean("memoryEnabled", s.memoryEnabled)
            .putBoolean("continuousMode", s.continuousMode)
            .putBoolean("speakReplies", s.speakReplies)
            .putString("theme", s.theme)
            .putBoolean("neuralVoice", s.neuralVoice)
            .putString("neuralVoiceName", s.neuralVoiceName)
            .putString("ttsModel", s.ttsModel)
            .apply()
    }
}
