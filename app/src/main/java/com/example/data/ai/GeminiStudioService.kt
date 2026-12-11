package com.example.data.ai

import android.util.Log
import com.example.data.local.ChatMessageEntity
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
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.diagnostics.ApiLogLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiStudioService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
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
    "deadline exceeded"
)

sealed interface AiStreamEvent {
    data class Chunk(val accumulatedText: String, val modelName: String) : AiStreamEvent
    data class Completed(val fullText: String, val modelName: String) : AiStreamEvent
}

data class GeminiProbeResult(
    val isConnected: Boolean,
    val modelUsed: String,
    val latencyMs: Long,
    val detail: String
)

class GeminiStudioService {

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemPrompt) }
    )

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

    private suspend fun <T> runWithFallback(
        systemInstruction: String,
        block: suspend (model: GenerativeModel, modelName: String) -> T
    ): T {
        val primary by lazy {
            createModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemInstruction)
        }
        val fallback by lazy {
            createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstruction)
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, PRIMARY_MODEL) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
            ApiDiagnosticsTracker.record(
                ApiBackendId.GEMINI_AI,
                "Fallback ($PRIMARY_MODEL -> $FALLBACK_MODEL)",
                ApiLogLevel.INFO,
                "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; switched to $FALLBACK_MODEL."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
            ApiDiagnosticsTracker.record(
                ApiBackendId.GEMINI_AI,
                "Fallback ($PRIMARY_MODEL -> $FALLBACK_MODEL)",
                ApiLogLevel.INFO,
                "Transient error (${e.localizedMessage ?: "error"}); switched to $FALLBACK_MODEL."
            )
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
    }

    suspend fun testConnection(): GeminiProbeResult {
        val start = System.currentTimeMillis()
        return try {
            val (replyText, modelUsed) = runWithFallback("You are a concise health-check responder.") { model, modelName ->
                val resp = model.generateContent("Reply with OK.")
                resp.text.orEmpty().trim() to modelName
            }
            val elapsed = System.currentTimeMillis() - start
            if (replyText.isBlank()) {
                val msg = "Firebase AI Logic responded empty payload from $modelUsed."
                ApiDiagnosticsTracker.record(ApiBackendId.GEMINI_AI, "Test Connection", ApiLogLevel.ERROR, msg, elapsed)
                GeminiProbeResult(false, modelUsed, elapsed, msg)
            } else {
                val msg = "Live response verified via $modelUsed (Firebase App Check): \"${replyText.take(40)}\""
                ApiDiagnosticsTracker.record(ApiBackendId.GEMINI_AI, "Test Connection", ApiLogLevel.SUCCESS, msg, elapsed)
                GeminiProbeResult(true, modelUsed, elapsed, msg)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            val errMsg = e.localizedMessage ?: "Firebase AI Logic request failed"
            ApiDiagnosticsTracker.record(ApiBackendId.GEMINI_AI, "Test Connection", ApiLogLevel.ERROR, errMsg, elapsed)
            GeminiProbeResult(false, PRIMARY_MODEL, elapsed, errMsg)
        }
    }

    fun streamGeneration(
        systemInstruction: String,
        prompt: String
    ): Flow<AiStreamEvent> = flow {
        val start = System.currentTimeMillis()
        try {
            val result = runWithFallback(systemInstruction) { model, modelName ->
                val accumulated = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(AiStreamEvent.Chunk(accumulated.toString(), modelName))
                    }
                }
                accumulated.toString() to modelName
            }

            val (fullText, modelName) = result
            val elapsed = System.currentTimeMillis() - start
            if (fullText.isBlank()) {
                val err = "Gemini returned an empty response."
                ApiDiagnosticsTracker.record(ApiBackendId.GEMINI_AI, "Tool Stream", ApiLogLevel.ERROR, err, elapsed)
                throw IllegalStateException("Gemini returned an empty response. Please try again.")
            }
            ApiDiagnosticsTracker.record(
                ApiBackendId.GEMINI_AI,
                "Tool Stream ($modelName)",
                ApiLogLevel.SUCCESS,
                "Generated ${fullText.length} chars.",
                elapsed
            )
            emit(AiStreamEvent.Completed(fullText, modelName))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            ApiDiagnosticsTracker.record(
                ApiBackendId.GEMINI_AI,
                "Tool Stream",
                ApiLogLevel.ERROR,
                e.localizedMessage ?: "Gemini generation failed",
                elapsed
            )
            throw e
        }
    }

    fun streamChatReply(
        systemInstruction: String,
        historyMessages: List<ChatMessageEntity>,
        userMessage: String
    ): Flow<AiStreamEvent> = flow {
        val start = System.currentTimeMillis()
        val sdkHistory: List<Content> = historyMessages.takeLast(20).map { msg ->
            content(role = if (msg.role == "user") "user" else "model") {
                text(msg.content)
            }
        }

        try {
            val result = runWithFallback(systemInstruction) { model, modelName ->
                val chat = model.startChat(history = sdkHistory)
                val accumulated = StringBuilder()
                chat.sendMessageStream(userMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        emit(AiStreamEvent.Chunk(accumulated.toString(), modelName))
                    }
                }
                accumulated.toString() to modelName
            }

            val (fullText, modelName) = result
            val elapsed = System.currentTimeMillis() - start
            if (fullText.isBlank()) {
                val err = "Gemini returned an empty reply."
                ApiDiagnosticsTracker.record(ApiBackendId.GEMINI_AI, "Chat Reply", ApiLogLevel.ERROR, err, elapsed)
                throw IllegalStateException("Gemini returned an empty reply. Please try again.")
            }
            ApiDiagnosticsTracker.record(
                ApiBackendId.GEMINI_AI,
                "Chat Reply ($modelName)",
                ApiLogLevel.SUCCESS,
                "Streamed ${fullText.length} chars.",
                elapsed
            )
            emit(AiStreamEvent.Completed(fullText, modelName))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            ApiDiagnosticsTracker.record(
                ApiBackendId.GEMINI_AI,
                "Chat Reply",
                ApiLogLevel.ERROR,
                e.localizedMessage ?: "Chat reply failed",
                elapsed
            )
            throw e
        }
    }
}
