package com.example.niftyvid

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.diagnostics.ApiLogLevel
import com.example.video.Mp4Validator
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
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
class NiftyVidPipelineTest {

    private lateinit var app: Application
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        ApiDiagnosticsTracker.init(app)
        ApiDiagnosticsTracker.clearLogs()
        tempDir = File(app.cacheDir, "nifty_test_${System.currentTimeMillis()}").apply { mkdirs() }
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
        tempDir.deleteRecursively()
        ApiDiagnosticsTracker.clearLogs()
    }

    @Test
    fun `camera motion enum supports all 5 requested movements and blends into motion prompt`() {
        val client = NiftyVidClient()
        val required = listOf(
            NiftyVidCameraMotion.ZOOM_IN to "Zoom In",
            NiftyVidCameraMotion.ZOOM_OUT to "Zoom Out",
            NiftyVidCameraMotion.PAN to "Pan",
            NiftyVidCameraMotion.TRACKING_SHOT to "Tracking Shot",
            NiftyVidCameraMotion.ORBIT_360 to "360 Orbit"
        )
        required.forEach { (motion, expectedLabel) ->
            assertEquals(expectedLabel, motion.label)
            val combined = client.composeMotionPrompt("A lantern glowing in mist.", motion)
            assertTrue(combined.contains("A lantern glowing in mist"))
            assertTrue(combined.contains(motion.promptDirective))
        }
    }

    @Test
    fun `Cloudflare Worker POST generate streams SSE, validates real MP4, and enforces 4_5s cap`() = runBlocking {
        val mp4Bytes = buildValidMinimalMp4Bytes()
        var seenOrigin = ""
        var seenMultipartBody = ""

        server.createContext("/generate") { ex ->
            seenOrigin = ex.requestHeaders.getFirst("Origin").orEmpty()
            if (ex.requestMethod.equals("OPTIONS", ignoreCase = true)) {
                ex.responseHeaders.add("Access-Control-Allow-Origin", seenOrigin)
                ex.sendResponseHeaders(204, -1)
                return@createContext
            }
            seenMultipartBody = ex.requestBody.readBytes().toString(Charsets.ISO_8859_1)
            val ssePayload = """
                event: generating
                data: {"msg":"Running Wan 2.2 diffusion step 2/6"}

                event: heartbeat
                data: {"rank":0,"rank_eta":8}

                event: complete
                data: [{"url":"$baseUrl/clips/out_wan22.mp4"}]

            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, ssePayload.size.toLong())
            ex.responseBody.use { it.write(ssePayload) }
        }
        server.createContext("/clips/out_wan22.mp4") { ex ->
            ex.responseHeaders.add("Content-Type", "video/mp4")
            ex.sendResponseHeaders(200, mp4Bytes.size.toLong())
            ex.responseBody.use { it.write(mp4Bytes) }
        }

        val client = NiftyVidClient()
        val probe = client.probeBackend(
            rawUrl = baseUrl,
            mode = NiftyVidBackendMode.CLOUDFLARE_WORKER,
            originHeader = "https://igorcsis.github.io"
        )
        assertTrue(probe.isConnected)
        assertTrue(probe.endpointSummary.contains("Cloudflare Worker"))

        val srcImg = File(tempDir, "portrait.jpg").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x11, 0x22)) }
        val outMp4 = File(tempDir, "generated_worker.mp4")
        val progressEvents = mutableListOf<NiftyVidProgress>()

        val result = client.generateVideo(
            rawUrl = baseUrl,
            mode = NiftyVidBackendMode.CLOUDFLARE_WORKER,
            imageFile = srcImg,
            motionPrompt = "Wind blowing through hair",
            cameraMotion = NiftyVidCameraMotion.ORBIT_360,
            durationSec = 9.0f, // should be capped cleanly to 4.5s
            steps = 6,
            seed = 42L,
            originHeader = "https://igorcsis.github.io",
            outputFile = outMp4,
            onProgress = { progressEvents.add(it) }
        )

        assertTrue(result.isSuccess)
        assertTrue(Mp4Validator.validateMp4File(outMp4).isValid)
        assertEquals("https://igorcsis.github.io", seenOrigin)
        assertTrue(seenMultipartBody.contains("name=\"duration\""))
        assertTrue(seenMultipartBody.contains("4.5"))
        assertTrue(seenMultipartBody.contains("360-degree orbital camera"))
        assertTrue(progressEvents.any { it.detail.contains("step 2/6") || it.detail.contains("queue position") })

        assertTrue(
            ApiDiagnosticsTracker.logs.value.any {
                it.backendId == ApiBackendId.NIFTYVID && it.level == ApiLogLevel.SUCCESS
            }
        )
    }

    @Test
    fun `Direct HF Space Wan 2_2 I2V handles upload, call, SSE stream and 429 quota error`() = runBlocking {
        val mp4Bytes = buildValidMinimalMp4Bytes()
        var failWithQuota = false

        server.createContext("/gradio_api/info") { ex ->
            val info = """
                {
                  "named_endpoints": {
                    "/generate_video": {
                      "parameters": [
                        {"parameter_name": "input_image"},
                        {"parameter_name": "prompt"},
                        {"parameter_name": "steps"},
                        {"parameter_name": "duration_seconds"},
                        {"parameter_name": "seed"}
                      ]
                    }
                  }
                }
            """.trimIndent().toByteArray()
            ex.sendResponseHeaders(200, info.size.toLong())
            ex.responseBody.use { it.write(info) }
        }
        server.createContext("/gradio_api/upload") { ex ->
            ex.requestBody.readBytes()
            val payload = """["/tmp/gradio/uploaded_frame.jpg"]""".toByteArray()
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/gradio_api/call/generate_video/ev-123") { ex ->
            val sse = """
                event: generating
                data: {"msg":"ZeroGPU Wan 2.2 sampling"}

                event: complete
                data: [{"video":{"url":"$baseUrl/gradio_api/file=/tmp/wan_clip.mp4"}}]

            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, sse.size.toLong())
            ex.responseBody.use { it.write(sse) }
        }
        server.createContext("/gradio_api/call/generate_video") { ex ->
            ex.requestBody.readBytes()
            if (failWithQuota) {
                val err = """{"error":"ZeroGPU quota exceeded"}""".toByteArray()
                ex.sendResponseHeaders(429, err.size.toLong())
                ex.responseBody.use { it.write(err) }
            } else {
                val ok = """{"event_id":"ev-123"}""".toByteArray()
                ex.sendResponseHeaders(200, ok.size.toLong())
                ex.responseBody.use { it.write(ok) }
            }
        }
        server.createContext("/gradio_api/file=/tmp/wan_clip.mp4") { ex ->
            ex.responseHeaders.add("Content-Type", "video/mp4")
            ex.sendResponseHeaders(200, mp4Bytes.size.toLong())
            ex.responseBody.use { it.write(mp4Bytes) }
        }

        val client = NiftyVidClient()
        val srcImg = File(tempDir, "scene.jpg").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x55)) }
        val outMp4 = File(tempDir, "hf_direct.mp4")

        val okRes = client.generateVideo(
            rawUrl = baseUrl,
            mode = NiftyVidBackendMode.HF_SPACE_DIRECT,
            imageFile = srcImg,
            motionPrompt = "Clouds rolling across alpine peaks",
            cameraMotion = NiftyVidCameraMotion.PAN,
            durationSec = 3.5f,
            steps = 6,
            seed = 77L,
            outputFile = outMp4,
            onProgress = {}
        )
        assertTrue(okRes.isSuccess)
        assertTrue(Mp4Validator.validateMp4File(outMp4).isValid)

        failWithQuota = true
        val quotaFail = client.generateVideo(
            rawUrl = baseUrl,
            mode = NiftyVidBackendMode.HF_SPACE_DIRECT,
            imageFile = srcImg,
            motionPrompt = "Clouds rolling",
            cameraMotion = NiftyVidCameraMotion.ZOOM_IN,
            durationSec = 3.0f,
            steps = 6,
            seed = 78L,
            outputFile = File(tempDir, "should_fail.mp4"),
            onProgress = {}
        )
        assertFalse(quotaFail.isSuccess)
        assertTrue(quotaFail.exceptionOrNull()?.message.orEmpty().contains("429"))
    }

    private fun buildValidMinimalMp4Bytes(): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeBox(type: String, payload: ByteArray) {
            val hdr = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            hdr.putInt(8 + payload.size)
            hdr.put(type.toByteArray(Charsets.US_ASCII))
            out.write(hdr.array())
            out.write(payload)
        }
        val ftypPayload = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN).apply {
            put("isom".toByteArray(Charsets.US_ASCII))
            putInt(512)
            put("isom".toByteArray(Charsets.US_ASCII))
            put("iso2".toByteArray(Charsets.US_ASCII))
            put("mp41".toByteArray(Charsets.US_ASCII))
        }.array()
        writeBox("ftyp", ftypPayload)
        writeBox("moov", ByteArray(64) { 0x01 })
        writeBox("mdat", ByteArray(1024) { (it % 251).toByte() })
        return out.toByteArray()
    }
}
