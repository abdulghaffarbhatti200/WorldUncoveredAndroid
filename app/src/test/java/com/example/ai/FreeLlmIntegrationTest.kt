package com.example.ai

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiStreamEvent
import com.example.data.ai.AiTextRouter
import com.example.data.ai.FreeLlmApiService
import com.example.data.ai.FreeLlmMessage
import com.example.data.local.VideoSceneEntity
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.diagnostics.ApiLogLevel
import com.example.diagnostics.BackendConfigStore
import com.example.diagnostics.SavedBackendConfigs
import com.example.ui.FreeLlmSettingsCardState
import com.example.ui.SettingsViewModel
import com.example.ui.screens.FreeLlmSettingsCard
import com.example.ui.theme.AiStudioTheme
import com.example.video.VideoAspectRatio
import com.example.video.VideoDurationOption
import com.example.video.VideoScriptPlanner
import com.example.video.VideoVisualStyle
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FreeLlmIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("wai_backend_configs", 0).edit().clear().commit()
        ApiDiagnosticsTracker.init(app)
        ApiDiagnosticsTracker.clearLogs()

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
        ApiDiagnosticsTracker.clearLogs()
    }

    @Test
    fun `normalizeV1BaseUrl and candidateChain behave predictably`() {
        assertEquals("http://localhost:3001/v1", FreeLlmApiService.normalizeV1BaseUrl("http://localhost:3001/"))
        assertEquals("http://localhost:3001/v1", FreeLlmApiService.normalizeV1BaseUrl("http://localhost:3001/v1"))
        assertEquals("http://localhost:3001/v1", FreeLlmApiService.normalizeV1BaseUrl("http://localhost:3001/v1/chat/completions"))
        assertEquals("", FreeLlmApiService.normalizeV1BaseUrl("   "))

        val chain = FreeLlmApiService.buildCandidateChain(
            primaryModel = "groq/llama-3.3-70b-versatile",
            fallbackModel = "auto:balanced",
            autoFallback = true
        )
        assertEquals(
            listOf("groq/llama-3.3-70b-versatile", "auto:balanced", "auto:reliable", "auto"),
            chain
        )
        assertEquals(
            listOf("groq/llama-3.3-70b-versatile"),
            FreeLlmApiService.buildCandidateChain("groq/llama-3.3-70b-versatile", "auto:balanced", false)
        )
    }

    @Test
    fun `fetchModels parses ready OpenAI models and sends Bearer token`() = runBlocking {
        var capturedAuth = ""
        server.createContext("/v1/models") { ex ->
            capturedAuth = ex.requestHeaders.getFirst("Authorization").orEmpty()
            val payload = """
                {
                  "object": "list",
                  "data": [
                    {"id": "auto", "owned_by": "router", "execution_status": "ready"},
                    {"id": "groq/llama-3.3-70b-versatile", "owned_by": "groq", "execution_status": "ready"},
                    {"id": "mistral/mistral-large-latest", "owned_by": "mistral", "execution_status": "needsKey"}
                  ]
                }
            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }

        val service = FreeLlmApiService()
        val res = service.fetchModels(baseUrl, "freellmapi-unit-token")
        assertTrue(res.isSuccess)
        assertEquals("Bearer freellmapi-unit-token", capturedAuth)
        val models = res.getOrThrow()
        assertEquals(3, models.size)
        assertTrue(models.first().isVirtualRouter)
        assertEquals("groq/llama-3.3-70b-versatile", models[1].id)
        assertEquals("ready", models[1].executionStatus)
    }

    @Test
    fun `streaming chat completion handles SSE chunks, empty usage choices, and auto fallback on 429`() = runBlocking {
        val requestedModels = mutableListOf<String>()

        server.createContext("/v1/chat/completions") { ex ->
            val reqJson = JSONObject(ex.requestBody.bufferedReader().readText())
            val requestedModel = reqJson.getString("model")
            requestedModels.add(requestedModel)

            if (requestedModel == "groq/llama-3.3-70b-versatile") {
                val err = """{"error": {"message": "Rate limit reached (429)"}}""".toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(429, err.size.toLong())
                ex.responseBody.use { it.write(err) }
                return@createContext
            }

            // Simulate FreeLLMAPI SSE stream including empty choices final usage chunk
            val sse = buildString {
                append("data: {\"id\":\"1\",\"model\":\"cerebras/llama3.3-70b\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Deep Ocean \"}}]}\n\n")
                append("data: {\"id\":\"1\",\"model\":\"cerebras/llama3.3-70b\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Documentary\"}}]}\n\n")
                append("data: {\"id\":\"1\",\"model\":\"cerebras/llama3.3-70b\",\"choices\":[],\"usage\":{\"total_tokens\":42}}\n\n")
                append("data: [DONE]\n\n")
            }.toByteArray()

            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.responseHeaders.add("X-Routed-Via", "cerebras/llama3.3-70b")
            ex.responseHeaders.add("X-Fallback-Attempts", "1")
            ex.sendResponseHeaders(200, sse.size.toLong())
            ex.responseBody.use { it.write(sse) }
        }

        val service = FreeLlmApiService()
        val config = SavedBackendConfigs(
            freeLlmBaseUrl = baseUrl,
            freeLlmApiKey = "freellmapi-secret",
            freeLlmModel = "groq/llama-3.3-70b-versatile",
            freeLlmFallbackModel = "auto:reliable",
            freeLlmAutoFallback = true
        )

        val events = service.streamChatCompletion(
            config = config,
            messages = listOf(FreeLlmMessage("user", "Write documentary hook"))
        ).toList()

        assertEquals(listOf("groq/llama-3.3-70b-versatile", "auto:reliable"), requestedModels)
        val completed = events.last() as AiStreamEvent.Completed
        assertEquals("Deep Ocean Documentary", completed.fullText)
        assertTrue(completed.modelName.contains("cerebras/llama3.3-70b"))
        assertTrue(completed.modelName.contains("1x fallback"))

        val logs = ApiDiagnosticsTracker.logs.value
        assertTrue(logs.any { it.backendId == ApiBackendId.FREELMAPI && it.level == ApiLogLevel.INFO })
        assertTrue(logs.any { it.backendId == ApiBackendId.FREELMAPI && it.level == ApiLogLevel.SUCCESS })
    }

    @Test
    fun `VideoScriptPlanner routes script, timestamped scenes, scene prompt refresh, and SEO via FreeLLMAPI`() = runBlocking {
        server.createContext("/v1/chat/completions") { ex ->
            val reqJson = JSONObject(ex.requestBody.bufferedReader().readText())
            val msgs = reqJson.getJSONArray("messages")
            val combinedPrompt = (0 until msgs.length()).joinToString("\n") {
                msgs.getJSONObject(it).getString("content")
            }

            val replyContent = when {
                combinedPrompt.contains("Break this section") -> """
                    {
                      "scenes": [
                        {
                          "sceneNumber": 1,
                          "startSec": 0,
                          "endSec": 10,
                          "narrationText": "Two miles beneath the Pacific, creatures craft their own living light.",
                          "subtitleText": "Creatures craft their own living light.",
                          "videoPrompt": "photorealistic documentary cinematography, bioluminescent jellyfish drifting in pitch dark abyss",
                          "visualMood": "Mysterious underwater blue glow"
                        }
                      ]
                    }
                """.trimIndent()
                combinedPrompt.contains("Rewrite a fresh, vivid") ->
                    "photorealistic documentary cinematography, sweeping underwater gimbal track around glowing abyssal coral."
                combinedPrompt.contains("Titles, Description & SEO") ->
                    "1. 5 High-CTR Titles:\n- Secret Glow of the Abyss\n2. Description:\nExplore the midnight zone.\n4. Tags: deep sea, bioluminescence"
                else ->
                    "Act 1 (0:00-0:20 Hook & Setup)\nBeneath the sunlit waves lies a glowing frontier [wide abyssal shot]."
            }

            val jsonResp = JSONObject().apply {
                put("id", "chatcmpl-test")
                put("model", "gemini/gemini-2.5-flash")
                put(
                    "choices",
                    org.json.JSONArray().put(
                        JSONObject().put("index", 0).put(
                            "message",
                            JSONObject().put("role", "assistant").put("content", replyContent)
                        )
                    )
                )
            }.toString().toByteArray()

            ex.responseHeaders.add("Content-Type", "application/json")
            ex.responseHeaders.add("X-Routed-Via", "gemini/gemini-2.5-flash")
            ex.sendResponseHeaders(200, jsonResp.size.toLong())
            ex.responseBody.use { it.write(jsonResp) }
        }

        val store = BackendConfigStore(app)
        store.save(
            SavedBackendConfigs(
                freeLlmBaseUrl = baseUrl,
                freeLlmApiKey = "freellmapi-key",
                freeLlmModel = "auto:smart",
                freeLlmFallbackModel = "auto",
                freeLlmAutoFallback = true,
                aiTextProviderModeId = AiTextProviderMode.FREELMAPI.id
            )
        )

        val planner = VideoScriptPlanner(AiTextRouter(app))
        var usedProvider = ""
        val scriptChunks = planner.streamScriptForDuration(
            topic = "Deep Sea Bioluminescence",
            style = VideoVisualStyle.NATURE_DOCUMENTARY,
            aspectRatio = VideoAspectRatio.RATIO_16_9,
            durationOption = VideoDurationOption.ONE_MINUTE,
            onProviderUsed = { usedProvider = it }
        ).toList()

        assertTrue(scriptChunks.last().contains("glowing frontier"))
        assertTrue(usedProvider.contains("FreeLLMAPI"))

        val scenes = planner.breakdownIntoTimestampedScenes(
            projectId = 1L,
            topic = "Deep Sea Bioluminescence",
            fullScript = scriptChunks.last(),
            style = VideoVisualStyle.NATURE_DOCUMENTARY,
            aspectRatio = VideoAspectRatio.RATIO_16_9,
            sceneDurationSec = 10,
            totalDurationSec = VideoDurationOption.ONE_MINUTE.totalDurationSec
        )
        assertEquals(6, scenes.size)
        assertTrue(scenes.first().videoPrompt.contains("bioluminescent jellyfish"))
        assertEquals(0, scenes[0].startSec)
        assertEquals(10, scenes[0].endSec)
        assertEquals(50, scenes[5].startSec)
        assertEquals(60, scenes[5].endSec)

        val refreshedPrompt = planner.regenerateSingleScenePrompt(
            scene = scenes.first(),
            style = VideoVisualStyle.NATURE_DOCUMENTARY,
            aspectRatio = VideoAspectRatio.RATIO_16_9
        )
        assertTrue(refreshedPrompt.contains("abyssal coral"))

        val seoEvents = planner.generateTitlesDescriptionAndSeo(
            title = "Glowing Abyss",
            topic = "Deep Sea Bioluminescence",
            style = VideoVisualStyle.NATURE_DOCUMENTARY,
            aspectRatio = VideoAspectRatio.RATIO_16_9,
            durationOption = VideoDurationOption.ONE_MINUTE,
            fullScript = scriptChunks.last(),
            scenes = scenes
        ).toList()
        val seoDone = seoEvents.last() as AiStreamEvent.Completed
        assertTrue(seoDone.fullText.contains("Secret Glow of the Abyss"))
        assertTrue(seoDone.modelName.contains("FreeLLMAPI"))
    }

    @Test
    fun `SettingsViewModel persists FreeLLMAPI config, fetches models, and runs live connection test`() = runBlocking {
        server.createContext("/v1/models") { ex ->
            val payload = """
                {
                  "data": [
                    {"id": "auto", "owned_by": "router", "execution_status": "ready"},
                    {"id": "groq/llama-3.1-8b-instant", "owned_by": "groq", "execution_status": "ready"}
                  ]
                }
            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/v1/chat/completions") { ex ->
            val jsonResp = """
                {
                  "model": "groq/llama-3.1-8b-instant",
                  "choices": [{"index": 0, "message": {"role": "assistant", "content": "OK"}}]
                }
            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.responseHeaders.add("X-Routed-Via", "groq/llama-3.1-8b-instant")
            ex.sendResponseHeaders(200, jsonResp.size.toLong())
            ex.responseBody.use { it.write(jsonResp) }
        }

        val vm = SettingsViewModel(app)
        vm.updateFreeLlmBaseUrl(baseUrl)
        vm.updateFreeLlmApiKey("freellmapi-local")
        vm.updateFreeLlmModel("auto:fast")
        vm.updateFreeLlmFallbackModel("auto:reliable")
        vm.updateFreeLlmAutoFallback(true)
        vm.updateAiTextProviderMode(AiTextProviderMode.FREELMAPI)

        val reloaded = BackendConfigStore(app).load()
        assertEquals(baseUrl, reloaded.freeLlmBaseUrl)
        assertEquals("freellmapi-local", reloaded.freeLlmApiKey)
        assertEquals("auto:fast", reloaded.freeLlmModel)
        assertEquals("auto:reliable", reloaded.freeLlmFallbackModel)
        assertTrue(reloaded.freeLlmAutoFallback)
        assertEquals(AiTextProviderMode.FREELMAPI.id, reloaded.aiTextProviderModeId)

        vm.testFreeLlmConnection()
        waitUntil { !vm.uiState.value.freeLlmApi.isTesting && vm.uiState.value.freeLlmApi.lastProbe != null }

        val probe = vm.uiState.value.freeLlmApi.lastProbe!!
        assertTrue(probe.isConnected)
        assertEquals("groq/llama-3.1-8b-instant", probe.routedVia)
        assertEquals(2, vm.uiState.value.freeLlmApi.availableModels.size)
        assertFalse(vm.uiState.value.gemini.lastProbe != null)
    }

    @Test
    fun `FreeLlmSettingsCard renders Base URL, masked key, model chips, and auto fallback switch`() {
        val stateHolder = mutableStateOf(
            FreeLlmSettingsCardState(
                baseUrl = "http://192.168.1.50:3001/v1",
                selectedModel = "auto",
                fallbackModel = "auto:reliable",
                autoFallback = true,
                textProviderMode = AiTextProviderMode.AUTO_FREELMAPI_GEMINI
            )
        )

        composeRule.setContent {
            AiStudioTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    FreeLlmSettingsCard(
                        state = stateHolder.value,
                        onBaseUrlChange = { stateHolder.value = stateHolder.value.copy(baseUrl = it) },
                        onApiKeyChange = { stateHolder.value = stateHolder.value.copy(apiKey = it) },
                        onSelectModel = { stateHolder.value = stateHolder.value.copy(selectedModel = it) },
                        onSelectFallbackModel = { stateHolder.value = stateHolder.value.copy(fallbackModel = it) },
                        onToggleAutoFallback = { stateHolder.value = stateHolder.value.copy(autoFallback = it) },
                        onSelectTextProviderMode = { stateHolder.value = stateHolder.value.copy(textProviderMode = it) },
                        onFetchModels = {},
                        onTestConnection = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("settings_freellm_card").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_freellm_url_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("freellm_preset_termux").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("http://127.0.0.1:3001/v1", stateHolder.value.baseUrl)

        composeRule.onNodeWithTag("settings_freellm_key_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("fetch_freellm_models_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("freellm_auto_fallback_switch").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("test_freellm_button").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("freellm_model_chip_auto_smart").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("auto:smart", stateHolder.value.selectedModel)
        composeRule.onNodeWithText("Model Selection (auto:smart)").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("freellm_repo_setup_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("copy_freellm_setup_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("download_freellm_setup_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `FreeLlmApiService setup scripts reference official repo, ENCRYPTION_KEY, and port 3001`() {
        val termux = FreeLlmApiService.buildTermuxSetupScript()
        assertTrue(termux.contains("https://github.com/tashfeenahmed/freellmapi.git"))
        assertTrue(termux.contains("nodejs-lts"))
        assertTrue(termux.contains("PORT=3001"))

        val server = FreeLlmApiService.buildServerLanSetupScript()
        assertTrue(server.contains("ENCRYPTION_KEY="))
        assertTrue(server.contains("HOST=0.0.0.0"))
        assertTrue(server.contains("node server/dist/index.js"))

        val docker = FreeLlmApiService.buildDockerSetupSnippet()
        assertTrue(docker.contains("HOST_BIND=0.0.0.0"))
        assertTrue(docker.contains("docker compose up -d"))
    }

    private suspend fun waitUntil(timeoutMs: Long = 5000L, predicate: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!predicate()) {
            ShadowLooper.idleMainLooper()
            if (predicate()) break
            if (System.currentTimeMillis() - start > timeoutMs) {
                throw AssertionError("Timed out waiting for FreeLLMAPI ViewModel update")
            }
            delay(25)
        }
    }
}
