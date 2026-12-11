package com.example.data.ai

import com.example.BuildConfig
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.diagnostics.ApiLogLevel
import com.example.diagnostics.SavedBackendConfigs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class FreeLlmModelInfo(
    val id: String,
    val ownedBy: String = "freellmapi",
    val executionStatus: String = "ready",
    val isVirtualRouter: Boolean = false
)

data class FreeLlmMessage(
    val role: String,
    val content: String
)

data class FreeLlmProbeResult(
    val isConnected: Boolean,
    val baseV1Url: String,
    val readyModelsCount: Int = 0,
    val totalModelsCount: Int = 0,
    val models: List<FreeLlmModelInfo> = emptyList(),
    val routedVia: String = "",
    val fallbackAttempts: Int = 0,
    val latencyMs: Long = 0L,
    val detail: String = "",
    val usingSecretsKey: Boolean = false
)

data class FreeLlmCompletionResult(
    val text: String,
    val requestedModel: String,
    val routedVia: String,
    val fallbackAttempts: Int = 0,
    val fallbackTrail: String = ""
) {
    val displayModelLabel: String
        get() = buildString {
            append("FreeLLMAPI (")
            if (routedVia.isNotBlank()) {
                append(routedVia)
            } else {
                append(requestedModel)
            }
            if (fallbackAttempts > 0) {
                append(" • ")
                append(fallbackAttempts)
                append("x fallback")
            }
            append(")")
        }
}

class FreeLlmApiService(
    private val httpClient: OkHttpClient = defaultClient()
) {

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val SECRETS_PLACEHOLDER = "MY_FREELMAPI_API_KEY"

        val BUILT_IN_ROUTER_PRESETS: List<Pair<String, String>> = listOf(
            "auto" to "auto (Smart Best)",
            "auto:smart" to "auto:smart (Complex Reasoning)",
            "auto:fast" to "auto:fast (Lowest Latency)",
            "auto:reliable" to "auto:reliable (Highest Uptime)",
            "auto:balanced" to "auto:balanced (Quota Spread)",
            "auto:cheap" to "auto:cheap (Lowest Cost)",
            "fusion" to "fusion (Multi-Model Synthesis)"
        )

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        fun normalizeV1BaseUrl(rawUrl: String): String {
            var cleaned = rawUrl.trim().trimEnd('/')
            if (cleaned.isBlank()) return ""
            if (cleaned.endsWith("/v1/chat/completions", ignoreCase = true)) {
                cleaned = cleaned.dropLast("/chat/completions".length)
            } else if (cleaned.endsWith("/chat/completions", ignoreCase = true)) {
                cleaned = cleaned.dropLast("/chat/completions".length)
            } else if (cleaned.endsWith("/v1/models", ignoreCase = true)) {
                cleaned = cleaned.dropLast("/models".length)
            }
            return if (cleaned.endsWith("/v1", ignoreCase = true)) {
                cleaned
            } else {
                "$cleaned/v1"
            }
        }

        /**
         * Resolves the unified FreeLLMAPI access token.
         * Upstream provider keys (Groq, Gemini, OpenRouter, Mistral, etc.) stay on the backend server;
         * the mobile app only uses an optional BuildConfig secret or Settings override key.
         */
        fun resolveEffectiveApiKey(overrideKey: String): Pair<String, Boolean> {
            val userKey = overrideKey.trim()
            if (userKey.isNotBlank() && userKey != SECRETS_PLACEHOLDER) {
                return userKey to false
            }
            val secretKey = BuildConfig.FREELMAPI_API_KEY.trim()
            if (secretKey.isNotBlank() && secretKey != SECRETS_PLACEHOLDER) {
                return secretKey to true
            }
            return "" to false
        }

        fun hasSecretsApiKey(): Boolean {
            val secretKey = BuildConfig.FREELMAPI_API_KEY.trim()
            return secretKey.isNotBlank() && secretKey != SECRETS_PLACEHOLDER
        }

        fun buildCandidateChain(
            primaryModel: String,
            fallbackModel: String,
            autoFallback: Boolean
        ): List<String> {
            val primary = primaryModel.trim().ifBlank { "auto" }
            if (!autoFallback) return listOf(primary)

            val ordered = linkedSetOf(primary)
            val fb = fallbackModel.trim()
            if (fb.isNotBlank()) ordered.add(fb)
            ordered.add("auto:reliable")
            ordered.add("auto")
            return ordered.toList()
        }

        fun buildTermuxSetupScript(): String = """
            #!/data/data/com.termux/files/usr/bin/bash
            set -euo pipefail
            # FreeLLMAPI on Android via Termux (https://github.com/tashfeenahmed/freellmapi)
            pkg update && pkg upgrade -y
            pkg install -y nodejs-lts git
            if [ ! -d "${'$'}HOME/freellmapi/.git" ]; then
              git clone https://github.com/tashfeenahmed/freellmapi.git "${'$'}HOME/freellmapi"
            fi
            cd "${'$'}HOME/freellmapi"
            npm install --no-audit --no-fund
            if [ ! -f .env ]; then
              ENC_KEY="${'$'}(node -e 'console.log(require("crypto").randomBytes(32).toString("hex"))')"
              printf "ENCRYPTION_KEY=%s\nPORT=3001\nHOST=127.0.0.1\n" "${'$'}ENC_KEY" > .env
            fi
            echo "Open http://127.0.0.1:3001 to add provider keys & copy your freellmapi-... token."
            echo "Then set Base URL in AI Studio Settings to: http://127.0.0.1:3001/v1"
            npm run dev
        """.trimIndent()

        fun buildServerLanSetupScript(): String = """
            #!/usr/bin/env bash
            set -euo pipefail
            # FreeLLMAPI LAN Server Setup (Node >=20.18 <25, npm 10+)
            if [ ! -d freellmapi/.git ]; then
              git clone https://github.com/tashfeenahmed/freellmapi.git
            fi
            cd freellmapi
            npm install
            if [ ! -f .env ]; then
              ENC_KEY="${'$'}(node -e 'console.log(require("crypto").randomBytes(32).toString("hex"))')"
              umask 077
              printf "ENCRYPTION_KEY=%s\nPORT=3001\nHOST=0.0.0.0\nHOST_BIND=0.0.0.0\n" "${'$'}ENC_KEY" > .env
            fi
            npm run build
            echo "Dashboard: http://localhost:3001 (copy your freellmapi-... unified key from Keys)."
            echo "Use http://<YOUR_PC_LAN_IP>:3001/v1 in AI Studio Android Settings."
            NODE_ENV=production node server/dist/index.js
        """.trimIndent()

        fun buildDockerSetupSnippet(): String = """
            # Docker One-Liner (exposes port 3001 on trusted LAN):
            curl -fsSL https://freellmapi.co/install.sh | HOST_BIND=0.0.0.0 bash

            # Or Docker Compose from repo:
            git clone https://github.com/tashfeenahmed/freellmapi.git && cd freellmapi
            ENCRYPTION_KEY="${'$'}(openssl rand -hex 32)"
            printf "ENCRYPTION_KEY=%s\nPORT=3001\nHOST_BIND=0.0.0.0\n" "${'$'}ENCRYPTION_KEY" > .env
            HOST_BIND=0.0.0.0 docker compose up -d
            docker compose logs -f freellmapi  # Copy one-time setup code if prompted
        """.trimIndent()
    }

    suspend fun fetchModels(
        rawBaseUrl: String,
        overrideApiKey: String
    ): Result<List<FreeLlmModelInfo>> = withContext(Dispatchers.IO) {
        val baseV1 = normalizeV1BaseUrl(rawBaseUrl)
        if (baseV1.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Enter your FreeLLMAPI Base URL (e.g. http://192.168.1.50:3001/v1).")
            )
        }
        val (effectiveKey, _) = resolveEffectiveApiKey(overrideApiKey)
        val start = System.currentTimeMillis()
        try {
            val readyResp = executeModelsRequest("$baseV1/models?execution_status=ready", effectiveKey)
            val parsed = if (readyResp.isSuccess) {
                readyResp.getOrThrow()
            } else {
                // Fallback to unfiltered /v1/models in case server uses ?available=true or base /v1/models
                executeModelsRequest("$baseV1/models", effectiveKey).getOrThrow()
            }
            val elapsed = System.currentTimeMillis() - start
            val readyCount = parsed.count { it.executionStatus == "ready" || it.isVirtualRouter }
            ApiDiagnosticsTracker.record(
                ApiBackendId.FREELMAPI,
                "Fetch Models",
                ApiLogLevel.SUCCESS,
                "Loaded ${parsed.size} catalog entries ($readyCount ready) from $baseV1/models.",
                elapsed
            )
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            val msg = e.localizedMessage ?: "Failed to query $baseV1/models"
            ApiDiagnosticsTracker.record(ApiBackendId.FREELMAPI, "Fetch Models", ApiLogLevel.ERROR, msg, elapsed)
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun testConnection(
        rawBaseUrl: String,
        overrideApiKey: String,
        selectedModel: String,
        fallbackModel: String,
        autoFallback: Boolean
    ): FreeLlmProbeResult {
        val baseV1 = normalizeV1BaseUrl(rawBaseUrl)
        val (_, usingSecretsKey) = resolveEffectiveApiKey(overrideApiKey)
        if (baseV1.isBlank()) {
            return FreeLlmProbeResult(
                isConnected = false,
                baseV1Url = "",
                detail = "Enter your FreeLLMAPI server URL (e.g. http://192.168.1.50:3001/v1 or https://your-gateway/v1).",
                usingSecretsKey = usingSecretsKey
            )
        }

        val start = System.currentTimeMillis()
        val modelsResult = fetchModels(baseV1, overrideApiKey)
        val models = modelsResult.getOrNull().orEmpty()
        val readyCount = models.count { it.executionStatus == "ready" || it.isVirtualRouter }

        return try {
            val completion = completeChat(
                config = SavedBackendConfigs(
                    freeLlmBaseUrl = baseV1,
                    freeLlmApiKey = overrideApiKey,
                    freeLlmModel = selectedModel.ifBlank { "auto" },
                    freeLlmFallbackModel = fallbackModel.ifBlank { "auto:reliable" },
                    freeLlmAutoFallback = autoFallback
                ),
                messages = listOf(FreeLlmMessage("user", "Reply with OK.")),
                maxTokens = 24,
                temperature = 0.0
            )
            val elapsed = System.currentTimeMillis() - start
            val detail = buildString {
                append("Live OpenAI chat verified via ${completion.routedVia.ifBlank { completion.requestedModel }}")
                if (completion.fallbackAttempts > 0) {
                    append(" (${completion.fallbackAttempts} fallback hop(s))")
                }
                if (models.isNotEmpty()) {
                    append(" • $readyCount/${models.size} models ready")
                }
                append(": \"${completion.text.trim().take(48)}\"")
            }
            ApiDiagnosticsTracker.record(
                ApiBackendId.FREELMAPI,
                "Test Connection",
                ApiLogLevel.SUCCESS,
                detail,
                elapsed
            )
            FreeLlmProbeResult(
                isConnected = true,
                baseV1Url = baseV1,
                readyModelsCount = readyCount,
                totalModelsCount = models.size,
                models = models,
                routedVia = completion.routedVia,
                fallbackAttempts = completion.fallbackAttempts,
                latencyMs = elapsed,
                detail = detail,
                usingSecretsKey = usingSecretsKey
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - start
            val errMsg = e.localizedMessage ?: "FreeLLMAPI connection test failed"
            ApiDiagnosticsTracker.record(
                ApiBackendId.FREELMAPI,
                "Test Connection",
                ApiLogLevel.ERROR,
                errMsg,
                elapsed
            )
            FreeLlmProbeResult(
                isConnected = false,
                baseV1Url = baseV1,
                readyModelsCount = readyCount,
                totalModelsCount = models.size,
                models = models,
                latencyMs = elapsed,
                detail = errMsg,
                usingSecretsKey = usingSecretsKey
            )
        }
    }

    suspend fun completeChat(
        config: SavedBackendConfigs,
        messages: List<FreeLlmMessage>,
        maxTokens: Int? = null,
        temperature: Double = 0.7,
        jsonObjectMode: Boolean = false
    ): FreeLlmCompletionResult = withContext(Dispatchers.IO) {
        val baseV1 = normalizeV1BaseUrl(config.freeLlmBaseUrl)
        if (baseV1.isBlank()) {
            throw IllegalStateException("FreeLLMAPI Base URL is empty. Configure it in API & Backend Settings.")
        }
        val (apiKey, _) = resolveEffectiveApiKey(config.freeLlmApiKey)
        val candidates = buildCandidateChain(
            primaryModel = config.freeLlmModel,
            fallbackModel = config.freeLlmFallbackModel,
            autoFallback = config.freeLlmAutoFallback
        )

        var lastError: Exception? = null
        candidates.forEachIndexed { index, modelCandidate ->
            currentCoroutineContext().ensureActive()
            val start = System.currentTimeMillis()
            try {
                val res = executeSingleCompletion(
                    baseV1 = baseV1,
                    apiKey = apiKey,
                    model = modelCandidate,
                    messages = messages,
                    maxTokens = maxTokens,
                    temperature = temperature,
                    jsonObjectMode = jsonObjectMode
                )
                val elapsed = System.currentTimeMillis() - start
                ApiDiagnosticsTracker.record(
                    ApiBackendId.FREELMAPI,
                    "Chat Completion ($modelCandidate -> ${res.routedVia.ifBlank { modelCandidate }})",
                    ApiLogLevel.SUCCESS,
                    "Generated ${res.text.length} chars (fallbackAttempts=${res.fallbackAttempts}).",
                    elapsed
                )
                return@withContext res
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val elapsed = System.currentTimeMillis() - start
                val hasNext = index < candidates.lastIndex
                if (hasNext && isFallbackEligible(e)) {
                    val nextModel = candidates[index + 1]
                    ApiDiagnosticsTracker.record(
                        ApiBackendId.FREELMAPI,
                        "Client Fallback ($modelCandidate → $nextModel)",
                        ApiLogLevel.INFO,
                        "Model '$modelCandidate' failed (${e.localizedMessage}); trying '$nextModel'.",
                        elapsed
                    )
                } else {
                    ApiDiagnosticsTracker.record(
                        ApiBackendId.FREELMAPI,
                        "Chat Completion ($modelCandidate)",
                        ApiLogLevel.ERROR,
                        e.localizedMessage ?: "FreeLLMAPI completion failed",
                        elapsed
                    )
                    throw e
                }
            }
        }
        throw (lastError ?: IllegalStateException("All FreeLLMAPI model candidates failed."))
    }

    fun streamChatCompletion(
        config: SavedBackendConfigs,
        messages: List<FreeLlmMessage>,
        maxTokens: Int? = null,
        temperature: Double = 0.7
    ): Flow<AiStreamEvent> = flow {
        val baseV1 = normalizeV1BaseUrl(config.freeLlmBaseUrl)
        if (baseV1.isBlank()) {
            throw IllegalStateException("FreeLLMAPI Base URL is empty. Configure it in API & Backend Settings.")
        }
        val (apiKey, _) = resolveEffectiveApiKey(config.freeLlmApiKey)
        val candidates = buildCandidateChain(
            primaryModel = config.freeLlmModel,
            fallbackModel = config.freeLlmFallbackModel,
            autoFallback = config.freeLlmAutoFallback
        )

        var lastError: Exception? = null
        for ((index, modelCandidate) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            val start = System.currentTimeMillis()
            var emittedAnyChunk = false
            try {
                val completion = executeStreamingAttempt(
                    baseV1 = baseV1,
                    apiKey = apiKey,
                    model = modelCandidate,
                    messages = messages,
                    maxTokens = maxTokens,
                    temperature = temperature,
                    onChunk = { accumulated, label ->
                        emittedAnyChunk = true
                        emit(AiStreamEvent.Chunk(accumulated, label))
                    }
                )
                val elapsed = System.currentTimeMillis() - start
                ApiDiagnosticsTracker.record(
                    ApiBackendId.FREELMAPI,
                    "Stream Completion ($modelCandidate -> ${completion.routedVia.ifBlank { modelCandidate }})",
                    ApiLogLevel.SUCCESS,
                    "Streamed ${completion.text.length} chars (fallbackAttempts=${completion.fallbackAttempts}).",
                    elapsed
                )
                emit(AiStreamEvent.Completed(completion.text, completion.displayModelLabel))
                return@flow
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val elapsed = System.currentTimeMillis() - start
                val hasNext = index < candidates.lastIndex
                if (!emittedAnyChunk && hasNext && isFallbackEligible(e)) {
                    val nextModel = candidates[index + 1]
                    ApiDiagnosticsTracker.record(
                        ApiBackendId.FREELMAPI,
                        "Stream Fallback ($modelCandidate → $nextModel)",
                        ApiLogLevel.INFO,
                        "Model '$modelCandidate' failed (${e.localizedMessage}); switching to '$nextModel'.",
                        elapsed
                    )
                    continue
                }
                ApiDiagnosticsTracker.record(
                    ApiBackendId.FREELMAPI,
                    "Stream Completion ($modelCandidate)",
                    ApiLogLevel.ERROR,
                    e.localizedMessage ?: "FreeLLMAPI stream failed",
                    elapsed
                )
                throw e
            }
        }
        throw (lastError ?: IllegalStateException("FreeLLMAPI failed across all fallback models."))
    }

    private fun executeModelsRequest(url: String, apiKey: String): Result<List<FreeLlmModelInfo>> {
        val reqBuilder = Request.Builder()
            .url(url)
            .get()
            .addHeader("Accept", "application/json")
        if (apiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val rawBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return Result.failure(HttpStatusException(resp.code, extractServerError(resp.code, rawBody)))
            }
            if (looksLikeHtml(rawBody)) {
                return Result.failure(IllegalStateException("Server returned HTML instead of OpenAI /v1/models JSON."))
            }
            val root = JSONObject(rawBody)
            val data = root.optJSONArray("data") ?: JSONArray()
            val list = (0 until data.length()).mapNotNull { i ->
                val obj = data.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id").trim()
                if (id.isBlank()) return@mapNotNull null
                val ownedBy = obj.optString("owned_by", "freellmapi").trim()
                val status = obj.optString("execution_status", "ready").trim()
                val isVirtual = id == "auto" || id.startsWith("auto:") || id == "fusion" || ownedBy == "router"
                FreeLlmModelInfo(
                    id = id,
                    ownedBy = ownedBy,
                    executionStatus = status,
                    isVirtualRouter = isVirtual
                )
            }
            return Result.success(list)
        }
    }

    private fun executeSingleCompletion(
        baseV1: String,
        apiKey: String,
        model: String,
        messages: List<FreeLlmMessage>,
        maxTokens: Int?,
        temperature: Double,
        jsonObjectMode: Boolean
    ): FreeLlmCompletionResult {
        val payload = buildChatPayload(
            model = model,
            messages = messages,
            stream = false,
            maxTokens = maxTokens,
            temperature = temperature,
            jsonObjectMode = jsonObjectMode
        )

        val reqBuilder = Request.Builder()
            .url("$baseV1/chat/completions")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Accept", "application/json")
        if (apiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val rawBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                // Retry once without response_format if upstream provider rejects json_object parameter
                if (jsonObjectMode && resp.code == 400 && rawBody.contains("response_format", ignoreCase = true)) {
                    return executeSingleCompletion(
                        baseV1 = baseV1,
                        apiKey = apiKey,
                        model = model,
                        messages = messages,
                        maxTokens = maxTokens,
                        temperature = temperature,
                        jsonObjectMode = false
                    )
                }
                throw HttpStatusException(resp.code, extractServerError(resp.code, rawBody))
            }
            if (looksLikeHtml(rawBody)) {
                throw IllegalStateException("FreeLLMAPI endpoint returned HTML instead of OpenAI JSON.")
            }

            val root = JSONObject(rawBody)
            val choices = root.optJSONArray("choices") ?: JSONArray()
            val messageText = if (choices.length() > 0) {
                val first = choices.getJSONObject(0)
                first.optJSONObject("message")?.optString("content")
                    ?: first.optString("text", "")
            } else {
                ""
            }.trim()

            if (messageText.isBlank()) {
                throw IllegalStateException("FreeLLMAPI ($model) returned an empty completion.")
            }

            val routedVia = resp.header("X-Routed-Via").orEmpty().ifBlank {
                root.optString("model", model)
            }
            val fallbackAttempts = resp.header("X-Fallback-Attempts")?.toIntOrNull() ?: 0
            val fallbackTrail = resp.header("X-Fallback-Trail").orEmpty()

            return FreeLlmCompletionResult(
                text = messageText,
                requestedModel = model,
                routedVia = routedVia,
                fallbackAttempts = fallbackAttempts,
                fallbackTrail = fallbackTrail
            )
        }
    }

    private suspend fun executeStreamingAttempt(
        baseV1: String,
        apiKey: String,
        model: String,
        messages: List<FreeLlmMessage>,
        maxTokens: Int?,
        temperature: Double,
        onChunk: suspend (accumulated: String, modelLabel: String) -> Unit
    ): FreeLlmCompletionResult {
        val payload = buildChatPayload(
            model = model,
            messages = messages,
            stream = true,
            maxTokens = maxTokens,
            temperature = temperature,
            jsonObjectMode = false
        )

        val reqBuilder = Request.Builder()
            .url("$baseV1/chat/completions")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Accept", "text/event-stream")
        if (apiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        val call = withContext(Dispatchers.IO) { httpClient.newCall(reqBuilder.build()).execute() }
        call.use { resp ->
            if (!resp.isSuccessful) {
                val errBody = withContext(Dispatchers.IO) { resp.body?.string().orEmpty() }
                throw HttpStatusException(resp.code, extractServerError(resp.code, errBody))
            }

            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            val routedHeader = resp.header("X-Routed-Via").orEmpty()
            val fallbackAttempts = resp.header("X-Fallback-Attempts")?.toIntOrNull() ?: 0
            val fallbackTrail = resp.header("X-Fallback-Trail").orEmpty()

            // Handle servers that respond with non-streaming application/json despite stream=true
            if (!contentType.contains("event-stream") && contentType.contains("json")) {
                val rawBody = withContext(Dispatchers.IO) { resp.body?.string().orEmpty() }
                if (looksLikeHtml(rawBody)) {
                    throw IllegalStateException("FreeLLMAPI returned HTML instead of completion stream.")
                }
                val root = JSONObject(rawBody)
                val choices = root.optJSONArray("choices") ?: JSONArray()
                val fullText = if (choices.length() > 0) {
                    choices.getJSONObject(0).optJSONObject("message")?.optString("content").orEmpty()
                } else ""
                if (fullText.isBlank()) {
                    throw IllegalStateException("FreeLLMAPI returned empty response.")
                }
                val result = FreeLlmCompletionResult(
                    text = fullText,
                    requestedModel = model,
                    routedVia = routedHeader.ifBlank { root.optString("model", model) },
                    fallbackAttempts = fallbackAttempts,
                    fallbackTrail = fallbackTrail
                )
                onChunk(fullText, result.displayModelLabel)
                return result
            }

            val accumulated = StringBuilder()
            var discoveredModel = routedHeader
            val body = resp.body ?: throw IllegalStateException("Empty response body from FreeLLMAPI")
            val reader = body.byteStream().bufferedReader()

            while (true) {
                currentCoroutineContext().ensureActive()
                val line = withContext(Dispatchers.IO) { reader.readLine() } ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty() || !trimmed.startsWith("data:")) continue
                val dataPayload = trimmed.removePrefix("data:").trim()
                if (dataPayload == "[DONE]") break

                if (looksLikeHtml(dataPayload)) {
                    throw IllegalStateException("FreeLLMAPI stream returned HTML error output.")
                }

                val chunkObj = runCatching { JSONObject(dataPayload) }.getOrNull() ?: continue
                if (discoveredModel.isBlank()) {
                    discoveredModel = chunkObj.optString("model", "").trim()
                }
                val errObj = chunkObj.optJSONObject("error")
                if (errObj != null) {
                    val errMsg = errObj.optString("message", "FreeLLMAPI stream error")
                    throw IllegalStateException(errMsg)
                }
                // FreeLLMAPI emits a final usage chunk with `"choices": []` — guard before indexing choices[0]
                val choices = chunkObj.optJSONArray("choices")
                if (choices != null && choices.length() > 0) {
                    val choice0 = choices.optJSONObject(0)
                    val deltaText = choice0?.optJSONObject("delta")?.optString("content")
                        ?: choice0?.optJSONObject("message")?.optString("content")
                        ?: ""
                    if (deltaText.isNotEmpty()) {
                        accumulated.append(deltaText)
                        val label = FreeLlmCompletionResult(
                            text = accumulated.toString(),
                            requestedModel = model,
                            routedVia = discoveredModel,
                            fallbackAttempts = fallbackAttempts,
                            fallbackTrail = fallbackTrail
                        ).displayModelLabel
                        onChunk(accumulated.toString(), label)
                    }
                }
            }

            val finalText = accumulated.toString()
            if (finalText.isBlank()) {
                throw IllegalStateException("FreeLLMAPI ($model) completed stream with empty output.")
            }

            return FreeLlmCompletionResult(
                text = finalText,
                requestedModel = model,
                routedVia = discoveredModel.ifBlank { model },
                fallbackAttempts = fallbackAttempts,
                fallbackTrail = fallbackTrail
            )
        }
    }

    private fun buildChatPayload(
        model: String,
        messages: List<FreeLlmMessage>,
        stream: Boolean,
        maxTokens: Int?,
        temperature: Double,
        jsonObjectMode: Boolean
    ): JSONObject {
        val msgArray = JSONArray()
        messages.forEach { msg ->
            msgArray.put(
                JSONObject().apply {
                    put("role", msg.role)
                    put("content", msg.content)
                }
            )
        }
        return JSONObject().apply {
            put("model", model.ifBlank { "auto" })
            put("messages", msgArray)
            put("stream", stream)
            put("temperature", temperature)
            if (maxTokens != null && maxTokens > 0) {
                put("max_tokens", maxTokens)
            }
            if (jsonObjectMode) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
    }

    private fun isFallbackEligible(e: Exception): Boolean {
        if (e is IOException) return true
        if (e is HttpStatusException) {
            // Do not blindly retry auth failures (401/403) across models; do retry rate limits/not-found/5xx
            return e.code in listOf(404, 408, 429, 500, 502, 503, 504)
        }
        val msg = e.localizedMessage.orEmpty().lowercase()
        return "rate limit" in msg || "429" in msg || "unavailable" in msg || "timeout" in msg || "exhausted" in msg
    }

    private fun extractServerError(code: Int, rawBody: String): String {
        val trimmed = rawBody.trim()
        if (looksLikeHtml(trimmed)) {
            return "HTTP $code HTML error page returned by FreeLLMAPI server."
        }
        val jsonMsg = runCatching {
            val root = JSONObject(trimmed)
            root.optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()

        val hint = when (code) {
            401, 403 -> "Unauthorized — check your unified FreeLLMAPI key in API Settings or FREELMAPI_API_KEY in AI Studio Secrets."
            429 -> "Rate limit reached on active provider."
            502, 503, 504 -> "Upstream FreeLLMAPI gateway unavailable."
            else -> ""
        }
        return buildString {
            append("FreeLLMAPI HTTP $code")
            if (!jsonMsg.isNullOrBlank()) {
                append(": ")
                append(jsonMsg)
            } else if (trimmed.isNotBlank()) {
                append(": ")
                append(trimmed.take(180))
            }
            if (hint.isNotBlank() && (jsonMsg.isNullOrBlank() || code in listOf(401, 403))) {
                append(" ($hint)")
            }
        }
    }

    private fun looksLikeHtml(text: String): Boolean {
        val lower = text.trimStart().lowercase()
        return lower.startsWith("<!doctype") || lower.startsWith("<html") || lower.startsWith("<body")
    }

    private class HttpStatusException(val code: Int, message: String) : IllegalStateException(message)
}
