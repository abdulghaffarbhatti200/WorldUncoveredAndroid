package com.example.video

import android.util.Log
import com.example.data.ai.AiStreamEvent
import com.example.data.ai.AiTextRouter
import com.example.data.local.VideoSceneEntity
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.diagnostics.ApiLogLevel
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "VideoScriptPlanner"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_SCENES_PER_BATCH = 15

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class VideoScriptPlanner(
    private val textRouter: AiTextRouter? = null
) {

    private val scenesSchema = Schema.obj(
        properties = mapOf(
            "scenes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "sceneNumber" to Schema.integer(description = "1-based scene number"),
                        "startSec" to Schema.integer(description = "Start timestamp in seconds"),
                        "endSec" to Schema.integer(description = "End timestamp in seconds"),
                        "narrationText" to Schema.string(description = "Spoken voiceover line for this scene"),
                        "subtitleText" to Schema.string(description = "Concise subtitle caption under 90 chars"),
                        "videoPrompt" to Schema.string(description = "Rich text-to-video prompt for Wan 2.2 or LTX-Video"),
                        "visualMood" to Schema.string(description = "Camera, lighting, and music mood cue")
                    )
                ),
                description = "Ordered list of timestamped video scenes"
            )
        )
    )

    private fun isTransient(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS,
        block: suspend (GenerativeModel) -> T
    ): T {
        val start = System.currentTimeMillis()
        try {
            val res = withTimeout(primaryTimeoutMs) { block(primary) }
            com.example.diagnostics.ApiDiagnosticsTracker.record(
                com.example.diagnostics.ApiBackendId.GEMINI_AI,
                "Video Script/Scene Call ($PRIMARY_MODEL)",
                com.example.diagnostics.ApiLogLevel.SUCCESS,
                "Completed via Firebase AI Logic.",
                System.currentTimeMillis() - start
            )
            return res
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
            com.example.diagnostics.ApiDiagnosticsTracker.record(
                com.example.diagnostics.ApiBackendId.GEMINI_AI,
                "Video Script/Scene Fallback",
                com.example.diagnostics.ApiLogLevel.INFO,
                "Primary timed out; switching to $FALLBACK_MODEL."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransient(e)) {
                com.example.diagnostics.ApiDiagnosticsTracker.record(
                    com.example.diagnostics.ApiBackendId.GEMINI_AI,
                    "Video Script/Scene Call",
                    com.example.diagnostics.ApiLogLevel.ERROR,
                    e.localizedMessage ?: "Gemini video planner error",
                    System.currentTimeMillis() - start
                )
                throw e
            }
            Log.w(TAG, "Primary model transient failure; falling back", e)
        }
        return try {
            val res = withTimeout(fallbackTimeoutMs) { block(fallback) }
            com.example.diagnostics.ApiDiagnosticsTracker.record(
                com.example.diagnostics.ApiBackendId.GEMINI_AI,
                "Video Script/Scene Call ($FALLBACK_MODEL)",
                com.example.diagnostics.ApiLogLevel.SUCCESS,
                "Completed via fallback model.",
                System.currentTimeMillis() - start
            )
            res
        } catch (e: Exception) {
            com.example.diagnostics.ApiDiagnosticsTracker.record(
                com.example.diagnostics.ApiBackendId.GEMINI_AI,
                "Video Script/Scene Call ($FALLBACK_MODEL)",
                com.example.diagnostics.ApiLogLevel.ERROR,
                e.localizedMessage ?: "Gemini fallback failed",
                System.currentTimeMillis() - start
            )
            throw e
        }
    }

    fun streamFiveMinuteScript(
        topic: String,
        style: VideoVisualStyle,
        aspectRatio: VideoAspectRatio
    ): Flow<String> = streamScriptForDuration(
        topic = topic,
        style = style,
        aspectRatio = aspectRatio,
        durationOption = VideoDurationOption.FIVE_MINUTES
    )

    fun streamScriptForDuration(
        topic: String,
        style: VideoVisualStyle,
        aspectRatio: VideoAspectRatio,
        durationOption: VideoDurationOption,
        overrideMode: AiTextProviderMode? = null,
        onProviderUsed: (String) -> Unit = {}
    ): Flow<String> = flow {
        val targetWords = durationOption.estimatedWordCount
        val totalScenes = durationOption.sceneCount
        val totalSec = durationOption.totalDurationSec
        val systemPrompt =
            "You are an expert documentary showrunner and scriptwriter. Write complete ${durationOption.label} (~$targetWords spoken words) narration scripts designed to be split into $totalScenes sequential 10-second video scenes."

        val actTitles = listOf(
            "Hook & Setup",
            "Rising Discovery",
            "Core Exploration",
            "Climax & Deep Insight",
            "Resolution & Takeaway"
        )
        val actCount = if (durationOption.minutes <= 1) 3 else 5
        val actPlan = (0 until actCount).joinToString(", ") { idx ->
            val actStart = (totalSec * idx) / actCount
            val actEnd = (totalSec * (idx + 1)) / actCount
            "Act ${idx + 1} (${formatTime(actStart)}-${formatTime(actEnd)} ${actTitles[idx]})"
        }

        val prompt = buildString {
            appendLine("Write a complete ${durationOption.label} (approx. $targetWords spoken words) video narration script.")
            appendLine("Topic: $topic")
            appendLine("Visual Style: ${style.label} (${style.promptDirective})")
            appendLine("Target Format: ${aspectRatio.label} (${aspectRatio.usageNote})")
            appendLine("Production Plan: $totalScenes sequential 10-second visual scenes.")
            appendLine()
            appendLine("Structure clearly into $actCount Acts: $actPlan.")
            appendLine("Write rich, continuous spoken narration paragraphs with brief [visual cues] in brackets so each 10-second segment has clear visual progression.")
        }

        val activeMode = overrideMode ?: textRouter?.currentProviderMode() ?: AiTextProviderMode.FIREBASE_GEMINI
        val shouldUseRouter = textRouter != null && activeMode != AiTextProviderMode.FIREBASE_GEMINI

        if (shouldUseRouter) {
            var resolvedModel = ""
            var finalText = ""
            textRouter!!.streamGeneration(systemPrompt, prompt, activeMode).collect { event ->
                when (event) {
                    is AiStreamEvent.Chunk -> {
                        resolvedModel = event.modelName
                        finalText = event.accumulatedText
                        emit(event.accumulatedText)
                    }
                    is AiStreamEvent.Completed -> {
                        resolvedModel = event.modelName
                        finalText = event.fullText
                        onProviderUsed(resolvedModel)
                    }
                }
            }
            if (finalText.isBlank()) {
                throw IllegalStateException("Text router returned an empty ${durationOption.label} script.")
            }
            return@flow
        }

        val primary by lazy {
            Firebase.ai.generativeModel(
                modelName = PRIMARY_MODEL,
                generationConfig = generationConfig {
                    maxOutputTokens = 8192
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
                },
                systemInstruction = content { text(systemPrompt) }
            )
        }
        val fallback by lazy {
            Firebase.ai.generativeModel(
                modelName = FALLBACK_MODEL,
                generationConfig = generationConfig {
                    maxOutputTokens = 8192
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                },
                systemInstruction = content { text(systemPrompt) }
            )
        }

        val streamPrimaryTimeout = maxOf(PRIMARY_TIMEOUT_MS, durationOption.minutes * 6_000L)
        val streamFallbackTimeout = maxOf(FALLBACK_TIMEOUT_MS, durationOption.minutes * 7_500L)

        val full = runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryTimeoutMs = streamPrimaryTimeout,
            fallbackTimeoutMs = streamFallbackTimeout
        ) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buf.append(delta)
                    emit(buf.toString())
                }
            }
            buf.toString()
        }
        onProviderUsed("Firebase Gemini ($PRIMARY_MODEL)")
        if (full.isBlank()) {
            throw IllegalStateException("Gemini returned an empty ${durationOption.label} script.")
        }
    }

    suspend fun breakdownIntoTimestampedScenes(
        projectId: Long,
        topic: String,
        fullScript: String,
        style: VideoVisualStyle,
        aspectRatio: VideoAspectRatio,
        sceneDurationSec: Int = VideoDurationOption.SCENE_WINDOW_SEC,
        totalDurationSec: Int = VideoDurationOption.FIVE_MINUTES.totalDurationSec,
        overrideMode: AiTextProviderMode? = null,
        onBatchProgress: (generatedCount: Int, totalCount: Int) -> Unit = { _, _ -> }
    ): List<VideoSceneEntity> {
        val safeSceneSec = sceneDurationSec.coerceAtLeast(1)
        val totalScenes = (totalDurationSec / safeSceneSec).coerceAtLeast(1)
        val durationLabel = VideoDurationOption.fromDurationSec(totalDurationSec).label

        val batchSizes = buildBatchSizes(totalScenes, MAX_SCENES_PER_BATCH)
        val totalBatches = batchSizes.size
        val accumulated = ArrayList<VideoSceneEntity>(totalScenes)
        var cursorIndex = 0

        onBatchProgress(0, totalScenes)

        batchSizes.forEachIndexed { batchIdx, count ->
            val windowStartSec = cursorIndex * safeSceneSec
            val windowEndSec = (cursorIndex + count) * safeSceneSec
            val scriptSlice = sliceScriptForWindow(
                fullScript = fullScript,
                startIndex = cursorIndex,
                count = count,
                totalScenes = totalScenes
            )

            val batchScenes = generateSceneBatch(
                projectId = projectId,
                topic = topic,
                scriptExcerpt = scriptSlice,
                durationLabel = durationLabel,
                style = style,
                aspectRatio = aspectRatio,
                sceneDurationSec = safeSceneSec,
                startSceneIndex = cursorIndex,
                count = count,
                totalScenes = totalScenes,
                partLabel = "Part ${batchIdx + 1} of $totalBatches (${formatTime(windowStartSec)} to ${formatTime(windowEndSec)})",
                overrideMode = overrideMode
            )
            accumulated.addAll(batchScenes)
            cursorIndex += count
            onBatchProgress(accumulated.size.coerceAtMost(totalScenes), totalScenes)
        }

        return accumulated
    }

    private fun buildBatchSizes(totalScenes: Int, maxPerBatch: Int): List<Int> {
        if (totalScenes <= maxPerBatch) return listOf(totalScenes)
        val batchCount = (totalScenes + maxPerBatch - 1) / maxPerBatch
        val base = totalScenes / batchCount
        val rem = totalScenes % batchCount
        return List(batchCount) { idx -> if (idx < rem) base + 1 else base }
    }

    private fun sliceScriptForWindow(
        fullScript: String,
        startIndex: Int,
        count: Int,
        totalScenes: Int
    ): String {
        val trimmed = fullScript.trim()
        if (trimmed.length <= 4500) return trimmed
        val startFrac = startIndex.toDouble() / totalScenes.coerceAtLeast(1)
        val endFrac = (startIndex + count).toDouble() / totalScenes.coerceAtLeast(1)
        val sliceStart = ((trimmed.length * startFrac).toInt() - 350).coerceAtLeast(0)
        val sliceEnd = ((trimmed.length * endFrac).toInt() + 350).coerceAtMost(trimmed.length)
        return buildString {
            if (sliceStart > 0) {
                appendLine("[Opening Context]")
                appendLine(trimmed.take(400))
                appendLine()
                appendLine("[Segment Script Window]")
            }
            append(trimmed.substring(sliceStart, sliceEnd))
        }
    }

    private suspend fun generateSceneBatch(
        projectId: Long,
        topic: String,
        scriptExcerpt: String,
        durationLabel: String,
        style: VideoVisualStyle,
        aspectRatio: VideoAspectRatio,
        sceneDurationSec: Int,
        startSceneIndex: Int,
        count: Int,
        totalScenes: Int,
        partLabel: String,
        overrideMode: AiTextProviderMode? = null
    ): List<VideoSceneEntity> {
        val prompt = buildString {
            appendLine("Break this section of a $durationLabel documentary ($totalScenes total scenes) into exactly $count sequential scenes for $partLabel.")
            appendLine("Each scene is strictly $sceneDurationSec seconds long (single AI video clip window; do not combine multiple scenes).")
            appendLine("Start at sceneNumber ${startSceneIndex + 1} (startSec=${startSceneIndex * sceneDurationSec}).")
            appendLine("Visual Style: ${style.label} — ALWAYS incorporate '${style.promptDirective}' into every videoPrompt.")
            appendLine("Framing: ${aspectRatio.label} (${aspectRatio.width}x${aspectRatio.height}).")
            appendLine("Topic: $topic")
            appendLine()
            appendLine("Script Section:")
            appendLine(scriptExcerpt)
        }

        val activeMode = overrideMode ?: textRouter?.currentProviderMode() ?: AiTextProviderMode.FIREBASE_GEMINI
        val router = textRouter

        var freeLlmJson: String? = null
        if (router != null && (activeMode == AiTextProviderMode.FREELMAPI ||
                (activeMode == AiTextProviderMode.AUTO_FREELMAPI_GEMINI && router.isFreeLlmConfigured()))
        ) {
            val jsonSystemPrompt =
                "You are a documentary director & AI video prompt engineer. Respond ONLY with a valid JSON object matching this exact schema: " +
                    "{\"scenes\": [{\"sceneNumber\": 1, \"startSec\": 0, \"endSec\": 10, \"narrationText\": \"...\", \"subtitleText\": \"...\", \"videoPrompt\": \"...\", \"visualMood\": \"...\"}]}. " +
                    "No markdown fences or extra commentary."
            try {
                val res = router.completeFreeLlmText(
                    systemInstruction = jsonSystemPrompt,
                    prompt = prompt,
                    maxTokens = 4096,
                    temperature = 0.4,
                    jsonObjectMode = true
                )
                freeLlmJson = res.text
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeMode == AiTextProviderMode.FREELMAPI) {
                    throw e
                }
                ApiDiagnosticsTracker.record(
                    ApiBackendId.FREELMAPI,
                    "Scene Breakdown Fallback → Gemini",
                    ApiLogLevel.INFO,
                    "FreeLLMAPI scene JSON failed (${e.localizedMessage}); falling back to Firebase Gemini."
                )
            }
        }

        val jsonText = if (!freeLlmJson.isNullOrBlank()) {
            freeLlmJson
        } else {
            fun buildConfig(level: ThinkingLevel) = generationConfig {
                responseMimeType = "application/json"
                responseSchema = scenesSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }

            val primary by lazy {
                Firebase.ai.generativeModel(
                    modelName = PRIMARY_MODEL,
                    generationConfig = buildConfig(ThinkingLevel.LOW)
                )
            }
            val fallback by lazy {
                Firebase.ai.generativeModel(
                    modelName = FALLBACK_MODEL,
                    generationConfig = buildConfig(ThinkingLevel.MINIMAL)
                )
            }

            runWithFallback(primary, fallback) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
        }

        val cleanedJson = extractJsonObject(jsonText)
        val root = JSONObject(cleanedJson)
        val array = root.getJSONArray("scenes")
        val parsed = (0 until minOf(array.length(), count)).map { idx ->
            val obj = array.getJSONObject(idx)
            val seqIndex = startSceneIndex + idx
            val startSec = seqIndex * sceneDurationSec
            val endSec = startSec + sceneDurationSec
            val narration = obj.optString("narrationText").trim()
            val promptOut = obj.optString("videoPrompt").trim()
            VideoSceneEntity(
                projectId = projectId,
                sceneIndex = seqIndex,
                startSec = startSec,
                endSec = endSec,
                narrationText = narration.ifBlank { "Continuation of $topic — Scene ${seqIndex + 1}." },
                subtitleText = obj.optString("subtitleText").trim().ifBlank { narration.take(88) },
                videoPrompt = promptOut.ifBlank { "${style.promptDirective}, scene ${seqIndex + 1} depicting $topic" },
                visualMood = obj.optString("visualMood").trim().ifBlank { style.label }
            )
        }.toMutableList()

        // Ensure exact scene count for the requested duration if a batch fell short by 1-2 items.
        while (parsed.size < count) {
            val seqIndex = startSceneIndex + parsed.size
            val startSec = seqIndex * sceneDurationSec
            val endSec = startSec + sceneDurationSec
            val fallbackNarration = "Continuing the visual narrative on $topic (Segment ${seqIndex + 1} of $totalScenes)."
            parsed.add(
                VideoSceneEntity(
                    projectId = projectId,
                    sceneIndex = seqIndex,
                    startSec = startSec,
                    endSec = endSec,
                    narrationText = fallbackNarration,
                    subtitleText = fallbackNarration.take(88),
                    videoPrompt = "${style.promptDirective}, ${aspectRatio.label} cinematic shot illustrating $topic, scene ${seqIndex + 1}",
                    visualMood = style.label
                )
            )
        }

        return parsed
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            trimmed.substring(firstBrace, lastBrace + 1)
        } else {
            trimmed
        }
    }

    suspend fun regenerateSingleScenePrompt(
        scene: VideoSceneEntity,
        style: VideoVisualStyle,
        aspectRatio: VideoAspectRatio,
        overrideMode: AiTextProviderMode? = null
    ): String {
        val systemPrompt = "You are a senior Wan 2.2 / LTX-Video prompt director. Output only the final 1-2 sentence video generation prompt with zero preamble."
        val prompt = "Rewrite a fresh, vivid Wan 2.2 / LTX-Video text-to-video prompt (1-2 sentences, no preamble) for a ${scene.endSec - scene.startSec}s ${aspectRatio.label} clip in '${style.label}' style (${style.promptDirective}). Narration: ${scene.narrationText}"

        val activeMode = overrideMode ?: textRouter?.currentProviderMode() ?: AiTextProviderMode.FIREBASE_GEMINI
        val router = textRouter
        if (router != null && (activeMode == AiTextProviderMode.FREELMAPI ||
                (activeMode == AiTextProviderMode.AUTO_FREELMAPI_GEMINI && router.isFreeLlmConfigured()))
        ) {
            try {
                return router.completeFreeLlmText(
                    systemInstruction = systemPrompt,
                    prompt = prompt,
                    maxTokens = 300,
                    temperature = 0.7
                ).text.trim()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (activeMode == AiTextProviderMode.FREELMAPI) throw e
                ApiDiagnosticsTracker.record(
                    ApiBackendId.FREELMAPI,
                    "Scene Prompt Fallback → Gemini",
                    ApiLogLevel.INFO,
                    "FreeLLMAPI scene refresh failed (${e.localizedMessage}); falling back to Firebase Gemini."
                )
            }
        }

        val primary by lazy {
            Firebase.ai.generativeModel(
                modelName = PRIMARY_MODEL,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
                },
                systemInstruction = content { text(systemPrompt) }
            )
        }
        val fallback by lazy {
            Firebase.ai.generativeModel(
                modelName = FALLBACK_MODEL,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                },
                systemInstruction = content { text(systemPrompt) }
            )
        }

        return runWithFallback(primary, fallback) { model ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString().trim()
        }
    }

    fun generateTitlesDescriptionAndSeo(
        title: String,
        topic: String,
        style: VideoVisualStyle,
        aspectRatio: VideoAspectRatio,
        durationOption: VideoDurationOption,
        fullScript: String,
        scenes: List<VideoSceneEntity>,
        overrideMode: AiTextProviderMode? = null
    ): Flow<AiStreamEvent> = flow {
        val systemPrompt =
            "You are a YouTube & documentary growth strategist. Generate high-CTR titles, compelling SEO-rich descriptions, chapter timestamps, search tags, and hashtags."
        val chapterHints = if (scenes.isNotEmpty()) {
            scenes.filterIndexed { idx, _ ->
                idx == 0 || idx % maxOf(1, scenes.size / 6) == 0
            }.take(8).joinToString("\n") { s ->
                "- ${formatTime(s.startSec)} ${s.narrationText.take(70)}"
            }
        } else {
            "- 0:00 Introduction (${durationOption.label}, ${durationOption.sceneCount} scenes)"
        }

        val userPrompt = buildString {
            appendLine("Create a complete Titles, Description & SEO Metadata kit for this video project:")
            appendLine("Working Title: $title")
            appendLine("Topic: $topic")
            appendLine("Visual Style: ${style.label}")
            appendLine("Aspect Ratio: ${aspectRatio.label} (${aspectRatio.usageNote})")
            appendLine("Runtime: ${durationOption.label} (${durationOption.sceneCount} scenes)")
            appendLine()
            appendLine("Chapter Timing Reference:")
            appendLine(chapterHints)
            if (fullScript.isNotBlank()) {
                appendLine()
                appendLine("Script Excerpt:")
                appendLine(fullScript.take(2200))
            }
            appendLine()
            appendLine("Format clearly with:")
            appendLine("1. 5 High-CTR Title Options")
            appendLine("2. SEO-Optimized Video Description (2 paragraphs + Call to Action)")
            appendLine("3. Video Chapters (Timestamps)")
            appendLine("4. 15 Comma-Separated YouTube Search Tags & 5 Hashtags")
        }

        val activeMode = overrideMode ?: textRouter?.currentProviderMode() ?: AiTextProviderMode.FIREBASE_GEMINI
        if (textRouter != null && activeMode != AiTextProviderMode.FIREBASE_GEMINI) {
            textRouter.streamGeneration(systemPrompt, userPrompt, activeMode).collect { emit(it) }
            return@flow
        }

        val primary by lazy {
            Firebase.ai.generativeModel(
                modelName = PRIMARY_MODEL,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
                },
                systemInstruction = content { text(systemPrompt) }
            )
        }
        val fallback by lazy {
            Firebase.ai.generativeModel(
                modelName = FALLBACK_MODEL,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                },
                systemInstruction = content { text(systemPrompt) }
            )
        }

        var usedModel = PRIMARY_MODEL
        val full = runWithFallback(primary, fallback) { model ->
            val buf = StringBuilder()
            model.generateContentStream(userPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buf.append(delta)
                    emit(AiStreamEvent.Chunk(buf.toString(), usedModel))
                }
            }
            buf.toString()
        }
        if (full.isBlank()) {
            throw IllegalStateException("Returned an empty Titles & SEO kit.")
        }
        emit(AiStreamEvent.Completed(full, usedModel))
    }

    companion object {
        fun formatTime(totalSec: Int): String {
            val m = totalSec / 60
            val s = totalSec % 60
            return String.format("%d:%02d", m, s)
        }
    }
}
