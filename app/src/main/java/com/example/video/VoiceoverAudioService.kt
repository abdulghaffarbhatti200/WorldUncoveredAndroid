package com.example.video

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.local.VideoSceneEntity
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class VoiceoverAudioService(private val context: Context) {

    suspend fun synthesizeVoiceoverWav(
        projectId: Long,
        narrationText: String
    ): Result<File> {
        val cleanText = narrationText
            .replace(Regex("\\[[^\\]]*]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanText.isBlank()) {
            return Result.failure(IllegalArgumentException("Narration script is empty."))
        }

        val outDir = File(context.filesDir, "video_audio").apply { mkdirs() }
        val outFile = File(outDir, "voiceover_$projectId.wav")
        if (outFile.exists()) outFile.delete()

        return try {
            val resultFile = synthesizeTextToWav(cleanText.take(3800), outFile)
            Result.success(resultFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun synthesizeTextToWav(text: String, targetFile: File): File =
        suspendCancellableCoroutine { cont ->
            var tts: TextToSpeech? = null
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    tts?.shutdown()
                    if (cont.isActive) {
                        cont.resumeWithException(
                            IllegalStateException("Device Text-to-Speech engine unavailable (status=$status).")
                        )
                    }
                    return@TextToSpeech
                }

                val engine = tts ?: return@TextToSpeech
                engine.language = Locale.US
                engine.setSpeechRate(0.98f)

                val utteranceId = "vo_${System.currentTimeMillis()}"
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}

                    override fun onDone(id: String?) {
                        engine.shutdown()
                        if (cont.isActive) {
                            if (targetFile.exists() && targetFile.length() > 128L) {
                                cont.resume(targetFile)
                            } else {
                                cont.resumeWithException(IllegalStateException("Synthesized WAV file was empty."))
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        engine.shutdown()
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("Android TTS synthesis failed."))
                        }
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        engine.shutdown()
                        if (cont.isActive) {
                            cont.resumeWithException(IllegalStateException("Android TTS error code $errorCode"))
                        }
                    }
                })

                val params = Bundle()
                val rc = engine.synthesizeToFile(text, params, targetFile, utteranceId)
                if (rc != TextToSpeech.SUCCESS) {
                    engine.shutdown()
                    if (cont.isActive) {
                        cont.resumeWithException(IllegalStateException("Could not start TTS file synthesis."))
                    }
                }
            }

            cont.invokeOnCancellation {
                tts?.stop()
                tts?.shutdown()
            }
        }

    fun buildSrtContent(scenes: List<VideoSceneEntity>): String {
        if (scenes.isEmpty()) return ""
        return buildString {
            scenes.forEachIndexed { idx, scene ->
                appendLine(idx + 1)
                appendLine("${formatSrtTime(scene.startSec)} --> ${formatSrtTime(scene.endSec)}")
                val caption = scene.subtitleText.ifBlank { scene.narrationText.take(90) }
                appendLine(caption)
                appendLine()
            }
        }
    }

    private fun formatSrtTime(totalSeconds: Int): String {
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d,000", hours, minutes, secs)
    }
}
