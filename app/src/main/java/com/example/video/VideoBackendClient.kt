package com.example.video

import android.util.Base64
import android.util.Log
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoSceneEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "VideoBackendClient"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private val OCTET_MEDIA_TYPE = "application/octet-stream".toMediaType()
private val IMAGE_MEDIA_TYPE = "image/jpeg".toMediaType()
private val VIDEO_MEDIA_TYPE = "video/mp4".toMediaType()

class VideoBackendClient {

    private val probeHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val renderHttp = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(240, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun probeBackend(
        rawUrl: String,
        serverMode: BackendServerMode,
        falApiKey: String = com.example.BuildConfig.FAL_KEY,
        telemetryBackend: com.example.diagnostics.ApiBackendId? = null
    ): GpuHealthInfo = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val backendKey = telemetryBackend ?: when (serverMode) {
            BackendServerMode.COMFYUI_LOCAL -> com.example.diagnostics.ApiBackendId.COMFYUI
            BackendServerMode.FAL_AI -> com.example.diagnostics.ApiBackendId.FAL_AI
            BackendServerMode.HUGGINGFACE_SPACE -> com.example.diagnostics.ApiBackendId.LTX_VIDEO
            BackendServerMode.CUSTOM_WORKER -> com.example.diagnostics.ApiBackendId.WAN_2_2
        }
        val baseUrl = rawUrl.trim().trimEnd('/').ifBlank {
            if (serverMode == BackendServerMode.FAL_AI) serverMode.endpointHint else ""
        }
        if (baseUrl.isBlank()) {
            val info = GpuHealthInfo(
                isConnected = false,
                gpuAvailable = false,
                gpuName = "No endpoint URL configured",
                vramSummary = "Enter a free HF Space, ComfyUI, or Wan 2.2 / LTX-Video server URL",
                loadedModelsSummary = "No remote model verified yet",
                queueSummary = "Queue: Not connected",
                statusDetail = "No GPU server connected. You can still generate scripts, 30 timestamped scenes, prompts, SRT subtitles, voiceover, FFmpeg script, or import MP4 clips manually.",
                checkedAt = System.currentTimeMillis()
            )
            com.example.diagnostics.ApiDiagnosticsTracker.record(
                backendKey,
                "Test Connection (${serverMode.label})",
                com.example.diagnostics.ApiLogLevel.ERROR,
                info.statusDetail,
                System.currentTimeMillis() - startMs
            )
            return@withContext info
        }

        try {
            val info = when (serverMode) {
                BackendServerMode.COMFYUI_LOCAL -> probeComfyUi(baseUrl)
                BackendServerMode.CUSTOM_WORKER -> probeCustomWorker(baseUrl)
                BackendServerMode.HUGGINGFACE_SPACE -> probeHuggingFaceSpace(baseUrl)
                BackendServerMode.FAL_AI -> probeFalAi(baseUrl, falApiKey)
            }
            val elapsed = System.currentTimeMillis() - startMs
            com.example.diagnostics.ApiDiagnosticsTracker.record(
                backendKey,
                "Test Connection (${serverMode.label})",
                if (info.isConnected) com.example.diagnostics.ApiLogLevel.SUCCESS else com.example.diagnostics.ApiLogLevel.ERROR,
                "${info.gpuName} • ${info.statusDetail}",
                elapsed
            )
            info
        } catch (e: Exception) {
            Log.w(TAG, "Backend probe failed for $baseUrl", e)
            val elapsed = System.currentTimeMillis() - startMs
            val detail = "Connection failed: ${e.localizedMessage ?: "Network error"}. Ensure your Wan 2.2 / LTX-Video server or API endpoint is reachable."
            com.example.diagnostics.ApiDiagnosticsTracker.record(
                backendKey,
                "Test Connection (${serverMode.label})",
                com.example.diagnostics.ApiLogLevel.ERROR,
                detail,
                elapsed
            )
            GpuHealthInfo(
                isConnected = false,
                gpuAvailable = false,
                gpuName = "Server unreachable",
                vramSummary = "Could not reach $baseUrl",
                loadedModelsSummary = "Connection failed",
                queueSummary = "Queue: Unreachable",
                statusDetail = detail,
                checkedAt = System.currentTimeMillis()
            )
        }
    }

    private fun probeComfyUi(baseUrl: String): GpuHealthInfo {
        val req = Request.Builder().url("$baseUrl/system_stats").get().build()
        probeHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return GpuHealthInfo(
                    isConnected = false,
                    gpuAvailable = false,
                    gpuName = "ComfyUI HTTP ${resp.code}",
                    vramSummary = "ComfyUI /system_stats returned ${resp.code}",
                    loadedModelsSummary = "Unavailable",
                    queueSummary = "Queue: Error",
                    statusDetail = "Check that ComfyUI is listening on $baseUrl (launch with --listen 0.0.0.0).",
                    checkedAt = System.currentTimeMillis()
                )
            }
            val body = resp.body?.string().orEmpty()
            val json = JSONObject(body)

            // Also probe ComfyUI /queue for live queue status & estimated waiting time
            val (runningCount, pendingCount) = fetchComfyQueueCounts(baseUrl)
            val totalQueued = runningCount + pendingCount
            val estWaitSec = pendingCount * 45 + runningCount * 20
            val queueText = if (totalQueued == 0) {
                "Queue: Idle (0 running, 0 pending)"
            } else {
                "Queue: $runningCount running, $pendingCount pending (~${estWaitSec}s wait)"
            }

            val devices = json.optJSONArray("devices")
            if (devices != null && devices.length() > 0) {
                val dev = devices.getJSONObject(0)
                val name = dev.optString("name", "CUDA GPU")
                val vramTotalGb = dev.optDouble("vram_total", 0.0) / (1024.0 * 1024.0 * 1024.0)
                val vramFreeGb = dev.optDouble("vram_free", 0.0) / (1024.0 * 1024.0 * 1024.0)
                val isCpuOnly = name.contains("cpu", ignoreCase = true) || vramTotalGb < 1.0
                return GpuHealthInfo(
                    isConnected = true,
                    gpuAvailable = !isCpuOnly,
                    gpuName = name,
                    vramSummary = if (vramTotalGb > 0.0) {
                        String.format("%.1f GB free / %.1f GB VRAM", vramFreeGb, vramTotalGb)
                    } else {
                        "Device connected"
                    },
                    loadedModelsSummary = "ComfyUI API ready (Wan 2.2 & LTX-Video T2V/I2V)",
                    queueSummary = queueText,
                    estimatedWaitSec = estWaitSec,
                    ffmpegAvailable = true,
                    statusDetail = if (!isCpuOnly && vramTotalGb < 12.0) {
                        "Connected to ComfyUI, but ${String.format("%.1f", vramTotalGb)} GB VRAM is below 12 GB minimum for Wan 2.2 / LTX-Video. Use 5s clips or CPU offload."
                    } else if (!isCpuOnly) {
                        "ComfyUI GPU server ready for Wan 2.2 & LTX-Video (Text-to-Video & Image-to-Video)."
                    } else {
                        "ComfyUI running in CPU mode — video diffusion will be very slow without CUDA."
                    },
                    checkedAt = System.currentTimeMillis()
                )
            }
            return GpuHealthInfo(
                isConnected = true,
                gpuAvailable = false,
                gpuName = "ComfyUI Connected (No GPU reported)",
                vramSummary = "Unknown VRAM",
                loadedModelsSummary = "ComfyUI API reachable",
                queueSummary = queueText,
                estimatedWaitSec = estWaitSec,
                statusDetail = "ComfyUI responded, but no CUDA device details were present.",
                checkedAt = System.currentTimeMillis()
            )
        }
    }

    private fun fetchComfyQueueCounts(baseUrl: String): Pair<Int, Int> {
        return try {
            val req = Request.Builder().url("$baseUrl/queue").get().build()
            probeHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return 0 to 0
                val qJson = JSONObject(resp.body?.string().orEmpty())
                val running = qJson.optJSONArray("queue_running")?.length() ?: 0
                val pending = qJson.optJSONArray("queue_pending")?.length() ?: 0
                running to pending
            }
        } catch (_: Exception) {
            0 to 0
        }
    }

    private fun probeCustomWorker(baseUrl: String): GpuHealthInfo {
        val req = Request.Builder().url("$baseUrl/health").get().build()
        probeHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return GpuHealthInfo(
                    isConnected = false,
                    gpuAvailable = false,
                    gpuName = "Worker HTTP ${resp.code}",
                    vramSummary = "Worker /health returned ${resp.code}",
                    loadedModelsSummary = "Unavailable",
                    queueSummary = "Queue: Error",
                    statusDetail = "Start your free self-hosted Wan 2.2 / LTX-Video FastAPI worker and verify $baseUrl/health.",
                    checkedAt = System.currentTimeMillis()
                )
            }
            val json = JSONObject(resp.body?.string().orEmpty())
            val gpuAvailable = json.optBoolean("gpu_available", false)
            val gpuName = json.optString("gpu_name", if (gpuAvailable) "CUDA GPU" else "No GPU")
            val vramTotal = json.optDouble("vram_total_gb", 0.0)
            val vramFree = json.optDouble("vram_free_gb", 0.0)
            val ffmpeg = json.optBoolean("ffmpeg_available", false)
            val modelStatus = json.optString(
                "loaded_model",
                json.optString("model", if (gpuAvailable) "Ready to load Wan 2.2 / LTX-Video" else "No model loaded")
            )
            val queueDepth = json.optInt("queue_depth", 0)
            val estWait = json.optInt("estimated_wait_sec", queueDepth * 45)
            val queueText = if (queueDepth == 0) {
                "Queue: Idle (0 jobs waiting)"
            } else {
                "Queue: $queueDepth waiting (~${estWait}s wait)"
            }
            return GpuHealthInfo(
                isConnected = true,
                gpuAvailable = gpuAvailable,
                gpuName = gpuName,
                vramSummary = if (vramTotal > 0.0) {
                    String.format("%.1f GB free / %.1f GB VRAM", vramFree, vramTotal)
                } else {
                    if (gpuAvailable) "GPU Ready" else "CPU Only"
                },
                loadedModelsSummary = modelStatus,
                queueSummary = queueText,
                estimatedWaitSec = estWait,
                ffmpegAvailable = ffmpeg,
                statusDetail = json.optString(
                    "message",
                    if (gpuAvailable) "Self-hosted GPU worker ready for T2V, I2V, and remote FFmpeg assembly." else "Worker connected without CUDA GPU."
                ),
                checkedAt = System.currentTimeMillis()
            )
        }
    }

    private fun probeHuggingFaceSpace(baseUrl: String): GpuHealthInfo {
        val infoUrls = listOf("$baseUrl/gradio_api/info", "$baseUrl/info")
        var infoJson: JSONObject? = null
        var lastCode = 0

        for (url in infoUrls) {
            val req = Request.Builder().url(url).get().build()
            probeHttp.newCall(req).execute().use { resp ->
                if (lastCode == 0 || resp.code != 404) {
                    lastCode = resp.code
                }
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    if (body.trimStart().startsWith("{")) {
                        infoJson = JSONObject(body)
                    }
                }
            }
            if (infoJson != null || lastCode == 503 || lastCode == 429) break
        }

        if (infoJson == null) {
            val detail = when (lastCode) {
                404, 503 -> "Hugging Face Space appears sleeping or invalid (HTTP $lastCode). Open the Space in a browser to wake ZeroGPU or verify the *.hf.space URL."
                429 -> "Hugging Face Space returned 429 Too Many Requests (free ZeroGPU rate/quota limit)."
                else -> "Gradio /gradio_api/info failed (HTTP $lastCode). Verify direct *.hf.space URL."
            }
            return GpuHealthInfo(
                isConnected = false,
                gpuAvailable = false,
                gpuName = if (lastCode > 0) "HF Space HTTP $lastCode" else "HF Space Unreachable",
                vramSummary = "Remote Hugging Face ZeroGPU / Space",
                loadedModelsSummary = "Space API not ready",
                queueSummary = "Queue: Unavailable",
                statusDetail = detail,
                checkedAt = System.currentTimeMillis()
            )
        }

        val namedEndpoints = infoJson?.optJSONObject("named_endpoints")
        val endpointNames = buildList {
            namedEndpoints?.keys()?.forEach { add(it) }
        }
        val configSummary = fetchHfSpaceConfigSummary(baseUrl)
        val queueLen = configSummary.optInt("queue_size", 0)
        val isZeroGpu = configSummary.optString("title").contains("wan", ignoreCase = true) ||
            configSummary.optString("title").contains("ltx", ignoreCase = true) ||
            baseUrl.contains("hf.space", ignoreCase = true)

        return GpuHealthInfo(
            isConnected = true,
            gpuAvailable = true,
            gpuName = if (isZeroGpu) "Hugging Face Space (Free ZeroGPU / Shared GPU)" else "Gradio Video Space",
            vramSummary = "Shared Remote GPU (Free Quota • 5–8s clips recommended)",
            loadedModelsSummary = if (endpointNames.isNotEmpty()) {
                "Gradio endpoints: ${endpointNames.take(3).joinToString(", ")}"
            } else {
                "Gradio Space API connected"
            },
            queueSummary = if (queueLen > 0) {
                "Queue: $queueLen in Gradio queue (~${queueLen * 30}s wait)"
            } else {
                "Queue: Gradio API Ready (ZeroGPU allocated per request)"
            },
            estimatedWaitSec = queueLen * 30,
            ffmpegAvailable = false,
            freeGpuLimitNote = "Hugging Face ZeroGPU enforces free daily GPU minutes (~25m/day) and 30–120s per call. Keep scenes 5–8s and pause/resume if quota pauses.",
            statusDetail = "Connected to Hugging Face Space ($baseUrl). Ready for Wan 2.2 / LTX-Video inference.",
            checkedAt = System.currentTimeMillis()
        )
    }

    private fun fetchHfSpaceConfigSummary(baseUrl: String): JSONObject {
        return try {
            val req = Request.Builder().url("$baseUrl/config").get().build()
            probeHttp.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) JSONObject(resp.body?.string().orEmpty()) else JSONObject()
            }
        } catch (_: Exception) {
            JSONObject()
        }
    }

    private fun isInvalidFalKey(rawKey: String): Boolean {
        val cleaned = rawKey.trim()
        return cleaned.isBlank() || cleaned == "MY_FAL_KEY"
    }

    private fun probeFalAi(baseUrl: String, falApiKey: String): GpuHealthInfo {
        if (isInvalidFalKey(falApiKey)) {
            return GpuHealthInfo(
                isConnected = false,
                gpuAvailable = false,
                gpuName = "FAL_KEY Not Set",
                vramSummary = "fal.ai Cloud GPUs (Wan 2.2 & LTX-Video)",
                loadedModelsSummary = "Configure FAL_KEY in AI Studio Secrets",
                queueSummary = "Queue: Key Required",
                freeGpuLimitNote = "fal.ai is an optional third-party API billed to your account. Free options: HF Spaces, ComfyUI, or Self-Hosted Worker.",
                statusDetail = "Add FAL_KEY in the Secrets panel in AI Studio and rebuild before running fal.ai cloud generation.",
                checkedAt = System.currentTimeMillis()
            )
        }

        val probeEndpoint = "$baseUrl/fal-ai/wan/v2.2-5b/text-to-video/requests/probe-check"
        val req = Request.Builder()
            .url(probeEndpoint)
            .addHeader("Authorization", "Key ${falApiKey.trim()}")
            .get()
            .build()

        probeHttp.newCall(req).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) {
                return GpuHealthInfo(
                    isConnected = true,
                    gpuAvailable = false,
                    gpuName = "fal.ai Auth Rejected (HTTP ${resp.code})",
                    vramSummary = "Invalid or revoked FAL_KEY",
                    loadedModelsSummary = "Check Secrets panel",
                    queueSummary = "Queue: Unauthorized",
                    statusDetail = "fal.ai rejected FAL_KEY (HTTP ${resp.code}). Update FAL_KEY in the AI Studio Secrets panel.",
                    checkedAt = System.currentTimeMillis()
                )
            }

            return GpuHealthInfo(
                isConnected = true,
                gpuAvailable = true,
                gpuName = "fal.ai Cloud GPUs (H100 / A100)",
                vramSummary = "Managed Cloud Queue • Billed to FAL_KEY",
                loadedModelsSummary = "Wan 2.2 (5B/A14B) & LTX-Video T2V/I2V ready",
                queueSummary = "Queue: fal.ai Queue API Authenticated",
                estimatedWaitSec = 15,
                ffmpegAvailable = false,
                freeGpuLimitNote = "fal.ai is a metered third-party API billed to your FAL_KEY account. Switch to Self-Hosted Worker, ComfyUI, or HF Space for $0 inference.",
                statusDetail = "Connected & authenticated with fal.ai ($baseUrl) via BuildConfig.FAL_KEY.",
                checkedAt = System.currentTimeMillis()
            )
        }
    }

    suspend fun generateSceneClip(
        rawUrl: String,
        serverMode: BackendServerMode,
        model: VideoBackendModel,
        generationMode: VideoGenerationMode,
        prompt: String,
        aspectRatio: VideoAspectRatio,
        durationSec: Int,
        seed: Long,
        referenceImageFile: File? = null,
        outputFile: File,
        falApiKey: String = com.example.BuildConfig.FAL_KEY
    ): Result<File> = withContext(Dispatchers.IO) {
        val baseUrl = rawUrl.trim().trimEnd('/').ifBlank {
            if (serverMode == BackendServerMode.FAL_AI) serverMode.endpointHint else ""
        }
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("No Wan 2.2 or LTX-Video backend URL is configured. Connect a free HF Space, ComfyUI, or GPU worker, or import MP4 clips per scene.")
            )
        }

        val clampedDuration = durationSec.coerceIn(5, 10)
        val effectiveMode = if (generationMode == VideoGenerationMode.IMAGE_TO_VIDEO &&
            referenceImageFile != null && referenceImageFile.exists()
        ) {
            VideoGenerationMode.IMAGE_TO_VIDEO
        } else {
            VideoGenerationMode.TEXT_TO_VIDEO
        }

        try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            when (serverMode) {
                BackendServerMode.CUSTOM_WORKER -> generateViaCustomWorker(
                    baseUrl = baseUrl,
                    model = model,
                    mode = effectiveMode,
                    prompt = prompt,
                    aspectRatio = aspectRatio,
                    durationSec = clampedDuration,
                    seed = seed,
                    referenceImageFile = referenceImageFile,
                    outputFile = outputFile
                )
                BackendServerMode.COMFYUI_LOCAL -> generateViaComfyUi(
                    baseUrl = baseUrl,
                    model = model,
                    mode = effectiveMode,
                    prompt = prompt,
                    aspectRatio = aspectRatio,
                    durationSec = clampedDuration,
                    seed = seed,
                    referenceImageFile = referenceImageFile,
                    outputFile = outputFile
                )
                BackendServerMode.HUGGINGFACE_SPACE -> generateViaHuggingFaceSpace(
                    baseUrl = baseUrl,
                    model = model,
                    mode = effectiveMode,
                    prompt = prompt,
                    aspectRatio = aspectRatio,
                    durationSec = clampedDuration,
                    seed = seed,
                    referenceImageFile = referenceImageFile,
                    outputFile = outputFile
                )
                BackendServerMode.FAL_AI -> generateViaFalAi(
                    baseUrl = baseUrl,
                    falApiKey = falApiKey,
                    model = model,
                    mode = effectiveMode,
                    prompt = prompt,
                    aspectRatio = aspectRatio,
                    durationSec = clampedDuration,
                    seed = seed,
                    referenceImageFile = referenceImageFile,
                    outputFile = outputFile
                )
            }

            val backendTag = when {
                serverMode == BackendServerMode.COMFYUI_LOCAL -> com.example.diagnostics.ApiBackendId.COMFYUI
                serverMode == BackendServerMode.FAL_AI -> com.example.diagnostics.ApiBackendId.FAL_AI
                model.id.startsWith("ltx") -> com.example.diagnostics.ApiBackendId.LTX_VIDEO
                else -> com.example.diagnostics.ApiBackendId.WAN_2_2
            }
            val startMs = System.currentTimeMillis()
            val validation = Mp4Validator.validateMp4File(outputFile)
            val elapsed = System.currentTimeMillis() - startMs
            if (!validation.isValid) {
                outputFile.delete()
                val msg = "Backend clip failed MP4 verification: ${validation.reason}"
                com.example.diagnostics.ApiDiagnosticsTracker.record(
                    backendTag,
                    "Generate ${clampedDuration}s Clip (${model.displayName})",
                    com.example.diagnostics.ApiLogLevel.ERROR,
                    msg,
                    elapsed
                )
                Result.failure(IllegalStateException(msg))
            } else {
                com.example.diagnostics.ApiDiagnosticsTracker.record(
                    backendTag,
                    "Generate ${clampedDuration}s Clip (${model.displayName})",
                    com.example.diagnostics.ApiLogLevel.SUCCESS,
                    "Verified MP4 (${outputFile.length() / 1024} KB • ${effectiveMode.shortLabel}).",
                    elapsed
                )
                Result.success(outputFile)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Scene clip generation failed", e)
            val backendTag = when {
                serverMode == BackendServerMode.COMFYUI_LOCAL -> com.example.diagnostics.ApiBackendId.COMFYUI
                serverMode == BackendServerMode.FAL_AI -> com.example.diagnostics.ApiBackendId.FAL_AI
                model.id.startsWith("ltx") -> com.example.diagnostics.ApiBackendId.LTX_VIDEO
                else -> com.example.diagnostics.ApiBackendId.WAN_2_2
            }
            com.example.diagnostics.ApiDiagnosticsTracker.record(
                backendTag,
                "Generate ${clampedDuration}s Clip (${model.displayName})",
                com.example.diagnostics.ApiLogLevel.ERROR,
                e.localizedMessage ?: "Clip generation error"
            )
            Result.failure(e)
        }
    }

    private suspend fun generateViaCustomWorker(
        baseUrl: String,
        model: VideoBackendModel,
        mode: VideoGenerationMode,
        prompt: String,
        aspectRatio: VideoAspectRatio,
        durationSec: Int,
        seed: Long,
        referenceImageFile: File?,
        outputFile: File
    ) {
        val payload = JSONObject().apply {
            put("model", model.id)
            put("model_repo", model.repoUrl)
            put("mode", mode.id)
            put("prompt", prompt)
            put("width", aspectRatio.width)
            put("height", aspectRatio.height)
            put("duration_sec", durationSec)
            put("fps", 24)
            put("seed", seed)
            if (mode == VideoGenerationMode.IMAGE_TO_VIDEO && referenceImageFile != null && referenceImageFile.exists()) {
                val imgBase64 = Base64.encodeToString(referenceImageFile.readBytes(), Base64.NO_WRAP)
                put("image_base64", imgBase64)
            }
        }

        val req = Request.Builder()
            .url("$baseUrl/generate_clip")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        renderHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw IllegalStateException("Worker HTTP ${resp.code}: $errBody")
            }

            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("video/") || contentType.contains("application/octet-stream")) {
                resp.body?.byteStream()?.use { input ->
                    outputFile.outputStream().use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("Empty video response stream")
                return
            }

            val json = JSONObject(resp.body?.string().orEmpty())
            val directClipUrl = json.optString("clip_url")
            if (directClipUrl.isNotBlank()) {
                downloadFile(resolveUrl(baseUrl, directClipUrl), outputFile)
                return
            }

            val jobId = json.optString("job_id")
            if (jobId.isBlank()) {
                throw IllegalStateException("Worker response missing clip_url or job_id")
            }

            repeat(180) {
                currentCoroutineContext().ensureActive()
                delay(2000L)
                val pollReq = Request.Builder().url("$baseUrl/jobs/$jobId").get().build()
                renderHttp.newCall(pollReq).execute().use { pollResp ->
                    if (!pollResp.isSuccessful) {
                        throw IllegalStateException("Job poll HTTP ${pollResp.code}")
                    }
                    val pollJson = JSONObject(pollResp.body?.string().orEmpty())
                    when (pollJson.optString("status").lowercase()) {
                        "completed", "done", "succeeded" -> {
                            val clipUrl = pollJson.optString("clip_url")
                            if (clipUrl.isBlank()) {
                                throw IllegalStateException("Completed job had no clip_url")
                            }
                            downloadFile(resolveUrl(baseUrl, clipUrl), outputFile)
                            return
                        }
                        "failed", "error" -> {
                            throw IllegalStateException(
                                pollJson.optString("error", "Backend video generation failed")
                            )
                        }
                    }
                }
            }
            throw IllegalStateException("Timed out waiting for GPU worker job $jobId")
        }
    }

    private suspend fun generateViaComfyUi(
        baseUrl: String,
        model: VideoBackendModel,
        mode: VideoGenerationMode,
        prompt: String,
        aspectRatio: VideoAspectRatio,
        durationSec: Int,
        seed: Long,
        referenceImageFile: File?,
        outputFile: File
    ) {
        var uploadedImageName: String? = null
        if (mode == VideoGenerationMode.IMAGE_TO_VIDEO && referenceImageFile != null && referenceImageFile.exists()) {
            uploadedImageName = uploadImageToComfyUi(baseUrl, referenceImageFile)
        }

        val clientId = UUID.randomUUID().toString()
        val frameCount = (durationSec.coerceIn(5, 10) * 16 + 1).coerceAtLeast(81)
        val workflow = buildComfyWorkflowJson(
            model = model,
            prompt = prompt,
            width = aspectRatio.width,
            height = aspectRatio.height,
            lengthFrames = frameCount,
            seed = seed,
            uploadedImageName = uploadedImageName
        )

        val body = JSONObject().apply {
            put("client_id", clientId)
            put("prompt", workflow)
        }

        val postReq = Request.Builder()
            .url("$baseUrl/prompt")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val promptId = renderHttp.newCall(postReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("ComfyUI /prompt HTTP ${resp.code}: ${resp.body?.string().orEmpty()}")
            }
            JSONObject(resp.body?.string().orEmpty()).getString("prompt_id")
        }

        repeat(240) {
            currentCoroutineContext().ensureActive()
            delay(2000L)
            val histReq = Request.Builder().url("$baseUrl/history/$promptId").get().build()
            renderHttp.newCall(histReq).execute().use { histResp ->
                if (!histResp.isSuccessful) return@use
                val root = JSONObject(histResp.body?.string().orEmpty())
                val entry = root.optJSONObject(promptId) ?: return@use

                val statusObj = entry.optJSONObject("status")
                if (statusObj?.optString("status_str") == "error") {
                    throw IllegalStateException("ComfyUI execution failed for prompt $promptId")
                }

                val outputs = entry.optJSONObject("outputs") ?: return@use
                val keys = outputs.keys()
                while (keys.hasNext()) {
                    val nodeOut = outputs.optJSONObject(keys.next()) ?: continue
                    val videos = nodeOut.optJSONArray("videos") ?: nodeOut.optJSONArray("gifs")
                    if (videos != null && videos.length() > 0) {
                        val item = videos.getJSONObject(0)
                        val filename = item.getString("filename")
                        val subfolder = item.optString("subfolder", "")
                        val type = item.optString("type", "output")
                        val viewUrl = "$baseUrl/view?filename=${URLEncoder.encode(filename, "UTF-8")}" +
                            "&subfolder=${URLEncoder.encode(subfolder, "UTF-8")}" +
                            "&type=${URLEncoder.encode(type, "UTF-8")}"
                        downloadFile(viewUrl, outputFile)
                        return
                    }
                }
            }
        }
        throw IllegalStateException("Timed out waiting for ComfyUI prompt $promptId")
    }

    private fun uploadImageToComfyUi(baseUrl: String, imageFile: File): String {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("image", imageFile.name, imageFile.asRequestBody(IMAGE_MEDIA_TYPE))
            .addFormDataPart("overwrite", "true")
            .build()

        val req = Request.Builder().url("$baseUrl/upload/image").post(body).build()
        renderHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("ComfyUI image upload HTTP ${resp.code}")
            }
            return JSONObject(resp.body?.string().orEmpty()).getString("name")
        }
    }

    private suspend fun generateViaHuggingFaceSpace(
        baseUrl: String,
        model: VideoBackendModel,
        mode: VideoGenerationMode,
        prompt: String,
        aspectRatio: VideoAspectRatio,
        durationSec: Int,
        seed: Long,
        referenceImageFile: File?,
        outputFile: File
    ) {
        val uploadedImagePath = if (mode == VideoGenerationMode.IMAGE_TO_VIDEO &&
            referenceImageFile != null && referenceImageFile.exists()
        ) {
            uploadImageToGradioSpace(baseUrl, referenceImageFile)
        } else {
            null
        }

        val apiPrefix = detectGradioApiPrefix(baseUrl)
        val endpoint = detectGradioEndpointName(baseUrl, apiPrefix, isI2v = uploadedImagePath != null)

        val dataArray = JSONArray().apply {
            put(prompt)
            if (uploadedImagePath != null) {
                put(JSONObject().apply {
                    put("path", uploadedImagePath)
                    put("meta", JSONObject().put("_type", "gradio.FileData"))
                })
            }
            put(aspectRatio.width)
            put(aspectRatio.height)
            put(durationSec.coerceIn(5, 8))
            put(seed)
        }

        val payload = JSONObject().apply { put("data", dataArray) }
        val callUrl = "$baseUrl$apiPrefix/call/$endpoint"
        val callReq = Request.Builder()
            .url(callUrl)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val eventId = renderHttp.newCall(callReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                val msg = resp.body?.string().orEmpty()
                if (resp.code == 429) {
                    throw IllegalStateException("Hugging Face Space free ZeroGPU quota exceeded (HTTP 429). Wait or connect another worker.")
                }
                throw IllegalStateException("HF Space call HTTP ${resp.code}: $msg")
            }
            JSONObject(resp.body?.string().orEmpty()).optString("event_id")
                .ifBlank { throw IllegalStateException("HF Space did not return an event_id") }
        }

        val streamUrl = "$callUrl/$eventId"
        val streamReq = Request.Builder().url(streamUrl).get().build()
        renderHttp.newCall(streamReq).execute().use { sseResp ->
            if (!sseResp.isSuccessful) {
                throw IllegalStateException("HF Space result stream HTTP ${sseResp.code}")
            }
            val reader = sseResp.body?.charStream()?.buffered()
                ?: throw IllegalStateException("Empty Gradio SSE stream")

            var currentEvent = ""
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = reader.readLine() ?: break
                if (line.startsWith("event:")) {
                    currentEvent = line.removePrefix("event:").trim().lowercase()
                } else if (line.startsWith("data:")) {
                    val dataStr = line.removePrefix("data:").trim()
                    if (currentEvent == "error") {
                        throw IllegalStateException("HF Space ZeroGPU/inference error: $dataStr")
                    }
                    if (currentEvent == "complete" || currentEvent == "process_completed") {
                        val videoUrl = extractGradioVideoUrl(baseUrl, dataStr)
                            ?: throw IllegalStateException("HF Space completed without returning a video URL ($dataStr)")
                        downloadFile(videoUrl, outputFile)
                        return
                    }
                }
            }
            throw IllegalStateException("HF Space stream ended before completing scene clip")
        }
    }

    private fun falEndpointForModel(model: VideoBackendModel, mode: VideoGenerationMode): String {
        val isI2v = mode == VideoGenerationMode.IMAGE_TO_VIDEO
        return when (model) {
            VideoBackendModel.WAN_2_2_TI2V_5B ->
                if (isI2v) "fal-ai/wan/v2.2-5b/image-to-video" else "fal-ai/wan/v2.2-5b/text-to-video"
            VideoBackendModel.WAN_2_2_T2V_A14B ->
                if (isI2v) "fal-ai/wan/v2.2-a14b/image-to-video" else "fal-ai/wan/v2.2-a14b/text-to-video"
            VideoBackendModel.LTX_VIDEO_2B ->
                if (isI2v) "fal-ai/ltx-video/image-to-video" else "fal-ai/ltx-video"
            VideoBackendModel.LTX_VIDEO_13B ->
                if (isI2v) "fal-ai/ltx-video-13b-distilled/image-to-video" else "fal-ai/ltx-video-13b-distilled"
        }
    }

    private suspend fun generateViaFalAi(
        baseUrl: String,
        falApiKey: String,
        model: VideoBackendModel,
        mode: VideoGenerationMode,
        prompt: String,
        aspectRatio: VideoAspectRatio,
        durationSec: Int,
        seed: Long,
        referenceImageFile: File?,
        outputFile: File
    ) {
        if (isInvalidFalKey(falApiKey)) {
            throw IllegalStateException("FAL_KEY is not configured. Add FAL_KEY in the Secrets panel in AI Studio and rebuild.")
        }

        val authHeader = "Key ${falApiKey.trim()}"
        val endpoint = falEndpointForModel(model, mode)
        val payload = JSONObject().apply {
            put("prompt", prompt)
            put("aspect_ratio", aspectRatio.id)
            put("seed", seed)
            if (model == VideoBackendModel.WAN_2_2_TI2V_5B || model == VideoBackendModel.WAN_2_2_T2V_A14B) {
                put("num_frames", (durationSec.coerceIn(5, 10) * 16 + 1).coerceIn(81, 121))
            }
            if (mode == VideoGenerationMode.IMAGE_TO_VIDEO && referenceImageFile != null && referenceImageFile.exists()) {
                val b64 = Base64.encodeToString(referenceImageFile.readBytes(), Base64.NO_WRAP)
                put("image_url", "data:image/jpeg;base64,$b64")
            }
        }

        val submitReq = Request.Builder()
            .url("$baseUrl/$endpoint")
            .addHeader("Authorization", authHeader)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val queueJson = renderHttp.newCall(submitReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("fal.ai HTTP ${resp.code}: $raw")
            }
            JSONObject(raw)
        }

        // If synchronous result returned directly:
        val directVideo = queueJson.optJSONObject("video")?.optString("url").orEmpty()
        if (directVideo.isNotBlank()) {
            downloadFile(directVideo, outputFile)
            return
        }

        val requestId = queueJson.optString("request_id")
        val statusUrl = queueJson.optString("status_url").ifBlank {
            if (requestId.isBlank()) throw IllegalStateException("fal.ai response missing request_id and video")
            "$baseUrl/$endpoint/requests/$requestId/status"
        }
        val responseUrl = queueJson.optString("response_url").ifBlank {
            "$baseUrl/$endpoint/requests/$requestId"
        }

        repeat(200) {
            currentCoroutineContext().ensureActive()
            delay(2000L)
            val statusReq = Request.Builder()
                .url(resolveUrl(baseUrl, statusUrl))
                .addHeader("Authorization", authHeader)
                .get()
                .build()
            renderHttp.newCall(statusReq).execute().use { stResp ->
                if (!stResp.isSuccessful) {
                    throw IllegalStateException("fal.ai status HTTP ${stResp.code}")
                }
                val stJson = JSONObject(stResp.body?.string().orEmpty())
                val status = stJson.optString("status").uppercase()
                if (status == "COMPLETED") {
                    val resultReq = Request.Builder()
                        .url(resolveUrl(baseUrl, responseUrl))
                        .addHeader("Authorization", authHeader)
                        .get()
                        .build()
                    renderHttp.newCall(resultReq).execute().use { resResp ->
                        val resBody = resResp.body?.string().orEmpty()
                        if (!resResp.isSuccessful) {
                            throw IllegalStateException("fal.ai result HTTP ${resResp.code}: $resBody")
                        }
                        val resJson = JSONObject(resBody)
                        val videoUrl = resJson.optJSONObject("video")?.optString("url")
                            ?.ifBlank { resJson.optString("url") }
                            .orEmpty()
                        if (videoUrl.isBlank()) {
                            throw IllegalStateException("fal.ai completed without video.url ($resBody)")
                        }
                        downloadFile(videoUrl, outputFile)
                        return
                    }
                } else if (status == "FAILED" || status == "ERROR") {
                    throw IllegalStateException(
                        stJson.optString("error", "fal.ai video generation failed")
                    )
                }
            }
        }
        throw IllegalStateException("Timed out waiting for fal.ai request $requestId")
    }

    private fun uploadImageToGradioSpace(baseUrl: String, imageFile: File): String {
        val prefixes = listOf("/gradio_api", "")
        for (prefix in prefixes) {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("files", imageFile.name, imageFile.asRequestBody(IMAGE_MEDIA_TYPE))
                .build()
            val req = Request.Builder().url("$baseUrl$prefix/upload").post(body).build()
            renderHttp.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    if (arr.length() > 0) return arr.getString(0)
                }
            }
        }
        throw IllegalStateException("Failed to upload reference image to Hugging Face Space")
    }

    private fun detectGradioApiPrefix(baseUrl: String): String {
        val req = Request.Builder().url("$baseUrl/gradio_api/info").get().build()
        return try {
            probeHttp.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) "/gradio_api" else ""
            }
        } catch (_: Exception) {
            "/gradio_api"
        }
    }

    private fun detectGradioEndpointName(baseUrl: String, apiPrefix: String, isI2v: Boolean): String {
        return try {
            val req = Request.Builder().url("$baseUrl$apiPrefix/info").get().build()
            probeHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return "predict"
                val named = JSONObject(resp.body?.string().orEmpty()).optJSONObject("named_endpoints")
                    ?: return "predict"
                val keys = buildList { named.keys().forEach { add(it.trimStart('/')) } }
                if (isI2v) {
                    keys.firstOrNull { it.contains("i2v", true) || it.contains("image", true) }
                        ?: keys.firstOrNull { it.contains("generate", true) }
                        ?: keys.firstOrNull()
                        ?: "predict"
                } else {
                    keys.firstOrNull { it.contains("t2v", true) || it.contains("generate", true) }
                        ?: keys.firstOrNull()
                        ?: "predict"
                }
            }
        } catch (_: Exception) {
            "predict"
        }
    }

    private fun extractGradioVideoUrl(baseUrl: String, jsonArrayText: String): String? {
        return try {
            val arr = JSONArray(jsonArrayText)
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                when (item) {
                    is JSONObject -> {
                        val direct = item.optString("url")
                        if (direct.isNotBlank()) return resolveUrl(baseUrl, direct)
                        val nestedVideo = item.optJSONObject("video")
                        if (nestedVideo != null) {
                            val nestedUrl = nestedVideo.optString("url")
                            if (nestedUrl.isNotBlank()) return resolveUrl(baseUrl, nestedUrl)
                            val nestedPath = nestedVideo.optString("path")
                            if (nestedPath.isNotBlank()) return "$baseUrl/gradio_api/file=$nestedPath"
                        }
                        val path = item.optString("path")
                        if (path.isNotBlank()) return "$baseUrl/gradio_api/file=$path"
                    }
                    is String -> {
                        if (item.startsWith("http://") || item.startsWith("https://")) return item
                        if (item.endsWith(".mp4", ignoreCase = true)) return "$baseUrl/gradio_api/file=$item"
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Dispatches server-side FFmpeg multi-clip + voiceover + BGM + subtitle assembly
     * when connected to a Self-Hosted Custom Worker with FFmpeg installed.
     */
    suspend fun assembleViaRemoteWorker(
        rawUrl: String,
        project: VideoProjectEntity,
        scenes: List<VideoSceneEntity>,
        srtContent: String,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        val baseUrl = rawUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Remote worker URL is blank."))
        }
        val readyScenes = scenes.sortedBy { it.sceneIndex }
            .filter { it.clipLocalPath.isNotBlank() && File(it.clipLocalPath).exists() }
        if (readyScenes.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No scene MP4 files exist on device to send to FFmpeg worker."))
        }

        try {
            val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
            val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("aspect_ratio", ratio.id)
                .addFormDataPart("width", ratio.width.toString())
                .addFormDataPart("height", ratio.height.toString())
                .addFormDataPart("music_volume", String.format("%.2f", project.musicVolume))
                .addFormDataPart("subtitles_enabled", project.subtitlesEnabled.toString())

            readyScenes.forEachIndexed { idx, scene ->
                val clipFile = File(scene.clipLocalPath)
                multipart.addFormDataPart(
                    "clips",
                    "scene_${String.format("%03d", idx + 1)}.mp4",
                    clipFile.asRequestBody(VIDEO_MEDIA_TYPE)
                )
            }
            if (project.voiceoverUri.isNotBlank() && File(project.voiceoverUri).exists()) {
                val vo = File(project.voiceoverUri)
                multipart.addFormDataPart("voiceover", vo.name, vo.asRequestBody(OCTET_MEDIA_TYPE))
            }
            if (project.musicUri.isNotBlank() && File(project.musicUri).exists()) {
                val bgm = File(project.musicUri)
                multipart.addFormDataPart("music", bgm.name, bgm.asRequestBody(OCTET_MEDIA_TYPE))
            }
            if (project.subtitlesEnabled && srtContent.isNotBlank()) {
                multipart.addFormDataPart(
                    "subtitles",
                    "subtitles.srt",
                    srtContent.toRequestBody("text/plain; charset=utf-8".toMediaType())
                )
            }

            val req = Request.Builder()
                .url("$baseUrl/assemble_ffmpeg")
                .post(multipart.build())
                .build()

            renderHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Remote FFmpeg HTTP ${resp.code}: ${resp.body?.string().orEmpty()}")
                }
                outputFile.parentFile?.mkdirs()
                if (outputFile.exists()) outputFile.delete()

                val ct = resp.header("Content-Type").orEmpty().lowercase()
                if (ct.contains("video/") || ct.contains("application/octet-stream")) {
                    resp.body?.byteStream()?.use { input ->
                        outputFile.outputStream().use { out -> input.copyTo(out) }
                    } ?: throw IllegalStateException("Empty remote FFmpeg response stream")
                } else {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val url = json.optString("output_url").ifBlank { json.optString("clip_url") }
                    if (url.isBlank()) throw IllegalStateException("Remote FFmpeg returned no output_url")
                    downloadFile(resolveUrl(baseUrl, url), outputFile)
                }
            }

            val validation = Mp4Validator.validateMp4File(outputFile)
            if (!validation.isValid) {
                outputFile.delete()
                Result.failure(IllegalStateException("Remote FFmpeg returned invalid MP4: ${validation.reason}"))
            } else {
                Result.success(outputFile)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Remote FFmpeg assembly failed", e)
            Result.failure(e)
        }
    }

    private fun buildComfyWorkflowJson(
        model: VideoBackendModel,
        prompt: String,
        width: Int,
        height: Int,
        lengthFrames: Int,
        seed: Long,
        uploadedImageName: String?
    ): JSONObject {
        val isLtx = model == VideoBackendModel.LTX_VIDEO_2B || model == VideoBackendModel.LTX_VIDEO_13B
        val clipName = if (isLtx) "t5xxl_fp8_e4m3fn.safetensors" else "umt5_xxl_fp8_e4m3fn_scaled.safetensors"
        val clipType = if (isLtx) "ltxv" else "wan"
        val vaeName = if (isLtx) "ltxv_vae.safetensors" else "wan_2.1_vae.safetensors"

        return JSONObject().apply {
            put("1", JSONObject().apply {
                put("class_type", "UNETLoader")
                put("inputs", JSONObject().apply {
                    put("unet_name", model.comfyModelKey)
                    put("weight_dtype", "fp8_e4m3fn")
                })
            })
            put("2", JSONObject().apply {
                put("class_type", "CLIPLoader")
                put("inputs", JSONObject().apply {
                    put("clip_name", clipName)
                    put("type", clipType)
                })
            })
            put("3", JSONObject().apply {
                put("class_type", "VAELoader")
                put("inputs", JSONObject().apply {
                    put("vae_name", vaeName)
                })
            })
            put("4", JSONObject().apply {
                put("class_type", "CLIPTextEncode")
                put("inputs", JSONObject().apply {
                    put("text", prompt)
                    put("clip", JSONArray().put("2").put(0))
                })
            })
            put("5", JSONObject().apply {
                put("class_type", "CLIPTextEncode")
                put("inputs", JSONObject().apply {
                    put("text", "blurry, distorted, low quality, watermark, text artifact")
                    put("clip", JSONArray().put("2").put(0))
                })
            })

            if (uploadedImageName != null) {
                put("10", JSONObject().apply {
                    put("class_type", "LoadImage")
                    put("inputs", JSONObject().apply {
                        put("image", uploadedImageName)
                    })
                })
                put("6", JSONObject().apply {
                    put("class_type", if (isLtx) "LTXVImgToVideo" else "WanImageToVideo")
                    put("inputs", JSONObject().apply {
                        put("positive", JSONArray().put("4").put(0))
                        put("negative", JSONArray().put("5").put(0))
                        put("vae", JSONArray().put("3").put(0))
                        put("start_image", JSONArray().put("10").put(0))
                        put("width", width)
                        put("height", height)
                        put("length", lengthFrames)
                        put("batch_size", 1)
                    })
                })
            } else {
                put("6", JSONObject().apply {
                    put("class_type", if (isLtx) "EmptyLTXVLatentVideo" else "EmptyHunyuanLatentVideo")
                    put("inputs", JSONObject().apply {
                        put("width", width)
                        put("height", height)
                        put("length", lengthFrames)
                        put("batch_size", 1)
                    })
                })
            }

            put("7", JSONObject().apply {
                put("class_type", "KSampler")
                put("inputs", JSONObject().apply {
                    put("seed", seed)
                    put("steps", if (isLtx) 20 else 28)
                    put("cfg", if (isLtx) 3.5 else 5.0)
                    put("sampler_name", "euler")
                    put("scheduler", "normal")
                    put("denoise", 1.0)
                    put("model", JSONArray().put("1").put(0))
                    put("positive", if (uploadedImageName != null) JSONArray().put("6").put(0) else JSONArray().put("4").put(0))
                    put("negative", if (uploadedImageName != null) JSONArray().put("6").put(1) else JSONArray().put("5").put(0))
                    put("latent_image", if (uploadedImageName != null) JSONArray().put("6").put(2) else JSONArray().put("6").put(0))
                })
            })
            put("8", JSONObject().apply {
                put("class_type", "VAEDecode")
                put("inputs", JSONObject().apply {
                    put("samples", JSONArray().put("7").put(0))
                    put("vae", JSONArray().put("3").put(0))
                })
            })
            put("9", JSONObject().apply {
                put("class_type", "VHS_VideoCombine")
                put("inputs", JSONObject().apply {
                    put("frame_rate", 24)
                    put("format", "video/h264-mp4")
                    put("images", JSONArray().put("8").put(0))
                })
            })
        }
    }

    private fun downloadFile(url: String, target: File) {
        val req = Request.Builder().url(url).get().build()
        renderHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Failed to download clip HTTP ${resp.code}")
            }
            resp.body?.byteStream()?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            } ?: throw IllegalStateException("Empty download stream")
        }
    }

    private fun resolveUrl(baseUrl: String, pathOrUrl: String): String {
        return if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            pathOrUrl
        } else {
            "$baseUrl/${pathOrUrl.trimStart('/')}"
        }
    }

    companion object {
        fun buildFreeWorkerServerScript(): String = """
            # Free Self-Hosted GPU Worker for Wan 2.2 + LTX-Video + FFmpeg
            # Run on Colab Free T4/L4 or Local NVIDIA GPU (12GB+ VRAM):
            # pip install fastapi uvicorn torch diffusers transformers accelerate imageio-ffmpeg
            import base64, io, os, shutil, subprocess, tempfile, uuid
            from fastapi import FastAPI, File, Form, UploadFile
            from fastapi.responses import FileResponse, JSONResponse
            from pydantic import BaseModel
            from PIL import Image
            import torch
            from diffusers import WanPipeline, WanImageToVideoPipeline, LTXPipeline, LTXImageToVideoPipeline
            from diffusers.utils import export_to_video

            app = FastAPI()
            PIPELINES = {}

            class ClipRequest(BaseModel):
                model: str = "wan_2_2_5b"
                mode: str = "t2v"
                prompt: str
                width: int = 1280
                height: int = 720
                duration_sec: int = 5
                fps: int = 24
                seed: int = 42
                image_base64: str | None = None

            def load_pipe(model_id: str, mode: str):
                key = f"{model_id}_{mode}"
                if key in PIPELINES:
                    return PIPELINES[key]
                is_ltx = model_id.startswith("ltx")
                if is_ltx:
                    repo = "Lightricks/LTX-Video-0.9.5" if "2b" in model_id else "Lightricks/LTX-Video"
                    cls = LTXImageToVideoPipeline if mode == "i2v" else LTXPipeline
                else:
                    repo = "Wan-AI/Wan2.2-TI2V-5B-Diffusers" if "5b" in model_id else "Wan-AI/Wan2.2-T2V-A14B-Diffusers"
                    cls = WanImageToVideoPipeline if mode == "i2v" else WanPipeline
                pipe = cls.from_pretrained(repo, torch_dtype=torch.bfloat16)
                pipe.enable_model_cpu_offload()
                PIPELINES[key] = pipe
                return pipe

            @app.get("/health")
            def health():
                has_gpu = torch.cuda.is_available()
                name = torch.cuda.get_device_name(0) if has_gpu else "CPU Only"
                total = torch.cuda.get_device_properties(0).total_memory / 1e9 if has_gpu else 0.0
                free = torch.cuda.mem_get_info(0)[0] / 1e9 if has_gpu else 0.0
                return {
                    "gpu_available": has_gpu,
                    "gpu_name": name,
                    "vram_total_gb": round(total, 2),
                    "vram_free_gb": round(free, 2),
                    "ffmpeg_available": shutil.which("ffmpeg") is not None,
                    "loaded_model": ", ".join(PIPELINES.keys()) or "Lazy-load on first clip",
                    "queue_depth": 0,
                    "estimated_wait_sec": 0,
                }

            @app.post("/generate_clip")
            def generate_clip(req: ClipRequest):
                if not torch.cuda.is_available():
                    return JSONResponse(status_code=503, content={"error": "No CUDA GPU available"})
                pipe = load_pipe(req.model, req.mode)
                num_frames = max(49, min(req.duration_sec, 10) * 16 + 1)
                gen = torch.Generator("cuda").manual_seed(req.seed)
                kwargs = {
                    "prompt": req.prompt,
                    "width": req.width,
                    "height": req.height,
                    "num_frames": num_frames,
                    "generator": gen,
                }
                if req.mode == "i2v" and req.image_base64:
                    img = Image.open(io.BytesIO(base64.b64decode(req.image_base64))).convert("RGB")
                    kwargs["image"] = img
                frames = pipe(**kwargs).frames[0]
                out_path = os.path.join(tempfile.gettempdir(), f"clip_{uuid.uuid4().hex}.mp4")
                export_to_video(frames, out_path, fps=req.fps)
                return FileResponse(out_path, media_type="video/mp4", filename="scene.mp4")

            @app.post("/assemble_ffmpeg")
            async def assemble_ffmpeg(
                width: int = Form(1280),
                height: int = Form(720),
                music_volume: str = Form("0.22"),
                subtitles_enabled: str = Form("true"),
                clips: list[UploadFile] = File(...),
                voiceover: UploadFile | None = File(None),
                music: UploadFile | None = File(None),
                subtitles: UploadFile | None = File(None),
            ):
                work = tempfile.mkdtemp(prefix="ai_studio_ffmpeg_")
                concat_txt = os.path.join(work, "concat.txt")
                with open(concat_txt, "w") as cf:
                    for i, c in enumerate(clips):
                        p = os.path.join(work, f"clip_{i:03d}.mp4")
                        with open(p, "wb") as f: f.write(await c.read())
                        cf.write(f"file '{p}'\n")
                out_mp4 = os.path.join(work, "final_output.mp4")
                vf = f"scale={width}:{height}:force_original_aspect_ratio=increase,crop={width}:{height},fps=24"
                cmd = ["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", concat_txt]
                if subtitles_enabled == "true" and subtitles:
                    srt_p = os.path.join(work, "subtitles.srt")
                    with open(srt_p, "wb") as f: f.write(await subtitles.read())
                    vf += f",subtitles={srt_p}"
                cmd += ["-vf", vf, "-c:v", "libx264", "-preset", "medium", "-crf", "19", "-pix_fmt", "yuv420p", out_mp4]
                subprocess.run(cmd, check=True)
                return FileResponse(out_mp4, media_type="video/mp4", filename="final_render.mp4")
            # Launch: uvicorn worker_server:app --host 0.0.0.0 --port 8000
        """.trimIndent()
    }
}
