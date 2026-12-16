package com.lia.ai.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/** A user-facing error with a readable message. */
class GeminiException(message: String, val code: Int = -1) : Exception(message)

class GeminiClient {

    private val base = "https://generativelanguage.googleapis.com/v1beta"

    /**
     * Streams a reply. Emits text chunks as they arrive.
     * @param history previous turns (role "user"/"model"); the last item should be the new user turn.
     * @param imageBase64Jpeg optional screenshot attached to the last user turn.
     * @param useSearch enables Google Search grounding (web search).
     */
    fun stream(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        imageBase64Jpeg: String? = null,
        useSearch: Boolean = false
    ): Flow<String> = channelFlow {
        val body = buildBody(systemPrompt, history, imageBase64Jpeg, useSearch)
        var conn: HttpURLConnection? = null
        try {
            withContext(Dispatchers.IO) {
                val url = URL("$base/models/$model:streamGenerateContent?alt=sse")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 60000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", apiKey)
                }
                conn!!.outputStream.use { it.write(body.toString().toByteArray()) }

                val code = conn!!.responseCode
                if (code !in 200..299) {
                    val err = conn!!.errorStream?.bufferedReader()?.readText().orEmpty()
                    throw GeminiException(friendlyError(code, err), code)
                }
                BufferedReader(InputStreamReader(conn!!.inputStream)).use { reader ->
                    var line = reader.readLine()
                    while (line != null && isActive) {
                        if (line.startsWith("data:")) {
                            val json = line.removePrefix("data:").trim()
                            if (json.isNotEmpty()) {
                                val text = extractText(json)
                                if (text.isNotEmpty()) trySend(text)
                                blockReason(json)?.let {
                                    throw GeminiException("I can't answer that one ($it).")
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
        } catch (e: GeminiException) {
            throw e
        } catch (e: UnknownHostException) {
            throw GeminiException("No internet connection. Please check your network.")
        } catch (e: SocketTimeoutException) {
            throw GeminiException("The connection timed out. Please try again.")
        } catch (e: IOException) {
            throw GeminiException("Network problem: ${e.message ?: "connection failed"}")
        } finally {
            conn?.disconnect()
        }
    }

    /** Lists models that support generateContent, for the Settings model picker. */
    suspend fun listModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        try {
            val conn = (URL("$base/models?pageSize=100").openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("x-goog-api-key", apiKey)
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.readText().orEmpty()
                throw GeminiException(friendlyError(code, err), code)
            }
            val text = conn.inputStream.bufferedReader().readText()
            val arr = JSONObject(text).optJSONArray("models") ?: JSONArray()
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val methods = m.optJSONArray("supportedGenerationMethods") ?: continue
                var ok = false
                for (j in 0 until methods.length()) if (methods.getString(j) == "generateContent") ok = true
                val name = m.optString("name").removePrefix("models/")
                if (ok && name.startsWith("gemini")) out += name
            }
            out.sorted()
        } catch (e: UnknownHostException) {
            throw GeminiException("No internet connection.")
        } catch (e: SocketTimeoutException) {
            throw GeminiException("The connection timed out.")
        }
    }

    private fun buildBody(
        systemPrompt: String,
        history: List<ChatMessage>,
        image: String?,
        useSearch: Boolean
    ): JSONObject {
        val contents = JSONArray()
        history.forEachIndexed { index, msg ->
            val parts = JSONArray().put(JSONObject().put("text", msg.text))
            if (image != null && index == history.lastIndex && msg.role == "user") {
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().put("mime_type", "image/jpeg").put("data", image)
                    )
                )
            }
            contents.put(JSONObject().put("role", msg.role).put("parts", parts))
        }
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
        if (useSearch) {
            body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        }
        return body
    }

    private fun extractText(json: String): String = try {
        val cands = JSONObject(json).optJSONArray("candidates")
        val parts = cands?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        sb.toString()
    } catch (e: Exception) {
        ""
    }

    private fun blockReason(json: String): String? = try {
        JSONObject(json).optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    private fun friendlyError(code: Int, raw: String): String {
        val detail = try {
            JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
        } catch (e: Exception) {
            ""
        }
        return when (code) {
            400 -> if (detail.contains("API key", true)) "Your API key looks invalid. Please check it in Settings."
            else "The request was rejected: $detail"
            401, 403 -> "Your API key was not accepted or doesn't have access to this model. Check it in Settings."
            404 -> "That Gemini model wasn't found. Pick another model in Settings."
            429 -> "Rate limit or free-tier quota reached. Please wait a bit and try again, or switch model."
            in 500..599 -> "Gemini is having trouble right now. Please try again shortly."
            else -> "Gemini error ($code). $detail"
        }
    }
}
