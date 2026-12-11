package com.example.video

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StudioDatabase
import com.example.data.local.StudioRepository
import com.example.data.local.VideoProjectEntity
import com.example.data.local.VideoSceneEntity
import com.example.ui.screens.video.VideoDurationSettingsSection
import com.example.ui.theme.AiStudioTheme
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoBackendAndPipelineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "video_test_${System.currentTimeMillis()}").apply { mkdirs() }
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
        tempDir.deleteRecursively()
    }

    @Test
    fun `probe ComfyUI reports GPU, VRAM, and live queue wait`() = runBlocking {
        server.createContext("/system_stats") { ex ->
            val payload = """
                {
                  "devices": [
                    {
                      "name": "cuda:0 NVIDIA GeForce RTX 4090",
                      "vram_total": 25757220864,
                      "vram_free": 21474836480
                    }
                  ]
                }
            """.trimIndent().toByteArray()
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/queue") { ex ->
            val payload = """
                {
                  "queue_running": [["job-1"]],
                  "queue_pending": [["job-2"], ["job-3"]]
                }
            """.trimIndent().toByteArray()
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }

        val client = VideoBackendClient()
        val info = client.probeBackend(baseUrl, BackendServerMode.COMFYUI_LOCAL)

        assertTrue(info.isConnected)
        assertTrue(info.gpuAvailable)
        assertTrue(info.gpuName.contains("RTX 4090"))
        assertTrue(info.queueSummary.contains("1 running, 2 pending"))
        assertTrue(info.estimatedWaitSec > 0)
    }

    @Test
    fun `probe HuggingFace Space reports endpoints and handles sleeping 503 honestly`() = runBlocking {
        var shouldSleep = false
        server.createContext("/gradio_api/info") { ex ->
            if (shouldSleep) {
                ex.sendResponseHeaders(503, 0)
                ex.responseBody.close()
            } else {
                val payload = """
                    {
                      "named_endpoints": {
                        "/generate_video": {},
                        "/i2v_generate": {}
                      }
                    }
                """.trimIndent().toByteArray()
                ex.sendResponseHeaders(200, payload.size.toLong())
                ex.responseBody.use { it.write(payload) }
            }
        }
        server.createContext("/config") { ex ->
            val payload = """{"title": "Wan 2.2 Free Space", "queue_size": 3}""".toByteArray()
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }

        val client = VideoBackendClient()
        val okInfo = client.probeBackend(baseUrl, BackendServerMode.HUGGINGFACE_SPACE)
        assertTrue(okInfo.isConnected)
        assertTrue(okInfo.gpuAvailable)
        assertTrue(okInfo.loadedModelsSummary.contains("/generate_video"))
        assertTrue(okInfo.queueSummary.contains("3 in Gradio queue"))

        shouldSleep = true
        val sleepingInfo = client.probeBackend(baseUrl, BackendServerMode.HUGGINGFACE_SPACE)
        assertFalse(sleepingInfo.isConnected)
        assertFalse(sleepingInfo.gpuAvailable)
        assertTrue(sleepingInfo.statusDetail.contains("503"))
    }

    @Test
    fun `generate 5s Wan22 clip via Custom Worker T2V & I2V validates real MP4 container`() = runBlocking {
        val sampleMp4 = buildValidMinimalMp4Bytes()
        var capturedBody = ""

        server.createContext("/generate_clip") { ex ->
            capturedBody = ex.requestBody.bufferedReader().readText()
            ex.responseHeaders.add("Content-Type", "video/mp4")
            ex.sendResponseHeaders(200, sampleMp4.size.toLong())
            ex.responseBody.use { it.write(sampleMp4) }
        }

        val client = VideoBackendClient()
        val refImage = File(tempDir, "ref_frame.jpg").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02)) }
        val outClip = File(tempDir, "scene_5s.mp4")

        val result = client.generateSceneClip(
            rawUrl = baseUrl,
            serverMode = BackendServerMode.CUSTOM_WORKER,
            model = VideoBackendModel.WAN_2_2_TI2V_5B,
            generationMode = VideoGenerationMode.IMAGE_TO_VIDEO,
            prompt = "Orbital camera sweeping over ancient sunken temple pillars, volumetric light rays",
            aspectRatio = VideoAspectRatio.RATIO_16_9,
            durationSec = 5,
            seed = 1234L,
            referenceImageFile = refImage,
            outputFile = outClip
        )

        assertTrue("Expected valid 5s MP4 result, got ${result.exceptionOrNull()}", result.isSuccess)
        assertTrue(outClip.exists())
        val mp4Check = Mp4Validator.validateMp4File(outClip)
        assertTrue(mp4Check.isValid)
        assertEquals("isom", mp4Check.majorBrand)

        val sentJson = JSONObject(capturedBody)
        assertEquals("i2v", sentJson.getString("mode"))
        assertEquals(5, sentJson.getInt("duration_sec"))
        assertTrue(sentJson.getString("image_base64").isNotBlank())
    }

    @Test
    fun `HuggingFace Space SSE endpoint returns downloadable MP4 and rejects fake HTML response`() = runBlocking {
        val sampleMp4 = buildValidMinimalMp4Bytes()
        var returnFakeHtml = false

        server.createContext("/gradio_api/info") { ex ->
            val payload = """{"named_endpoints": {"/generate": {}}}""".toByteArray()
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/gradio_api/call/generate") { ex ->
            val path = ex.requestURI.path
            if (ex.requestMethod == "POST") {
                val resp = """{"event_id": "evt_42"}""".toByteArray()
                ex.sendResponseHeaders(200, resp.size.toLong())
                ex.responseBody.use { it.write(resp) }
            } else if (path.endsWith("/evt_42")) {
                val sse = (
                    "event: generating\n" +
                        "data: null\n\n" +
                        "event: complete\n" +
                        "data: [{\"url\": \"$baseUrl/files/clip.mp4\"}]\n\n"
                    ).toByteArray()
                ex.responseHeaders.add("Content-Type", "text/event-stream")
                ex.sendResponseHeaders(200, sse.size.toLong())
                ex.responseBody.use { it.write(sse) }
            }
        }
        server.createContext("/files/clip.mp4") { ex ->
            val bytes = if (returnFakeHtml) {
                "<!DOCTYPE html><html><body>Fake 502 error</body></html>".toByteArray()
            } else {
                sampleMp4
            }
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }

        val client = VideoBackendClient()
        val okFile = File(tempDir, "hf_ok.mp4")
        val okRes = client.generateSceneClip(
            rawUrl = baseUrl,
            serverMode = BackendServerMode.HUGGINGFACE_SPACE,
            model = VideoBackendModel.LTX_VIDEO_2B,
            generationMode = VideoGenerationMode.TEXT_TO_VIDEO,
            prompt = "Bioluminescent jellyfish drifting in dark abyssal trench",
            aspectRatio = VideoAspectRatio.RATIO_9_16,
            durationSec = 5,
            seed = 77L,
            outputFile = okFile
        )
        assertTrue(okRes.isSuccess)
        assertTrue(Mp4Validator.validateMp4File(okFile).isValid)

        returnFakeHtml = true
        val badFile = File(tempDir, "hf_fake.mp4")
        val failRes = client.generateSceneClip(
            rawUrl = baseUrl,
            serverMode = BackendServerMode.HUGGINGFACE_SPACE,
            model = VideoBackendModel.LTX_VIDEO_2B,
            generationMode = VideoGenerationMode.TEXT_TO_VIDEO,
            prompt = "Test HTML rejection",
            aspectRatio = VideoAspectRatio.RATIO_9_16,
            durationSec = 5,
            seed = 78L,
            outputFile = badFile
        )
        assertTrue("Fake HTML error page must be rejected", failRes.isFailure)
        assertFalse("Invalid file should be deleted", badFile.exists())
    }

    @Test
    fun `remote FFmpeg assembly uploads ready clips and validates stitched MP4`() = runBlocking {
        val sampleClip = File(tempDir, "scene_1.mp4").apply { writeBytes(buildValidMinimalMp4Bytes()) }
        val sampleFinal = buildValidMinimalMp4Bytes()
        var receivedMultipart = false

        server.createContext("/assemble_ffmpeg") { ex ->
            val bodyBytes = ex.requestBody.readBytes()
            val bodyText = String(bodyBytes, Charsets.ISO_8859_1)
            receivedMultipart = bodyText.contains("scene_001.mp4") && bodyText.contains("16:9")
            ex.responseHeaders.add("Content-Type", "video/mp4")
            ex.sendResponseHeaders(200, sampleFinal.size.toLong())
            ex.responseBody.use { it.write(sampleFinal) }
        }

        val project = VideoProjectEntity(
            id = 9L,
            title = "Ocean Abyss",
            topicPrompt = "Deep ocean life",
            styleId = VideoVisualStyle.NATURE_DOCUMENTARY.id,
            aspectRatioId = VideoAspectRatio.RATIO_16_9.id,
            backendModelId = VideoBackendModel.WAN_2_2_TI2V_5B.id,
            backendServerMode = BackendServerMode.CUSTOM_WORKER.id,
            backendUrl = baseUrl
        )
        val scene = VideoSceneEntity(
            id = 1L,
            projectId = 9L,
            sceneIndex = 0,
            startSec = 0,
            endSec = 10,
            narrationText = "Beneath two thousand meters of crushing water, light becomes language.",
            subtitleText = "Light becomes language.",
            videoPrompt = "Deep sea anglerfish glowing in pitch dark trench",
            visualMood = "Mysterious",
            clipLocalPath = sampleClip.absolutePath,
            clipSource = "WAN_2_2_T2V",
            status = SceneClipStatus.COMPLETED.id
        )

        val outFinal = File(tempDir, "stitched.mp4")
        val client = VideoBackendClient()
        val res = client.assembleViaRemoteWorker(
            rawUrl = baseUrl,
            project = project,
            scenes = listOf(scene),
            srtContent = "1\n00:00:00,000 --> 00:00:10,000\nLight becomes language.\n",
            outputFile = outFinal
        )

        assertTrue(receivedMultipart)
        assertTrue(res.isSuccess)
        assertTrue(Mp4Validator.validateMp4File(outFinal).isValid)

        val assembler = VideoAssembler(context)
        val ffmpegSh = assembler.buildFfmpegAssemblyScript(project, listOf(scene))
        assertTrue(ffmpegSh.contains("ffmpeg -y"))
        assertTrue(ffmpegSh.contains("scale=1280:720"))
        assertTrue(ffmpegSh.contains("subtitles=subtitles.srt"))
    }

    @Test
    fun `Room persistence saves 30 scenes and allows retrying failed scene without losing completed ones`() = runBlocking {
        val memDb = Room.inMemoryDatabaseBuilder(context, StudioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = StudioRepository(memDb.projectDao(), memDb.chatDao(), memDb.videoDao())
            val projId = repo.saveVideoProject(
                VideoProjectEntity(
                    title = "History of Silk Road",
                    topicPrompt = "Silk Road documentary",
                    styleId = VideoVisualStyle.HISTORICAL_RECONSTRUCTION.id,
                    aspectRatioId = VideoAspectRatio.RATIO_16_9.id,
                    backendModelId = VideoBackendModel.WAN_2_2_TI2V_5B.id,
                    backendServerMode = BackendServerMode.COMFYUI_LOCAL.id,
                    backendUrl = baseUrl,
                    sceneDurationSec = 5
                )
            )
            val thirtyScenes = (0 until 30).map { idx ->
                VideoSceneEntity(
                    projectId = projId,
                    sceneIndex = idx,
                    startSec = idx * 10,
                    endSec = (idx + 1) * 10,
                    narrationText = "Segment ${idx + 1} narration.",
                    subtitleText = "Segment ${idx + 1}",
                    videoPrompt = "Caravan crossing mountain pass at dawn, scene ${idx + 1}",
                    visualMood = "Epic",
                    status = when (idx) {
                        0 -> SceneClipStatus.COMPLETED.id
                        1 -> SceneClipStatus.FAILED.id
                        else -> SceneClipStatus.PENDING.id
                    },
                    clipLocalPath = if (idx == 0) "/tmp/scene_1.mp4" else ""
                )
            }
            repo.replaceScenes(projId, thirtyScenes)

            val saved = repo.getScenes(projId)
            assertEquals(30, saved.size)
            assertEquals(SceneClipStatus.COMPLETED.id, saved[0].status)
            assertEquals(SceneClipStatus.FAILED.id, saved[1].status)

            // Retry only scene[1] -> completed, scene[0] preserved intact
            repo.updateScene(
                saved[1].copy(
                    status = SceneClipStatus.COMPLETED.id,
                    clipLocalPath = "/tmp/scene_2.mp4",
                    errorMessage = ""
                )
            )
            val afterRetry = repo.getScenes(projId)
            assertEquals(SceneClipStatus.COMPLETED.id, afterRetry[0].status)
            assertEquals("/tmp/scene_1.mp4", afterRetry[0].clipLocalPath)
            assertEquals(SceneClipStatus.COMPLETED.id, afterRetry[1].status)
            assertEquals("/tmp/scene_2.mp4", afterRetry[1].clipLocalPath)

            val srt = VoiceoverAudioService(context).buildSrtContent(afterRetry)
            assertTrue(srt.contains("00:00:00,000 --> 00:00:10,000"))
            assertTrue(srt.contains("00:04:50,000 --> 00:05:00,000"))
        } finally {
            memDb.close()
        }
    }

    @Test
    fun `fal_ai validates missing FAL_KEY honestly and completes queue Wan22 MP4 clip`() = runBlocking {
        val client = VideoBackendClient()
        val missingHealth = client.probeBackend(baseUrl, BackendServerMode.FAL_AI, falApiKey = "MY_FAL_KEY")
        assertFalse(missingHealth.isConnected)
        assertTrue(missingHealth.gpuName.contains("FAL_KEY Not Set"))

        val sampleMp4 = buildValidMinimalMp4Bytes()
        var authSeen = ""
        server.createContext("/fal-ai/wan/v2.2-5b/text-to-video") { ex ->
            authSeen = ex.requestHeaders.getFirst("Authorization").orEmpty()
            val path = ex.requestURI.path
            when {
                ex.requestMethod == "POST" -> {
                    val body = """
                        {
                          "request_id": "req_99",
                          "status_url": "$baseUrl/fal-ai/wan/v2.2-5b/text-to-video/requests/req_99/status",
                          "response_url": "$baseUrl/fal-ai/wan/v2.2-5b/text-to-video/requests/req_99"
                        }
                    """.trimIndent().toByteArray()
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                path.endsWith("/probe-check") -> {
                    ex.sendResponseHeaders(404, 0)
                    ex.responseBody.close()
                }
                path.endsWith("/status") -> {
                    val body = """{"status": "COMPLETED"}""".toByteArray()
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                else -> {
                    val body = """{"video": {"url": "$baseUrl/fal-video.mp4"}}""".toByteArray()
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
            }
        }
        server.createContext("/fal-video.mp4") { ex ->
            ex.responseHeaders.add("Content-Type", "video/mp4")
            ex.sendResponseHeaders(200, sampleMp4.size.toLong())
            ex.responseBody.use { it.write(sampleMp4) }
        }

        val okHealth = client.probeBackend(baseUrl, BackendServerMode.FAL_AI, falApiKey = "test_key_placeholder")
        assertTrue(okHealth.isConnected)
        assertTrue(okHealth.gpuAvailable)
        assertEquals("Key test_key_placeholder", authSeen)

        val outClip = File(tempDir, "fal_wan.mp4")
        val res = client.generateSceneClip(
            rawUrl = baseUrl,
            serverMode = BackendServerMode.FAL_AI,
            model = VideoBackendModel.WAN_2_2_TI2V_5B,
            generationMode = VideoGenerationMode.TEXT_TO_VIDEO,
            prompt = "Orbital shot over glowing coral reefs",
            aspectRatio = VideoAspectRatio.RATIO_16_9,
            durationSec = 5,
            seed = 99L,
            outputFile = outClip,
            falApiKey = "test_key_placeholder"
        )
        assertTrue(res.isSuccess)
        assertTrue(Mp4Validator.validateMp4File(outClip).isValid)
    }

    @Test
    fun `VideoDurationOption calculates exact 10s scene counts for 1 to 20 minute options`() {
        val expected = mapOf(
            VideoDurationOption.ONE_MINUTE to (60 to 6),
            VideoDurationOption.THREE_MINUTES to (180 to 18),
            VideoDurationOption.FIVE_MINUTES to (300 to 30),
            VideoDurationOption.TEN_MINUTES to (600 to 60),
            VideoDurationOption.FIFTEEN_MINUTES to (900 to 90),
            VideoDurationOption.TWENTY_MINUTES to (1200 to 120)
        )
        assertEquals(6, VideoDurationOption.entries.size)
        expected.forEach { (option, pair) ->
            assertEquals(pair.first, option.totalDurationSec)
            assertEquals(pair.second, option.sceneCount)
            assertEquals(option, VideoDurationOption.fromDurationSec(pair.first))
        }
    }

    @Test
    fun `Room persistence supports 20 minute project with 120 sequential 10s scenes`() = runBlocking {
        val memDb = Room.inMemoryDatabaseBuilder(context, StudioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = StudioRepository(memDb.projectDao(), memDb.chatDao(), memDb.videoDao())
            val projId = repo.saveVideoProject(
                VideoProjectEntity(
                    title = "History of Astronomy",
                    topicPrompt = "Complete 20-minute astronomy documentary",
                    styleId = VideoVisualStyle.REALISTIC_DOCUMENTARY.id,
                    aspectRatioId = VideoAspectRatio.RATIO_16_9.id,
                    backendModelId = VideoBackendModel.WAN_2_2_TI2V_5B.id,
                    backendServerMode = BackendServerMode.CUSTOM_WORKER.id,
                    backendUrl = baseUrl,
                    targetDurationSec = VideoDurationOption.TWENTY_MINUTES.totalDurationSec,
                    sceneDurationSec = 10
                )
            )
            val scenes = (0 until VideoDurationOption.TWENTY_MINUTES.sceneCount).map { idx ->
                VideoSceneEntity(
                    projectId = projId,
                    sceneIndex = idx,
                    startSec = idx * 10,
                    endSec = (idx + 1) * 10,
                    narrationText = "Astronomy segment ${idx + 1}",
                    subtitleText = "Segment ${idx + 1}",
                    videoPrompt = "Deep space nebula scene ${idx + 1}",
                    visualMood = "Awe"
                )
            }
            repo.replaceScenes(projId, scenes)
            val saved = repo.getScenes(projId)
            assertEquals(120, saved.size)
            assertEquals(1190, saved.last().startSec)
            assertEquals(1200, saved.last().endSec)

            val srt = VoiceoverAudioService(context).buildSrtContent(saved)
            assertTrue(srt.contains("00:19:50,000 --> 00:20:00,000"))
        } finally {
            memDb.close()
        }
    }

    @Test
    fun `VideoDurationSettingsSection displays all 6 durations and updates scene count on selection`() {
        val selectedState = androidx.compose.runtime.mutableStateOf(VideoDurationOption.FIVE_MINUTES)
        composeRule.setContent {
            AiStudioTheme {
                VideoDurationSettingsSection(
                    selectedDuration = selectedState.value,
                    onSelectDuration = { selectedState.value = it }
                )
            }
        }

        VideoDurationOption.entries.forEach { option ->
            composeRule.onNodeWithTag("video_duration_${option.minutes}m").assertIsDisplayed()
        }
        composeRule.onNodeWithText("30 Scenes (10s each)").assertIsDisplayed()

        composeRule.onNodeWithTag("video_duration_20m").performClick()
        composeRule.waitForIdle()
        assertEquals(VideoDurationOption.TWENTY_MINUTES, selectedState.value)
        composeRule.onNodeWithText("120 Scenes (10s each)").assertIsDisplayed()
    }

    private fun buildValidMinimalMp4Bytes(): ByteArray {
        val out = ByteArrayOutputStream()

        fun writeBox(type: String, payload: ByteArray) {
            val totalSize = 8 + payload.size
            val hdr = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            hdr.putInt(totalSize)
            hdr.put(type.toByteArray(Charsets.US_ASCII))
            out.write(hdr.array())
            out.write(payload)
        }

        // ftyp box: major_brand=isom, minor=512, compatible=[isom, iso2, mp41]
        val ftypPayload = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN).apply {
            put("isom".toByteArray(Charsets.US_ASCII))
            putInt(512)
            put("isom".toByteArray(Charsets.US_ASCII))
            put("iso2".toByteArray(Charsets.US_ASCII))
            put("mp41".toByteArray(Charsets.US_ASCII))
        }.array()
        writeBox("ftyp", ftypPayload)

        // moov box (non-empty metadata header)
        writeBox("moov", ByteArray(64) { 0x01 })

        // mdat box (> 512 bytes sample media payload)
        writeBox("mdat", ByteArray(1024) { (it % 251).toByte() })

        return out.toByteArray()
    }
}
