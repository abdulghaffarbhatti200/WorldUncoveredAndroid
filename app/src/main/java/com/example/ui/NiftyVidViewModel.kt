package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamEvent
import com.example.data.ai.GeminiStudioService
import com.example.diagnostics.BackendConfigStore
import com.example.niftyvid.NiftyVidBackendMode
import com.example.niftyvid.NiftyVidCameraMotion
import com.example.niftyvid.NiftyVidClient
import com.example.niftyvid.NiftyVidClipRecord
import com.example.niftyvid.NiftyVidProbeResult
import com.example.niftyvid.NiftyVidProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "NiftyVidViewModel"

data class NiftyVidUiState(
    val selectedImagePath: String = "",
    val selectedImageMeta: String = "",
    val motionPrompt: String = "",
    val cameraMotion: NiftyVidCameraMotion = NiftyVidCameraMotion.ZOOM_IN,
    val composedPromptPreview: String = "",
    val durationSec: Float = 3.5f,
    val steps: Int = 6,
    val seed: Long = 42L,
    val backendMode: NiftyVidBackendMode = NiftyVidBackendMode.HF_SPACE_DIRECT,
    val backendUrl: String = "https://zerogpu-aoti-wan2-2-fp8da-aoti-faster.hf.space",
    val originHeader: String = "https://igorcsis.github.io",
    val hfReadToken: String = "",
    val probeResult: NiftyVidProbeResult = NiftyVidProbeResult(),
    val isPolishingPrompt: Boolean = false,
    val isGenerating: Boolean = false,
    val progress: NiftyVidProgress = NiftyVidProgress(),
    val activeClip: NiftyVidClipRecord? = null,
    val historyClips: List<NiftyVidClipRecord> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val workerSourceCode: String = NiftyVidClient.buildCloudflareWorkerSource(),
    val wranglerToml: String = NiftyVidClient.buildWranglerToml()
)

class NiftyVidViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val configStore = BackendConfigStore(appContext)
    private val client = NiftyVidClient()
    private val geminiService = GeminiStudioService()

    private val niftyDir = File(appContext.filesDir, "niftyvid").apply { mkdirs() }
    private val inputsDir = File(niftyDir, "inputs").apply { mkdirs() }
    private val clipsDir = File(niftyDir, "clips").apply { mkdirs() }
    private val historyFile = File(niftyDir, "history.json")

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<NiftyVidUiState> = _uiState.asStateFlow()

    private var generateJob: Job? = null
    private var polishJob: Job? = null

    private fun buildInitialState(): NiftyVidUiState {
        val saved = configStore.load()
        val mode = NiftyVidBackendMode.fromId(saved.niftyVidModeId)
        val url = saved.niftyVidUrl.ifBlank { mode.endpointHint }
        val loadedHistory = loadHistoryFromDisk().filter { File(it.mp4Path).exists() }
        val camera = NiftyVidCameraMotion.ZOOM_IN
        return NiftyVidUiState(
            cameraMotion = camera,
            composedPromptPreview = client.composeMotionPrompt("", camera),
            backendMode = mode,
            backendUrl = url,
            originHeader = saved.niftyVidOriginHeader.ifBlank { "https://igorcsis.github.io" },
            historyClips = loadedHistory,
            activeClip = loadedHistory.firstOrNull()
        )
    }

    fun onImagePicked(uri: Uri) {
        viewModelScope.launch {
            try {
                val (destFile, meta) = withContext(Dispatchers.IO) {
                    copyAndResizePickedImage(uri)
                }
                _uiState.update {
                    it.copy(
                        selectedImagePath = destFile.absolutePath,
                        selectedImageMeta = meta,
                        errorMessage = null,
                        statusMessage = "Image ready ($meta)."
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to process picked image", e)
                _uiState.update {
                    it.copy(errorMessage = "Could not load selected image: ${e.localizedMessage ?: "Unknown error"}")
                }
            }
        }
    }

    fun updateMotionPrompt(text: String) {
        _uiState.update { st ->
            st.copy(
                motionPrompt = text,
                composedPromptPreview = client.composeMotionPrompt(text, st.cameraMotion)
            )
        }
    }

    fun selectCameraMotion(motion: NiftyVidCameraMotion) {
        _uiState.update { st ->
            st.copy(
                cameraMotion = motion,
                composedPromptPreview = client.composeMotionPrompt(st.motionPrompt, motion)
            )
        }
    }

    fun updateDurationSec(value: Float) {
        val snapped = (value.coerceIn(1.5f, 4.5f) * 2f).roundToInt() / 2f
        _uiState.update { it.copy(durationSec = snapped) }
    }

    fun updateSteps(value: Int) {
        _uiState.update { it.copy(steps = value.coerceIn(4, 16)) }
    }

    fun selectBackendMode(mode: NiftyVidBackendMode) {
        _uiState.update { st ->
            val currentLooksDefault = st.backendUrl.isBlank() ||
                NiftyVidBackendMode.entries.any { it.endpointHint == st.backendUrl }
            val nextUrl = if (currentLooksDefault) mode.endpointHint else st.backendUrl
            st.copy(
                backendMode = mode,
                backendUrl = nextUrl,
                probeResult = NiftyVidProbeResult()
            )
        }
        persistBackendConfig()
    }

    fun updateBackendUrl(url: String) {
        _uiState.update { it.copy(backendUrl = url) }
        persistBackendConfig()
    }

    fun updateOriginHeader(origin: String) {
        _uiState.update { it.copy(originHeader = origin) }
        persistBackendConfig()
    }

    fun updateHfReadToken(token: String) {
        _uiState.update { it.copy(hfReadToken = token) }
    }

    fun applySampleMotionPrompt() {
        val sample = "Gentle breeze moving through hair and fabric, subtle ambient light shift, lifelike natural motion"
        updateMotionPrompt(sample)
    }

    fun polishMotionPromptWithGemini() {
        val st = _uiState.value
        val seedIdea = st.motionPrompt.trim().ifBlank { "cinematic subtle movement in the uploaded still scene" }
        polishJob?.cancel()
        polishJob = viewModelScope.launch {
            _uiState.update { it.copy(isPolishingPrompt = true, errorMessage = null) }
            try {
                var enhanced = ""
                val sys = "You write ultra-concise 1-2 sentence Wan 2.2 image-to-video motion prompts. Describe natural physics, lighting, and subject action without repeating camera keywords."
                val prompt = "Turn this idea into a crisp 1-sentence motion prompt for animating a still image (selected camera: ${st.cameraMotion.label}): $seedIdea"
                geminiService.streamGeneration(sys, prompt).collect { event ->
                    when (event) {
                        is AiStreamEvent.Chunk -> enhanced = event.accumulatedText
                        is AiStreamEvent.Completed -> enhanced = event.fullText
                    }
                }
                val cleaned = enhanced.trim().trim('"')
                _uiState.update { cur ->
                    cur.copy(
                        isPolishingPrompt = false,
                        motionPrompt = cleaned,
                        composedPromptPreview = client.composeMotionPrompt(cleaned, cur.cameraMotion),
                        statusMessage = "Motion prompt refined with Gemini."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isPolishingPrompt = false,
                        errorMessage = "Gemini prompt helper error: ${e.localizedMessage ?: "Failed"}"
                    )
                }
            }
        }
    }

    fun testConnection() {
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(probeResult = it.probeResult.copy(isChecking = true), errorMessage = null) }
            val res = client.probeBackend(
                rawUrl = st.backendUrl,
                mode = st.backendMode,
                originHeader = st.originHeader,
                hfToken = st.hfReadToken
            )
            _uiState.update {
                it.copy(
                    probeResult = res,
                    statusMessage = if (res.isConnected) res.endpointSummary else null,
                    errorMessage = if (!res.isConnected) res.detail else null
                )
            }
        }
    }

    fun generateVideo() {
        val st = _uiState.value
        val imgFile = st.selectedImagePath.takeIf { it.isNotBlank() }?.let { File(it) }
        if (imgFile == null || !imgFile.exists()) {
            _uiState.update { it.copy(errorMessage = "Select a source image first before generating a video.") }
            return
        }
        if (st.backendUrl.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Enter a Cloudflare Worker URL or Wan 2.2 Hugging Face Space URL.") }
            return
        }
        if (st.backendMode == NiftyVidBackendMode.CLOUDFLARE_WORKER &&
            st.backendUrl.contains("<your-subdomain>")
        ) {
            _uiState.update {
                it.copy(
                    errorMessage = "Replace <your-subdomain> with your actual deployed Cloudflare Worker URL (see Cloudflare Worker Deployment Guide below), or switch to Direct HF Space mode."
                )
            }
            return
        }

        val clipId = "nv_${System.currentTimeMillis()}"
        val outFile = File(clipsDir, "$clipId.mp4")

        generateJob?.cancel()
        generateJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGenerating = true,
                    errorMessage = null,
                    statusMessage = null,
                    progress = NiftyVidProgress(
                        stageTitle = "Starting NiftyVid Wan 2.2 job...",
                        detail = "Preparing image upload & SSE connection",
                        progressFraction = 0.06f,
                        elapsedSec = 0
                    )
                )
            }

            try {
                val finalPrompt = client.composeMotionPrompt(st.motionPrompt, st.cameraMotion)
                val result = client.generateVideo(
                    rawUrl = st.backendUrl,
                    mode = st.backendMode,
                    imageFile = imgFile,
                    motionPrompt = st.motionPrompt,
                    cameraMotion = st.cameraMotion,
                    durationSec = st.durationSec,
                    steps = st.steps,
                    seed = st.seed + (System.currentTimeMillis() % 10_000L),
                    originHeader = st.originHeader,
                    hfToken = st.hfReadToken,
                    outputFile = outFile,
                    onProgress = { prog ->
                        _uiState.update { cur -> cur.copy(progress = prog) }
                    }
                )

                if (result.isSuccess) {
                    val record = NiftyVidClipRecord(
                        id = clipId,
                        mp4Path = outFile.absolutePath,
                        thumbnailPath = imgFile.absolutePath,
                        motionPrompt = st.motionPrompt.ifBlank { st.cameraMotion.label },
                        finalPrompt = finalPrompt,
                        cameraMotionId = st.cameraMotion.id,
                        durationSec = st.durationSec,
                        steps = st.steps,
                        backendLabel = st.backendMode.label,
                        fileSizeBytes = outFile.length(),
                        createdAt = System.currentTimeMillis()
                    )
                    val updatedList = listOf(record) + _uiState.value.historyClips
                    withContext(Dispatchers.IO) { saveHistoryToDisk(updatedList) }
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            activeClip = record,
                            historyClips = updatedList,
                            progress = NiftyVidProgress(
                                stageTitle = "MP4 Ready",
                                detail = "Verified playable Wan 2.2 MP4 (${outFile.length() / 1024} KB).",
                                progressFraction = 1f,
                                elapsedSec = it.progress.elapsedSec
                            ),
                            statusMessage = "Real Wan 2.2 MP4 generated & verified (${outFile.length() / 1024} KB)."
                        )
                    }
                } else {
                    val err = result.exceptionOrNull()?.localizedMessage ?: "Wan 2.2 video generation failed."
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            errorMessage = err
                        )
                    }
                }
            } catch (e: CancellationException) {
                outFile.delete()
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        statusMessage = "NiftyVid generation cancelled."
                    )
                }
                throw e
            } catch (e: Exception) {
                outFile.delete()
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = e.localizedMessage ?: "Unexpected NiftyVid error."
                    )
                }
            }
        }
    }

    fun cancelGeneration() {
        generateJob?.cancel()
    }

    fun selectHistoryClip(record: NiftyVidClipRecord) {
        _uiState.update {
            it.copy(
                activeClip = record,
                errorMessage = null
            )
        }
    }

    fun deleteHistoryClip(record: NiftyVidClipRecord) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { File(record.mp4Path).delete() }
            }
            val updated = _uiState.value.historyClips.filterNot { it.id == record.id }
            withContext(Dispatchers.IO) { saveHistoryToDisk(updated) }
            _uiState.update { st ->
                st.copy(
                    historyClips = updated,
                    activeClip = if (st.activeClip?.id == record.id) updated.firstOrNull() else st.activeClip
                )
            }
        }
    }

    fun dismissMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun persistBackendConfig() {
        val st = _uiState.value
        val existing = configStore.load()
        configStore.save(
            existing.copy(
                niftyVidUrl = st.backendUrl,
                niftyVidModeId = st.backendMode.id,
                niftyVidOriginHeader = st.originHeader
            )
        )
    }

    private fun copyAndResizePickedImage(uri: Uri): Pair<File, String> {
        val rawBytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Unable to read image stream")
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
            ?: throw IllegalStateException("Unsupported image format (use PNG, JPG, or WEBP)")

        val maxDim = 1280
        val w = decoded.width
        val h = decoded.height
        val longest = max(w, h)
        val scaledBitmap = if (longest > maxDim) {
            val scale = maxDim.toFloat() / longest.toFloat()
            val targetW = (w * scale).roundToInt().coerceAtLeast(16)
            val targetH = (h * scale).roundToInt().coerceAtLeast(16)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val outFile = File(inputsDir, "input_${System.currentTimeMillis()}.jpg")
        outFile.outputStream().use { out ->
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        val finalW = scaledBitmap.width
        val finalH = scaledBitmap.height
        scaledBitmap.recycle()
        val kb = (outFile.length() / 1024L).coerceAtLeast(1L)
        return outFile to "${finalW}×${finalH} • ${kb} KB"
    }

    private fun saveHistoryToDisk(records: List<NiftyVidClipRecord>) {
        val arr = JSONArray()
        records.take(30).forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("mp4Path", r.mp4Path)
                    put("thumbPath", r.thumbnailPath)
                    put("motionPrompt", r.motionPrompt)
                    put("finalPrompt", r.finalPrompt)
                    put("cameraId", r.cameraMotionId)
                    put("duration", r.durationSec.toDouble())
                    put("steps", r.steps)
                    put("backend", r.backendLabel)
                    put("size", r.fileSizeBytes)
                    put("ts", r.createdAt)
                }
            )
        }
        historyFile.writeText(arr.toString())
    }

    private fun loadHistoryFromDisk(): List<NiftyVidClipRecord> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(historyFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                NiftyVidClipRecord(
                    id = o.getString("id"),
                    mp4Path = o.getString("mp4Path"),
                    thumbnailPath = o.optString("thumbPath", ""),
                    motionPrompt = o.optString("motionPrompt", ""),
                    finalPrompt = o.optString("finalPrompt", ""),
                    cameraMotionId = o.optString("cameraId", NiftyVidCameraMotion.NATURAL.id),
                    durationSec = o.optDouble("duration", 3.5).toFloat(),
                    steps = o.optInt("steps", 6),
                    backendLabel = o.optString("backend", ""),
                    fileSizeBytes = o.optLong("size", 0L),
                    createdAt = o.optLong("ts", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }
}
