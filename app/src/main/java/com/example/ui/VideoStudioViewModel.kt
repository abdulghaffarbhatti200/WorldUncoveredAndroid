package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamEvent
import com.example.data.ai.AiTextRouter
import com.example.data.local.StudioDatabase
import com.example.data.local.StudioProjectEntity
import com.example.data.local.StudioRepository
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoSceneEntity
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.BackendConfigStore
import com.example.diagnostics.SavedBackendConfigs
import com.example.model.StudioTool
import com.example.video.BackendServerMode
import com.example.video.GpuHealthInfo
import com.example.video.Mp4Validator
import com.example.video.SceneClipStatus
import com.example.video.VideoAspectRatio
import com.example.video.VideoAssembler
import com.example.video.VideoBackendClient
import com.example.video.VideoBackendModel
import com.example.video.VideoDurationOption
import com.example.video.VideoGenerationMode
import com.example.video.VideoJobStatus
import com.example.video.VideoScriptPlanner
import com.example.video.VideoVisualStyle
import com.example.video.VoiceoverAudioService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "VideoStudioViewModel"

data class VideoPipelineUiState(
    val isStreamingScript: Boolean = false,
    val streamingScriptPreview: String = "",
    val lastScriptModelUsed: String = "",
    val isGeneratingSeo: Boolean = false,
    val generatedSeoText: String = "",
    val seoModelUsed: String = "",
    val isBreakingScenes: Boolean = false,
    val sceneBreakdownGeneratedCount: Int = 0,
    val sceneBreakdownTotalCount: Int = 0,
    val isGeneratingBatch: Boolean = false,
    val isTestingSampleClip: Boolean = false,
    val activeSceneIndex: Int? = null,
    val isSynthesizingVoiceover: Boolean = false,
    val isAssemblingMp4: Boolean = false,
    val assemblyProgressPct: Int = 0,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class VideoStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val db = StudioDatabase.getInstance(application)
    private val repository = StudioRepository(db.projectDao(), db.chatDao(), db.videoDao())
    private val configStore = BackendConfigStore(appContext)
    private val textRouter = AiTextRouter(appContext)

    private val scriptPlanner = VideoScriptPlanner(textRouter)
    private val backendClient = VideoBackendClient()
    private val voiceoverService = VoiceoverAudioService(appContext)
    private val assembler = VideoAssembler(appContext)

    val textProviderConfigs: StateFlow<SavedBackendConfigs> = BackendConfigStore.liveConfigs

    init {
        configStore.load()
    }

    val allVideoProjects: StateFlow<List<VideoProjectEntity>> = repository.allVideoProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeProjectId = MutableStateFlow<Long?>(null)
    val activeProjectId: StateFlow<Long?> = _activeProjectId.asStateFlow()

    val activeProject: StateFlow<VideoProjectEntity?> = _activeProjectId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.observeVideoProject(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeScenes: StateFlow<List<VideoSceneEntity>> = _activeProjectId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeScenes(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _gpuHealth = MutableStateFlow(GpuHealthInfo())
    val gpuHealth: StateFlow<GpuHealthInfo> = _gpuHealth.asStateFlow()

    private val _pipelineState = MutableStateFlow(VideoPipelineUiState())
    val pipelineState: StateFlow<VideoPipelineUiState> = _pipelineState.asStateFlow()

    private var scriptJob: Job? = null
    private var seoJob: Job? = null
    private var sceneJob: Job? = null
    private var batchJob: Job? = null
    private var singleSceneJob: Job? = null
    private var assemblyJob: Job? = null

    fun setAiTextProviderMode(mode: AiTextProviderMode) {
        val current = configStore.load()
        configStore.save(current.copy(aiTextProviderModeId = mode.id))
        _pipelineState.update {
            it.copy(
                errorMessage = null,
                statusMessage = "AI Text Provider set to ${mode.label} (Video rendering remains on Wan 2.2 / LTX / ComfyUI)."
            )
        }
    }

    fun openProject(projectId: Long) {
        _activeProjectId.value = projectId
        _pipelineState.update {
            it.copy(
                errorMessage = null,
                statusMessage = null,
                generatedSeoText = "",
                seoModelUsed = ""
            )
        }
    }

    fun closeProjectToList() {
        _activeProjectId.value = null
    }

    fun createProject(
        title: String,
        topicPrompt: String,
        style: VideoVisualStyle,
        aspectRatio: VideoAspectRatio,
        backendModel: VideoBackendModel,
        generationMode: VideoGenerationMode = VideoGenerationMode.TEXT_TO_VIDEO,
        clipDurationSec: Int = 8,
        targetDuration: VideoDurationOption = VideoDurationOption.FIVE_MINUTES
    ) {
        val cleanTopic = topicPrompt.trim()
        if (cleanTopic.isBlank()) {
            _pipelineState.update { it.copy(errorMessage = "Enter a video topic or story prompt first.") }
            return
        }
        val finalTitle = title.trim().ifBlank { cleanTopic.take(48) }
        val clampedDuration = clipDurationSec.coerceIn(5, 10)
        val savedConfigs = com.example.diagnostics.BackendConfigStore(appContext).load()
        val isWanModel = backendModel.id.startsWith("wan")
        val initialModeId: String
        val initialUrl: String
        if (isWanModel && savedConfigs.wanWorkerUrl.isNotBlank()) {
            initialModeId = savedConfigs.wanModeId
            initialUrl = savedConfigs.wanWorkerUrl
        } else if (!isWanModel && savedConfigs.ltxBackendUrl.isNotBlank()) {
            initialModeId = savedConfigs.ltxModeId
            initialUrl = savedConfigs.ltxBackendUrl
        } else if (savedConfigs.comfyUiUrl.isNotBlank()) {
            initialModeId = BackendServerMode.COMFYUI_LOCAL.id
            initialUrl = savedConfigs.comfyUiUrl
        } else {
            initialModeId = BackendServerMode.CUSTOM_WORKER.id
            initialUrl = ""
        }
        viewModelScope.launch {
            val id = repository.saveVideoProject(
                VideoProjectEntity(
                    title = finalTitle,
                    topicPrompt = cleanTopic,
                    styleId = style.id,
                    aspectRatioId = aspectRatio.id,
                    backendModelId = backendModel.id,
                    backendServerMode = initialModeId,
                    backendUrl = initialUrl,
                    generationMode = generationMode.id,
                    targetDurationSec = targetDuration.totalDurationSec,
                    sceneDurationSec = clampedDuration,
                    jobStatus = VideoJobStatus.DRAFT.id
                )
            )
            _activeProjectId.value = id
            _pipelineState.update {
                it.copy(
                    errorMessage = null,
                    statusMessage = "Created ${targetDuration.label} project (${targetDuration.sceneCount} × 10s scenes, ${clampedDuration}s AI clips, ${style.label})."
                )
            }
        }
    }

    fun deleteProject(projectId: Long) {
        viewModelScope.launch {
            if (_activeProjectId.value == projectId) {
                _activeProjectId.value = null
            }
            repository.deleteVideoProject(projectId)
        }
    }

    fun updateProjectSettings(transform: (VideoProjectEntity) -> VideoProjectEntity) {
        val current = activeProject.value ?: return
        viewModelScope.launch {
            repository.updateVideoProject(transform(current))
        }
    }

    fun clearBannerMessages() {
        _pipelineState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    // --- Step 1: Duration-Aware Script Generation ---

    fun generateFiveMinuteScript() {
        val project = activeProject.value ?: return
        if (project.topicPrompt.isBlank()) {
            _pipelineState.update { it.copy(errorMessage = "Topic prompt cannot be empty.") }
            return
        }
        val style = VideoVisualStyle.fromId(project.styleId)
        val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
        val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)
        val providerLabel = textRouter.currentProviderMode().label

        scriptJob?.cancel()
        scriptJob = viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    isStreamingScript = true,
                    streamingScriptPreview = "",
                    errorMessage = null,
                    statusMessage = "Generating ${durationOption.label} ${style.label} script via $providerLabel (${durationOption.sceneCount} scenes planned)..."
                )
            }
            try {
                var finalScript = ""
                var usedModel = providerLabel
                scriptPlanner.streamScriptForDuration(
                    topic = project.topicPrompt,
                    style = style,
                    aspectRatio = ratio,
                    durationOption = durationOption,
                    onProviderUsed = { usedModel = it }
                ).collect { acc ->
                    finalScript = acc
                    _pipelineState.update { it.copy(streamingScriptPreview = acc) }
                }
                repository.updateVideoProject(
                    project.copy(
                        fullScript = finalScript,
                        jobStatus = VideoJobStatus.SCRIPT_READY.id,
                        lastError = ""
                    )
                )
                _pipelineState.update {
                    it.copy(
                        isStreamingScript = false,
                        streamingScriptPreview = "",
                        lastScriptModelUsed = usedModel,
                        statusMessage = "${durationOption.label.replaceFirstChar { c -> c.uppercase() }} script ready via $usedModel. Next: Break into ${durationOption.sceneCount} Timestamped Scenes."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Script generation failed", e)
                _pipelineState.update {
                    it.copy(
                        isStreamingScript = false,
                        errorMessage = e.localizedMessage ?: "Failed to generate ${durationOption.label} script."
                    )
                }
            }
        }
    }

    fun generateTitlesDescriptionAndSeo() {
        val project = activeProject.value ?: return
        val scenes = activeScenes.value
        val style = VideoVisualStyle.fromId(project.styleId)
        val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
        val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)
        val providerLabel = textRouter.currentProviderMode().label

        seoJob?.cancel()
        seoJob = viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    isGeneratingSeo = true,
                    generatedSeoText = "",
                    seoModelUsed = "",
                    errorMessage = null,
                    statusMessage = "Generating Titles, Description & SEO via $providerLabel..."
                )
            }
            try {
                var fullSeo = ""
                var modelLabel = providerLabel
                scriptPlanner.generateTitlesDescriptionAndSeo(
                    title = project.title,
                    topic = project.topicPrompt,
                    style = style,
                    aspectRatio = ratio,
                    durationOption = durationOption,
                    fullScript = project.fullScript,
                    scenes = scenes
                ).collect { event ->
                    when (event) {
                        is AiStreamEvent.Chunk -> {
                            fullSeo = event.accumulatedText
                            modelLabel = event.modelName
                            _pipelineState.update {
                                it.copy(generatedSeoText = event.accumulatedText, seoModelUsed = event.modelName)
                            }
                        }
                        is AiStreamEvent.Completed -> {
                            fullSeo = event.fullText
                            modelLabel = event.modelName
                        }
                    }
                }
                if (fullSeo.isNotBlank()) {
                    repository.saveProject(
                        StudioProjectEntity(
                            toolId = StudioTool.YOUTUBE_SEO.id,
                            title = "${project.title} — Titles & SEO",
                            inputSummary = "${durationOption.shortLabel} • ${style.label}",
                            primaryInput = project.topicPrompt,
                            secondaryInput = project.title,
                            optionA = ratio.label,
                            optionB = durationOption.label,
                            optionC = "Full SEO Kit",
                            outputContent = fullSeo,
                            modelUsed = modelLabel
                        )
                    )
                }
                _pipelineState.update {
                    it.copy(
                        isGeneratingSeo = false,
                        generatedSeoText = fullSeo,
                        seoModelUsed = modelLabel,
                        statusMessage = "Titles, Description & SEO generated via $modelLabel and saved to Projects."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "SEO generation failed", e)
                _pipelineState.update {
                    it.copy(
                        isGeneratingSeo = false,
                        errorMessage = e.localizedMessage ?: "Failed to generate Titles & SEO."
                    )
                }
            }
        }
    }

    // --- Step 2 & 3: Timestamped Scene Breakdown (10s Scenes across 1–20 Min) & Prompts ---

    fun breakdownIntoScenes() {
        val project = activeProject.value ?: return
        val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)
        if (project.fullScript.isBlank()) {
            _pipelineState.update { it.copy(errorMessage = "Generate or write the ${durationOption.label} script first.") }
            return
        }
        val style = VideoVisualStyle.fromId(project.styleId)
        val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
        val totalScenes = durationOption.sceneCount

        sceneJob?.cancel()
        sceneJob = viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    isBreakingScenes = true,
                    sceneBreakdownGeneratedCount = 0,
                    sceneBreakdownTotalCount = totalScenes,
                    errorMessage = null,
                    statusMessage = "Breaking ${durationOption.label} script into $totalScenes sequential 10s scenes..."
                )
            }
            try {
                // Keep 10-second editorial scene windows across the selected duration (6..120 scenes),
                // while storing each scene's AI clip duration (5..10s) for sequential remote GPU rendering.
                val rawScenes = scriptPlanner.breakdownIntoTimestampedScenes(
                    projectId = project.id,
                    topic = project.topicPrompt,
                    fullScript = project.fullScript,
                    style = style,
                    aspectRatio = ratio,
                    sceneDurationSec = VideoDurationOption.SCENE_WINDOW_SEC,
                    totalDurationSec = durationOption.totalDurationSec,
                    onBatchProgress = { done, total ->
                        _pipelineState.update {
                            it.copy(
                                sceneBreakdownGeneratedCount = done,
                                sceneBreakdownTotalCount = total,
                                statusMessage = "Creating sequential scene prompts: $done / $total scenes..."
                            )
                        }
                    }
                )
                val scenes = rawScenes.map { scene ->
                    scene.copy(
                        generationMode = project.generationMode,
                        clipDurationSec = project.sceneDurationSec.coerceIn(5, 10)
                    )
                }
                repository.replaceScenes(project.id, scenes)
                repository.updateVideoProject(
                    project.copy(
                        jobStatus = VideoJobStatus.SCENES_READY.id,
                        lastError = ""
                    )
                )
                _pipelineState.update {
                    it.copy(
                        isBreakingScenes = false,
                        sceneBreakdownGeneratedCount = scenes.size,
                        sceneBreakdownTotalCount = scenes.size,
                        statusMessage = "${scenes.size} timestamped scenes created for ${durationOption.label} with ${style.label} prompts."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Scene breakdown failed", e)
                _pipelineState.update {
                    it.copy(
                        isBreakingScenes = false,
                        errorMessage = e.localizedMessage ?: "Failed to break script into scenes."
                    )
                }
            }
        }
    }

    fun updateScenePrompt(scene: VideoSceneEntity, newPrompt: String) {
        viewModelScope.launch {
            repository.updateScene(scene.copy(videoPrompt = newPrompt))
        }
    }

    fun setSceneGenerationMode(scene: VideoSceneEntity, mode: VideoGenerationMode) {
        viewModelScope.launch {
            repository.updateScene(scene.copy(generationMode = mode.id))
        }
    }

    fun setSceneClipDuration(scene: VideoSceneEntity, durationSec: Int) {
        viewModelScope.launch {
            repository.updateScene(scene.copy(clipDurationSec = durationSec.coerceIn(5, 10)))
        }
    }

    fun regenerateScenePrompt(scene: VideoSceneEntity) {
        val project = activeProject.value ?: return
        val style = VideoVisualStyle.fromId(project.styleId)
        val ratio = VideoAspectRatio.fromId(project.aspectRatioId)

        viewModelScope.launch {
            _pipelineState.update { it.copy(activeSceneIndex = scene.sceneIndex, errorMessage = null) }
            try {
                val refreshed = scriptPlanner.regenerateSingleScenePrompt(scene, style, ratio)
                repository.updateScene(scene.copy(videoPrompt = refreshed))
                _pipelineState.update {
                    it.copy(
                        activeSceneIndex = null,
                        statusMessage = "Refreshed prompt for Scene ${scene.sceneIndex + 1}."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _pipelineState.update {
                    it.copy(
                        activeSceneIndex = null,
                        errorMessage = e.localizedMessage ?: "Failed to refresh scene prompt."
                    )
                }
            }
        }
    }

    // --- Step 4 & 5: GPU Backend Probe + Wan 2.2 / LTX-Video Clip Generation ---

    fun probeGpuBackend() {
        val project = activeProject.value ?: return
        val mode = BackendServerMode.fromId(project.backendServerMode)

        viewModelScope.launch {
            _gpuHealth.update { it.copy(isChecking = true) }
            val info = backendClient.probeBackend(project.backendUrl, mode)
            _gpuHealth.value = info
        }
    }

    fun testSampleFiveSecondClip() {
        val project = activeProject.value ?: return
        val targetScene = activeScenes.value.firstOrNull()
        val prompt = targetScene?.videoPrompt ?: project.topicPrompt
        val serverMode = BackendServerMode.fromId(project.backendServerMode)
        if (project.backendUrl.isBlank() && serverMode != BackendServerMode.FAL_AI) {
            _pipelineState.update {
                it.copy(errorMessage = "Enter a Wan 2.2 / LTX-Video HF Space, ComfyUI, or Worker URL first to test 5s generation.")
            }
            return
        }

        val model = VideoBackendModel.fromId(project.backendModelId)
        val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
        val genMode = targetScene?.let { VideoGenerationMode.fromId(it.generationMode) }
            ?: VideoGenerationMode.fromId(project.generationMode)
        val refImage = targetScene?.referenceImagePath?.takeIf { it.isNotBlank() }?.let { File(it) }

        singleSceneJob?.cancel()
        singleSceneJob = viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    isTestingSampleClip = true,
                    errorMessage = null,
                    statusMessage = "Testing live 5s clip generation via ${model.displayName}..."
                )
            }

            val health = backendClient.probeBackend(project.backendUrl, serverMode)
            _gpuHealth.value = health
            if (!health.isConnected) {
                _pipelineState.update {
                    it.copy(
                        isTestingSampleClip = false,
                        errorMessage = "GPU server unreachable: ${health.gpuName}. ${health.statusDetail}"
                    )
                }
                return@launch
            }

            val outFile = if (targetScene != null) {
                File(appContext.filesDir, "video_clips/proj_${project.id}/scene_${targetScene.sceneIndex + 1}.mp4")
            } else {
                File(appContext.filesDir, "video_clips/proj_${project.id}/test_5s_sample.mp4")
            }

            val result = backendClient.generateSceneClip(
                rawUrl = project.backendUrl,
                serverMode = serverMode,
                model = model,
                generationMode = genMode,
                prompt = prompt,
                aspectRatio = ratio,
                durationSec = 5,
                seed = 1000L + project.id * 100L,
                referenceImageFile = refImage,
                outputFile = outFile
            )

            if (result.isSuccess) {
                val mp4Check = Mp4Validator.validateMp4File(outFile)
                if (targetScene != null) {
                    val sourceTag = if (model.id.startsWith("wan")) "WAN_2_2_${genMode.shortLabel}" else "LTX_VIDEO_${genMode.shortLabel}"
                    repository.updateScene(
                        targetScene.copy(
                            clipLocalPath = outFile.absolutePath,
                            clipSource = sourceTag,
                            status = SceneClipStatus.COMPLETED.id,
                            errorMessage = ""
                        )
                    )
                }
                _pipelineState.update {
                    it.copy(
                        isTestingSampleClip = false,
                        statusMessage = "Verified playable 5s MP4 (${outFile.length() / 1024} KB • ${mp4Check.reason})."
                    )
                }
            } else {
                val err = result.exceptionOrNull()?.localizedMessage ?: "5s test clip failed"
                if (targetScene != null) {
                    repository.updateScene(
                        targetScene.copy(status = SceneClipStatus.FAILED.id, errorMessage = err)
                    )
                }
                _pipelineState.update {
                    it.copy(
                        isTestingSampleClip = false,
                        errorMessage = "5s GPU test failed: $err"
                    )
                }
            }
        }
    }

    fun retrySingleScene(scene: VideoSceneEntity) {
        val project = activeProject.value ?: return
        val serverMode = BackendServerMode.fromId(project.backendServerMode)
        if (project.backendUrl.isBlank() && serverMode != BackendServerMode.FAL_AI) {
            _pipelineState.update {
                it.copy(errorMessage = "Configure a Wan 2.2 / LTX-Video GPU backend URL in Model & GPU tab first, or import an MP4 clip.")
            }
            return
        }

        val model = VideoBackendModel.fromId(project.backendModelId)
        val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
        val genMode = VideoGenerationMode.fromId(scene.generationMode)
        val refFile = scene.referenceImagePath.takeIf { it.isNotBlank() }?.let { File(it) }
        val duration = scene.clipDurationSec.takeIf { it in 5..10 } ?: project.sceneDurationSec.coerceIn(5, 10)

        singleSceneJob?.cancel()
        singleSceneJob = viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    activeSceneIndex = scene.sceneIndex,
                    errorMessage = null,
                    statusMessage = "Retrying Scene ${scene.sceneIndex + 1} (${duration}s ${genMode.shortLabel}) via ${model.displayName}..."
                )
            }
            repository.updateScene(scene.copy(status = SceneClipStatus.GENERATING.id, errorMessage = ""))

            val outFile = File(
                appContext.filesDir,
                "video_clips/proj_${project.id}/scene_${scene.sceneIndex + 1}.mp4"
            )
            val result = backendClient.generateSceneClip(
                rawUrl = project.backendUrl,
                serverMode = serverMode,
                model = model,
                generationMode = genMode,
                prompt = scene.videoPrompt,
                aspectRatio = ratio,
                durationSec = duration,
                seed = 1000L + project.id * 100L + scene.sceneIndex,
                referenceImageFile = refFile,
                outputFile = outFile
            )

            if (result.isSuccess) {
                val sourceTag = if (model.id.startsWith("wan")) "WAN_2_2_${genMode.shortLabel}" else "LTX_VIDEO_${genMode.shortLabel}"
                repository.updateScene(
                    scene.copy(
                        clipLocalPath = outFile.absolutePath,
                        clipSource = sourceTag,
                        status = SceneClipStatus.COMPLETED.id,
                        errorMessage = ""
                    )
                )
                _pipelineState.update {
                    it.copy(
                        activeSceneIndex = null,
                        statusMessage = "Scene ${scene.sceneIndex + 1} recovered and saved (${outFile.length() / 1024} KB MP4)."
                    )
                }
            } else {
                val err = result.exceptionOrNull()?.localizedMessage ?: "Retry failed"
                repository.updateScene(
                    scene.copy(status = SceneClipStatus.FAILED.id, errorMessage = err)
                )
                _pipelineState.update {
                    it.copy(
                        activeSceneIndex = null,
                        errorMessage = "Scene ${scene.sceneIndex + 1} retry failed: $err"
                    )
                }
            }
        }
    }

    fun startOrResumeClipBatch() {
        val project = activeProject.value ?: return
        val scenes = activeScenes.value
        val expectedScenes = VideoDurationOption.fromDurationSec(project.targetDurationSec).sceneCount
        if (scenes.isEmpty()) {
            _pipelineState.update { it.copy(errorMessage = "Break the script into $expectedScenes scenes before generating clips.") }
            return
        }
        val mode = BackendServerMode.fromId(project.backendServerMode)
        if (project.backendUrl.isBlank() && mode != BackendServerMode.FAL_AI) {
            _pipelineState.update {
                it.copy(
                    errorMessage = "No Wan 2.2 or LTX-Video GPU backend URL configured. Open Model & GPU tab to connect an HF Space, ComfyUI, or worker URL."
                )
            }
            return
        }

        val model = VideoBackendModel.fromId(project.backendModelId)
        val ratio = VideoAspectRatio.fromId(project.aspectRatioId)

        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    isGeneratingBatch = true,
                    errorMessage = null,
                    statusMessage = "Checking GPU server & queue status..."
                )
            }

            val health = backendClient.probeBackend(project.backendUrl, mode)
            _gpuHealth.value = health
            if (!health.isConnected) {
                repository.updateVideoProject(
                    project.copy(
                        jobStatus = VideoJobStatus.PAUSED.id,
                        lastError = health.statusDetail
                    )
                )
                _pipelineState.update {
                    it.copy(
                        isGeneratingBatch = false,
                        errorMessage = "Cannot start clip generation: ${health.gpuName}. ${health.statusDetail}"
                    )
                }
                return@launch
            }

            repository.updateVideoProject(
                project.copy(jobStatus = VideoJobStatus.GENERATING_CLIPS.id, lastError = "")
            )

            val pendingScenes = scenes.filter { it.status != SceneClipStatus.COMPLETED.id }
            for (scene in pendingScenes) {
                val genMode = VideoGenerationMode.fromId(scene.generationMode)
                val duration = scene.clipDurationSec.takeIf { it in 5..10 } ?: project.sceneDurationSec.coerceIn(5, 10)
                val refFile = scene.referenceImagePath.takeIf { it.isNotBlank() }?.let { File(it) }

                _pipelineState.update {
                    it.copy(
                        activeSceneIndex = scene.sceneIndex,
                        statusMessage = "Generating Scene ${scene.sceneIndex + 1}/${scenes.size} (${duration}s ${genMode.shortLabel}) via ${model.displayName}..."
                    )
                }
                repository.updateScene(
                    scene.copy(status = SceneClipStatus.GENERATING.id, errorMessage = "")
                )

                val outFile = File(
                    appContext.filesDir,
                    "video_clips/proj_${project.id}/scene_${scene.sceneIndex + 1}.mp4"
                )
                val result = backendClient.generateSceneClip(
                    rawUrl = project.backendUrl,
                    serverMode = mode,
                    model = model,
                    generationMode = genMode,
                    prompt = scene.videoPrompt,
                    aspectRatio = ratio,
                    durationSec = duration,
                    seed = 1000L + project.id * 100L + scene.sceneIndex,
                    referenceImageFile = refFile,
                    outputFile = outFile
                )

                if (result.isSuccess) {
                    val sourceTag = if (model.id.startsWith("wan")) "WAN_2_2_${genMode.shortLabel}" else "LTX_VIDEO_${genMode.shortLabel}"
                    repository.updateScene(
                        scene.copy(
                            clipLocalPath = outFile.absolutePath,
                            clipSource = sourceTag,
                            status = SceneClipStatus.COMPLETED.id,
                            errorMessage = ""
                        )
                    )
                } else {
                    val err = result.exceptionOrNull()?.localizedMessage ?: "Clip generation failed"
                    repository.updateScene(
                        scene.copy(
                            status = SceneClipStatus.FAILED.id,
                            errorMessage = err
                        )
                    )
                    repository.updateVideoProject(
                        project.copy(jobStatus = VideoJobStatus.PAUSED.id, lastError = err)
                    )
                    _pipelineState.update {
                        it.copy(
                            isGeneratingBatch = false,
                            activeSceneIndex = null,
                            errorMessage = "Stopped at Scene ${scene.sceneIndex + 1}: $err (Completed scenes remain saved — retry Scene ${scene.sceneIndex + 1} or Resume.)"
                        )
                    }
                    return@launch
                }
            }

            repository.updateVideoProject(
                project.copy(jobStatus = VideoJobStatus.SCENES_READY.id, lastError = "")
            )
            _pipelineState.update {
                it.copy(
                    isGeneratingBatch = false,
                    activeSceneIndex = null,
                    statusMessage = "All ${scenes.size} scenes rendered and verified! Open Audio & MP4 tab to assemble final video."
                )
            }
        }
    }

    fun pauseClipBatch() {
        batchJob?.cancel()
        val project = activeProject.value ?: return
        val scenes = activeScenes.value
        viewModelScope.launch {
            scenes.filter { it.status == SceneClipStatus.GENERATING.id }.forEach { stuck ->
                repository.updateScene(stuck.copy(status = SceneClipStatus.PENDING.id))
            }
            repository.updateVideoProject(project.copy(jobStatus = VideoJobStatus.PAUSED.id))
            _pipelineState.update {
                it.copy(
                    isGeneratingBatch = false,
                    activeSceneIndex = null,
                    statusMessage = "Batch paused. Completed scenes are saved — tap Resume anytime."
                )
            }
        }
    }

    fun cancelClipBatch() {
        batchJob?.cancel()
        singleSceneJob?.cancel()
        val project = activeProject.value ?: return
        val scenes = activeScenes.value
        viewModelScope.launch {
            scenes.filter { it.status == SceneClipStatus.GENERATING.id }.forEach { stuck ->
                repository.updateScene(
                    stuck.copy(status = SceneClipStatus.PENDING.id, errorMessage = "Cancelled")
                )
            }
            repository.updateVideoProject(project.copy(jobStatus = VideoJobStatus.PAUSED.id))
            _pipelineState.update {
                it.copy(
                    isGeneratingBatch = false,
                    isTestingSampleClip = false,
                    activeSceneIndex = null,
                    statusMessage = "Generation cancelled. Completed clips were preserved."
                )
            }
        }
    }

    fun attachReferenceImageForScene(scene: VideoSceneEntity, uri: Uri) {
        val project = activeProject.value ?: return
        viewModelScope.launch {
            try {
                val destFile = File(
                    appContext.filesDir,
                    "video_refs/proj_${project.id}/ref_scene_${scene.sceneIndex + 1}.jpg"
                )
                withContext(Dispatchers.IO) {
                    destFile.parentFile?.mkdirs()
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        destFile.outputStream().use { out -> input.copyTo(out) }
                    } ?: throw IllegalStateException("Could not read selected image")
                }
                repository.updateScene(
                    scene.copy(
                        referenceImagePath = destFile.absolutePath,
                        generationMode = VideoGenerationMode.IMAGE_TO_VIDEO.id
                    )
                )
                _pipelineState.update {
                    it.copy(
                        errorMessage = null,
                        statusMessage = "Reference image attached to Scene ${scene.sceneIndex + 1} (switched to Image-to-Video)."
                    )
                }
            } catch (e: Exception) {
                _pipelineState.update {
                    it.copy(errorMessage = "Image attach failed: ${e.localizedMessage}")
                }
            }
        }
    }

    fun importClipForScene(scene: VideoSceneEntity, uri: Uri) {
        val project = activeProject.value ?: return
        viewModelScope.launch {
            try {
                val destFile = File(
                    appContext.filesDir,
                    "video_clips/proj_${project.id}/imported_scene_${scene.sceneIndex + 1}.mp4"
                )
                withContext(Dispatchers.IO) {
                    destFile.parentFile?.mkdirs()
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        destFile.outputStream().use { out -> input.copyTo(out) }
                    } ?: throw IllegalStateException("Could not read selected video file")
                }
                val validation = Mp4Validator.validateMp4File(destFile)
                if (!validation.isValid) {
                    destFile.delete()
                    _pipelineState.update {
                        it.copy(errorMessage = "Selected video is not a valid MP4 clip: ${validation.reason}")
                    }
                    return@launch
                }
                repository.updateScene(
                    scene.copy(
                        clipLocalPath = destFile.absolutePath,
                        clipSource = "IMPORTED_MP4",
                        status = SceneClipStatus.COMPLETED.id,
                        errorMessage = ""
                    )
                )
                _pipelineState.update {
                    it.copy(
                        errorMessage = null,
                        statusMessage = "Verified & imported MP4 clip for Scene ${scene.sceneIndex + 1}."
                    )
                }
            } catch (e: Exception) {
                _pipelineState.update {
                    it.copy(errorMessage = "Import failed: ${e.localizedMessage}")
                }
            }
        }
    }

    // --- Step 7: Voiceover, Music & Subtitles ---

    fun synthesizeFreeVoiceover() {
        val project = activeProject.value ?: return
        val scenes = activeScenes.value
        val narrationSource = if (scenes.isNotEmpty()) {
            scenes.joinToString(" ") { it.narrationText }
        } else {
            project.fullScript
        }

        if (narrationSource.isBlank()) {
            _pipelineState.update { it.copy(errorMessage = "Generate a script before synthesizing voiceover.") }
            return
        }

        viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    isSynthesizingVoiceover = true,
                    errorMessage = null,
                    statusMessage = "Synthesizing free on-device voiceover (.wav)..."
                )
            }
            val result = voiceoverService.synthesizeVoiceoverWav(project.id, narrationSource)
            if (result.isSuccess) {
                val wavFile = result.getOrThrow()
                repository.updateVideoProject(project.copy(voiceoverUri = wavFile.absolutePath))
                _pipelineState.update {
                    it.copy(
                        isSynthesizingVoiceover = false,
                        statusMessage = "Voiceover synthesized (${wavFile.name})."
                    )
                }
            } else {
                _pipelineState.update {
                    it.copy(
                        isSynthesizingVoiceover = false,
                        errorMessage = result.exceptionOrNull()?.localizedMessage ?: "TTS failed."
                    )
                }
            }
        }
    }

    fun attachLocalAudio(uri: Uri, isMusic: Boolean) {
        val project = activeProject.value ?: return
        viewModelScope.launch {
            try {
                val destName = if (isMusic) "music_${project.id}.audio" else "custom_vo_${project.id}.audio"
                val destFile = File(appContext.filesDir, "video_audio/$destName")
                withContext(Dispatchers.IO) {
                    destFile.parentFile?.mkdirs()
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        destFile.outputStream().use { out -> input.copyTo(out) }
                    } ?: throw IllegalStateException("Could not open selected audio")
                }
                repository.updateVideoProject(
                    if (isMusic) project.copy(musicUri = destFile.absolutePath)
                    else project.copy(voiceoverUri = destFile.absolutePath)
                )
                _pipelineState.update {
                    it.copy(
                        errorMessage = null,
                        statusMessage = if (isMusic) "Background music attached." else "Voiceover audio attached."
                    )
                }
            } catch (e: Exception) {
                _pipelineState.update {
                    it.copy(errorMessage = "Audio import failed: ${e.localizedMessage}")
                }
            }
        }
    }

    fun buildSrtSubtitles(): String = voiceoverService.buildSrtContent(activeScenes.value)

    fun buildFfmpegScript(): String {
        val project = activeProject.value ?: return ""
        return assembler.buildFfmpegAssemblyScript(project, activeScenes.value)
    }

    fun buildFreeWorkerScript(): String = VideoBackendClient.buildFreeWorkerServerScript()

    // --- Step 8 & 9: Final MP4 Assembly (On-Device Media3 OR Remote FFmpeg Worker) ---

    fun assembleFinalMp4() {
        val project = activeProject.value ?: return
        val scenes = activeScenes.value

        assemblyJob?.cancel()
        assemblyJob = viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    isAssemblingMp4 = true,
                    assemblyProgressPct = 0,
                    errorMessage = null,
                    statusMessage = "Assembling final MP4 on device with Media3..."
                )
            }
            repository.updateVideoProject(project.copy(jobStatus = VideoJobStatus.ASSEMBLING.id))

            val result = assembler.assembleFinalMp4(project, scenes) { pct ->
                _pipelineState.update { it.copy(assemblyProgressPct = pct) }
            }

            if (result.isSuccess) {
                val mp4 = result.getOrThrow()
                repository.updateVideoProject(
                    project.copy(
                        finalMp4Path = mp4.absolutePath,
                        jobStatus = VideoJobStatus.COMPLETED.id,
                        lastError = ""
                    )
                )
                _pipelineState.update {
                    it.copy(
                        isAssemblingMp4 = false,
                        assemblyProgressPct = 100,
                        statusMessage = "Final MP4 rendered & verified (${mp4.length() / 1024} KB)."
                    )
                }
            } else {
                val err = result.exceptionOrNull()?.localizedMessage ?: "MP4 assembly failed."
                repository.updateVideoProject(
                    project.copy(jobStatus = VideoJobStatus.PAUSED.id, lastError = err)
                )
                _pipelineState.update {
                    it.copy(
                        isAssemblingMp4 = false,
                        errorMessage = err
                    )
                }
            }
        }
    }

    fun assembleViaRemoteFfmpeg() {
        val project = activeProject.value ?: return
        val scenes = activeScenes.value
        if (project.backendUrl.isBlank() || project.backendServerMode != BackendServerMode.CUSTOM_WORKER.id) {
            _pipelineState.update {
                it.copy(errorMessage = "Remote FFmpeg assembly requires a connected Self-Hosted Worker URL.")
            }
            return
        }

        assemblyJob?.cancel()
        assemblyJob = viewModelScope.launch {
            _pipelineState.update {
                it.copy(
                    isAssemblingMp4 = true,
                    assemblyProgressPct = 20,
                    errorMessage = null,
                    statusMessage = "Uploading clips to remote FFmpeg worker for stitching..."
                )
            }
            repository.updateVideoProject(project.copy(jobStatus = VideoJobStatus.ASSEMBLING.id))

            val outDir = File(appContext.filesDir, "video_renders").apply { mkdirs() }
            val outFile = File(outDir, "final_video_${project.id}.mp4")
            val result = backendClient.assembleViaRemoteWorker(
                rawUrl = project.backendUrl,
                project = project,
                scenes = scenes,
                srtContent = buildSrtSubtitles(),
                outputFile = outFile
            )

            if (result.isSuccess) {
                val mp4 = result.getOrThrow()
                repository.updateVideoProject(
                    project.copy(
                        finalMp4Path = mp4.absolutePath,
                        jobStatus = VideoJobStatus.COMPLETED.id,
                        lastError = ""
                    )
                )
                _pipelineState.update {
                    it.copy(
                        isAssemblingMp4 = false,
                        assemblyProgressPct = 100,
                        statusMessage = "Remote FFmpeg MP4 rendered & verified (${mp4.length() / 1024} KB)."
                    )
                }
            } else {
                val err = result.exceptionOrNull()?.localizedMessage ?: "Remote FFmpeg assembly failed."
                repository.updateVideoProject(
                    project.copy(jobStatus = VideoJobStatus.PAUSED.id, lastError = err)
                )
                _pipelineState.update {
                    it.copy(
                        isAssemblingMp4 = false,
                        errorMessage = err
                    )
                }
            }
        }
    }
}
