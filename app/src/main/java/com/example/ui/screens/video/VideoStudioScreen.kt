package com.example.ui.screens.video

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoSceneEntity
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.SavedBackendConfigs
import com.example.ui.VideoPipelineUiState
import com.example.ui.components.GlassBadge
import com.example.ui.components.SelectableGlassChip
import com.example.ui.components.StudioGradientButton
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import com.example.util.ExportHelper
import com.example.video.GpuHealthInfo
import com.example.video.SceneClipStatus
import com.example.video.VideoAspectRatio
import com.example.video.VideoBackendModel
import com.example.video.VideoDurationOption
import com.example.video.VideoGenerationMode
import com.example.video.VideoJobStatus
import com.example.video.VideoVisualStyle
import java.io.File

@Composable
fun VideoStudioScreen(
    projects: List<VideoProjectEntity>,
    activeProject: VideoProjectEntity?,
    activeScenes: List<VideoSceneEntity>,
    gpuHealth: GpuHealthInfo,
    pipelineState: VideoPipelineUiState,
    onCreateProject: (String, String, VideoVisualStyle, VideoAspectRatio, VideoBackendModel, VideoGenerationMode, Int, VideoDurationOption) -> Unit,
    onOpenProject: (Long) -> Unit,
    onCloseProject: () -> Unit,
    onDeleteProject: (Long) -> Unit,
    onUpdateProject: ((VideoProjectEntity) -> VideoProjectEntity) -> Unit,
    onGenerateScript: () -> Unit,
    onBreakdownScenes: () -> Unit,
    onUpdateScenePrompt: (VideoSceneEntity, String) -> Unit,
    onSetSceneGenerationMode: (VideoSceneEntity, VideoGenerationMode) -> Unit,
    onSetSceneClipDuration: (VideoSceneEntity, Int) -> Unit,
    onRegenerateScenePrompt: (VideoSceneEntity) -> Unit,
    onRetrySceneClip: (VideoSceneEntity) -> Unit,
    onAttachReferenceImage: (VideoSceneEntity, Uri) -> Unit,
    onProbeGpu: () -> Unit,
    onTestSampleClip: () -> Unit,
    onStartOrResumeBatch: () -> Unit,
    onPauseBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onImportSceneClip: (VideoSceneEntity, Uri) -> Unit,
    onSynthesizeVoiceover: () -> Unit,
    onAttachLocalAudio: (Uri, Boolean) -> Unit,
    onAssembleMp4: () -> Unit,
    onAssembleRemoteFfmpeg: () -> Unit,
    onBuildSrt: () -> String,
    onBuildFfmpegScript: () -> String,
    onBuildWorkerScript: () -> String,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit,
    onDownloadMp4: (File) -> Unit,
    onShareMp4: (String, File) -> Unit,
    onDismissMessage: () -> Unit,
    textProviderConfigs: SavedBackendConfigs = SavedBackendConfigs(),
    onSelectTextProvider: (AiTextProviderMode) -> Unit = {},
    onGenerateSeo: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (activeProject == null) {
        VideoDashboardHome(
            projects = projects,
            pipelineError = pipelineState.errorMessage,
            onCreateProject = onCreateProject,
            onOpenProject = onOpenProject,
            onDeleteProject = onDeleteProject,
            onDismissError = onDismissMessage,
            modifier = modifier
        )
    } else {
        BackHandler(onBack = onCloseProject)
        ActiveVideoWorkspace(
            project = activeProject,
            scenes = activeScenes,
            gpuHealth = gpuHealth,
            pipelineState = pipelineState,
            onCloseProject = onCloseProject,
            onUpdateProject = onUpdateProject,
            onGenerateScript = onGenerateScript,
            onBreakdownScenes = onBreakdownScenes,
            onUpdateScenePrompt = onUpdateScenePrompt,
            onSetSceneGenerationMode = onSetSceneGenerationMode,
            onSetSceneClipDuration = onSetSceneClipDuration,
            onRegenerateScenePrompt = onRegenerateScenePrompt,
            onRetrySceneClip = onRetrySceneClip,
            onAttachReferenceImage = onAttachReferenceImage,
            onProbeGpu = onProbeGpu,
            onTestSampleClip = onTestSampleClip,
            onStartOrResumeBatch = onStartOrResumeBatch,
            onPauseBatch = onPauseBatch,
            onCancelBatch = onCancelBatch,
            onImportSceneClip = onImportSceneClip,
            onSynthesizeVoiceover = onSynthesizeVoiceover,
            onAttachLocalAudio = onAttachLocalAudio,
            onAssembleMp4 = onAssembleMp4,
            onAssembleRemoteFfmpeg = onAssembleRemoteFfmpeg,
            onBuildSrt = onBuildSrt,
            onBuildFfmpegScript = onBuildFfmpegScript,
            onBuildWorkerScript = onBuildWorkerScript,
            onCopyText = onCopyText,
            onDownloadText = onDownloadText,
            onDownloadMp4 = onDownloadMp4,
            onShareMp4 = onShareMp4,
            onDismissMessage = onDismissMessage,
            textProviderConfigs = textProviderConfigs,
            onSelectTextProvider = onSelectTextProvider,
            onGenerateSeo = onGenerateSeo,
            modifier = modifier
        )
    }
}

@Composable
private fun VideoDashboardHome(
    projects: List<VideoProjectEntity>,
    pipelineError: String?,
    onCreateProject: (String, String, VideoVisualStyle, VideoAspectRatio, VideoBackendModel, VideoGenerationMode, Int, VideoDurationOption) -> Unit,
    onOpenProject: (Long) -> Unit,
    onDeleteProject: (Long) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var titleInput by remember { mutableStateOf("") }
    var topicInput by remember { mutableStateOf("") }
    var selectedStyle by remember { mutableStateOf(VideoVisualStyle.REALISTIC_DOCUMENTARY) }
    var selectedRatio by remember { mutableStateOf(VideoAspectRatio.RATIO_16_9) }
    var selectedModel by remember { mutableStateOf(VideoBackendModel.WAN_2_2_TI2V_5B) }
    var selectedMode by remember { mutableStateOf(VideoGenerationMode.TEXT_TO_VIDEO) }
    var selectedClipDurationSec by remember { mutableIntStateOf(5) }
    var selectedTargetDuration by remember { mutableStateOf(VideoDurationOption.FIVE_MINUTES) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(
                        shape = RoundedCornerShape(24.dp),
                        borderAccent = ElectricViolet.copy(alpha = 0.45f)
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassBadge(
                        text = "FREE Open-Weight Video Suite",
                        accentColor = EmeraldGlow,
                        leadingIcon = Icons.Rounded.MovieCreation
                    )
                    GlassBadge(text = "1–20 Min • 10s Scenes", accentColor = CyanPulse)
                }
                Text(
                    text = "Text-to-Video Studio",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Produce 1 to 20 minute multi-scene videos with real Wan 2.2 & LTX-Video inference (Text-to-Video + Image-to-Video) on free ComfyUI, Hugging Face Spaces, or self-hosted GPU workers + FFmpeg/Media3 export.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        if (pipelineError != null) {
            item {
                PipelineBanner(
                    text = pipelineError,
                    isError = true,
                    onDismiss = onDismissError
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassPanel(shape = RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "New Multi-Scene Video Project",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )

                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text("Project Title (Optional)") },
                    placeholder = { Text("e.g., Secrets of Deep Ocean Bioluminescence", color = TextMuted) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = videoFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = topicInput,
                    onValueChange = { topicInput = it },
                    label = { Text("Video Prompt / Documentary Concept") },
                    placeholder = {
                        Text(
                            "Describe your ${selectedTargetDuration.label} story, subject, or visual narrative...",
                            color = TextMuted
                        )
                    },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    colors = videoFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_topic_input")
                )

                VideoDurationSettingsSection(
                    selectedDuration = selectedTargetDuration,
                    onSelectDuration = { selectedTargetDuration = it }
                )

                Text("Visual Style (6 Styles)", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoVisualStyle.entries.forEach { style ->
                        SelectableGlassChip(
                            label = style.label,
                            selected = selectedStyle == style,
                            accentColor = style.accentColor,
                            onClick = { selectedStyle = style },
                            modifier = Modifier.testTag("video_style_${style.id}")
                        )
                    }
                }

                Text("Generation Mode & Per-Scene Clip Length", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoGenerationMode.entries.forEach { mode ->
                        SelectableGlassChip(
                            label = mode.label,
                            selected = selectedMode == mode,
                            accentColor = CyanPulse,
                            onClick = { selectedMode = mode },
                            modifier = Modifier.testTag("video_mode_${mode.id}")
                        )
                    }
                    listOf(5, 8, 10).forEach { sec ->
                        SelectableGlassChip(
                            label = "${sec}s Clip",
                            selected = selectedClipDurationSec == sec,
                            accentColor = EmeraldGlow,
                            onClick = { selectedClipDurationSec = sec },
                            modifier = Modifier.testTag("video_dur_$sec")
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
                            selected = selectedRatio == ratio,
                            accentColor = CyanPulse,
                            onClick = { selectedRatio = ratio },
                            modifier = Modifier.testTag("video_ratio_${ratio.id}")
                        )
                    }
                }

                Text("Open-Weight Video Model", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VideoBackendModel.entries.forEach { model ->
                        SelectableGlassChip(
                            label = model.displayName,
                            selected = selectedModel == model,
                            accentColor = NeonAmethyst,
                            onClick = { selectedModel = model }
                        )
                    }
                }

                StudioGradientButton(
                    text = "Create ${selectedTargetDuration.shortLabel} Project (${selectedTargetDuration.sceneCount} Scenes)",
                    icon = Icons.Rounded.AutoAwesome,
                    onClick = {
                        onCreateProject(
                            titleInput,
                            topicInput,
                            selectedStyle,
                            selectedRatio,
                            selectedModel,
                            selectedMode,
                            selectedClipDurationSec,
                            selectedTargetDuration
                        )
                    },
                    enabled = topicInput.isNotBlank(),
                    testTag = "create_video_project_button"
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = NeonAmethyst,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Saved & Resumable Video Jobs",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                GlassBadge(text = "${projects.size} Jobs", accentColor = NeonAmethyst)
            }
        }

        if (projects.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(shape = RoundedCornerShape(18.dp), containerColor = GlassSurface)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "No video production jobs yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Create a project above. Scripts, sequential 10s scene prompts, completed clips, voiceover, and render progress stay saved locally so you can pause, retry failed scenes, and resume anytime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(projects, key = { it.id }) { project ->
                SavedVideoProjectCard(
                    project = project,
                    onOpen = { onOpenProject(project.id) },
                    onDelete = { onDeleteProject(project.id) }
                )
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun SavedVideoProjectCard(
    project: VideoProjectEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val style = VideoVisualStyle.fromId(project.styleId)
    val status = VideoJobStatus.fromId(project.jobStatus)
    val model = VideoBackendModel.fromId(project.backendModelId)
    val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(18.dp),
                containerColor = GlassSurfaceStrong.copy(alpha = 0.72f),
                borderAccent = style.accentColor.copy(alpha = 0.4f)
            )
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassBadge(text = style.label, accentColor = style.accentColor)
                GlassBadge(text = "${durationOption.shortLabel} • ${durationOption.sceneCount}sc", accentColor = CyanPulse)
                GlassBadge(
                    text = status.label,
                    accentColor = if (status == VideoJobStatus.COMPLETED) EmeraldGlow else NeonAmethyst
                )
            }
            Text(
                text = project.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${model.displayName} • ${project.aspectRatioId} • ${project.sceneDurationSec}s clips • ${ExportHelper.formatRelativeTime(project.updatedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }

        IconButton(onClick = onOpen) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Open or resume video job",
                tint = EmeraldGlow
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete video job",
                tint = RoseAlert
            )
        }
    }
}

@Composable
private fun ActiveVideoWorkspace(
    project: VideoProjectEntity,
    scenes: List<VideoSceneEntity>,
    gpuHealth: GpuHealthInfo,
    pipelineState: VideoPipelineUiState,
    onCloseProject: () -> Unit,
    onUpdateProject: ((VideoProjectEntity) -> VideoProjectEntity) -> Unit,
    onGenerateScript: () -> Unit,
    onBreakdownScenes: () -> Unit,
    onUpdateScenePrompt: (VideoSceneEntity, String) -> Unit,
    onSetSceneGenerationMode: (VideoSceneEntity, VideoGenerationMode) -> Unit,
    onSetSceneClipDuration: (VideoSceneEntity, Int) -> Unit,
    onRegenerateScenePrompt: (VideoSceneEntity) -> Unit,
    onRetrySceneClip: (VideoSceneEntity) -> Unit,
    onAttachReferenceImage: (VideoSceneEntity, Uri) -> Unit,
    onProbeGpu: () -> Unit,
    onTestSampleClip: () -> Unit,
    onStartOrResumeBatch: () -> Unit,
    onPauseBatch: () -> Unit,
    onCancelBatch: () -> Unit,
    onImportSceneClip: (VideoSceneEntity, Uri) -> Unit,
    onSynthesizeVoiceover: () -> Unit,
    onAttachLocalAudio: (Uri, Boolean) -> Unit,
    onAssembleMp4: () -> Unit,
    onAssembleRemoteFfmpeg: () -> Unit,
    onBuildSrt: () -> String,
    onBuildFfmpegScript: () -> String,
    onBuildWorkerScript: () -> String,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit,
    onDownloadMp4: (File) -> Unit,
    onShareMp4: (String, File) -> Unit,
    onDismissMessage: () -> Unit,
    textProviderConfigs: SavedBackendConfigs = SavedBackendConfigs(),
    onSelectTextProvider: (AiTextProviderMode) -> Unit = {},
    onGenerateSeo: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)
    val targetScenesCount = scenes.size.takeIf { it > 0 } ?: durationOption.sceneCount
    val completedScenesCount = scenes.count { it.status == SceneClipStatus.COMPLETED.id }
    val tabs = listOf(
        "1. Script",
        "2. Scenes ($completedScenesCount/$targetScenesCount)",
        "3. Model & GPU",
        "4. Audio & MP4"
    )

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCloseProject,
                modifier = Modifier.testTag("video_back_to_projects")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to video projects",
                    tint = TextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${VideoVisualStyle.fromId(project.styleId).label} • ${durationOption.shortLabel} ($targetScenesCount scenes) • ${project.aspectRatioId} • ${VideoJobStatus.fromId(project.jobStatus).label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonAmethyst
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                SelectableGlassChip(
                    label = label,
                    selected = activeTab == idx,
                    accentColor = ElectricViolet,
                    onClick = { activeTab = idx },
                    modifier = Modifier.testTag("video_tab_$idx")
                )
            }
        }

        val bannerText = pipelineState.errorMessage ?: pipelineState.statusMessage
        if (bannerText != null) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                PipelineBanner(
                    text = bannerText,
                    isError = pipelineState.errorMessage != null,
                    onDismiss = onDismissMessage
                )
            }
        }

        when (activeTab) {
            0 -> VideoScriptTab(
                project = project,
                pipelineState = pipelineState,
                onUpdateProject = onUpdateProject,
                onGenerateScript = onGenerateScript,
                onCopyText = onCopyText,
                onDownloadText = onDownloadText,
                onGoToScenes = { activeTab = 1 },
                textProviderConfigs = textProviderConfigs,
                onSelectTextProvider = onSelectTextProvider,
                onGenerateSeo = onGenerateSeo,
                modifier = Modifier.weight(1f)
            )
            1 -> VideoScenesTab(
                project = project,
                scenes = scenes,
                pipelineState = pipelineState,
                gpuHealth = gpuHealth,
                onBreakdownScenes = onBreakdownScenes,
                onUpdateScenePrompt = onUpdateScenePrompt,
                onSetSceneGenerationMode = onSetSceneGenerationMode,
                onSetSceneClipDuration = onSetSceneClipDuration,
                onRegenerateScenePrompt = onRegenerateScenePrompt,
                onRetrySceneClip = onRetrySceneClip,
                onAttachReferenceImage = onAttachReferenceImage,
                onStartOrResumeBatch = onStartOrResumeBatch,
                onPauseBatch = onPauseBatch,
                onCancelBatch = onCancelBatch,
                onImportSceneClip = onImportSceneClip,
                onGoToBackend = { activeTab = 2 },
                modifier = Modifier.weight(1f)
            )
            2 -> VideoBackendGpuTab(
                project = project,
                scenesCount = targetScenesCount,
                gpuHealth = gpuHealth,
                pipelineState = pipelineState,
                onUpdateProject = onUpdateProject,
                onProbeGpu = onProbeGpu,
                onTestSampleClip = onTestSampleClip,
                onBuildWorkerScript = onBuildWorkerScript,
                onCopyText = onCopyText,
                onDownloadText = onDownloadText,
                modifier = Modifier.weight(1f)
            )
            else -> VideoAudioAndRenderTab(
                project = project,
                scenes = scenes,
                gpuHealth = gpuHealth,
                pipelineState = pipelineState,
                onUpdateProject = onUpdateProject,
                onSynthesizeVoiceover = onSynthesizeVoiceover,
                onAttachLocalAudio = onAttachLocalAudio,
                onAssembleMp4 = onAssembleMp4,
                onAssembleRemoteFfmpeg = onAssembleRemoteFfmpeg,
                onBuildSrt = onBuildSrt,
                onBuildFfmpegScript = onBuildFfmpegScript,
                onCopyText = onCopyText,
                onDownloadText = onDownloadText,
                onDownloadMp4 = onDownloadMp4,
                onShareMp4 = onShareMp4,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun PipelineBanner(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val accent = if (isError) RoseAlert else EmeraldGlow
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isError) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = "Error",
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = accent,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun VideoDurationSettingsSection(
    selectedDuration: VideoDurationOption,
    onSelectDuration: (VideoDurationOption) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .glassPanel(
                shape = RoundedCornerShape(16.dp),
                containerColor = ObsidianElevated.copy(alpha = 0.65f),
                borderAccent = CyanPulse.copy(alpha = 0.35f)
            )
            .padding(12.dp)
            .testTag("video_duration_settings_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = CyanPulse,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Video Duration Settings",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
            }
            GlassBadge(
                text = "${selectedDuration.sceneCount} Scenes (10s each)",
                accentColor = EmeraldGlow
            )
        }

        VideoDurationOption.entries.chunked(3).forEach { rowOptions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowOptions.forEach { option ->
                    val isSelected = selectedDuration == option
                    Surface(
                        onClick = { if (enabled) onSelectDuration(option) },
                        enabled = enabled,
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) ElectricViolet.copy(alpha = 0.28f) else GlassSurface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) ElectricViolet else GlassBorderSubtle
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("video_duration_${option.minutes}m")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSelected) TextPrimary else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${option.sceneCount} scenes",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) CyanPulse else TextMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "Plan: ${selectedDuration.label} = ${selectedDuration.sceneCount} × 10s scenes (~${selectedDuration.estimatedWordCount} words). Remote video APIs generate 5–10s per clip (not unlimited single-shot video), so long documentaries are processed sequentially scene by scene.",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
    }
}

@Composable
fun videoFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ElectricViolet,
    unfocusedBorderColor = GlassBorderSubtle,
    focusedContainerColor = ObsidianElevated.copy(alpha = 0.6f),
    unfocusedContainerColor = ObsidianElevated.copy(alpha = 0.45f),
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = NeonAmethyst,
    unfocusedLabelColor = TextSecondary
)
