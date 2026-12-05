package com.example.ai

import android.util.Log
import com.example.BuildConfig
import com.example.data.AiModelChoice
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

private const val TAG = "GeminiChatService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val CONNECT_TIMEOUT_MS = 12_000
private const val READ_TIMEOUT_MS = 30_000
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private const val PLACEHOLDER_API_KEY = "MY_GEMINI_API_KEY"

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ChatTurn(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampLabel: String,
    val modelTag: String? = null,
    val isStreaming: Boolean = false
)

data class StreamReplyResult(
    val text: String,
    val modelUsed: String
)

private class GeminiHttpException(
    val statusCode: Int,
    override val message: String
) : Exception(message)

/**
 * Multi-turn streaming Gemini chat service supporting:
 * 1. Direct Gemini Developer API key (user-entered in Settings or injected via BuildConfig.GEMINI_API_KEY).
 * 2. Firebase AI Logic fallback when no API key is configured and google-services.json is initialized.
 * Includes automatic split-timeout failover across models for transient errors and unavailable model IDs.
 */
class GeminiChatService {

    private val flashLiteModel: GenerativeModel by lazy {
        createModel(
            modelName = MODEL_FLASH_LITE,
            level = ThinkingLevel.MINIMAL
        )
    }

    private val hydrogenModel: GenerativeModel by lazy {
        createModel(
            modelName = MODEL_HYDROGEN,
            level = ThinkingLevel.LOW
        )
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content? = null
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = systemInstruction
    )

    private fun resolveFirebaseModels(
        preferred: AiModelChoice,
        systemPrompt: String
    ): Pair<Pair<String, GenerativeModel>, Pair<String, GenerativeModel>> {
        val sysContent = if (systemPrompt.isNotBlank()) {
            content { text(systemPrompt) }
        } else {
            null
        }
        val flashPair = if (sysContent == null) {
            MODEL_FLASH_LITE to flashLiteModel
        } else {
            MODEL_FLASH_LITE to createModel(MODEL_FLASH_LITE, ThinkingLevel.MINIMAL, sysContent)
        }
        val hydrogenPair = if (sysContent == null) {
            MODEL_HYDROGEN to hydrogenModel
        } else {
            MODEL_HYDROGEN to createModel(MODEL_HYDROGEN, ThinkingLevel.LOW, sysContent)
        }
        return when (preferred) {
            AiModelChoice.FLASH_LITE_35 -> flashPair to hydrogenPair
            AiModelChoice.HYDROGEN_4 -> hydrogenPair to flashPair
        }
    }

    private fun resolveApiKeyCandidateModels(preferred: AiModelChoice): List<String> = when (preferred) {
        AiModelChoice.FLASH_LITE_35 -> listOf(
            MODEL_FLASH_LITE,
            MODEL_API_FALLBACK_LITE,
            MODEL_API_FALLBACK_FLASH
        )
        AiModelChoice.HYDROGEN_4 -> listOf(
            MODEL_HYDROGEN,
            MODEL_API_FALLBACK_FLASH,
            MODEL_API_FALLBACK_LITE
        )
    }

    private fun isTransientFirebaseFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun shouldFailoverHttp(e: GeminiHttpException): Boolean {
        if (e.statusCode == 404 || e.statusCode == 429 || e.statusCode == 503 || e.statusCode == 504 || e.statusCode == 500) {
            return true
        }
        val lower = e.message.lowercase()
        if (e.statusCode == 400 && ("not found" in lower || "not supported" in lower)) {
            return true
        }
        return false
    }

    suspend fun sendMessageStreaming(
        preferredModel: AiModelChoice,
        systemPrompt: String,
        historyTurns: List<ChatTurn>,
        userMessage: String,
        apiKey: String? = null,
        onDelta: (accumulatedText: String, modelId: String) -> Unit
    ): StreamReplyResult {
        val cleanKey = apiKey?.trim()?.takeIf { isUsableApiKey(it) }
        return if (cleanKey != null) {
            sendViaApiKeyStreaming(
                apiKey = cleanKey,
                preferredModel = preferredModel,
                systemPrompt = systemPrompt,
                historyTurns = historyTurns,
                userMessage = userMessage,
                onDelta = onDelta
            )
        } else {
            sendViaFirebaseStreaming(
                preferredModel = preferredModel,
                systemPrompt = systemPrompt,
                historyTurns = historyTurns,
                userMessage = userMessage,
                onDelta = onDelta
            )
        }
    }

    private suspend fun sendViaFirebaseStreaming(
        preferredModel: AiModelChoice,
        systemPrompt: String,
        historyTurns: List<ChatTurn>,
        userMessage: String,
        onDelta: (accumulatedText: String, modelId: String) -> Unit
    ): StreamReplyResult {
        val history = historyTurns
            .filter { !it.isStreaming && it.text.isNotBlank() }
            .takeLast(18)
            .map { turn ->
                content(if (turn.isUser) "user" else "model") {
                    text(turn.text)
                }
            }

        val (primaryPair, fallbackPair) = resolveFirebaseModels(preferredModel, systemPrompt)

        try {
            val text = withTimeout(PRIMARY_TIMEOUT_MS) {
                streamWithFirebaseModel(primaryPair.second, primaryPair.first, history, userMessage, onDelta)
            }
            return StreamReplyResult(text = text, modelUsed = primaryPair.first)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ${primaryPair.first} timed out; failing over to ${fallbackPair.first}", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFirebaseFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ${primaryPair.first} hit transient error; failing over to ${fallbackPair.first}", e)
        }

        val fallbackText = withTimeout(FALLBACK_TIMEOUT_MS) {
            streamWithFirebaseModel(fallbackPair.second, fallbackPair.first, history, userMessage, onDelta)
        }
        return StreamReplyResult(text = fallbackText, modelUsed = fallbackPair.first)
    }

    private suspend fun streamWithFirebaseModel(
        model: GenerativeModel,
        modelId: String,
        history: List<Content>,
        userMessage: String,
        onDelta: (String, String) -> Unit
    ): String {
        val chat = model.startChat(history = history)
        val buffer = StringBuilder()
        chat.sendMessageStream(userMessage).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                onDelta(buffer.toString(), modelId)
            }
        }
        return buffer.toString()
    }

    private suspend fun sendViaApiKeyStreaming(
        apiKey: String,
        preferredModel: AiModelChoice,
        systemPrompt: String,
        historyTurns: List<ChatTurn>,
        userMessage: String,
        onDelta: (accumulatedText: String, modelId: String) -> Unit
    ): StreamReplyResult {
        val candidates = resolveApiKeyCandidateModels(preferredModel)
        val payload = buildRestPayload(systemPrompt, historyTurns, userMessage)
        var lastError: Exception? = null

        for ((index, modelId) in candidates.withIndex()) {
            val isLast = index == candidates.lastIndex
            val timeoutMs = if (index == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
            try {
                val text = withTimeout(timeoutMs) {
                    streamRestModel(apiKey, modelId, payload, onDelta)
                }
                if (text.isNotBlank()) {
                    return StreamReplyResult(text = text, modelUsed = modelId)
                }
                lastError = IllegalStateException("Model $modelId returned an empty response.")
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                if (isLast) throw e
                Log.w(TAG, "REST model $modelId timed out; failing over to next model")
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiHttpException) {
                lastError = e
                if (isLast || !shouldFailoverHttp(e)) {
                    throw friendlyHttpError(e)
                }
                Log.w(TAG, "REST model $modelId returned HTTP ${e.statusCode}; failing over")
            } catch (e: Exception) {
                lastError = e
                if (isLast) throw e
                Log.w(TAG, "REST model $modelId failed; failing over", e)
            }
        }

        throw lastError ?: IllegalStateException("Failed to reach Gemini API.")
    }

    private fun friendlyHttpError(e: GeminiHttpException): Exception {
        val detail = e.message.trim()
        val lower = detail.lowercase()
        val msg = when {
            e.statusCode == 401 || e.statusCode == 403 || "api key not valid" in lower || "api_key_invalid" in lower ->
                "Invalid Gemini API key (HTTP ${e.statusCode}). Check your key in Settings -> Gemini AI Engine."
            e.statusCode == 429 ->
                "Gemini API rate limit or quota exceeded (HTTP 429). Wait a moment and retry."
            else ->
                if (detail.isNotBlank()) "Gemini API error (${e.statusCode}): $detail"
                else "Gemini API request failed with HTTP ${e.statusCode}."
        }
        return IllegalStateException(msg, e)
    }

    private fun buildRestPayload(
        systemPrompt: String,
        historyTurns: List<ChatTurn>,
        userMessage: String
    ): String {
        val root = JSONObject()

        if (systemPrompt.isNotBlank()) {
            val sysParts = JSONArray().put(JSONObject().put("text", systemPrompt))
            root.put("systemInstruction", JSONObject().put("parts", sysParts))
        }

        val contents = JSONArray()
        historyTurns
            .filter { !it.isStreaming && it.text.isNotBlank() }
            .takeLast(18)
            .forEach { turn ->
                val parts = JSONArray().put(JSONObject().put("text", turn.text))
                contents.put(
                    JSONObject()
                        .put("role", if (turn.isUser) "user" else "model")
                        .put("parts", parts)
                )
            }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
        )
        root.put("contents", contents)
        return root.toString()
    }

    private suspend fun streamRestModel(
        apiKey: String,
        modelId: String,
        jsonPayload: String,
        onDelta: (String, String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val endpoint = URL("$GEMINI_API_BASE/$modelId:streamGenerateContent?alt=sse")
        val conn = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "text/event-stream")
            // Send API key via header so it never appears in request URLs or logs
            setRequestProperty("x-goog-api-key", apiKey)
        }

        try {
            conn.outputStream.use { out ->
                out.write(jsonPayload.toByteArray(StandardCharsets.UTF_8))
                out.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val rawError = conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
                val parsedMessage = extractErrorMessage(rawError).ifBlank { conn.responseMessage.orEmpty() }
                throw GeminiHttpException(code, parsedMessage)
            }

            val accumulated = StringBuilder()
            val dataBuffer = StringBuilder()

            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("data:") -> {
                            val chunk = line.removePrefix("data:").trimStart()
                            if (chunk != "[DONE]") {
                                if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                                dataBuffer.append(chunk)
                            }
                        }
                        line.isEmpty() -> {
                            if (dataBuffer.isNotEmpty()) {
                                val delta = extractTextDelta(dataBuffer.toString())
                                dataBuffer.setLength(0)
                                if (delta.isNotEmpty()) {
                                    accumulated.append(delta)
                                    onDelta(accumulated.toString(), modelId)
                                }
                            }
                        }
                    }
                }
                if (dataBuffer.isNotEmpty()) {
                    val delta = extractTextDelta(dataBuffer.toString())
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        onDelta(accumulated.toString(), modelId)
                    }
                }
            }

            accumulated.toString()
        } finally {
            conn.disconnect()
        }
    }

    private fun extractTextDelta(jsonChunk: String): String {
        return runCatching {
            val obj = JSONObject(jsonChunk)
            val candidates = obj.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val text = part.optString("text", "")
                if (text.isNotEmpty()) sb.append(text)
            }
            sb.toString()
        }.getOrDefault("")
    }

    private fun extractErrorMessage(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        return runCatching {
            val trimmed = rawBody.trim()
            val obj = if (trimmed.startsWith("[")) {
                JSONArray(trimmed).optJSONObject(0)
            } else {
                JSONObject(trimmed)
            }
            obj?.optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("").ifBlank { rawBody.take(240) }
    }

    companion object {
        const val MODEL_FLASH_LITE = "gemini-3.5-flash-lite"
        const val MODEL_HYDROGEN = "gemini-4-hydrogen"
        private const val MODEL_API_FALLBACK_LITE = "gemini-2.5-flash-lite"
        private const val MODEL_API_FALLBACK_FLASH = "gemini-2.5-flash"

        fun isUsableApiKey(raw: String?): Boolean {
            val trimmed = raw?.trim().orEmpty()
            return trimmed.isNotEmpty() && !trimmed.equals(PLACEHOLDER_API_KEY, ignoreCase = true)
        }

        fun buildConfigApiKey(): String? {
            val raw = runCatching { BuildConfig.GEMINI_API_KEY }.getOrDefault("")
            return raw.trim().takeIf { isUsableApiKey(it) }
        }
    }
}
