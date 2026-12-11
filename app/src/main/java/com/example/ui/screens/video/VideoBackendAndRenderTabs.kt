package com.example.ui.screens.video

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoSceneEntity
import com.example.ui.VideoPipelineUiState
import com.example.ui.components.GlassActionChip
import com.example.ui.components.GlassBadge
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
import com.example.video.BackendServerMode
import com.example.video.GpuHealthInfo
import com.example.video.SceneClipStatus
import com.example.video.VideoAspectRatio
import com.example.video.VideoBackendModel
import com.example.video.VideoDurationOption
import java.io.File

@Composable
fun VideoBackendGpuTab(
    project: VideoProjectEntity,
    scenesCount: Int,
    gpuHealth: GpuHealthInfo,
    pipelineState: VideoPipelineUiState,
    onUpdateProject: ((VideoProjectEntity) -> VideoProjectEntity) -> Unit,
    onProbeGpu: () -> Unit,
    onTestSampleClip: () -> Unit,
    onBuildWorkerScript: () -> String,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeModel = VideoBackendModel.fromId(project.backendModelId)
    val activeMode = BackendServerMode.fromId(project.backendServerMode)
    val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)
    val scaleFactor = project.sceneDurationSec.coerceIn(5, 10) / 10.0
    val estMinutes = ((scenesCount * activeModel.estimatedSecPer10sClip * scaleFactor) / 60.0).coerceAtLeast(1.0)
    var showWorkerCode by remember { mutableStateOf(false) }
    val workerScript = remember { onBuildWorkerScript() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Real GPU Availability, Queue & Free Limits Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(
                    shape = RoundedCornerShape(20.dp),
                    containerColor = GlassSurfaceStrong,
                    borderAccent = if (gpuHealth.gpuAvailable) EmeraldGlow.copy(alpha = 0.55f) else AmberSpark.copy(alpha = 0.45f)
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = if (gpuHealth.gpuAvailable) EmeraldGlow else AmberSpark,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("GPU Status, Queue & Limits", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                GlassBadge(
                    text = if (gpuHealth.gpuAvailable) "GPU Ready" else if (gpuHealth.isConnected) "CPU / Low VRAM" else "Disconnected",
                    accentColor = if (gpuHealth.gpuAvailable) EmeraldGlow else RoseAlert
                )
            }

            Text(text = gpuHealth.gpuName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(text = "VRAM: ${gpuHealth.vramSummary}", style = MaterialTheme.typography.labelSmall, color = CyanPulse)
            Text(text = "Model: ${gpuHealth.loadedModelsSummary}", style = MaterialTheme.typography.labelSmall, color = NeonAmethyst)
            Text(text = gpuHealth.queueSummary, style = MaterialTheme.typography.labelSmall, color = AmberSpark)
            Text(text = gpuHealth.statusDetail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(
                text = gpuHealth.freeGpuLimitNote,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Text(
                text = "Est. ${durationOption.shortLabel} sequential batch ($scenesCount × ${project.sceneDurationSec}s clips) on ${activeModel.displayName}: ~${String.format("%.0f", estMinutes)} mins on recommended CUDA GPU.",
                style = MaterialTheme.typography.labelSmall,
                color = EmeraldGlow
            )
        }

        // Endpoint Configuration (Custom Worker / ComfyUI / Hugging Face Space)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Free Remote GPU Backend", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(
                text = "Zero paid APIs or automatic cloud billing. Connect a self-hosted GPU worker, ComfyUI server, or free Hugging Face Space.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BackendServerMode.entries.forEach { mode ->
                    SelectableGlassChip(
                        label = mode.label,
                        selected = activeMode == mode,
                        accentColor = ElectricViolet,
                        onClick = { onUpdateProject { it.copy(backendServerMode = mode.id) } },
                        modifier = Modifier.testTag("server_mode_${mode.id}")
                    )
                }
            }

            OutlinedTextField(
                value = project.backendUrl,
                onValueChange = { url -> onUpdateProject { it.copy(backendUrl = url) } },
                label = {
                    Text(
                        if (activeMode == BackendServerMode.FAL_AI) "fal.ai Queue Base URL (Optional)"
                        else "Worker / ComfyUI / HF Space URL"
                    )
                },
                placeholder = { Text(activeMode.endpointHint, color = TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = videoFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backend_url_input")
            )

            if (activeMode == BackendServerMode.FAL_AI) {
                Text(
                    text = "Uses FAL_KEY from AI Studio Secrets via BuildConfig (leave URL blank for https://queue.fal.run). Switch modes anytime for $0 local/Space inference.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberSpark
                )
            }

            StudioGradientButton(
                text = if (gpuHealth.isChecking) "Probing GPU & Queue..." else "Test GPU Connection & Queue",
                icon = Icons.Rounded.WifiFind,
                isLoading = gpuHealth.isChecking,
                enabled = !gpuHealth.isChecking && !pipelineState.isTestingSampleClip,
                onClick = onProbeGpu,
                testTag = "probe_gpu_button"
            )

            StudioGradientButton(
                text = if (pipelineState.isTestingSampleClip) "Generating & Verifying 5s Clip..." else "Test Real 5s Video Clip Generation",
                icon = Icons.Rounded.PlayArrow,
                isLoading = pipelineState.isTestingSampleClip,
                enabled = !pipelineState.isTestingSampleClip && !gpuHealth.isChecking &&
                    (project.backendUrl.isNotBlank() || activeMode == BackendServerMode.FAL_AI),
                onClick = onTestSampleClip,
                testTag = "test_5s_clip_button"
            )

            // Expandable free self-hosted Python worker script
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated.copy(alpha = 0.7f))
                    .clickable { showWorkerCode = !showWorkerCode }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Free Python GPU Worker (Wan 2.2 + LTX + FFmpeg)", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                }
                Text(if (showWorkerCode) "Hide" else "Setup", style = MaterialTheme.typography.labelSmall, color = CyanPulse)
            }

            if (showWorkerCode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianElevated)
                        .padding(12.dp)
                ) {
                    Text(
                        text = workerScript,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = TextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionChip(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy worker.py",
                        onClick = { onCopyText(workerScript) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassActionChip(
                        icon = Icons.Rounded.Download,
                        label = "Download .py",
                        onClick = { onDownloadText("worker", "worker_server.py", workerScript) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Open-Weight Model Specs (Wan 2.2 & LTX-Video)
        Text(
            text = "Open-Weight Video Models (T2V + I2V)",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        VideoBackendModel.entries.forEach { model ->
            val selected = activeModel == model
            Surface(
                onClick = { onUpdateProject { it.copy(backendModelId = model.id) } },
                shape = RoundedCornerShape(18.dp),
                color = if (selected) ElectricViolet.copy(alpha = 0.2f) else GlassSurfaceStrong.copy(alpha = 0.65f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) ElectricViolet else GlassBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(model.displayName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        if (selected) {
                            GlassBadge(text = "Active", accentColor = EmeraldGlow, leadingIcon = Icons.Rounded.CheckCircle)
                        } else {
                            GlassBadge(text = model.familyName, accentColor = NeonAmethyst)
                        }
                    }
                    Text("Repo: ${model.repoUrl}", style = MaterialTheme.typography.labelSmall, color = CyanPulse)
                    Text("HF Space Hint: ${model.hfSpaceHint} • ${model.licenseSummary}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text("VRAM: ${model.vramRequirement} • ${model.resolutionNote}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun VideoAudioAndRenderTab(
    project: VideoProjectEntity,
    scenes: List<VideoSceneEntity>,
    gpuHealth: GpuHealthInfo,
    pipelineState: VideoPipelineUiState,
    onUpdateProject: ((VideoProjectEntity) -> VideoProjectEntity) -> Unit,
    onSynthesizeVoiceover: () -> Unit,
    onAttachLocalAudio: (Uri, Boolean) -> Unit,
    onAssembleMp4: () -> Unit,
    onAssembleRemoteFfmpeg: () -> Unit,
    onBuildSrt: () -> String,
    onBuildFfmpegScript: () -> String,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit,
    onDownloadMp4: (File) -> Unit,
    onShareMp4: (String, File) -> Unit,
    modifier: Modifier = Modifier
) {
    val pickVoiceoverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) onAttachLocalAudio(uri, false) }

    val pickMusicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) onAttachLocalAudio(uri, true) }

    val srtContent = remember(scenes) { onBuildSrt() }
    val ffmpegScript = remember(project, scenes) { onBuildFfmpegScript() }
    val readyClips = scenes.count { it.status == SceneClipStatus.COMPLETED.id }
    val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
    val finalMp4 = remember(project.finalMp4Path) {
        if (project.finalMp4Path.isNotBlank()) File(project.finalMp4Path).takeIf { it.exists() } else null
    }
    var showFfmpegCode by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Voiceover Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = NeonAmethyst)
                    Spacer(Modifier.width(8.dp))
                    Text("1. Free Voiceover", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                GlassBadge(
                    text = if (project.voiceoverUri.isNotBlank()) "Audio Ready" else "Optional",
                    accentColor = if (project.voiceoverUri.isNotBlank()) EmeraldGlow else TextMuted
                )
            }

            StudioGradientButton(
                text = if (pipelineState.isSynthesizingVoiceover) "Synthesizing..." else "Generate Free TTS (.wav)",
                icon = Icons.Rounded.GraphicEq,
                isLoading = pipelineState.isSynthesizingVoiceover,
                enabled = !pipelineState.isSynthesizingVoiceover,
                onClick = onSynthesizeVoiceover,
                testTag = "synthesize_tts_button"
            )

            GlassActionChip(
                icon = Icons.Rounded.AudioFile,
                label = "Or Import Voiceover Audio",
                onClick = { pickVoiceoverLauncher.launch("audio/*") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Subtitles & Background Music Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = CyanPulse)
                    Spacer(Modifier.width(8.dp))
                    Text("2. Subtitles & Music", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                Switch(
                    checked = project.subtitlesEnabled,
                    onCheckedChange = { enabled -> onUpdateProject { it.copy(subtitlesEnabled = enabled) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = ElectricViolet)
                )
            }

            if (srtContent.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionChip(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy .SRT",
                        onClick = { onCopyText(srtContent) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassActionChip(
                        icon = Icons.Rounded.Download,
                        label = "Download .SRT",
                        onClick = { onDownloadText("subtitles", "${project.title}_subtitles.srt", srtContent) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            GlassActionChip(
                icon = Icons.Rounded.MusicNote,
                label = if (project.musicUri.isNotBlank()) "Replace Background Music" else "Attach Background Music (Optional)",
                accentColor = if (project.musicUri.isNotBlank()) EmeraldGlow else TextPrimary,
                onClick = { pickMusicLauncher.launch("audio/*") },
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Music Mix Volume: ${(project.musicVolume * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            Slider(
                value = project.musicVolume,
                onValueChange = { vol -> onUpdateProject { it.copy(musicVolume = vol) } },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = NeonAmethyst, activeTrackColor = ElectricViolet)
            )
        }

        // Media3 On-Device MP4 Assembly + Remote FFmpeg Worker + FFmpeg Script
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glassPanel(shape = RoundedCornerShape(20.dp), containerColor = GlassSurfaceStrong)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = EmeraldGlow)
                    Spacer(Modifier.width(8.dp))
                    Text("3. Assemble & Export MP4", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                GlassBadge(text = "${ratio.label} (${readyClips}/${scenes.size} clips)", accentColor = CyanPulse)
            }

            if (pipelineState.isAssemblingMp4) {
                LinearProgressIndicator(
                    progress = { pipelineState.assemblyProgressPct / 100f },
                    color = EmeraldGlow,
                    trackColor = ObsidianElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Text(
                    text = "Assembling MP4: ${pipelineState.assemblyProgressPct}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldGlow
                )
            }

            StudioGradientButton(
                text = if (pipelineState.isAssemblingMp4) "Assembling MP4..." else "Assemble Final MP4 On-Device (${ratio.id})",
                icon = Icons.Rounded.Movie,
                isLoading = pipelineState.isAssemblingMp4,
                enabled = !pipelineState.isAssemblingMp4 && readyClips > 0,
                onClick = onAssembleMp4,
                testTag = "assemble_mp4_button"
            )

            if (project.backendServerMode == BackendServerMode.CUSTOM_WORKER.id && project.backendUrl.isNotBlank()) {
                GlassActionChip(
                    icon = Icons.Rounded.CloudUpload,
                    label = if (gpuHealth.ffmpegAvailable) "Assemble via Remote FFmpeg Worker" else "Try Remote FFmpeg Worker",
                    accentColor = CyanPulse,
                    onClick = { if (!pipelineState.isAssemblingMp4 && readyClips > 0) onAssembleRemoteFfmpeg() },
                    modifier = Modifier.fillMaxWidth().testTag("assemble_remote_ffmpeg_button")
                )
            }

            if (readyClips == 0) {
                Text(
                    text = "Generate or import at least 1 scene MP4 clip in the Scenes tab to assemble an MP4, or export the FFmpeg pipeline script below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }

            if (finalMp4 != null) {
                VideoMp4PreviewPlayer(
                    mp4File = finalMp4,
                    aspectRatio = ratio
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionChip(
                        icon = Icons.Rounded.Download,
                        label = "Save MP4",
                        accentColor = EmeraldGlow,
                        onClick = { onDownloadMp4(finalMp4) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassActionChip(
                        icon = Icons.Rounded.Share,
                        label = "Share MP4",
                        accentColor = CyanPulse,
                        onClick = { onShareMp4(project.title, finalMp4) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // FFmpeg Assembly Command / Script Export
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated.copy(alpha = 0.7f))
                    .clickable { showFfmpegCode = !showFfmpegCode }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = NeonAmethyst, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("FFmpeg Assembly Script (Server / Desktop)", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                }
                Text(if (showFfmpegCode) "Hide" else "View", style = MaterialTheme.typography.labelSmall, color = NeonAmethyst)
            }

            if (showFfmpegCode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianElevated)
                        .padding(12.dp)
                ) {
                    Text(
                        text = ffmpegScript,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = TextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionChip(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy FFmpeg",
                        onClick = { onCopyText(ffmpegScript) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassActionChip(
                        icon = Icons.Rounded.Download,
                        label = "Download .sh",
                        onClick = { onDownloadText("ffmpeg", "assemble_${project.id}.sh", ffmpegScript) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoMp4PreviewPlayer(
    mp4File: File,
    aspectRatio: VideoAspectRatio
) {
    val context = LocalContext.current
    val player = remember(mp4File.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(mp4File)))
            prepare()
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    val ratioFloat = aspectRatio.width.toFloat() / aspectRatio.height.toFloat()
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
            }
        },
        update = { it.player = player },
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratioFloat.coerceIn(0.56f, 1.78f))
            .clip(RoundedCornerShape(16.dp))
    )
}
