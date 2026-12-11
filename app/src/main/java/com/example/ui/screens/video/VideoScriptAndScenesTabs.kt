package com.example.ui.screens.video

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoSceneEntity
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.SavedBackendConfigs
import com.example.ui.VideoPipelineUiState
import com.example.ui.components.GlassActionChip
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiveStreamingDot
import com.example.ui.components.SelectableGlassChip
import com.example.ui.components.StudioGradientButton
import com.example.ui.theme.AmberSpark
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import com.example.video.GpuHealthInfo
import com.example.video.SceneClipStatus
import com.example.video.VideoAspectRatio
import com.example.video.VideoDurationOption
import com.example.video.VideoGenerationMode
import com.example.video.VideoScriptPlanner
import com.example.video.VideoVisualStyle
import java.io.File

@Composable
fun VideoScriptTab(
    project: VideoProjectEntity,
    pipelineState: VideoPipelineUiState,
    onUpdateProject: ((VideoProjectEntity) -> VideoProjectEntity) -> Unit,
    onGenerateScript: () -> Unit,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit,
    onGoToScenes: () -> Unit,
    textProviderConfigs: SavedBackendConfigs = SavedBackendConfigs(),
    onSelectTextProvider: (AiTextProviderMode) -> Unit = {},
    onGenerateSeo: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeTextMode = AiTextProviderMode.fromId(textProviderConfigs.aiTextProviderModeId)
    val activeStyle = VideoVisualStyle.fromId(project.styleId)
    val activeRatio = VideoAspectRatio.fromId(project.aspectRatioId)
    val activeGenMode = VideoGenerationMode.fromId(project.generationMode)
    val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)
    val durationTitle = durationOption.label.replaceFirstChar { it.uppercase() }
    val canChangeDuration = !pipelineState.isStreamingScript &&
        !pipelineState.isBreakingScenes &&
        !pipelineState.isGeneratingBatch
    val displayScript = if (pipelineState.isStreamingScript) {
        pipelineState.streamingScriptPreview
    } else {
        project.fullScript
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VideoDurationSettingsSection(
                selectedDuration = durationOption,
                onSelectDuration = { chosen ->
                    onUpdateProject { it.copy(targetDurationSec = chosen.totalDurationSec) }
                },
                enabled = canChangeDuration
            )

            Text("Visual Style", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VideoVisualStyle.entries.forEach { style ->
                    SelectableGlassChip(
                        label = style.label,
                        selected = activeStyle == style,
                        accentColor = style.accentColor,
                        onClick = { onUpdateProject { it.copy(styleId = style.id) } }
                    )
                }
            }

            Text("Aspect Ratio", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VideoAspectRatio.entries.forEach { ratio ->
                    SelectableGlassChip(
                        label = ratio.label,
                        selected = activeRatio == ratio,
                        accentColor = CyanPulse,
                        onClick = { onUpdateProject { it.copy(aspectRatioId = ratio.id) } }
                    )
                }
            }

            Text("Default Video Mode & Per-Scene Clip Length (5–10s)", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VideoGenerationMode.entries.forEach { mode ->
                    SelectableGlassChip(
                        label = mode.label,
                        selected = activeGenMode == mode,
                        accentColor = NeonAmethyst,
                        onClick = { onUpdateProject { it.copy(generationMode = mode.id) } }
                    )
                }
                listOf(5, 8, 10).forEach { sec ->
                    SelectableGlassChip(
                        label = "${sec}s Clip",
                        selected = project.sceneDurationSec == sec,
                        accentColor = EmeraldGlow,
                        onClick = { onUpdateProject { it.copy(sceneDurationSec = sec) } }
                    )
                }
            }

            Text("AI Script & SEO Text Provider", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiTextProviderMode.entries.forEach { mode ->
                    SelectableGlassChip(
                        label = mode.label,
                        selected = activeTextMode == mode,
                        accentColor = if (mode == AiTextProviderMode.FREELMAPI) CyanPulse else ElectricViolet,
                        onClick = { onSelectTextProvider(mode) },
                        modifier = Modifier.testTag("video_text_provider_${mode.id}")
                    )
                }
            }
            if (activeTextMode != AiTextProviderMode.FIREBASE_GEMINI) {
                val urlNote = if (textProviderConfigs.freeLlmBaseUrl.isBlank()) {
                    "FreeLLMAPI URL not set — configure it in API Settings (or Auto mode will use Gemini)."
                } else {
                    "FreeLLMAPI (${textProviderConfigs.freeLlmModel}) • fallback=${if (textProviderConfigs.freeLlmAutoFallback) textProviderConfigs.freeLlmFallbackModel else "off"}"
                }
                Text(
                    text = urlNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (textProviderConfigs.freeLlmBaseUrl.isBlank()) AmberSpark else CyanPulse
                )
            }

            StudioGradientButton(
                text = if (pipelineState.isStreamingScript) {
                    "Writing $durationTitle Script..."
                } else {
                    "Generate $durationTitle Script (${durationOption.sceneCount} Scenes)"
                },
                icon = Icons.Rounded.AutoAwesome,
                isLoading = pipelineState.isStreamingScript,
                enabled = !pipelineState.isStreamingScript,
                onClick = onGenerateScript,
                testTag = "generate_5min_script_button"
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(20.dp), containerColor = GlassSurfaceStrong)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "$durationTitle Script (~${durationOption.estimatedWordCount} words)",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                if (pipelineState.isStreamingScript) {
                    LiveStreamingDot()
                }
            }

            OutlinedTextField(
                value = displayScript,
                onValueChange = { updated ->
                    if (!pipelineState.isStreamingScript) {
                        onUpdateProject { it.copy(fullScript = updated) }
                    }
                },
                placeholder = {
                    Text(
                        "Tap 'Generate $durationTitle Script' above or paste your own narration script...",
                        color = TextMuted
                    )
                },
                minLines = 8,
                maxLines = 18,
                shape = RoundedCornerShape(14.dp),
                colors = videoFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("video_script_editor")
            )

            if (displayScript.isNotBlank() && !pipelineState.isStreamingScript) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionChip(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy",
                        onClick = { onCopyText(displayScript) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassActionChip(
                        icon = Icons.Rounded.Download,
                        label = "Download .md",
                        onClick = {
                            onDownloadText("video_script", "${project.title}_script.md", displayScript)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                StudioGradientButton(
                    text = "Next: Break into ${durationOption.sceneCount} Timestamped Scenes",
                    icon = Icons.Rounded.Splitscreen,
                    onClick = onGoToScenes,
                    testTag = "go_to_scenes_button"
                )
            }
        }

        // Titles, Description & SEO Metadata Card (powered by FreeLLMAPI or Gemini)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(20.dp), containerColor = GlassSurfaceStrong)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Titles, Description & SEO",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                if (pipelineState.seoModelUsed.isNotBlank()) {
                    GlassBadge(text = pipelineState.seoModelUsed, accentColor = EmeraldGlow)
                }
            }
            Text(
                text = "Generate 5 high-CTR titles, SEO-optimized description, timestamp chapters, and search tags for this documentary using ${activeTextMode.label}.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            StudioGradientButton(
                text = if (pipelineState.isGeneratingSeo) {
                    "Generating Titles & SEO..."
                } else {
                    "Generate Titles, Description & SEO"
                },
                icon = Icons.Rounded.AutoAwesome,
                isLoading = pipelineState.isGeneratingSeo,
                enabled = !pipelineState.isGeneratingSeo && project.topicPrompt.isNotBlank(),
                onClick = onGenerateSeo,
                testTag = "generate_video_seo_button"
            )
            if (pipelineState.generatedSeoText.isNotBlank()) {
                OutlinedTextField(
                    value = pipelineState.generatedSeoText,
                    onValueChange = {},
                    readOnly = true,
                    minLines = 6,
                    maxLines = 16,
                    shape = RoundedCornerShape(14.dp),
                    colors = videoFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_seo_output")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionChip(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy SEO",
                        onClick = { onCopyText(pipelineState.generatedSeoText) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassActionChip(
                        icon = Icons.Rounded.Download,
                        label = "Download .md",
                        onClick = {
                            onDownloadText("video_seo", "${project.title}_seo.md", pipelineState.generatedSeoText)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun VideoScenesTab(
    project: VideoProjectEntity,
    scenes: List<VideoSceneEntity>,
    pipelineState: VideoPipelineUiState,
    gpuHealth: GpuHealthInfo,
    onBreakdownScenes: () -> Unit,
    onUpdateScenePrompt: (VideoSceneEntity, String) -> Unit,
    onSetSceneGenerationMode: (VideoSceneEntity, VideoGenerationMode) -> Unit,
    onSetSceneClipDuration: (VideoSceneEntity, Int) -> Unit,
    onRegenerateScenePrompt: (VideoSceneEntity) -> Unit,
    onRetrySceneClip: (VideoSceneEntity) -> Unit,
    onAttachReferenceImage: (VideoSceneEntity, Uri) -> Unit,
    onStartOrResumeBatch: () -> Unit,
    onPauseBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onImportSceneClip: (VideoSceneEntity, Uri) -> Unit,
    onGoToBackend: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingVideoImportScene by remember { mutableStateOf<VideoSceneEntity?>(null) }
    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = pendingVideoImportScene
        pendingVideoImportScene = null
        if (uri != null && target != null) {
            onImportSceneClip(target, uri)
        }
    }

    var pendingRefImageScene by remember { mutableStateOf<VideoSceneEntity?>(null) }
    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val target = pendingRefImageScene
        pendingRefImageScene = null
        if (uri != null && target != null) {
            onAttachReferenceImage(target, uri)
        }
    }

    val completedCount = scenes.count { it.status == SceneClipStatus.COMPLETED.id }
    val failedCount = scenes.count { it.status == SceneClipStatus.FAILED.id }
    val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
    val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)
    val expectedScenes = durationOption.sceneCount
    val totalScenes = if (scenes.isNotEmpty()) scenes.size else expectedScenes

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(shape = RoundedCornerShape(20.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Scene & Clip Production", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            text = "${durationOption.label} • $expectedScenes × 10s scenes",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (failedCount > 0) {
                            GlassBadge(text = "$failedCount Failed", accentColor = RoseAlert)
                        }
                        GlassBadge(
                            text = "$completedCount / $totalScenes Clips",
                            accentColor = if (scenes.isNotEmpty() && completedCount == scenes.size) EmeraldGlow else NeonAmethyst
                        )
                    }
                }

                if (pipelineState.isBreakingScenes) {
                    val breakdownTotal = pipelineState.sceneBreakdownTotalCount.coerceAtLeast(expectedScenes)
                    val breakdownDone = pipelineState.sceneBreakdownGeneratedCount.coerceIn(0, breakdownTotal)
                    LinearProgressIndicator(
                        progress = { (breakdownDone.toFloat() / breakdownTotal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        color = CyanPulse,
                        trackColor = ObsidianElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = "Generating scene prompts: $breakdownDone / $breakdownTotal scenes...",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse
                    )
                } else if (scenes.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { (completedCount.toFloat() / scenes.size.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        color = EmeraldGlow,
                        trackColor = ObsidianElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    val progressLabel = if (pipelineState.isGeneratingBatch && pipelineState.activeSceneIndex != null) {
                        "Processing Scene ${pipelineState.activeSceneIndex + 1} of ${scenes.size} sequentially ($completedCount/${scenes.size} clips ready)..."
                    } else {
                        "Scene Progress: $completedCount of ${scenes.size} scenes ready • Sequential 10s scene pipeline"
                    }
                    Text(
                        text = progressLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (pipelineState.isGeneratingBatch) CyanPulse else TextSecondary
                    )
                }

                StudioGradientButton(
                    text = if (pipelineState.isBreakingScenes) {
                        val breakdownTotal = pipelineState.sceneBreakdownTotalCount.coerceAtLeast(expectedScenes)
                        "Building ${pipelineState.sceneBreakdownGeneratedCount}/$breakdownTotal Scenes..."
                    } else if (scenes.isEmpty()) {
                        "Break Script into $expectedScenes Scenes (${durationOption.shortLabel})"
                    } else {
                        "Rebuild $expectedScenes Timestamped Scenes (${durationOption.shortLabel})"
                    },
                    icon = Icons.Rounded.Splitscreen,
                    isLoading = pipelineState.isBreakingScenes,
                    enabled = !pipelineState.isBreakingScenes && !pipelineState.isGeneratingBatch && project.fullScript.isNotBlank(),
                    onClick = onBreakdownScenes,
                    testTag = "breakdown_scenes_button"
                )

                if (scenes.isNotEmpty()) {
                    if (pipelineState.isGeneratingBatch) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onPauseBatch,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pause_batch_button")
                            ) {
                                Icon(Icons.Rounded.Pause, contentDescription = "Pause batch", tint = NeonAmethyst)
                                Spacer(Modifier.width(6.dp))
                                Text("Pause", color = NeonAmethyst)
                            }
                            OutlinedButton(
                                onClick = onCancelBatch,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("cancel_batch_button")
                            ) {
                                Icon(Icons.Rounded.Cancel, contentDescription = "Cancel batch", tint = RoseAlert)
                                Spacer(Modifier.width(6.dp))
                                Text("Cancel", color = RoseAlert)
                            }
                        }
                    } else {
                        StudioGradientButton(
                            text = if (completedCount in 1 until scenes.size) {
                                "Resume Sequential Batch ($completedCount/${scenes.size} Saved)"
                            } else {
                                "Generate ${scenes.size} Scenes Sequentially"
                            },
                            icon = Icons.Rounded.PlayArrow,
                            onClick = onStartOrResumeBatch,
                            testTag = "start_resume_batch_button"
                        )
                    }

                    if (!gpuHealth.isConnected) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianElevated.copy(alpha = 0.7f))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Connect a Hugging Face Space, ComfyUI, or GPU Worker URL to render real Wan 2.2 / LTX-Video clips.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "GPU Setup →",
                                style = MaterialTheme.typography.labelLarge,
                                color = CyanPulse,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(CyanPulse.copy(alpha = 0.14f))
                                    .clickable(onClick = onGoToBackend)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        items(scenes, key = { it.id }) { scene ->
            val isActiveScene = pipelineState.activeSceneIndex == scene.sceneIndex
            SceneCard(
                scene = scene,
                aspectRatio = ratio,
                defaultClipDurationSec = project.sceneDurationSec,
                isRefreshingPrompt = isActiveScene && !pipelineState.isGeneratingBatch,
                isBusy = pipelineState.isGeneratingBatch || isActiveScene,
                onPromptChange = { updated -> onUpdateScenePrompt(scene, updated) },
                onModeChange = { mode -> onSetSceneGenerationMode(scene, mode) },
                onDurationChange = { sec -> onSetSceneClipDuration(scene, sec) },
                onRefreshPrompt = { onRegenerateScenePrompt(scene) },
                onRetryClip = { onRetrySceneClip(scene) },
                onPickRefImage = {
                    pendingRefImageScene = scene
                    pickImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onImportMp4 = {
                    pendingVideoImportScene = scene
                    pickVideoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                }
            )
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun SceneCard(
    scene: VideoSceneEntity,
    aspectRatio: VideoAspectRatio,
    defaultClipDurationSec: Int,
    isRefreshingPrompt: Boolean,
    isBusy: Boolean,
    onPromptChange: (String) -> Unit,
    onModeChange: (VideoGenerationMode) -> Unit,
    onDurationChange: (Int) -> Unit,
    onRefreshPrompt: () -> Unit,
    onRetryClip: () -> Unit,
    onPickRefImage: () -> Unit,
    onImportMp4: () -> Unit
) {
    var promptDraft by remember(scene.id, scene.videoPrompt) { mutableStateOf(scene.videoPrompt) }
    var showPreview by remember(scene.id, scene.clipLocalPath) { mutableStateOf(false) }

    val status = SceneClipStatus.fromId(scene.status)
    val sceneMode = VideoGenerationMode.fromId(scene.generationMode)
    val clipSec = scene.clipDurationSec.takeIf { it in 5..10 } ?: defaultClipDurationSec.coerceIn(5, 10)
    val clipFile = remember(scene.clipLocalPath) {
        scene.clipLocalPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
    }

    val statusColor = when (status) {
        SceneClipStatus.COMPLETED -> EmeraldGlow
        SceneClipStatus.GENERATING -> CyanPulse
        SceneClipStatus.FAILED -> RoseAlert
        SceneClipStatus.PENDING -> TextMuted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(18.dp),
                containerColor = GlassSurfaceStrong.copy(alpha = 0.72f),
                borderAccent = when (status) {
                    SceneClipStatus.COMPLETED -> EmeraldGlow.copy(alpha = 0.45f)
                    SceneClipStatus.FAILED -> RoseAlert.copy(alpha = 0.55f)
                    else -> GlassBorder
                }
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassBadge(text = "Scene ${scene.sceneIndex + 1}", accentColor = ElectricViolet)
                Text(
                    text = "${VideoScriptPlanner.formatTime(scene.startSec)}–${VideoScriptPlanner.formatTime(scene.endSec)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanPulse
                )
            }
            GlassBadge(text = status.label, accentColor = statusColor)
        }

        Text(
            text = scene.narrationText,
            style = MaterialTheme.typography.bodySmall,
            color = TextPrimary
        )

        // Per-scene Generation Mode (T2V / I2V) + Duration (5s / 8s / 10s)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VideoGenerationMode.entries.forEach { mode ->
                SelectableGlassChip(
                    label = mode.shortLabel,
                    selected = sceneMode == mode,
                    accentColor = CyanPulse,
                    onClick = { onModeChange(mode) }
                )
            }
            listOf(5, 8, 10).forEach { sec ->
                SelectableGlassChip(
                    label = "${sec}s",
                    selected = clipSec == sec,
                    accentColor = EmeraldGlow,
                    onClick = { onDurationChange(sec) }
                )
            }
        }

        if (sceneMode == VideoGenerationMode.IMAGE_TO_VIDEO) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassActionChip(
                    icon = Icons.Rounded.Image,
                    label = if (scene.referenceImagePath.isNotBlank()) "Change Start Image" else "Attach Start Image (I2V)",
                    accentColor = NeonAmethyst,
                    onClick = onPickRefImage,
                    modifier = Modifier.weight(1f)
                )
                if (scene.referenceImagePath.isNotBlank()) {
                    GlassBadge(text = File(scene.referenceImagePath).name.take(16), accentColor = EmeraldGlow)
                }
            }
        }

        OutlinedTextField(
            value = promptDraft,
            onValueChange = {
                promptDraft = it
                onPromptChange(it)
            },
            label = { Text("Wan 2.2 / LTX-Video Prompt (${sceneMode.shortLabel})") },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
            minLines = 2,
            maxLines = 5,
            shape = RoundedCornerShape(12.dp),
            colors = videoFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )

        if (scene.errorMessage.isNotBlank()) {
            Text(
                text = scene.errorMessage,
                style = MaterialTheme.typography.labelSmall,
                color = RoseAlert
            )
        }

        if (clipFile != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Verified MP4 (${scene.clipSource}): ${clipFile.name} (${clipFile.length() / 1024} KB)",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldGlow,
                    modifier = Modifier.weight(1f)
                )
                GlassActionChip(
                    icon = Icons.Rounded.Visibility,
                    label = if (showPreview) "Hide Clip" else "Preview Clip",
                    accentColor = CyanPulse,
                    onClick = { showPreview = !showPreview }
                )
            }

            if (showPreview) {
                VideoMp4PreviewPlayer(
                    mp4File = clipFile,
                    aspectRatio = aspectRatio
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassActionChip(
                icon = Icons.Rounded.Refresh,
                label = if (isRefreshingPrompt) "Refreshing..." else "New Prompt",
                onClick = onRefreshPrompt,
                modifier = Modifier.weight(1f)
            )
            GlassActionChip(
                icon = Icons.Rounded.Replay,
                label = if (status == SceneClipStatus.FAILED) "Retry Clip" else "Render Clip",
                accentColor = if (status == SceneClipStatus.FAILED) RoseAlert else NeonAmethyst,
                onClick = { if (!isBusy) onRetryClip() },
                modifier = Modifier.weight(1f).testTag("retry_scene_${scene.sceneIndex}")
            )
            GlassActionChip(
                icon = Icons.Rounded.UploadFile,
                label = if (clipFile != null) "Replace" else "Import",
                accentColor = CyanPulse,
                onClick = onImportMp4,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
