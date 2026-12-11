package com.example.niftyvid

import android.util.Log
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.diagnostics.ApiLogLevel
import com.example.video.Mp4Validator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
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
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

private const val TAG = "NiftyVidClient"
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

class NiftyVidClient {

    private val probeHttp = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val streamHttp = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .build()

    fun composeMotionPrompt(
        motionPrompt: String,
        cameraMotion: NiftyVidCameraMotion
    ): String {
        val cleanPrompt = motionPrompt.trim().trimEnd('.')
        val directive = cameraMotion.promptDirective.trim()
        return when {
            cleanPrompt.isBlank() && directive.isBlank() -> "subtle natural cinematic motion"
            cleanPrompt.isBlank() -> directive
            directive.isBlank() -> cleanPrompt
            else -> "$cleanPrompt, $directive"
        }
    }

    suspend fun probeBackend(
        rawUrl: String,
        mode: NiftyVidBackendMode,
        originHeader: String = "",
        hfToken: String = ""
    ): NiftyVidProbeResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val baseUrl = rawUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            val res = NiftyVidProbeResult(
                isConnected = false,
                gpuReady = false,
                endpointSummary = "No endpoint URL set",
                detail = "Enter a deployed NiftyVid Cloudflare Worker URL (*.workers.dev) or Wan 2.2 Hugging Face Space URL (*.hf.space).",
                latencyMs = 0L,
                checkedAt = System.currentTimeMillis()
            )
            ApiDiagnosticsTracker.record(ApiBackendId.NIFTYVID, "Test Connection", ApiLogLevel.ERROR, res.detail)
            return@withContext res
        }

        try {
            val result = when (mode) {
                NiftyVidBackendMode.CLOUDFLARE_WORKER -> probeCloudflareWorker(baseUrl, originHeader, startMs)
                NiftyVidBackendMode.HF_SPACE_DIRECT -> probeDirectHfSpace(baseUrl, hfToken, startMs)
            }
            ApiDiagnosticsTracker.record(
                ApiBackendId.NIFTYVID,
                "Test Connection (${mode.label})",
                if (result.isConnected) ApiLogLevel.SUCCESS else ApiLogLevel.ERROR,
                "${result.endpointSummary} • ${result.detail}",
                result.latencyMs
            )
            result
        } catch (e: Exception) {
            val elapsed = System.currentTimeMillis() - startMs
            val msg = "Connection failed for $baseUrl: ${e.localizedMessage ?: "Network error"}"
            ApiDiagnosticsTracker.record(ApiBackendId.NIFTYVID, "Test Connection (${mode.label})", ApiLogLevel.ERROR, msg, elapsed)
            NiftyVidProbeResult(
                isConnected = false,
                gpuReady = false,
                endpointSummary = "Server unreachable",
                detail = msg,
                latencyMs = elapsed,
                checkedAt = System.currentTimeMillis()
            )
        }
    }

    private fun probeCloudflareWorker(baseUrl: String, originHeader: String, startMs: Long): NiftyVidProbeResult {
        val optionsReqBuilder = Request.Builder().url("$baseUrl/generate").method("OPTIONS", null)
        if (originHeader.isNotBlank()) {
            optionsReqBuilder.addHeader("Origin", originHeader.trim())
        }
        probeHttp.newCall(optionsReqBuilder.build()).execute().use { optResp ->
            val elapsed = System.currentTimeMillis() - startMs
            val allowOrigin = optResp.header("Access-Control-Allow-Origin").orEmpty()
            return when {
                optResp.code in 200..299 || optResp.code == 204 -> NiftyVidProbeResult(
                    isConnected = true,
                    gpuReady = true,
                    endpointSummary = "Cloudflare Worker Ready (HTTP ${optResp.code})",
                    detail = if (allowOrigin.isNotBlank()) {
                        "Proxy responded to OPTIONS /generate (CORS Allow-Origin: $allowOrigin). Ready to stream Wan 2.2 I2V jobs."
                    } else {
                        "Cloudflare Worker /generate endpoint reachable ($elapsed ms)."
                    },
                    latencyMs = elapsed,
                    checkedAt = System.currentTimeMillis()
                )
                optResp.code == 403 -> NiftyVidProbeResult(
                    isConnected = false,
                    gpuReady = false,
                    endpointSummary = "Worker Rejected Origin (HTTP 403)",
                    detail = "Cloudflare Worker blocked Origin '$originHeader'. Match the Origin Header field to ALLOWED_ORIGINS on your worker or set ALLOWED_ORIGINS = \"*\".",
                    latencyMs = elapsed,
                    checkedAt = System.currentTimeMillis()
                )
                else -> probeWorkerRootFallback(baseUrl, startMs)
            }
        }
    }

    private fun probeWorkerRootFallback(baseUrl: String, startMs: Long): NiftyVidProbeResult {
        val req = Request.Builder().url(baseUrl).get().build()
        probeHttp.newCall(req).execute().use { resp ->
            val elapsed = System.currentTimeMillis() - startMs
            return if (resp.isSuccessful) {
                NiftyVidProbeResult(
                    isConnected = true,
                    gpuReady = true,
                    endpointSummary = "Worker Reachable (HTTP ${resp.code})",
                    detail = "Cloudflare Worker endpoint responded in ${elapsed}ms. POST /generate will be used for Wan 2.2 SSE streaming.",
                    latencyMs = elapsed,
                    checkedAt = System.currentTimeMillis()
                )
            } else {
                NiftyVidProbeResult(
                    isConnected = false,
                    gpuReady = false,
                    endpointSummary = "Worker HTTP ${resp.code}",
                    detail = "Expected 2xx/204 from Cloudflare Worker ($baseUrl), got HTTP ${resp.code}. Verify deployment via wrangler deploy.",
                    latencyMs = elapsed,
                    checkedAt = System.currentTimeMillis()
                )
            }
        }
    }

    private fun probeDirectHfSpace(baseUrl: String, hfToken: String, startMs: Long): NiftyVidProbeResult {
        val infoUrls = listOf("$baseUrl/gradio_api/info", "$baseUrl/info")
        var lastCode = 0
        var infoJson: JSONObject? = null
        for (url in infoUrls) {
            val reqB = Request.Builder().url(url).get()
            if (hfToken.isNotBlank()) {
                reqB.addHeader("Authorization", "Bearer ${hfToken.trim()}")
            }
            probeHttp.newCall(reqB.build()).execute().use { resp ->
                if (lastCode == 0 || resp.code != 404) lastCode = resp.code
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    if (body.trimStart().startsWith("{")) {
                        infoJson = JSONObject(body)
                    }
                }
            }
            if (infoJson != null || lastCode == 503 || lastCode == 429) break
        }
        val elapsed = System.currentTimeMillis() - startMs
        val parsed = infoJson ?: return NiftyVidProbeResult(
            isConnected = false,
            gpuReady = false,
            endpointSummary = if (lastCode > 0) "HF Space HTTP $lastCode" else "HF Space Unreachable",
            detail = when (lastCode) {
                503 -> "Hugging Face Space is sleeping or rebuilding (HTTP 503). Open it in a browser to wake ZeroGPU, then retry."
                429 -> "Hugging Face ZeroGPU free quota limit reached (HTTP 429). Wait or enter a free HF Read Token."
                else -> "Gradio /gradio_api/info returned HTTP $lastCode. Verify *.hf.space URL."
            },
            latencyMs = elapsed,
            checkedAt = System.currentTimeMillis()
        )

        val named = parsed.optJSONObject("named_endpoints")
        val endpointList = buildList { named?.keys()?.forEach { add(it) } }
        return NiftyVidProbeResult(
            isConnected = true,
            gpuReady = true,
            endpointSummary = "Wan 2.2 Space Connected ($elapsed ms)",
            detail = if (endpointList.isNotEmpty()) {
                "Gradio endpoints ready: ${endpointList.take(4).joinToString(", ")}. Max 4.5s clips fit ZeroGPU limits."
            } else {
                "Gradio Space API connected and ready for Image-to-Video inference."
            },
            latencyMs = elapsed,
            checkedAt = System.currentTimeMillis()
        )
    }

    suspend fun generateVideo(
        rawUrl: String,
        mode: NiftyVidBackendMode,
        imageFile: File,
        motionPrompt: String,
        cameraMotion: NiftyVidCameraMotion,
        durationSec: Float,
        steps: Int,
        seed: Long,
        originHeader: String = "",
        hfToken: String = "",
        outputFile: File,
        onProgress: (NiftyVidProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val baseUrl = rawUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Enter a Cloudflare Worker URL or Wan 2.2 Hugging Face Space URL first.")
            )
        }
        if (!imageFile.exists() || imageFile.length() == 0L) {
            return@withContext Result.failure(
                IllegalStateException("Upload or select a source image (PNG, JPG, WEBP) before generating.")
            )
        }

        val clampedDuration = durationSec.coerceIn(1.5f, 4.5f)
        val clampedSteps = steps.coerceIn(4, 16)
        val finalPrompt = composeMotionPrompt(motionPrompt, cameraMotion)
        val startMs = System.currentTimeMillis()

        try {
            outputFile.parentFile?.mkdirs()
            if (outputFile.exists()) outputFile.delete()

            when (mode) {
                NiftyVidBackendMode.CLOUDFLARE_WORKER -> generateViaCloudflareWorker(
                    baseUrl = baseUrl,
                    imageFile = imageFile,
                    prompt = finalPrompt,
                    durationSec = clampedDuration,
                    steps = clampedSteps,
                    originHeader = originHeader,
                    outputFile = outputFile,
                    startMs = startMs,
                    onProgress = onProgress
                )
                NiftyVidBackendMode.HF_SPACE_DIRECT -> generateViaDirectHfSpace(
                    baseUrl = baseUrl,
                    imageFile = imageFile,
                    prompt = finalPrompt,
                    durationSec = clampedDuration,
                    steps = clampedSteps,
                    seed = seed,
                    hfToken = hfToken,
                    outputFile = outputFile,
                    startMs = startMs,
                    onProgress = onProgress
                )
            }

            onProgress(
                NiftyVidProgress(
                    stageTitle = "Verifying MP4 container...",
                    detail = "Checking video stream & ISO BMFF atoms...",
                    progressFraction = 0.96f,
                    elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                )
            )

            val validation = Mp4Validator.validateMp4File(outputFile)
            val elapsed = System.currentTimeMillis() - startMs
            if (!validation.isValid) {
                outputFile.delete()
                val err = "Returned file failed real MP4 verification: ${validation.reason}"
                ApiDiagnosticsTracker.record(ApiBackendId.NIFTYVID, "Generate (${mode.label})", ApiLogLevel.ERROR, err, elapsed)
                Result.failure(IllegalStateException(err))
            } else {
                ApiDiagnosticsTracker.record(
                    ApiBackendId.NIFTYVID,
                    "Generate ${String.format(Locale.US, "%.1f", clampedDuration)}s MP4 (${cameraMotion.label})",
                    ApiLogLevel.SUCCESS,
                    "Verified MP4 (${outputFile.length() / 1024} KB, ${clampedSteps} steps).",
                    elapsed
                )
                Result.success(outputFile)
            }
        } catch (e: Exception) {
            Log.e(TAG, "NiftyVid generation failed", e)
            val elapsed = System.currentTimeMillis() - startMs
            val msg = e.localizedMessage ?: "NiftyVid generation failed"
            ApiDiagnosticsTracker.record(ApiBackendId.NIFTYVID, "Generate (${mode.label})", ApiLogLevel.ERROR, msg, elapsed)
            Result.failure(e)
        }
    }

    private suspend fun generateViaCloudflareWorker(
        baseUrl: String,
        imageFile: File,
        prompt: String,
        durationSec: Float,
        steps: Int,
        originHeader: String,
        outputFile: File,
        startMs: Long,
        onProgress: (NiftyVidProgress) -> Unit
    ) {
        onProgress(
            NiftyVidProgress(
                stageTitle = "Uploading image to Cloudflare Worker...",
                detail = "POST $baseUrl/generate (${String.format(Locale.US, "%.1f", durationSec)}s, $steps steps)",
                progressFraction = 0.12f,
                elapsedSec = 0
            )
        )

        val imgMedia = when (imageFile.extension.lowercase()) {
            "png" -> "image/png".toMediaType()
            "webp" -> "image/webp".toMediaType()
            else -> "image/jpeg".toMediaType()
        }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("image", imageFile.name, imageFile.asRequestBody(imgMedia))
            .addFormDataPart("prompt", prompt)
            .addFormDataPart("duration", String.format(Locale.US, "%.1f", durationSec))
            .addFormDataPart("steps", steps.toString())
            .build()

        val reqB = Request.Builder()
            .url("$baseUrl/generate")
            .post(body)
        if (originHeader.isNotBlank()) {
            reqB.addHeader("Origin", originHeader.trim())
        }

        streamHttp.newCall(reqB.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                if (resp.code == 403) {
                    throw IllegalStateException("Worker HTTP 403: Origin rejected by ALLOWED_ORIGINS. Match Origin Header or update worker config. $errBody")
                }
                if (resp.code == 429) {
                    throw IllegalStateException("Upstream ZeroGPU quota reached (HTTP 429). Wait a few minutes or attach a Hugging Face Read Token on your worker.")
                }
                throw IllegalStateException("Worker HTTP ${resp.code}: $errBody")
            }

            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("video/") || contentType.contains("application/octet-stream")) {
                resp.body?.byteStream()?.use { input ->
                    outputFile.outputStream().use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("Worker returned empty binary stream")
                return
            }

            if (contentType.contains("application/json")) {
                val jsonText = resp.body?.string().orEmpty()
                val videoUrl = extractVideoUrlFromAnyPayload(baseUrl, jsonText)
                    ?: throw IllegalStateException("Worker JSON missing video url: $jsonText")
                downloadFile(videoUrl, outputFile, "")
                return
            }

            val reader = resp.body?.charStream()?.buffered()
                ?: throw IllegalStateException("Empty Cloudflare Worker SSE response stream")

            val videoUrl = readGradioSseStream(
                reader = reader,
                baseUrl = baseUrl,
                startMs = startMs,
                onProgress = onProgress
            )
            onProgress(
                NiftyVidProgress(
                    stageTitle = "Downloading MP4 clip...",
                    detail = "Fetching generated Wan 2.2 video file...",
                    progressFraction = 0.88f,
                    elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                )
            )
            downloadFile(videoUrl, outputFile, "")
        }
    }

    private suspend fun generateViaDirectHfSpace(
        baseUrl: String,
        imageFile: File,
        prompt: String,
        durationSec: Float,
        steps: Int,
        seed: Long,
        hfToken: String,
        outputFile: File,
        startMs: Long,
        onProgress: (NiftyVidProgress) -> Unit
    ) {
        onProgress(
            NiftyVidProgress(
                stageTitle = "Uploading source image to Wan 2.2 Space...",
                detail = "Uploading frame via /gradio_api/upload",
                progressFraction = 0.14f,
                elapsedSec = 0
            )
        )

        val apiPrefix = detectGradioApiPrefix(baseUrl, hfToken)
        val uploadedPath = uploadImageToGradio(baseUrl, apiPrefix, imageFile, hfToken)

        onProgress(
            NiftyVidProgress(
                stageTitle = "Queuing Wan 2.2 I2V on ZeroGPU...",
                detail = "Submitting motion prompt & parameters ($steps steps, ${String.format(Locale.US, "%.1f", durationSec)}s)",
                progressFraction = 0.25f,
                elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
            )
        )

        val endpointMeta = inspectGradioI2vEndpoint(baseUrl, apiPrefix, hfToken)
        val dataArray = buildGradioPayloadArray(
            paramNames = endpointMeta.second,
            uploadedPath = uploadedPath,
            prompt = prompt,
            durationSec = durationSec,
            steps = steps,
            seed = seed
        )

        val callUrl = "$baseUrl$apiPrefix/call/${endpointMeta.first}"
        val reqB = Request.Builder()
            .url(callUrl)
            .post(JSONObject().put("data", dataArray).toString().toRequestBody(JSON_MEDIA_TYPE))
        if (hfToken.isNotBlank()) {
            reqB.addHeader("Authorization", "Bearer ${hfToken.trim()}")
        }

        val eventId = streamHttp.newCall(reqB.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                if (resp.code == 429) {
                    throw IllegalStateException("Free ZeroGPU quota exceeded (HTTP 429). Wait a few minutes or enter a free Hugging Face Read Token.")
                }
                if (resp.code == 503) {
                    throw IllegalStateException("Hugging Face Space is sleeping (HTTP 503). Open it in a browser to wake it up.")
                }
                throw IllegalStateException("HF Space call HTTP ${resp.code}: $raw")
            }
            JSONObject(raw).optString("event_id")
                .ifBlank { throw IllegalStateException("Gradio Space did not return an event_id ($raw)") }
        }

        val streamReqB = Request.Builder().url("$callUrl/$eventId").get()
        if (hfToken.isNotBlank()) {
            streamReqB.addHeader("Authorization", "Bearer ${hfToken.trim()}")
        }

        streamHttp.newCall(streamReqB.build()).execute().use { sseResp ->
            if (!sseResp.isSuccessful) {
                throw IllegalStateException("HF Space SSE stream HTTP ${sseResp.code}")
            }
            val reader = sseResp.body?.charStream()?.buffered()
                ?: throw IllegalStateException("Empty Gradio SSE stream")

            val videoUrl = readGradioSseStream(
                reader = reader,
                baseUrl = baseUrl,
                startMs = startMs,
                onProgress = onProgress
            )
            onProgress(
                NiftyVidProgress(
                    stageTitle = "Downloading MP4 clip...",
                    detail = "Fetching generated Wan 2.2 video file...",
                    progressFraction = 0.88f,
                    elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                )
            )
            downloadFile(videoUrl, outputFile, hfToken)
        }
    }

    /**
     * Parses Gradio / NiftyVid Worker Server-Sent Events (split by blank lines, mirroring studio.ts).
     */
    private suspend fun readGradioSseStream(
        reader: java.io.BufferedReader,
        baseUrl: String,
        startMs: Long,
        onProgress: (NiftyVidProgress) -> Unit
    ): String {
        var currentEvent = ""
        val dataBuffer = StringBuilder()
        var stepTick = 0

        suspend fun handleBlock(): String? {
            val payload = dataBuffer.toString().trim()
            val ev = currentEvent.trim().lowercase()
            currentEvent = ""
            dataBuffer.setLength(0)

            if (ev.isEmpty() && payload.isEmpty()) return null
            val elapsed = ((System.currentTimeMillis() - startMs) / 1000L).toInt()

            when (ev) {
                "error" -> {
                    val errDetail = payload.ifBlank { "Upstream inference returned an error event." }
                    throw IllegalStateException("Inference error: $errDetail")
                }
                "heartbeat", "generating", "process_generating", "estimation" -> {
                    stepTick++
                    val pct = (0.30f + (stepTick.coerceAtMost(20) / 25f) * 0.52f).coerceAtMost(0.82f)
                    val msg = parseProgressText(payload)
                    onProgress(
                        NiftyVidProgress(
                            stageTitle = "Generating Wan 2.2 Video (SSE)...",
                            detail = msg.ifBlank { "ZeroGPU diffusion running ($elapsed s)..." },
                            progressFraction = pct,
                            elapsedSec = elapsed
                        )
                    )
                }
                "complete", "process_completed" -> {
                    return extractVideoUrlFromAnyPayload(baseUrl, payload)
                        ?: throw IllegalStateException("Completed SSE event returned no video URL ($payload)")
                }
                else -> {
                    if (payload.isNotBlank() && payload.contains("\"url\"", ignoreCase = true)) {
                        val candidate = extractVideoUrlFromAnyPayload(baseUrl, payload)
                        if (candidate != null) return candidate
                    }
                }
            }
            return null
        }

        while (true) {
            currentCoroutineContext().ensureActive()
            val line = reader.readLine()
            if (line == null) {
                val trailingUrl = handleBlock()
                if (trailingUrl != null) return trailingUrl
                break
            }
            if (line.isBlank()) {
                val doneUrl = handleBlock()
                if (doneUrl != null) return doneUrl
                continue
            }
            if (line.startsWith("event:")) {
                currentEvent = line.removePrefix("event:").trim()
            } else if (line.startsWith("data:")) {
                if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                dataBuffer.append(line.removePrefix("data:").trim())
            }
        }
        throw IllegalStateException("SSE stream ended before completion event was received.")
    }

    private fun parseProgressText(payload: String): String {
        if (payload.isBlank() || payload == "null") return ""
        return try {
            if (payload.startsWith("{")) {
                val o = JSONObject(payload)
                val msg = o.optString("msg").ifBlank { o.optString("message") }
                val rank = o.optInt("rank", -1)
                val eta = o.optDouble("rank_eta", -1.0)
                when {
                    rank >= 0 && eta > 0 -> "ZeroGPU queue position #${rank + 1} (~${eta.roundToInt()}s est.)"
                    msg.isNotBlank() -> msg
                    else -> ""
                }
            } else {
                payload.take(120)
            }
        } catch (_: Exception) {
            payload.take(120)
        }
    }

    private fun extractVideoUrlFromAnyPayload(baseUrl: String, raw: String): String? {
        val text = raw.trim()
        if (text.isBlank()) return null
        return try {
            when {
                text.startsWith("[") -> {
                    val arr = JSONArray(text)
                    for (i in 0 until arr.length()) {
                        val found = extractFromJsonValue(baseUrl, arr.opt(i))
                        if (found != null) return found
                    }
                    null
                }
                text.startsWith("{") -> extractFromJsonValue(baseUrl, JSONObject(text))
                text.startsWith("http://") || text.startsWith("https://") -> text
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractFromJsonValue(baseUrl: String, value: Any?): String? {
        return when (value) {
            is JSONObject -> {
                val directUrl = value.optString("url")
                if (directUrl.isNotBlank()) return resolveUrl(baseUrl, directUrl)

                val nestedVideo = value.opt("video")
                if (nestedVideo != null) {
                    val fromVideo = extractFromJsonValue(baseUrl, nestedVideo)
                    if (fromVideo != null) return fromVideo
                }

                val nestedData = value.opt("data")
                if (nestedData != null) {
                    val fromData = extractFromJsonValue(baseUrl, nestedData)
                    if (fromData != null) return fromData
                }

                val nestedOutput = value.optJSONObject("output")?.opt("data")
                if (nestedOutput != null) {
                    val fromOut = extractFromJsonValue(baseUrl, nestedOutput)
                    if (fromOut != null) return fromOut
                }

                val path = value.optString("path")
                if (path.isNotBlank()) return "$baseUrl/gradio_api/file=$path"
                null
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    val found = extractFromJsonValue(baseUrl, value.opt(i))
                    if (found != null) return found
                }
                null
            }
            is String -> {
                if (value.startsWith("http://") || value.startsWith("https://")) value
                else if (value.endsWith(".mp4", ignoreCase = true)) "$baseUrl/gradio_api/file=$value"
                else null
            }
            else -> null
        }
    }

    private fun uploadImageToGradio(
        baseUrl: String,
        apiPrefix: String,
        imageFile: File,
        hfToken: String
    ): String {
        val media = when (imageFile.extension.lowercase()) {
            "png" -> "image/png".toMediaType()
            "webp" -> "image/webp".toMediaType()
            else -> "image/jpeg".toMediaType()
        }
        val prefixes = listOf(apiPrefix, if (apiPrefix.isEmpty()) "/gradio_api" else "").distinct()
        var lastError = ""
        for (prefix in prefixes) {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("files", imageFile.name, imageFile.asRequestBody(media))
                .build()
            val reqB = Request.Builder().url("$baseUrl$prefix/upload").post(body)
            if (hfToken.isNotBlank()) {
                reqB.addHeader("Authorization", "Bearer ${hfToken.trim()}")
            }
            streamHttp.newCall(reqB.build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    if (arr.length() > 0) return arr.getString(0)
                } else {
                    lastError = "HTTP ${resp.code}"
                }
            }
        }
        throw IllegalStateException("Failed to upload image to Gradio Space ($lastError)")
    }

    private fun detectGradioApiPrefix(baseUrl: String, hfToken: String): String {
        val reqB = Request.Builder().url("$baseUrl/gradio_api/info").get()
        if (hfToken.isNotBlank()) reqB.addHeader("Authorization", "Bearer ${hfToken.trim()}")
        return try {
            probeHttp.newCall(reqB.build()).execute().use { resp ->
                if (resp.isSuccessful) "/gradio_api" else ""
            }
        } catch (_: Exception) {
            "/gradio_api"
        }
    }

    private fun inspectGradioI2vEndpoint(
        baseUrl: String,
        apiPrefix: String,
        hfToken: String
    ): Pair<String, List<String>> {
        val reqB = Request.Builder().url("$baseUrl$apiPrefix/info").get()
        if (hfToken.isNotBlank()) reqB.addHeader("Authorization", "Bearer ${hfToken.trim()}")
        return try {
            probeHttp.newCall(reqB.build()).execute().use { resp ->
                if (!resp.isSuccessful) return "generate_video" to emptyList()
                val named = JSONObject(resp.body?.string().orEmpty()).optJSONObject("named_endpoints")
                    ?: return "generate_video" to emptyList()
                val keys = buildList { named.keys().forEach { add(it) } }
                val bestKey = keys.firstOrNull { it.contains("generate", true) || it.contains("i2v", true) }
                    ?: keys.firstOrNull { it.contains("predict", true) }
                    ?: keys.firstOrNull()
                    ?: "/generate_video"
                val paramsArr = named.optJSONObject(bestKey)?.optJSONArray("parameters")
                val paramNames = buildList {
                    if (paramsArr != null) {
                        for (i in 0 until paramsArr.length()) {
                            val p = paramsArr.optJSONObject(i)
                            add(p?.optString("parameter_name").orEmpty().ifBlank { p?.optString("label").orEmpty() })
                        }
                    }
                }
                bestKey.trimStart('/') to paramNames
            }
        } catch (_: Exception) {
            "generate_video" to emptyList()
        }
    }

    private fun buildGradioPayloadArray(
        paramNames: List<String>,
        uploadedPath: String,
        prompt: String,
        durationSec: Float,
        steps: Int,
        seed: Long
    ): JSONArray {
        val fileObj = JSONObject().apply {
            put("path", uploadedPath)
            put("meta", JSONObject().put("_type", "gradio.FileData"))
        }
        if (paramNames.isEmpty()) {
            return JSONArray().apply {
                put(fileObj)
                put(prompt)
                put(steps)
                put(durationSec.toDouble())
                put(1.0) // guidance_scale
                put(seed)
                put(true) // randomize_seed
            }
        }

        return JSONArray().apply {
            paramNames.forEach { rawName ->
                val name = rawName.lowercase()
                when {
                    "image" in name || "img" in name -> put(fileObj)
                    "negative" in name -> put("low quality, blurry, jittery, distorted anatomy, watermark")
                    "prompt" in name -> put(prompt)
                    "step" in name -> put(steps)
                    "duration" in name || "second" in name -> put(durationSec.toDouble())
                    "guidance" in name || "cfg" in name -> put(1.0)
                    "seed" in name && "random" !in name -> put(seed)
                    "random" in name -> put(false)
                    else -> put(JSONObject.NULL)
                }
            }
        }
    }

    private fun downloadFile(url: String, target: File, hfToken: String) {
        val reqB = Request.Builder().url(url).get()
        if (hfToken.isNotBlank() && url.contains("hf.space", ignoreCase = true)) {
            reqB.addHeader("Authorization", "Bearer ${hfToken.trim()}")
        }
        streamHttp.newCall(reqB.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Failed to download MP4 HTTP ${resp.code}")
            }
            resp.body?.byteStream()?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            } ?: throw IllegalStateException("Empty MP4 download stream")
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
        /**
         * Reference Cloudflare Worker (TypeScript) matching IgorCSIS/nifty-vid's worker/src/index.ts architecture:
         * Proxies multipart FormData -> HF_SPACE_BASE (/gradio_api/upload + /gradio_api/call/...) and pipes SSE back.
         */
        fun buildCloudflareWorkerSource(): String = """
            // NiftyVid Cloudflare Worker Proxy (MIT License — IgorCSIS/nifty-vid pattern)
            // Deploy free on Cloudflare Workers:
            //   1. cd worker && pnpm wrangler login
            //   2. pnpm wrangler deploy
            export interface Env {
              HF_SPACE_BASE: string;   // e.g. https://zerogpu-aoti-wan2-2-fp8da-aoti-faster.hf.space
              ALLOWED_ORIGINS: string; // e.g. * or https://your-domain.github.io
              HF_TOKEN?: string;       // Optional free Hugging Face read token via wrangler secret put HF_TOKEN
            }

            export default {
              async fetch(request: Request, env: Env): Promise<Response> {
                const origin = request.headers.get("Origin") || "*";
                const allowed = (env.ALLOWED_ORIGINS || "*").split(",").map((s) => s.trim());
                const corsOrigin = allowed.includes("*") || allowed.includes(origin) ? origin : allowed[0];
                const corsHeaders = {
                  "Access-Control-Allow-Origin": corsOrigin,
                  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
                  "Access-Control-Allow-Headers": "Content-Type, Authorization, Origin",
                };

                if (request.method === "OPTIONS") {
                  return new Response(null, { status: 204, headers: corsHeaders });
                }

                const url = new URL(request.url);
                if (request.method === "GET" && url.pathname === "/") {
                  return Response.json({ ok: true, upstream: env.HF_SPACE_BASE }, { headers: corsHeaders });
                }

                if (request.method !== "POST" || url.pathname !== "/generate") {
                  return new Response("Not Found", { status: 404, headers: corsHeaders });
                }

                if (!allowed.includes("*") && request.headers.get("Origin") && !allowed.includes(origin)) {
                  return new Response("Forbidden origin", { status: 403, headers: corsHeaders });
                }

                const form = await request.formData();
                const image = form.get("image");
                const prompt = String(form.get("prompt") || "subtle cinematic motion").trim();
                const duration = Math.min(4.5, Math.max(1.5, Number(form.get("duration") || 3.5)));
                const steps = Math.min(16, Math.max(4, Number(form.get("steps") || 6)));

                if (!(image instanceof File)) {
                  return new Response("Missing image file", { status: 400, headers: corsHeaders });
                }

                const spaceBase = env.HF_SPACE_BASE.replace(/\/+$/, "");
                const authHeaders: Record<string, string> = env.HF_TOKEN
                  ? { Authorization: `Bearer ${'$'}{env.HF_TOKEN}` }
                  : {};

                // 1. Upload frame to upstream Gradio Space
                const uploadForm = new FormData();
                uploadForm.append("files", image, image.name || "frame.jpg");
                const uploadResp = await fetch(`${'$'}{spaceBase}/gradio_api/upload`, {
                  method: "POST",
                  headers: authHeaders,
                  body: uploadForm,
                });
                if (!uploadResp.ok) {
                  return new Response(await uploadResp.text(), { status: uploadResp.status, headers: corsHeaders });
                }
                const uploaded = (await uploadResp.json()) as string[];

                // 2. Start Wan 2.2 Gradio inference job
                const callResp = await fetch(`${'$'}{spaceBase}/gradio_api/call/generate_video`, {
                  method: "POST",
                  headers: { "Content-Type": "application/json", ...authHeaders },
                  body: JSON.stringify({
                    data: [{ path: uploaded[0], meta: { _type: "gradio.FileData" } }, prompt, steps, duration, 1.0, 42, true],
                  }),
                });
                if (!callResp.ok) {
                  return new Response(await callResp.text(), { status: callResp.status, headers: corsHeaders });
                }
                const { event_id } = (await callResp.json()) as { event_id: string };

                // 3. Pipe SSE stream unread directly to client (zero Worker RAM buffering)
                const sseResp = await fetch(`${'$'}{spaceBase}/gradio_api/call/generate_video/${'$'}{event_id}`, {
                  headers: authHeaders,
                });
                return new Response(sseResp.body, {
                  status: sseResp.status,
                  headers: {
                    ...corsHeaders,
                    "Content-Type": "text/event-stream",
                    "Cache-Control": "no-cache",
                  },
                });
              },
            };
        """.trimIndent()

        fun buildWranglerToml(): String = """
            name = "nifty-vid-worker"
            main = "src/index.ts"
            compatibility_date = "2026-01-01"

            [vars]
            HF_SPACE_BASE = "https://zerogpu-aoti-wan2-2-fp8da-aoti-faster.hf.space"
            ALLOWED_ORIGINS = "*"
        """.trimIndent()
    }
}
