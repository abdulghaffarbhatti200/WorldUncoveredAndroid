package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.niftyvid.NiftyVidBackendMode
import com.example.niftyvid.NiftyVidCameraMotion
import com.example.niftyvid.NiftyVidClipRecord
import com.example.ui.NiftyVidUiState
import com.example.ui.components.GlassActionChip
import com.example.ui.components.GlassBadge
import com.example.ui.components.SelectableGlassChip
import com.example.ui.components.StudioGradientButton
import com.example.ui.screens.video.VideoMp4PreviewPlayer
import com.example.ui.theme.AmberSpark
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.CyberFuchsia
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import com.example.util.ExportHelper
import com.example.video.VideoAspectRatio
import java.io.File
import java.util.Locale

@Composable
fun NiftyVidScreen(
    uiState: NiftyVidUiState,
    onPickImage: (Uri) -> Unit,
    onMotionPromptChange: (String) -> Unit,
    onSelectCameraMotion: (NiftyVidCameraMotion) -> Unit,
    onDurationChange: (Float) -> Unit,
    onStepsChange: (Int) -> Unit,
    onSelectBackendMode: (NiftyVidBackendMode) -> Unit,
    onBackendUrlChange: (String) -> Unit,
    onOriginHeaderChange: (String) -> Unit,
    onHfTokenChange: (String) -> Unit,
    onApplySamplePrompt: () -> Unit,
    onPolishWithGemini: () -> Unit,
    onTestConnection: () -> Unit,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
    onSelectClip: (NiftyVidClipRecord) -> Unit,
    onDeleteClip: (NiftyVidClipRecord) -> Unit,
    onDismissMessage: () -> Unit,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit,
    onDownloadMp4: (File) -> Unit,
    onShareMp4: (String, File) -> Unit,
    modifier: Modifier = Modifier
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickImage(uri)
    }

    var showWorkerDeployment by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Banners
            val err = uiState.errorMessage
            val msg = uiState.statusMessage
            if (!err.isNullOrBlank()) {
                item {
                    NiftyBanner(text = err, isError = true, onDismiss = onDismissMessage)
                }
            } else if (!msg.isNullOrBlank()) {
                item {
                    NiftyBanner(text = msg, isError = false, onDismiss = onDismissMessage)
                }
            }

            // Header Card
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(
                            shape = RoundedCornerShape(22.dp),
                            containerColor = GlassSurfaceStrong,
                            borderAccent = CyberFuchsia.copy(alpha = 0.48f)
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
                            text = "NiftyVid • Wan 2.2 I2V",
                            accentColor = CyberFuchsia,
                            leadingIcon = Icons.Rounded.MovieCreation
                        )
                        GlassBadge(
                            text = "MIT • Free Architecture",
                            accentColor = EmeraldGlow
                        )
                    }
                    Text(
                        text = "NiftyVid AI Video Generator",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Animate any still image into an MP4 clip powered by open-weight Wan 2.2 via the IgorCSIS/nifty-vid Cloudflare Worker SSE proxy or direct Hugging Face ZeroGPU inference.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // 1. Source Image Upload (Zero-permission Photo Picker)
            item {
                NiftyImagePickerCard(
                    selectedImagePath = uiState.selectedImagePath,
                    selectedImageMeta = uiState.selectedImageMeta,
                    onPickImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                )
            }

            // 2. Motion Prompt, Camera Movements, Duration & Steps
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(shape = RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = NeonAmethyst,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Camera Movement & Motion Prompt",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }

                    Text(
                        text = "Camera Movement",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NiftyVidCameraMotion.entries.forEach { motion ->
                            SelectableGlassChip(
                                label = motion.label,
                                selected = uiState.cameraMotion == motion,
                                accentColor = motion.accentColor,
                                onClick = { onSelectCameraMotion(motion) },
                                modifier = Modifier.testTag("niftyvid_camera_${motion.id}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = uiState.motionPrompt,
                        onValueChange = onMotionPromptChange,
                        label = { Text("Motion Prompt") },
                        placeholder = {
                            Text("e.g., Gentle wind rippling through coat, drifting mist and warm sunlight shimmer", color = TextMuted)
                        },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        colors = niftyFieldColors(ElectricViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("niftyvid_motion_prompt_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionChip(
                            icon = Icons.Rounded.PlayArrow,
                            label = "Sample Prompt",
                            accentColor = CyanPulse,
                            onClick = onApplySamplePrompt,
                            testTag = "niftyvid_sample_prompt_button",
                            modifier = Modifier.weight(1f)
                        )
                        GlassActionChip(
                            icon = Icons.Rounded.AutoAwesome,
                            label = if (uiState.isPolishingPrompt) "Refining..." else "Polish w/ Gemini",
                            accentColor = NeonAmethyst,
                            onClick = { if (!uiState.isPolishingPrompt) onPolishWithGemini() },
                            testTag = "niftyvid_polish_prompt_button",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianElevated.copy(alpha = 0.72f))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "Wan 2.2 Prompt: ${uiState.composedPromptPreview}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }

                    // Duration (NiftyVid caps 4.5s for ZeroGPU wall-clock) & Inference Steps
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Clip Duration (ZeroGPU cap: 4.5s max)", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                            Text(
                                text = "${String.format(Locale.US, "%.1f", uiState.durationSec)}s",
                                style = MaterialTheme.typography.labelLarge,
                                color = CyanPulse
                            )
                        }
                        Slider(
                            value = uiState.durationSec,
                            onValueChange = onDurationChange,
                            valueRange = 1.5f..4.5f,
                            steps = 5,
                            colors = SliderDefaults.colors(
                                thumbColor = CyanPulse,
                                activeTrackColor = CyanPulse
                            )
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Inference Steps (FP8DA AoTI default: 6)", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                            Text(
                                text = "${uiState.steps} steps",
                                style = MaterialTheme.typography.labelLarge,
                                color = NeonAmethyst
                            )
                        }
                        Slider(
                            value = uiState.steps.toFloat(),
                            onValueChange = { onStepsChange(it.toInt()) },
                            valueRange = 4f..16f,
                            steps = 11,
                            colors = SliderDefaults.colors(
                                thumbColor = NeonAmethyst,
                                activeTrackColor = NeonAmethyst
                            )
                        )
                    }
                }
            }

            // 3. Cloudflare Worker / Direct HF Space Backend Connection
            item {
                NiftyBackendConnectionCard(
                    uiState = uiState,
                    onSelectMode = onSelectBackendMode,
                    onUrlChange = onBackendUrlChange,
                    onOriginChange = onOriginHeaderChange,
                    onHfTokenChange = onHfTokenChange,
                    onTestConnection = onTestConnection
                )
            }

            // 4. Generate Action & Real SSE Progress Card
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(
                            shape = RoundedCornerShape(20.dp),
                            containerColor = GlassSurfaceStrong,
                            borderAccent = if (uiState.isGenerating) CyanPulse.copy(alpha = 0.55f) else ElectricViolet.copy(alpha = 0.45f)
                        )
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StudioGradientButton(
                        text = if (uiState.isGenerating) "Streaming Wan 2.2 SSE..." else "Generate Video (MP4)",
                        icon = Icons.Rounded.MovieCreation,
                        isLoading = uiState.isGenerating,
                        enabled = !uiState.isGenerating,
                        onClick = onGenerate,
                        testTag = "niftyvid_generate_button"
                    )

                    if (uiState.isGenerating) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ObsidianElevated.copy(alpha = 0.78f))
                                .testTag("niftyvid_progress_card")
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(uiState.progress.stageTitle, style = MaterialTheme.typography.labelLarge, color = CyanPulse)
                                Text("${uiState.progress.elapsedSec}s", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            LinearProgressIndicator(
                                progress = { uiState.progress.progressFraction.coerceIn(0f, 1f) },
                                color = CyberFuchsia,
                                trackColor = GlassBorderSubtle,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(uiState.progress.detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }

                        OutlinedButton(
                            onClick = onCancel,
                            border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("niftyvid_cancel_button")
                        ) {
                            Text("Cancel Generation", color = RoseAlert)
                        }
                    }
                }
            }

            // 5. Actual Generated MP4 Preview & Download
            val activeClip = uiState.activeClip
            val activeClipFile = activeClip?.let { File(it.mp4Path) }?.takeIf { it.exists() && it.length() > 0L }
            if (activeClip != null && activeClipFile != null) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(
                                shape = RoundedCornerShape(22.dp),
                                containerColor = GlassSurfaceStrong,
                                borderAccent = EmeraldGlow.copy(alpha = 0.55f)
                            )
                            .testTag("niftyvid_output_player_card")
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldGlow, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Generated Wan 2.2 MP4", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            }
                            GlassBadge(
                                text = "${(activeClip.fileSizeBytes / 1024L).coerceAtLeast(1L)} KB",
                                accentColor = EmeraldGlow
                            )
                        }

                        VideoMp4PreviewPlayer(
                            mp4File = activeClipFile,
                            aspectRatio = VideoAspectRatio.RATIO_16_9
                        )

                        Text(
                            text = "${NiftyVidCameraMotion.fromId(activeClip.cameraMotionId).label} • ${String.format(Locale.US, "%.1f", activeClip.durationSec)}s • ${activeClip.steps} steps • ${activeClip.backendLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse
                        )
                        Text(
                            text = activeClip.finalPrompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassActionChip(
                                icon = Icons.Rounded.Download,
                                label = "Download MP4",
                                accentColor = EmeraldGlow,
                                onClick = { onDownloadMp4(activeClipFile) },
                                testTag = "niftyvid_download_mp4_button",
                                modifier = Modifier.weight(1f)
                            )
                            GlassActionChip(
                                icon = Icons.Rounded.Share,
                                label = "Share MP4",
                                accentColor = CyanPulse,
                                onClick = { onShareMp4("NiftyVid Wan 2.2 Clip", activeClipFile) },
                                testTag = "niftyvid_share_mp4_button",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // 6. Cloudflare Worker Deployment Guide & Source Export
            item {
                NiftyCloudflareSetupCard(
                    expanded = showWorkerDeployment,
                    workerSource = uiState.workerSourceCode,
                    wranglerToml = uiState.wranglerToml,
                    onToggle = { showWorkerDeployment = !showWorkerDeployment },
                    onCopyText = onCopyText,
                    onDownloadText = onDownloadText
                )
            }

            // 7. Generated Clips History
            if (uiState.historyClips.isNotEmpty()) {
                item {
                    Text(
                        text = "Generated NiftyVid Clips (${uiState.historyClips.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                items(uiState.historyClips, key = { it.id }) { clip ->
                    val isSelected = uiState.activeClip?.id == clip.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(
                                shape = RoundedCornerShape(16.dp),
                                containerColor = if (isSelected) ElectricViolet.copy(alpha = 0.22f) else GlassSurface,
                                borderAccent = if (isSelected) ElectricViolet else GlassBorderSubtle
                            )
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectClip(clip) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = clip.motionPrompt,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${NiftyVidCameraMotion.fromId(clip.cameraMotionId).label} • ${String.format(Locale.US, "%.1f", clip.durationSec)}s • ${(clip.fileSizeBytes / 1024L).coerceAtLeast(1L)} KB • ${ExportHelper.formatRelativeTime(clip.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                        IconButton(onClick = { onDownloadMp4(File(clip.mp4Path)) }) {
                            Icon(Icons.Rounded.Download, contentDescription = "Download clip", tint = EmeraldGlow)
                        }
                        IconButton(onClick = { onDeleteClip(clip) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete clip", tint = RoseAlert)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun NiftyImagePickerCard(
    selectedImagePath: String,
    selectedImageMeta: String,
    onPickImage: () -> Unit
) {
    val previewBitmap = remember(selectedImagePath) {
        if (selectedImagePath.isNotBlank() && File(selectedImagePath).exists()) {
            BitmapFactory.decodeFile(selectedImagePath)?.asImageBitmap()
        } else {
            null
        }
    }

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
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Source Image (PNG / JPG / WEBP)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }
            if (selectedImageMeta.isNotBlank()) {
                GlassBadge(text = selectedImageMeta, accentColor = EmeraldGlow)
            }
        }

        if (previewBitmap != null) {
            Image(
                bitmap = previewBitmap,
                contentDescription = "Selected source frame for Wan 2.2 I2V",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onPickImage)
            )
            StudioGradientButton(
                text = "Change Source Image",
                icon = Icons.Rounded.AddPhotoAlternate,
                onClick = onPickImage,
                testTag = "niftyvid_pick_image_button"
            )
        } else {
            Surface(
                onClick = onPickImage,
                shape = RoundedCornerShape(16.dp),
                color = ObsidianElevated.copy(alpha = 0.68f),
                border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("niftyvid_pick_image_button")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = "Upload still image",
                        tint = CyanPulse,
                        modifier = Modifier.size(36.dp)
                    )
                    Text("Tap to Pick Image from Device", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        text = "Uses Android's zero-permission Photo Picker. Auto-resizes large photos to <= 1280px for fast GPU upload.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun NiftyBackendConnectionCard(
    uiState: NiftyVidUiState,
    onSelectMode: (NiftyVidBackendMode) -> Unit,
    onUrlChange: (String) -> Unit,
    onOriginChange: (String) -> Unit,
    onHfTokenChange: (String) -> Unit,
    onTestConnection: () -> Unit
) {
    val probe = uiState.probeResult
    val statusColor = when {
        probe.isChecking -> CyanPulse
        probe.checkedAt == 0L -> AmberSpark
        probe.isConnected -> EmeraldGlow
        else -> RoseAlert
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = statusColor.copy(alpha = 0.42f)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Cloud, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Wan 2.2 Backend Connection", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }
            GlassBadge(
                text = when {
                    probe.isChecking -> "Testing..."
                    probe.checkedAt == 0L -> "Not Tested"
                    probe.isConnected -> "Connected"
                    else -> "Offline"
                },
                accentColor = statusColor
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NiftyVidBackendMode.entries.forEach { mode ->
                SelectableGlassChip(
                    label = mode.label,
                    selected = uiState.backendMode == mode,
                    accentColor = ElectricViolet,
                    onClick = { onSelectMode(mode) },
                    modifier = Modifier.testTag("niftyvid_mode_${mode.id}")
                )
            }
        }

        Text(uiState.backendMode.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)

        OutlinedTextField(
            value = uiState.backendUrl,
            onValueChange = onUrlChange,
            label = {
                Text(
                    if (uiState.backendMode == NiftyVidBackendMode.CLOUDFLARE_WORKER) {
                        "Cloudflare Worker URL"
                    } else {
                        "Wan 2.2 Hugging Face Space URL"
                    }
                )
            },
            placeholder = { Text(uiState.backendMode.endpointHint, color = TextMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = niftyFieldColors(CyanPulse),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("niftyvid_backend_url_input")
        )

        if (uiState.backendMode == NiftyVidBackendMode.CLOUDFLARE_WORKER) {
            OutlinedTextField(
                value = uiState.originHeader,
                onValueChange = onOriginChange,
                label = { Text("Origin Header (Optional, for ALLOWED_ORIGINS)") },
                placeholder = { Text("https://igorcsis.github.io", color = TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = niftyFieldColors(ElectricViolet),
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            OutlinedTextField(
                value = uiState.hfReadToken,
                onValueChange = onHfTokenChange,
                label = { Text("Optional Free HF Read Token (ZeroGPU Quota)") },
                placeholder = { Text("hf_... (optional, never saved or billed)", color = TextMuted) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = niftyFieldColors(NeonAmethyst),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianElevated.copy(alpha = 0.72f))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(probe.endpointSummary, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            Text(probe.detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }

        GlassActionChip(
            icon = Icons.Rounded.WifiFind,
            label = if (probe.isChecking) "Testing Backend..." else "Test Connection",
            accentColor = CyanPulse,
            onClick = { if (!probe.isChecking) onTestConnection() },
            testTag = "niftyvid_test_connection_button",
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun NiftyCloudflareSetupCard(
    expanded: Boolean,
    workerSource: String,
    wranglerToml: String,
    onToggle: () -> Unit,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(shape = RoundedCornerShape(20.dp), containerColor = GlassSurface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Code, contentDescription = null, tint = AmberSpark, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Cloudflare Worker Architecture & Setup", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }
            Text(if (expanded) "Hide" else "Deploy Guide", style = MaterialTheme.typography.labelMedium, color = CyanPulse)
        }

        if (expanded) {
            Text(
                text = "NiftyVid (IgorCSIS/nifty-vid) uses a free Cloudflare Worker (POST /generate) as an edge proxy around HF_SPACE_BASE (zerogpu-aoti/wan2-2-fp8da-aoti-faster) to avoid browser CORS and pipe Server-Sent Events (SSE) without buffering video in edge RAM.\n\n" +
                    "On Android you can either connect directly via Direct HF Space mode above, OR deploy your own free Cloudflare Worker:\n" +
                    "1. Clone https://github.com/IgorCSIS/nifty-vid (or save index.ts + wrangler.toml below)\n" +
                    "2. Run: cd worker && pnpm wrangler login && pnpm wrangler deploy\n" +
                    "3. Set ALLOWED_ORIGINS = \"*\" (or match Origin Header) & switch Mode above to Cloudflare Worker.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated)
                    .padding(12.dp)
            ) {
                Text(
                    text = wranglerToml,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = CyanPulse
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassActionChip(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy wrangler.toml",
                    onClick = { onCopyText(wranglerToml) },
                    modifier = Modifier.weight(1f)
                )
                GlassActionChip(
                    icon = Icons.Rounded.Download,
                    label = "Download .toml",
                    onClick = { onDownloadText("wrangler", "wrangler.toml", wranglerToml) },
                    modifier = Modifier.weight(1f)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated)
                    .padding(12.dp)
            ) {
                Text(
                    text = workerSource,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = TextSecondary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassActionChip(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy index.ts",
                    onClick = { onCopyText(workerSource) },
                    modifier = Modifier.weight(1f)
                )
                GlassActionChip(
                    icon = Icons.Rounded.Download,
                    label = "Download .ts",
                    onClick = { onDownloadText("worker", "index.ts", workerSource) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun NiftyBanner(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val accent = if (isError) RoseAlert else EmeraldGlow
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(14.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = accent.copy(alpha = 0.55f)
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = TextMuted)
        }
    }
}

@Composable
private fun niftyFieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = ObsidianElevated.copy(alpha = 0.72f),
    unfocusedContainerColor = ObsidianElevated.copy(alpha = 0.50f),
    focusedBorderColor = accent,
    unfocusedBorderColor = GlassBorder,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedLabelColor = accent,
    unfocusedLabelColor = TextMuted
)
