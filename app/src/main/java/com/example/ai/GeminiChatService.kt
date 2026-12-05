package com.example.ai

import android.util.Log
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiChatService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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

/**
 * Multi-turn streaming Gemini chat service backed by Firebase AI Logic.
 * Uses lazy initialization, explicit thinkingConfig matched to each model,
 * and split-timeout failover across transient errors (timeout, 429, 503/504).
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

    private fun resolveModels(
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

    private fun isTransientAiFailure(e: Exception): Boolean {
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

    suspend fun sendMessageStreaming(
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

        val (primaryPair, fallbackPair) = resolveModels(preferredModel, systemPrompt)

        try {
            val text = withTimeout(PRIMARY_TIMEOUT_MS) {
                streamWithModel(primaryPair.second, primaryPair.first, history, userMessage, onDelta)
            }
            return StreamReplyResult(text = text, modelUsed = primaryPair.first)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ${primaryPair.first} timed out; failing over to ${fallbackPair.first}", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ${primaryPair.first} hit transient error; failing over to ${fallbackPair.first}", e)
        }

        val fallbackText = withTimeout(FALLBACK_TIMEOUT_MS) {
            streamWithModel(fallbackPair.second, fallbackPair.first, history, userMessage, onDelta)
        }
        return StreamReplyResult(text = fallbackText, modelUsed = fallbackPair.first)
    }

    private suspend fun streamWithModel(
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

    companion object {
        const val MODEL_FLASH_LITE = "gemini-3.5-flash-lite"
        const val MODEL_HYDROGEN = "gemini-4-hydrogen"
    }
}
