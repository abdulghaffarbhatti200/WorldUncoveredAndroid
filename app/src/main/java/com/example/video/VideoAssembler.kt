package com.example.video

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Spannable
import android.text.SpannableString
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoSceneEntity
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class VideoAssembler(private val context: Context) {

    @OptIn(UnstableApi::class)
    suspend fun assembleFinalMp4(
        project: VideoProjectEntity,
        scenes: List<VideoSceneEntity>,
        onProgress: (Int) -> Unit
    ): Result<File> {
        val readyScenes = scenes
            .sortedBy { it.sceneIndex }
            .filter { it.clipLocalPath.isNotBlank() && isAccessibleClip(it.clipLocalPath) }

        if (readyScenes.isEmpty()) {
            return Result.failure(
                IllegalStateException("No generated or imported MP4 clips are attached to the scenes yet. Connect Wan 2.2 / LTX-Video or import MP4 clips first.")
            )
        }

        val aspectRatio = VideoAspectRatio.fromId(project.aspectRatioId)
        val outDir = File(context.filesDir, "video_renders").apply { mkdirs() }
        val outputFile = File(outDir, "final_video_${project.id}.mp4")
        if (outputFile.exists()) outputFile.delete()

        val hasVoiceover = project.voiceoverUri.isNotBlank() && isAccessibleClip(project.voiceoverUri)
        val hasMusic = project.musicUri.isNotBlank() && isAccessibleClip(project.musicUri)
        val replaceClipAudio = hasVoiceover || hasMusic

        return try {
            val result = withContext(Dispatchers.Main) {
                runMedia3Export(
                    scenes = readyScenes,
                    aspectRatio = aspectRatio,
                    subtitlesEnabled = project.subtitlesEnabled,
                    voiceoverUri = if (hasVoiceover) project.voiceoverUri else null,
                    musicUri = if (hasMusic) project.musicUri else null,
                    replaceClipAudio = replaceClipAudio,
                    outputFile = outputFile,
                    onProgress = onProgress
                )
            }
            val validation = Mp4Validator.validateMp4File(result)
            if (!validation.isValid) {
                Result.failure(IllegalStateException("Rendered file failed MP4 verification: ${validation.reason}"))
            } else {
                Result.success(result)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runMedia3Export(
        scenes: List<VideoSceneEntity>,
        aspectRatio: VideoAspectRatio,
        subtitlesEnabled: Boolean,
        voiceoverUri: String?,
        musicUri: String?,
        replaceClipAudio: Boolean,
        outputFile: File,
        onProgress: (Int) -> Unit
    ): File = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        var activeTransformer: Transformer? = null
        var polling = true

        val videoItems = scenes.map { scene ->
            val mediaItem = MediaItem.fromUri(toUri(scene.clipLocalPath))
            val videoEffects = buildList {
                add(
                    Presentation.createForWidthAndHeight(
                        aspectRatio.width,
                        aspectRatio.height,
                        Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                    )
                )
                if (subtitlesEnabled) {
                    val caption = wrapCaption(scene.subtitleText.ifBlank { scene.narrationText.take(80) })
                    if (caption.isNotBlank()) {
                        add(buildSubtitleOverlay(caption))
                    }
                }
            }
            EditedMediaItem.Builder(mediaItem)
                .setRemoveAudio(replaceClipAudio)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
        }

        val sequences = mutableListOf<EditedMediaItemSequence>()
        sequences.add(
            if (replaceClipAudio) {
                EditedMediaItemSequence.withVideoFrom(videoItems)
            } else {
                EditedMediaItemSequence.withAudioAndVideoFrom(videoItems)
            }
        )

        if (voiceoverUri != null) {
            val voItem = EditedMediaItem.Builder(MediaItem.fromUri(toUri(voiceoverUri))).build()
            sequences.add(EditedMediaItemSequence.withAudioFrom(listOf(voItem)))
        }

        if (musicUri != null) {
            val musicItem = EditedMediaItem.Builder(MediaItem.fromUri(toUri(musicUri))).build()
            val musicSeq = EditedMediaItemSequence.withAudioFrom(listOf(musicItem))
                .buildUpon()
                .setIsLooping(true)
                .build()
            sequences.add(musicSeq)
        }

        val composition = Composition.Builder(sequences).build()

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                polling = false
                onProgress(100)
                if (cont.isActive) cont.resume(outputFile)
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                polling = false
                if (cont.isActive) {
                    cont.resumeWithException(
                        IllegalStateException("Media3 MP4 assembly failed: ${exportException.localizedMessage}")
                    )
                }
            }
        }

        val transformer = Transformer.Builder(context)
            .addListener(listener)
            .build()
        activeTransformer = transformer

        transformer.start(composition, outputFile.absolutePath)

        val progressHolder = ProgressHolder()
        val pollRunnable = object : Runnable {
            override fun run() {
                if (!polling) return
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(progressHolder.progress.coerceIn(0, 99))
                }
                if (state != Transformer.PROGRESS_STATE_NOT_STARTED && polling) {
                    mainHandler.postDelayed(this, 400L)
                }
            }
        }
        mainHandler.postDelayed(pollRunnable, 300L)

        cont.invokeOnCancellation {
            polling = false
            mainHandler.removeCallbacks(pollRunnable)
            mainHandler.post { activeTransformer?.cancel() }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildSubtitleOverlay(caption: String): OverlayEffect {
        val styled = SpannableString(caption).apply {
            setSpan(ForegroundColorSpan(Color.WHITE), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(BackgroundColorSpan(Color.argb(175, 10, 8, 20)), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(RelativeSizeSpan(0.42f), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val settings = StaticOverlaySettings.Builder()
            .setAlphaScale(0.95f)
            .setOverlayFrameAnchor(0f, -1f)
            .setBackgroundFrameAnchor(0f, -0.84f)
            .build()
        val textOverlay = TextOverlay.createStaticTextOverlay(styled, settings)
        return OverlayEffect(ImmutableList.of<TextureOverlay>(textOverlay))
    }

    private fun wrapCaption(text: String): String {
        val words = text.trim().split(Regex("\\s+"))
        if (words.size <= 6) return text.trim()
        val mid = (words.size + 1) / 2
        return words.take(mid).joinToString(" ") + "\n" + words.drop(mid).joinToString(" ")
    }

    private fun isAccessibleClip(pathOrUri: String): Boolean {
        if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) return true
        val file = File(pathOrUri)
        return file.exists() && file.length() >= 128L
    }

    private fun toUri(pathOrUri: String): Uri {
        return if (pathOrUri.startsWith("content://") || pathOrUri.startsWith("file://")) {
            Uri.parse(pathOrUri)
        } else {
            Uri.fromFile(File(pathOrUri))
        }
    }

    fun buildFfmpegAssemblyScript(
        project: VideoProjectEntity,
        scenes: List<VideoSceneEntity>
    ): String {
        val ratio = VideoAspectRatio.fromId(project.aspectRatioId)
        val model = VideoBackendModel.fromId(project.backendModelId)
        val vol = String.format("%.2f", project.musicVolume)
        val hasVoiceover = project.voiceoverUri.isNotBlank()
        val hasMusic = project.musicUri.isNotBlank()

        val durationOption = VideoDurationOption.fromDurationSec(project.targetDurationSec)
        return buildString {
            appendLine("#!/usr/bin/env bash")
            appendLine("# AI Studio - FFmpeg ${durationOption.label} (${scenes.size} Scenes) Video Assembly Script")
            appendLine("# Model Backend: ${model.displayName} (${model.repoUrl})")
            appendLine("# Aspect Ratio: ${ratio.label} (${ratio.width}x${ratio.height})")
            appendLine("set -euo pipefail")
            appendLine()
            appendLine("# 1. Scene clip manifest (concat.txt)")
            appendLine("cat << 'EOF' > concat.txt")
            scenes.sortedBy { it.sceneIndex }.forEach { scene ->
                val clipName = if (scene.clipLocalPath.isNotBlank()) {
                    File(scene.clipLocalPath).name
                } else {
                    "scene_${String.format("%03d", scene.sceneIndex + 1)}.mp4"
                }
                appendLine("file '$clipName'")
            }
            appendLine("EOF")
            appendLine()
            appendLine("# 2. Assemble clips + scale/crop (${ratio.id}) + subtitles + optional voiceover/music")
            val vfChain = buildString {
                append("scale=${ratio.width}:${ratio.height}:force_original_aspect_ratio=increase,")
                append("crop=${ratio.width}:${ratio.height},fps=24")
                if (project.subtitlesEnabled) {
                    append(",subtitles=subtitles.srt:force_style='FontSize=20,PrimaryColour=&H00FFFFFF,OutlineColour=&H80000000,BorderStyle=3'")
                }
            }
            appendLine("ffmpeg -y \\")
            appendLine("  -f concat -safe 0 -i concat.txt \\")
            if (hasVoiceover) {
                appendLine("  -i voiceover.wav \\")
            }
            if (hasMusic) {
                appendLine("  -stream_loop -1 -i background_music.mp3 \\")
            }
            when {
                hasVoiceover && hasMusic -> {
                    appendLine("  -filter_complex \"[0:v]$vfChain[vout];[1:a]volume=1.0[vo];[2:a]volume=$vol[bgm];[vo][bgm]amix=inputs=2:duration=first:dropout_transition=2[aout]\" \\")
                    appendLine("  -map \"[vout]\" -map \"[aout]\" \\")
                }
                hasVoiceover -> {
                    appendLine("  -vf \"$vfChain\" -map 0:v -map 1:a \\")
                }
                hasMusic -> {
                    appendLine("  -filter_complex \"[0:v]$vfChain[vout];[1:a]volume=$vol[aout]\" \\")
                    appendLine("  -map \"[vout]\" -map \"[aout]\" \\")
                }
                else -> {
                    appendLine("  -vf \"$vfChain\" \\")
                }
            }
            appendLine("  -c:v libx264 -preset medium -crf 19 -pix_fmt yuv420p \\")
            appendLine("  -c:a aac -b:a 192k -shortest \\")
            appendLine("  \"final_${project.id}_${ratio.width}x${ratio.height}.mp4\"")
        }
    }
}
