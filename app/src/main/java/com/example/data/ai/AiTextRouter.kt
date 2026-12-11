package com.example.data.ai

import android.content.Context
import com.example.data.local.ChatMessageEntity
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.diagnostics.ApiLogLevel
import com.example.diagnostics.BackendConfigStore
import com.example.diagnostics.SavedBackendConfigs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Coordinates text generation between Firebase AI Logic (Gemini) and the separate
 * FreeLLMAPI OpenAI-compatible text router according to user settings + automatic fallback.
 *
 * Strictly for text tasks (documentary scripts, scene prompts, titles, descriptions, SEO, chat).
 * Never used for video generation backends (Wan 2.2, LTX-Video, NiftyVid, Seedance, Kling).
 */
class AiTextRouter(
    context: Context,
    private val geminiService: GeminiStudioService = GeminiStudioService(),
    private val freeLlmService: FreeLlmApiService = FreeLlmApiService()
) {
    private val configStore = BackendConfigStore(context.applicationContext)

    fun loadConfigs(): SavedBackendConfigs = configStore.load()

    fun currentProviderMode(): AiTextProviderMode =
        AiTextProviderMode.fromId(configStore.load().aiTextProviderModeId)

    fun isFreeLlmConfigured(): Boolean =
        configStore.load().freeLlmBaseUrl.isNotBlank()

    fun streamGeneration(
        systemInstruction: String,
        prompt: String,
        overrideMode: AiTextProviderMode? = null
    ): Flow<AiStreamEvent> = flow {
        val cfg = configStore.load()
        val mode = overrideMode ?: AiTextProviderMode.fromId(cfg.aiTextProviderModeId)

        when (mode) {
            AiTextProviderMode.FIREBASE_GEMINI -> {
                geminiService.streamGeneration(systemInstruction, prompt).collect { emit(it) }
            }

            AiTextProviderMode.FREELMAPI -> {
                val messages = buildMessages(systemInstruction, emptyList(), prompt)
                freeLlmService.streamChatCompletion(cfg, messages).collect { emit(it) }
            }

            AiTextProviderMode.AUTO_FREELMAPI_GEMINI -> {
                if (cfg.freeLlmBaseUrl.isBlank()) {
                    geminiService.streamGeneration(systemInstruction, prompt).collect { emit(it) }
                    return@flow
                }
                val messages = buildMessages(systemInstruction, emptyList(), prompt)
                var emittedFromFreeLlm = false
                try {
                    freeLlmService.streamChatCompletion(cfg, messages).collect { event ->
                        emittedFromFreeLlm = true
                        emit(event)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (emittedFromFreeLlm) throw e
                    ApiDiagnosticsTracker.record(
                        ApiBackendId.FREELMAPI,
                        "Cross-Provider Fallback → Gemini",
                        ApiLogLevel.INFO,
                        "FreeLLMAPI unavailable (${e.localizedMessage}); falling back to Firebase Gemini."
                    )
                    geminiService.streamGeneration(systemInstruction, prompt).collect { emit(it) }
                }
            }
        }
    }

    fun streamChatReply(
        systemInstruction: String,
        historyMessages: List<ChatMessageEntity>,
        userMessage: String,
        overrideMode: AiTextProviderMode? = null
    ): Flow<AiStreamEvent> = flow {
        val cfg = configStore.load()
        val mode = overrideMode ?: AiTextProviderMode.fromId(cfg.aiTextProviderModeId)

        when (mode) {
            AiTextProviderMode.FIREBASE_GEMINI -> {
                geminiService.streamChatReply(systemInstruction, historyMessages, userMessage)
                    .collect { emit(it) }
            }

            AiTextProviderMode.FREELMAPI -> {
                val messages = buildMessages(systemInstruction, historyMessages, userMessage)
                freeLlmService.streamChatCompletion(cfg, messages).collect { emit(it) }
            }

            AiTextProviderMode.AUTO_FREELMAPI_GEMINI -> {
                if (cfg.freeLlmBaseUrl.isBlank()) {
                    geminiService.streamChatReply(systemInstruction, historyMessages, userMessage)
                        .collect { emit(it) }
                    return@flow
                }
                val messages = buildMessages(systemInstruction, historyMessages, userMessage)
                var emittedFromFreeLlm = false
                try {
                    freeLlmService.streamChatCompletion(cfg, messages).collect { event ->
                        emittedFromFreeLlm = true
                        emit(event)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (emittedFromFreeLlm) throw e
                    ApiDiagnosticsTracker.record(
                        ApiBackendId.FREELMAPI,
                        "Chat Cross-Provider Fallback → Gemini",
                        ApiLogLevel.INFO,
                        "FreeLLMAPI chat unavailable (${e.localizedMessage}); falling back to Firebase Gemini."
                    )
                    geminiService.streamChatReply(systemInstruction, historyMessages, userMessage)
                        .collect { emit(it) }
                }
            }
        }
    }

    suspend fun completeFreeLlmText(
        systemInstruction: String,
        prompt: String,
        maxTokens: Int? = null,
        temperature: Double = 0.7,
        jsonObjectMode: Boolean = false,
        overrideConfig: SavedBackendConfigs? = null
    ): FreeLlmCompletionResult {
        val cfg = overrideConfig ?: configStore.load()
        val messages = buildMessages(systemInstruction, emptyList(), prompt)
        return freeLlmService.completeChat(
            config = cfg,
            messages = messages,
            maxTokens = maxTokens,
            temperature = temperature,
            jsonObjectMode = jsonObjectMode
        )
    }

    private fun buildMessages(
        systemInstruction: String,
        historyMessages: List<ChatMessageEntity>,
        userPrompt: String
    ): List<FreeLlmMessage> = buildList {
        if (systemInstruction.isNotBlank()) {
            add(FreeLlmMessage("system", systemInstruction))
        }
        historyMessages.takeLast(20).forEach { msg ->
            add(
                FreeLlmMessage(
                    role = if (msg.role == "user") "user" else "assistant",
                    content = msg.content
                )
            )
        }
        add(FreeLlmMessage("user", userPrompt))
    }
}
