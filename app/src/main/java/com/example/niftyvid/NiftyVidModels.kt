package com.example.niftyvid

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AmberSpark
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.CyberFuchsia
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.NeonAmethyst

enum class NiftyVidCameraMotion(
    val id: String,
    val label: String,
    val promptDirective: String,
    val accentColor: Color
) {
    NATURAL(
        id = "natural",
        label = "Natural Motion",
        promptDirective = "",
        accentColor = NeonAmethyst
    ),
    ZOOM_IN(
        id = "zoom_in",
        label = "Zoom In",
        promptDirective = "smooth cinematic camera zoom in slowly toward the main subject",
        accentColor = CyanPulse
    ),
    ZOOM_OUT(
        id = "zoom_out",
        label = "Zoom Out",
        promptDirective = "smooth cinematic camera zoom out gradually revealing the wider environment",
        accentColor = ElectricViolet
    ),
    PAN(
        id = "pan",
        label = "Pan",
        promptDirective = "steady horizontal cinematic camera pan smoothly sweeping across the scene",
        accentColor = EmeraldGlow
    ),
    TRACKING_SHOT(
        id = "tracking_shot",
        label = "Tracking Shot",
        promptDirective = "dynamic smooth camera tracking shot moving in sync with the subject",
        accentColor = AmberSpark
    ),
    ORBIT_360(
        id = "orbit_360",
        label = "360 Orbit",
        promptDirective = "continuous 360-degree orbital camera movement circling smoothly around the subject",
        accentColor = CyberFuchsia
    );

    companion object {
        fun fromId(id: String): NiftyVidCameraMotion =
            entries.firstOrNull { it.id == id } ?: NATURAL
    }
}

enum class NiftyVidBackendMode(
    val id: String,
    val label: String,
    val endpointHint: String,
    val description: String
) {
    CLOUDFLARE_WORKER(
        id = "cloudflare_worker",
        label = "Cloudflare Worker",
        endpointHint = "https://nifty-vid.<your-subdomain>.workers.dev",
        description = "Calls your deployed IgorCSIS/nifty-vid Cloudflare Worker (POST /generate + live SSE proxy to HF_SPACE_BASE)."
    ),
    HF_SPACE_DIRECT(
        id = "hf_space_direct",
        label = "Direct HF Space (ZeroGPU)",
        endpointHint = "https://zerogpu-aoti-wan2-2-fp8da-aoti-faster.hf.space",
        description = "Connects directly from Android (no browser CORS needed) to the public Wan 2.2 FP8DA AoTI Gradio Space."
    );

    companion object {
        fun fromId(id: String): NiftyVidBackendMode =
            entries.firstOrNull { it.id == id } ?: HF_SPACE_DIRECT
    }
}

data class NiftyVidProbeResult(
    val isConnected: Boolean = false,
    val isChecking: Boolean = false,
    val gpuReady: Boolean = false,
    val endpointSummary: String = "Not tested yet",
    val detail: String = "Configure your Cloudflare Worker URL or Direct Wan 2.2 HF Space URL and tap Test Connection.",
    val latencyMs: Long = 0L,
    val checkedAt: Long = 0L
)

data class NiftyVidProgress(
    val stageTitle: String = "",
    val detail: String = "",
    val progressFraction: Float = 0f,
    val elapsedSec: Int = 0
)

data class NiftyVidClipRecord(
    val id: String,
    val mp4Path: String,
    val thumbnailPath: String,
    val motionPrompt: String,
    val finalPrompt: String,
    val cameraMotionId: String,
    val durationSec: Float,
    val steps: Int,
    val backendLabel: String,
    val fileSizeBytes: Long,
    val createdAt: Long
)
