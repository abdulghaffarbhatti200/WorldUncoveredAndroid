package com.example.diagnostics

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.ui.SettingsViewModel
import com.example.video.BackendServerMode
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApiDiagnosticsAndSettingsTest {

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
    fun `BackendConfigStore persists independent Wan, LTX, and ComfyUI configs`() {
        val store = BackendConfigStore(app)
        store.save(
            SavedBackendConfigs(
                wanWorkerUrl = "http://192.168.1.50:8000",
                wanModeId = BackendServerMode.CUSTOM_WORKER.id,
                ltxBackendUrl = "https://lightricks-ltx-video-distilled.hf.space",
                ltxModeId = BackendServerMode.HUGGINGFACE_SPACE.id,
                comfyUiUrl = "http://192.168.1.50:8188"
            )
        )

        val reloaded = BackendConfigStore(app).load()
        assertEquals("http://192.168.1.50:8000", reloaded.wanWorkerUrl)
        assertEquals(BackendServerMode.CUSTOM_WORKER.id, reloaded.wanModeId)
        assertEquals("https://lightricks-ltx-video-distilled.hf.space", reloaded.ltxBackendUrl)
        assertEquals(BackendServerMode.HUGGINGFACE_SPACE.id, reloaded.ltxModeId)
        assertEquals("http://192.168.1.50:8188", reloaded.comfyUiUrl)
    }

    @Test
    fun `ApiDiagnosticsTracker aggregates usage counters, errors, and report output`() {
        ApiDiagnosticsTracker.record(
            backend = ApiBackendId.GEMINI_AI,
            operation = "Test Connection",
            level = ApiLogLevel.SUCCESS,
            detail = "Verified response OK",
            latencyMs = 310
        )
        ApiDiagnosticsTracker.record(
            backend = ApiBackendId.WAN_2_2,
            operation = "Test Connection",
            level = ApiLogLevel.ERROR,
            detail = "Connection refused on port 8000",
            latencyMs = 150
        )

        val usage = ApiDiagnosticsTracker.usageByBackend.value
        assertEquals(1, usage[ApiBackendId.GEMINI_AI]?.successCalls)
        assertEquals(0, usage[ApiBackendId.GEMINI_AI]?.errorCalls)
        assertEquals(1, usage[ApiBackendId.WAN_2_2]?.errorCalls)
        assertEquals("Connection refused on port 8000", usage[ApiBackendId.WAN_2_2]?.lastError)

        val report = ApiDiagnosticsTracker.formatDiagnosticsReport()
        assertTrue(report.contains("Gemini API (Firebase AI Logic)"))
        assertTrue(report.contains("Connection refused on port 8000"))

        ApiDiagnosticsTracker.clearLogs()
        assertTrue(ApiDiagnosticsTracker.logs.value.isEmpty())
        assertEquals(0, ApiDiagnosticsTracker.usageByBackend.value[ApiBackendId.WAN_2_2]?.totalCalls)
    }

    @Test
    fun `SettingsViewModel tests real Wan 2_2, LTX-Video, and ComfyUI probes honestly and logs outcomes`() = runBlocking {
        server.createContext("/health") { ex ->
            val payload = """
                {
                  "gpu_available": true,
                  "gpu_name": "NVIDIA RTX 4090",
                  "vram_total_gb": 24.0,
                  "vram_free_gb": 20.5,
                  "ffmpeg_available": true,
                  "loaded_model": "Wan-AI/Wan2.2-TI2V-5B",
                  "queue_depth": 0,
                  "estimated_wait_sec": 0
                }
            """.trimIndent().toByteArray()
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/gradio_api/info") { ex ->
            ex.sendResponseHeaders(503, 0)
            ex.responseBody.close()
        }
        server.createContext("/system_stats") { ex ->
            val payload = """
                {
                  "devices": [
                    {"name": "cuda:0 RTX 3090", "vram_total": 25757220864, "vram_free": 18253611008}
                  ]
                }
            """.trimIndent().toByteArray()
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/queue") { ex ->
            val payload = """{"queue_running": [], "queue_pending": [["q1"]]}""".toByteArray()
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }

        val vm = SettingsViewModel(app)
        // Initial Gemini probe must never claim connected without testing
        assertNull(vm.uiState.value.gemini.lastProbe)
        assertFalse(vm.uiState.value.wan22.health.isConnected)
        assertFalse(vm.uiState.value.isFalKeyPresentInSecrets)

        // Probe Wan 2.2 against real local /health
        vm.updateWanMode(BackendServerMode.CUSTOM_WORKER)
        vm.updateWanUrl(baseUrl)
        vm.testWanConnection()
        waitUntil { !vm.uiState.value.wan22.isTesting && vm.uiState.value.wan22.health.checkedAt > 0L }

        assertTrue(vm.uiState.value.wan22.health.isConnected)
        assertTrue(vm.uiState.value.wan22.health.gpuAvailable)
        assertTrue(vm.uiState.value.wan22.health.gpuName.contains("RTX 4090"))

        // Probe LTX-Video HF Space returning 503 -> must honestly report disconnected
        vm.updateLtxMode(BackendServerMode.HUGGINGFACE_SPACE)
        vm.updateLtxUrl(baseUrl)
        vm.testLtxConnection()
        waitUntil { !vm.uiState.value.ltxVideo.isTesting && vm.uiState.value.ltxVideo.health.checkedAt > 0L }

        assertFalse(vm.uiState.value.ltxVideo.health.isConnected)
        assertTrue(vm.uiState.value.ltxVideo.health.statusDetail.contains("503"))

        // Probe ComfyUI -> must report CUDA GPU + queue
        vm.updateComfyUrl(baseUrl)
        vm.testComfyConnection()
        waitUntil { !vm.uiState.value.comfyUi.isTesting && vm.uiState.value.comfyUi.health.checkedAt > 0L }

        assertTrue(vm.uiState.value.comfyUi.health.isConnected)
        assertTrue(vm.uiState.value.comfyUi.health.gpuName.contains("RTX 3090"))
        assertTrue(vm.uiState.value.comfyUi.health.queueSummary.contains("1 pending"))

        // Verify diagnostics logs recorded all 3 backend probes under their proper backend IDs
        val logs = ApiDiagnosticsTracker.logs.value
        assertTrue(logs.any { it.backendId == ApiBackendId.WAN_2_2 && it.level == ApiLogLevel.SUCCESS })
        assertTrue(logs.any { it.backendId == ApiBackendId.LTX_VIDEO && it.level == ApiLogLevel.ERROR })
        assertTrue(logs.any { it.backendId == ApiBackendId.COMFYUI && it.level == ApiLogLevel.SUCCESS })
    }

    private suspend fun waitUntil(timeoutMs: Long = 5000L, predicate: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (!predicate()) {
            ShadowLooper.idleMainLooper()
            if (predicate()) break
            if (System.currentTimeMillis() - start > timeoutMs) {
                throw AssertionError("Timed out waiting for async ViewModel update")
            }
            delay(25)
        }
    }
}
