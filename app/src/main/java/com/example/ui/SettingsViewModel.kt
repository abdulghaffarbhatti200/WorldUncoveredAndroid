package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.ai.FreeLlmApiService
import com.example.data.ai.FreeLlmModelInfo
import com.example.data.ai.FreeLlmProbeResult
import com.example.data.ai.GeminiProbeResult
import com.example.data.ai.GeminiStudioService
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.diagnostics.ApiLogEntry
import com.example.diagnostics.ApiUsageSummary
import com.example.diagnostics.BackendConfigStore
import com.example.video.BackendServerMode
import com.example.video.GpuHealthInfo
import com.example.video.VideoBackendClient
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GeminiIntegrationStatus(
    val firebaseAppInitialized: Boolean = false,
    val firebaseProjectId: String = "Not configured",
    val primaryModel: String = "gemini-4-hydrogen",
    val fallbackModel: String = "gemini-3.5-flash-lite",
    val appCheckProvider: String = if (BuildConfig.DEBUG) "Debug App Check Provider" else "reCAPTCHA Enterprise App Check",
    val isTesting: Boolean = false,
    val lastProbe: GeminiProbeResult? = null
)

data class BackendConnectionCardState(
    val url: String = "",
    val serverMode: BackendServerMode = BackendServerMode.CUSTOM_WORKER,
    val isTesting: Boolean = false,
    val health: GpuHealthInfo = GpuHealthInfo()
)

data class FreeLlmSettingsCardState(
    val baseUrl: String = "",
    val apiKey: String = "",
    val selectedModel: String = "auto",
    val fallbackModel: String = "auto:reliable",
    val autoFallback: Boolean = true,
    val textProviderMode: AiTextProviderMode = AiTextProviderMode.FIREBASE_GEMINI,
    val availableModels: List<FreeLlmModelInfo> = emptyList(),
    val isSecretsKeyPresent: Boolean = false,
    val isFetchingModels: Boolean = false,
    val isTesting: Boolean = false,
    val lastProbe: FreeLlmProbeResult? = null,
    val modelsStatusNote: String = "Enter your FreeLLMAPI Base URL (e.g. http://192.168.1.50:3001/v1) and tap Fetch Models or Test Connection."
)

data class SettingsUiState(
    val gemini: GeminiIntegrationStatus = GeminiIntegrationStatus(),
    val freeLlmApi: FreeLlmSettingsCardState = FreeLlmSettingsCardState(),
    val wan22: BackendConnectionCardState = BackendConnectionCardState(
        serverMode = BackendServerMode.CUSTOM_WORKER,
        health = GpuHealthInfo(
            gpuName = "Not tested yet",
            statusDetail = "Enter your self-hosted Wan 2.2 worker URL (e.g. http://192.168.1.50:8000) or Hugging Face Space URL and tap Test Connection."
        )
    ),
    val ltxVideo: BackendConnectionCardState = BackendConnectionCardState(
        serverMode = BackendServerMode.HUGGINGFACE_SPACE,
        health = GpuHealthInfo(
            gpuName = "Not tested yet",
            statusDetail = "Enter your LTX-Video Hugging Face Space (e.g. https://lightricks-ltx-video-distilled.hf.space) or self-hosted worker URL and tap Test Connection."
        )
    ),
    val comfyUi: BackendConnectionCardState = BackendConnectionCardState(
        serverMode = BackendServerMode.COMFYUI_LOCAL,
        health = GpuHealthInfo(
            gpuName = "Not tested yet",
            statusDetail = "Enter your ComfyUI LAN server URL (e.g. http://192.168.1.50:8188 launched with --listen 0.0.0.0) and tap Test Connection."
        )
    ),
    val isFalKeyPresentInSecrets: Boolean = false,
    val falKeyStatusNote: String = "",
    val workerPythonScript: String = "",
    val bannerMessage: String? = null
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val configStore = BackendConfigStore(appContext)
    private val geminiService = GeminiStudioService()
    private val freeLlmService = FreeLlmApiService()
    private val videoBackendClient = VideoBackendClient()

    val apiLogs: StateFlow<List<ApiLogEntry>> = ApiDiagnosticsTracker.logs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val usageByBackend: StateFlow<Map<ApiBackendId, ApiUsageSummary>> = ApiDiagnosticsTracker.usageByBackend
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        ApiDiagnosticsTracker.init(appContext)
    }

    private fun loadInitialState(): SettingsUiState {
        val saved = configStore.load()
        val firebaseApps = runCatching { FirebaseApp.getApps(appContext) }.getOrDefault(emptyList())
        val firebaseInitialized = firebaseApps.isNotEmpty()
        val projectId = runCatching {
            if (firebaseInitialized) FirebaseApp.getInstance().options.projectId else null
        }.getOrNull().orEmpty().ifBlank {
            if (firebaseInitialized) "Configured" else "FirebaseApp not initialized"
        }

        val rawFalKey = BuildConfig.FAL_KEY.trim()
        val hasFalKey = rawFalKey.isNotBlank() && rawFalKey != "MY_FAL_KEY"
        val falNote = if (hasFalKey) {
            "FAL_KEY detected via BuildConfig (optional metered cloud fallback — never selected automatically)."
        } else {
            "FAL_KEY not configured (optional metered third-party API). All primary studio tools work free without FAL_KEY."
        }

        val hasFreeLlmSecret = FreeLlmApiService.hasSecretsApiKey()

        return SettingsUiState(
            gemini = GeminiIntegrationStatus(
                firebaseAppInitialized = firebaseInitialized,
                firebaseProjectId = projectId
            ),
            freeLlmApi = FreeLlmSettingsCardState(
                baseUrl = saved.freeLlmBaseUrl,
                apiKey = saved.freeLlmApiKey,
                selectedModel = saved.freeLlmModel,
                fallbackModel = saved.freeLlmFallbackModel,
                autoFallback = saved.freeLlmAutoFallback,
                textProviderMode = AiTextProviderMode.fromId(saved.aiTextProviderModeId),
                isSecretsKeyPresent = hasFreeLlmSecret,
                modelsStatusNote = if (saved.freeLlmBaseUrl.isBlank()) {
                    "Configure your FreeLLMAPI Base URL to route scripts, scene prompts, titles, descriptions, and SEO via OpenAI-compatible API."
                } else {
                    "Saved URL ready. Tap Fetch Models or Test Connection to inspect /v1/models & automatic routing."
                }
            ),
            wan22 = BackendConnectionCardState(
                url = saved.wanWorkerUrl,
                serverMode = BackendServerMode.fromId(saved.wanModeId),
                health = GpuHealthInfo(
                    gpuName = if (saved.wanWorkerUrl.isBlank()) "No URL configured" else "Saved URL ready to test",
                    statusDetail = "Tap Test Connection to verify Wan 2.2 worker health, CUDA VRAM, and queue status."
                )
            ),
            ltxVideo = BackendConnectionCardState(
                url = saved.ltxBackendUrl,
                serverMode = BackendServerMode.fromId(saved.ltxModeId),
                health = GpuHealthInfo(
                    gpuName = if (saved.ltxBackendUrl.isBlank()) "No URL configured" else "Saved URL ready to test",
                    statusDetail = "Tap Test Connection to verify LTX-Video Gradio Space or worker readiness."
                )
            ),
            comfyUi = BackendConnectionCardState(
                url = saved.comfyUiUrl,
                serverMode = BackendServerMode.COMFYUI_LOCAL,
                health = GpuHealthInfo(
                    gpuName = if (saved.comfyUiUrl.isBlank()) "No URL configured" else "Saved URL ready to test",
                    statusDetail = "Tap Test Connection to query ComfyUI /system_stats and /queue."
                )
            ),
            isFalKeyPresentInSecrets = hasFalKey,
            falKeyStatusNote = falNote,
            workerPythonScript = VideoBackendClient.buildFreeWorkerServerScript()
        )
    }

    fun updateWanUrl(url: String) {
        _uiState.update { it.copy(wan22 = it.wan22.copy(url = url)) }
        persistConfigs()
    }

    fun updateWanMode(mode: BackendServerMode) {
        _uiState.update { it.copy(wan22 = it.wan22.copy(serverMode = mode)) }
        persistConfigs()
    }

    fun updateLtxUrl(url: String) {
        _uiState.update { it.copy(ltxVideo = it.ltxVideo.copy(url = url)) }
        persistConfigs()
    }

    fun updateLtxMode(mode: BackendServerMode) {
        _uiState.update { it.copy(ltxVideo = it.ltxVideo.copy(serverMode = mode)) }
        persistConfigs()
    }

    fun updateComfyUrl(url: String) {
        _uiState.update { it.copy(comfyUi = it.comfyUi.copy(url = url)) }
        persistConfigs()
    }

    fun applyDefaultLtxFreeSpaceHint() {
        updateLtxMode(BackendServerMode.HUGGINGFACE_SPACE)
        updateLtxUrl("https://lightricks-ltx-video-distilled.hf.space")
    }

    fun testGeminiConnection() {
        viewModelScope.launch {
            _uiState.update { it.copy(gemini = it.gemini.copy(isTesting = true)) }
            val result = geminiService.testConnection()
            _uiState.update {
                it.copy(
                    gemini = it.gemini.copy(
                        isTesting = false,
                        lastProbe = result
                    )
                )
            }
        }
    }

    fun testWanConnection() {
        val current = _uiState.value.wan22
        viewModelScope.launch {
            _uiState.update { it.copy(wan22 = it.wan22.copy(isTesting = true)) }
            val health = videoBackendClient.probeBackend(
                rawUrl = current.url,
                serverMode = current.serverMode,
                telemetryBackend = ApiBackendId.WAN_2_2
            )
            _uiState.update {
                it.copy(
                    wan22 = it.wan22.copy(isTesting = false, health = health)
                )
            }
        }
    }

    fun testLtxConnection() {
        val current = _uiState.value.ltxVideo
        viewModelScope.launch {
            _uiState.update { it.copy(ltxVideo = it.ltxVideo.copy(isTesting = true)) }
            val health = videoBackendClient.probeBackend(
                rawUrl = current.url,
                serverMode = current.serverMode,
                telemetryBackend = ApiBackendId.LTX_VIDEO
            )
            _uiState.update {
                it.copy(
                    ltxVideo = it.ltxVideo.copy(isTesting = false, health = health)
                )
            }
        }
    }

    fun testComfyConnection() {
        val current = _uiState.value.comfyUi
        viewModelScope.launch {
            _uiState.update { it.copy(comfyUi = it.comfyUi.copy(isTesting = true)) }
            val health = videoBackendClient.probeBackend(
                rawUrl = current.url,
                serverMode = BackendServerMode.COMFYUI_LOCAL,
                telemetryBackend = ApiBackendId.COMFYUI
            )
            _uiState.update {
                it.copy(
                    comfyUi = it.comfyUi.copy(isTesting = false, health = health)
                )
            }
        }
    }

    fun updateFreeLlmBaseUrl(url: String) {
        _uiState.update { it.copy(freeLlmApi = it.freeLlmApi.copy(baseUrl = url)) }
        persistConfigs()
    }

    fun updateFreeLlmApiKey(key: String) {
        _uiState.update { it.copy(freeLlmApi = it.freeLlmApi.copy(apiKey = key)) }
        persistConfigs()
    }

    fun updateFreeLlmModel(model: String) {
        _uiState.update { it.copy(freeLlmApi = it.freeLlmApi.copy(selectedModel = model)) }
        persistConfigs()
    }

    fun updateFreeLlmFallbackModel(model: String) {
        _uiState.update { it.copy(freeLlmApi = it.freeLlmApi.copy(fallbackModel = model)) }
        persistConfigs()
    }

    fun updateFreeLlmAutoFallback(enabled: Boolean) {
        _uiState.update { it.copy(freeLlmApi = it.freeLlmApi.copy(autoFallback = enabled)) }
        persistConfigs()
    }

    fun updateAiTextProviderMode(mode: AiTextProviderMode) {
        _uiState.update { it.copy(freeLlmApi = it.freeLlmApi.copy(textProviderMode = mode)) }
        persistConfigs()
    }

    fun fetchFreeLlmModels() {
        val current = _uiState.value.freeLlmApi
        viewModelScope.launch {
            _uiState.update { it.copy(freeLlmApi = it.freeLlmApi.copy(isFetchingModels = true)) }
            val result = freeLlmService.fetchModels(
                rawBaseUrl = current.baseUrl,
                overrideApiKey = current.apiKey
            )
            result.onSuccess { list ->
                val readyCount = list.count { it.executionStatus == "ready" || it.isVirtualRouter }
                _uiState.update {
                    it.copy(
                        freeLlmApi = it.freeLlmApi.copy(
                            isFetchingModels = false,
                            availableModels = list,
                            modelsStatusNote = "Loaded ${list.size} models from /v1/models ($readyCount ready)."
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        freeLlmApi = it.freeLlmApi.copy(
                            isFetchingModels = false,
                            modelsStatusNote = err.localizedMessage ?: "Failed to load /v1/models."
                        )
                    )
                }
            }
        }
    }

    fun testFreeLlmConnection() {
        val current = _uiState.value.freeLlmApi
        viewModelScope.launch {
            _uiState.update { it.copy(freeLlmApi = it.freeLlmApi.copy(isTesting = true)) }
            val probe = freeLlmService.testConnection(
                rawBaseUrl = current.baseUrl,
                overrideApiKey = current.apiKey,
                selectedModel = current.selectedModel,
                fallbackModel = current.fallbackModel,
                autoFallback = current.autoFallback
            )
            _uiState.update {
                it.copy(
                    freeLlmApi = it.freeLlmApi.copy(
                        isTesting = false,
                        lastProbe = probe,
                        availableModels = if (probe.models.isNotEmpty()) probe.models else it.freeLlmApi.availableModels,
                        modelsStatusNote = if (probe.models.isNotEmpty()) {
                            "Loaded ${probe.totalModelsCount} models (${probe.readyModelsCount} ready)."
                        } else {
                            it.freeLlmApi.modelsStatusNote
                        }
                    )
                )
            }
        }
    }

    fun testAllConnections() {
        testGeminiConnection()
        testFreeLlmConnection()
        testWanConnection()
        testLtxConnection()
        testComfyConnection()
    }

    fun clearApiLogs() {
        ApiDiagnosticsTracker.clearLogs()
        _uiState.update { it.copy(bannerMessage = "API usage counters and event logs cleared.") }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun buildDiagnosticsReport(): String = ApiDiagnosticsTracker.formatDiagnosticsReport()

    private fun persistConfigs() {
        val st = _uiState.value
        val existing = configStore.load()
        configStore.save(
            existing.copy(
                wanWorkerUrl = st.wan22.url,
                wanModeId = st.wan22.serverMode.id,
                ltxBackendUrl = st.ltxVideo.url,
                ltxModeId = st.ltxVideo.serverMode.id,
                comfyUiUrl = st.comfyUi.url,
                freeLlmBaseUrl = st.freeLlmApi.baseUrl,
                freeLlmApiKey = st.freeLlmApi.apiKey,
                freeLlmModel = st.freeLlmApi.selectedModel,
                freeLlmFallbackModel = st.freeLlmApi.fallbackModel,
                freeLlmAutoFallback = st.freeLlmApi.autoFallback,
                aiTextProviderModeId = st.freeLlmApi.textProviderMode.id
            )
        )
    }
}
