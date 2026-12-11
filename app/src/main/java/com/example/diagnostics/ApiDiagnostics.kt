package com.example.diagnostics

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

enum class ApiBackendId(val id: String, val displayName: String) {
    GEMINI_AI("gemini_ai", "Gemini API (Firebase AI Logic)"),
    FREELMAPI("freellmapi", "FreeLLMAPI (OpenAI Router)"),
    WAN_2_2("wan_2_2", "Wan 2.2 Worker"),
    LTX_VIDEO("ltx_video", "LTX-Video Backend"),
    COMFYUI("comfyui", "ComfyUI Server"),
    NIFTYVID("niftyvid", "NiftyVid (Wan 2.2 I2V)"),
    FAL_AI("fal_ai", "fal.ai Cloud (Optional)");

    companion object {
        fun fromId(id: String): ApiBackendId =
            entries.firstOrNull { it.id == id } ?: GEMINI_AI
    }
}

enum class AiTextProviderMode(
    val id: String,
    val label: String,
    val subtitle: String
) {
    FIREBASE_GEMINI(
        id = "firebase_gemini",
        label = "Firebase Gemini",
        subtitle = "Keyless cloud text generation via Firebase AI Logic"
    ),
    FREELMAPI(
        id = "freellmapi",
        label = "FreeLLMAPI Router",
        subtitle = "OpenAI-compatible multi-provider text router (/v1/chat/completions)"
    ),
    AUTO_FREELMAPI_GEMINI(
        id = "auto_freellmapi_gemini",
        label = "Auto (FreeLLMAPI → Gemini)",
        subtitle = "Uses FreeLLMAPI when configured and falls back to Firebase Gemini on failure"
    );

    companion object {
        fun fromId(id: String): AiTextProviderMode =
            entries.firstOrNull { it.id == id } ?: FIREBASE_GEMINI
    }
}

enum class ApiLogLevel { SUCCESS, ERROR, INFO }

data class ApiLogEntry(
    val id: Long,
    val timestampMs: Long,
    val backendId: ApiBackendId,
    val operation: String,
    val level: ApiLogLevel,
    val latencyMs: Long = 0L,
    val detail: String
)

data class ApiUsageSummary(
    val backendId: ApiBackendId,
    val totalCalls: Int = 0,
    val successCalls: Int = 0,
    val errorCalls: Int = 0,
    val lastLatencyMs: Long = 0L,
    val lastError: String? = null
)

data class SavedBackendConfigs(
    val wanWorkerUrl: String = "",
    val wanModeId: String = "custom_worker",
    val ltxBackendUrl: String = "",
    val ltxModeId: String = "huggingface_space",
    val comfyUiUrl: String = "",
    val niftyVidUrl: String = "https://zerogpu-aoti-wan2-2-fp8da-aoti-faster.hf.space",
    val niftyVidModeId: String = "hf_space_direct",
    val niftyVidOriginHeader: String = "https://igorcsis.github.io",
    val freeLlmBaseUrl: String = "",
    val freeLlmApiKey: String = "",
    val freeLlmModel: String = "auto",
    val freeLlmFallbackModel: String = "auto:reliable",
    val freeLlmAutoFallback: Boolean = true,
    val aiTextProviderModeId: String = AiTextProviderMode.FIREBASE_GEMINI.id
)

object ApiDiagnosticsTracker {
    private const val MAX_LOGS = 120
    private var prefs: SharedPreferences? = null
    private var nextId = System.currentTimeMillis()

    private val _logs = MutableStateFlow<List<ApiLogEntry>>(emptyList())
    val logs: StateFlow<List<ApiLogEntry>> = _logs.asStateFlow()

    private val _usageByBackend = MutableStateFlow<Map<ApiBackendId, ApiUsageSummary>>(
        ApiBackendId.entries.associateWith { ApiUsageSummary(it) }
    )
    val usageByBackend: StateFlow<Map<ApiBackendId, ApiUsageSummary>> = _usageByBackend.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences("wai_api_diagnostics", Context.MODE_PRIVATE)
        prefs = sp
        restoreFromPrefs(sp)
    }

    @Synchronized
    fun record(
        backend: ApiBackendId,
        operation: String,
        level: ApiLogLevel,
        detail: String,
        latencyMs: Long = 0L
    ) {
        val entry = ApiLogEntry(
            id = ++nextId,
            timestampMs = System.currentTimeMillis(),
            backendId = backend,
            operation = operation,
            level = level,
            latencyMs = latencyMs,
            detail = detail
        )

        _logs.update { current ->
            (listOf(entry) + current).take(MAX_LOGS)
        }

        if (level != ApiLogLevel.INFO) {
            _usageByBackend.update { map ->
                val cur = map[backend] ?: ApiUsageSummary(backend)
                val updated = cur.copy(
                    totalCalls = cur.totalCalls + 1,
                    successCalls = cur.successCalls + if (level == ApiLogLevel.SUCCESS) 1 else 0,
                    errorCalls = cur.errorCalls + if (level == ApiLogLevel.ERROR) 1 else 0,
                    lastLatencyMs = if (latencyMs > 0L) latencyMs else cur.lastLatencyMs,
                    lastError = if (level == ApiLogLevel.ERROR) detail else cur.lastError
                )
                map + (backend to updated)
            }
        }

        persistToPrefs()
    }

    @Synchronized
    fun clearLogs() {
        _logs.value = emptyList()
        _usageByBackend.value = ApiBackendId.entries.associateWith { ApiUsageSummary(it) }
        prefs?.edit()?.clear()?.apply()
    }

    fun formatDiagnosticsReport(): String = buildString {
        appendLine("WAI STUDIO - API & Backend Diagnostics Report")
        appendLine("==================================================")
        _usageByBackend.value.values.forEach { stat ->
            appendLine(
                "${stat.backendId.displayName}: ${stat.totalCalls} calls " +
                    "(${stat.successCalls} ok, ${stat.errorCalls} err, last=${stat.lastLatencyMs}ms)"
            )
            if (!stat.lastError.isNullOrBlank()) {
                appendLine("  Last error: ${stat.lastError}")
            }
        }
        appendLine()
        appendLine("Recent Event Logs (${_logs.value.size}):")
        _logs.value.forEach { e ->
            val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(e.timestampMs))
            appendLine("[$time] [${e.level.name}] ${e.backendId.displayName} • ${e.operation} (${e.latencyMs}ms): ${e.detail}")
        }
    }

    private fun persistToPrefs() {
        val sp = prefs ?: return
        val logArr = JSONArray()
        _logs.value.take(60).forEach { e ->
            logArr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("ts", e.timestampMs)
                    put("backend", e.backendId.id)
                    put("op", e.operation)
                    put("level", e.level.name)
                    put("lat", e.latencyMs)
                    put("detail", e.detail)
                }
            )
        }
        val usageArr = JSONArray()
        _usageByBackend.value.values.forEach { u ->
            usageArr.put(
                JSONObject().apply {
                    put("backend", u.backendId.id)
                    put("total", u.totalCalls)
                    put("ok", u.successCalls)
                    put("err", u.errorCalls)
                    put("lat", u.lastLatencyMs)
                    put("lastErr", u.lastError.orEmpty())
                }
            )
        }
        sp.edit()
            .putString("logs_json", logArr.toString())
            .putString("usage_json", usageArr.toString())
            .apply()
    }

    private fun restoreFromPrefs(sp: SharedPreferences) {
        runCatching {
            val rawLogs = sp.getString("logs_json", null)
            if (!rawLogs.isNullOrBlank()) {
                val arr = JSONArray(rawLogs)
                val list = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    ApiLogEntry(
                        id = o.getLong("id"),
                        timestampMs = o.getLong("ts"),
                        backendId = ApiBackendId.fromId(o.getString("backend")),
                        operation = o.getString("op"),
                        level = runCatching { ApiLogLevel.valueOf(o.getString("level")) }.getOrDefault(ApiLogLevel.INFO),
                        latencyMs = o.optLong("lat", 0L),
                        detail = o.optString("detail", "")
                    )
                }
                _logs.value = list
            }

            val rawUsage = sp.getString("usage_json", null)
            if (!rawUsage.isNullOrBlank()) {
                val arr = JSONArray(rawUsage)
                val map = ApiBackendId.entries.associateWith { ApiUsageSummary(it) }.toMutableMap()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = ApiBackendId.fromId(o.getString("backend"))
                    val err = o.optString("lastErr", "").takeIf { it.isNotBlank() }
                    map[id] = ApiUsageSummary(
                        backendId = id,
                        totalCalls = o.optInt("total", 0),
                        successCalls = o.optInt("ok", 0),
                        errorCalls = o.optInt("err", 0),
                        lastLatencyMs = o.optLong("lat", 0L),
                        lastError = err
                    )
                }
                _usageByBackend.value = map
            }
        }
    }
}

class BackendConfigStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("wai_backend_configs", Context.MODE_PRIVATE)

    fun load(): SavedBackendConfigs {
        val loaded = SavedBackendConfigs(
            wanWorkerUrl = prefs.getString("wan_url", "").orEmpty(),
            wanModeId = prefs.getString("wan_mode", "custom_worker").orEmpty(),
            ltxBackendUrl = prefs.getString("ltx_url", "").orEmpty(),
            ltxModeId = prefs.getString("ltx_mode", "huggingface_space").orEmpty(),
            comfyUiUrl = prefs.getString("comfy_url", "").orEmpty(),
            niftyVidUrl = prefs.getString(
                "niftyvid_url",
                "https://zerogpu-aoti-wan2-2-fp8da-aoti-faster.hf.space"
            ).orEmpty(),
            niftyVidModeId = prefs.getString("niftyvid_mode", "hf_space_direct").orEmpty(),
            niftyVidOriginHeader = prefs.getString("niftyvid_origin", "https://igorcsis.github.io").orEmpty(),
            freeLlmBaseUrl = prefs.getString("freellm_base_url", "").orEmpty(),
            freeLlmApiKey = prefs.getString("freellm_api_key", "").orEmpty(),
            freeLlmModel = prefs.getString("freellm_model", "auto").orEmpty().ifBlank { "auto" },
            freeLlmFallbackModel = prefs.getString("freellm_fallback_model", "auto:reliable").orEmpty().ifBlank { "auto:reliable" },
            freeLlmAutoFallback = prefs.getBoolean("freellm_auto_fallback", true),
            aiTextProviderModeId = prefs.getString(
                "ai_text_provider_mode",
                AiTextProviderMode.FIREBASE_GEMINI.id
            ).orEmpty().ifBlank { AiTextProviderMode.FIREBASE_GEMINI.id }
        )
        _configs.value = loaded
        return loaded
    }

    fun save(configs: SavedBackendConfigs) {
        prefs.edit()
            .putString("wan_url", configs.wanWorkerUrl.trim())
            .putString("wan_mode", configs.wanModeId)
            .putString("ltx_url", configs.ltxBackendUrl.trim())
            .putString("ltx_mode", configs.ltxModeId)
            .putString("comfy_url", configs.comfyUiUrl.trim())
            .putString("niftyvid_url", configs.niftyVidUrl.trim())
            .putString("niftyvid_mode", configs.niftyVidModeId)
            .putString("niftyvid_origin", configs.niftyVidOriginHeader.trim())
            .putString("freellm_base_url", configs.freeLlmBaseUrl.trim())
            .putString("freellm_api_key", configs.freeLlmApiKey.trim())
            .putString("freellm_model", configs.freeLlmModel.trim().ifBlank { "auto" })
            .putString("freellm_fallback_model", configs.freeLlmFallbackModel.trim().ifBlank { "auto:reliable" })
            .putBoolean("freellm_auto_fallback", configs.freeLlmAutoFallback)
            .putString("ai_text_provider_mode", configs.aiTextProviderModeId.ifBlank { AiTextProviderMode.FIREBASE_GEMINI.id })
            .apply()
        _configs.value = configs
    }

    companion object {
        private val _configs = MutableStateFlow(SavedBackendConfigs())
        val liveConfigs: StateFlow<SavedBackendConfigs> = _configs.asStateFlow()
    }
}
