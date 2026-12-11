package com.example.video

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AmberSpark
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.CyberFuchsia
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.NeonAmethyst

enum class VideoVisualStyle(
    val id: String,
    val label: String,
    val promptDirective: String,
    val accentColor: Color,
    val legacyIds: List<String> = emptyList()
) {
    REALISTIC_DOCUMENTARY(
        id = "realistic_documentary",
        label = "Realistic Documentary",
        promptDirective = "photorealistic documentary cinematography, natural editorial lighting, steady observational camera movement, crisp real-world detail",
        accentColor = CyanPulse,
        legacyIds = listOf("documentary", "realistic_cinematic")
    ),
    CINEMATIC_3D(
        id = "cinematic_3d",
        label = "Cinematic 3D",
        promptDirective = "high-end cinematic 3D CGI animation, volumetric global illumination, subsurface scattering, dramatic camera framing",
        accentColor = NeonAmethyst,
        legacyIds = listOf("3d_animation")
    ),
    HISTORICAL_RECONSTRUCTION(
        id = "historical_reconstruction",
        label = "Historical Reconstruction",
        promptDirective = "period-accurate historical reconstruction, authentic wardrobe and architecture, natural atmospheric haze, subtle 35mm film grain",
        accentColor = AmberSpark,
        legacyIds = listOf("historical")
    ),
    CARTOON_ANIMATION(
        id = "cartoon_animation",
        label = "Cartoon Animation",
        promptDirective = "vibrant 2D cel-shaded cartoon animation, clean expressive outlines, rich color palette, fluid hand-crafted studio animation style",
        accentColor = ElectricViolet,
        legacyIds = listOf("cartoon")
    ),
    SCIENCE_FICTION(
        id = "science_fiction",
        label = "Science Fiction",
        promptDirective = "futuristic sci-fi cinematography, sleek megastructures, volumetric neon and starlight, high-tech atmospheric scale",
        accentColor = CyberFuchsia
    ),
    NATURE_DOCUMENTARY(
        id = "nature_documentary",
        label = "Nature Documentary",
        promptDirective = "ultra-detailed wildlife and earth documentary cinematography, golden hour natural light, telephoto and macro lens realism, BBC-style steadicam",
        accentColor = EmeraldGlow
    );

    companion object {
        fun fromId(id: String): VideoVisualStyle =
            entries.firstOrNull { it.id == id || id in it.legacyIds } ?: REALISTIC_DOCUMENTARY
    }
}

enum class VideoAspectRatio(
    val id: String,
    val label: String,
    val width: Int,
    val height: Int,
    val usageNote: String
) {
    RATIO_16_9("16:9", "16:9 Landscape", 1280, 720, "YouTube & Widescreen"),
    RATIO_9_16("9:16", "9:16 Vertical", 720, 1280, "Shorts, Reels & TikTok"),
    RATIO_1_1("1:1", "1:1 Square", 720, 720, "Social Feed");

    companion object {
        fun fromId(id: String): VideoAspectRatio =
            entries.firstOrNull { it.id == id } ?: RATIO_16_9
    }
}

enum class VideoDurationOption(
    val minutes: Int,
    val label: String,
    val shortLabel: String
) {
    ONE_MINUTE(1, "1 minute", "1 min"),
    THREE_MINUTES(3, "3 minutes", "3 min"),
    FIVE_MINUTES(5, "5 minutes", "5 min"),
    TEN_MINUTES(10, "10 minutes", "10 min"),
    FIFTEEN_MINUTES(15, "15 minutes", "15 min"),
    TWENTY_MINUTES(20, "20 minutes", "20 min");

    val totalDurationSec: Int
        get() = minutes * 60

    val sceneCount: Int
        get() = calculateSceneCount(totalDurationSec)

    val estimatedWordCount: Int
        get() = minutes * 150

    companion object {
        const val SCENE_WINDOW_SEC = 10

        fun calculateSceneCount(totalDurationSec: Int): Int {
            return (totalDurationSec / SCENE_WINDOW_SEC).coerceAtLeast(1)
        }

        fun fromDurationSec(totalDurationSec: Int): VideoDurationOption {
            return entries.minByOrNull { kotlin.math.abs(it.totalDurationSec - totalDurationSec) }
                ?: FIVE_MINUTES
        }
    }
}

enum class VideoGenerationMode(
    val id: String,
    val label: String,
    val shortLabel: String
) {
    TEXT_TO_VIDEO("t2v", "Text-to-Video", "T2V"),
    IMAGE_TO_VIDEO("i2v", "Image-to-Video", "I2V");

    companion object {
        fun fromId(id: String): VideoGenerationMode =
            entries.firstOrNull { it.id == id } ?: TEXT_TO_VIDEO
    }
}

enum class VideoBackendModel(
    val id: String,
    val displayName: String,
    val familyName: String,
    val repoUrl: String,
    val licenseSummary: String,
    val vramRequirement: String,
    val resolutionNote: String,
    val estimatedSecPer10sClip: Int,
    val comfyModelKey: String,
    val supportsI2v: Boolean,
    val hfSpaceHint: String
) {
    WAN_2_2_TI2V_5B(
        id = "wan_2_2_5b",
        displayName = "Wan 2.2 TI2V-5B",
        familyName = "Wan 2.2 (Alibaba)",
        repoUrl = "https://github.com/Wan-Video/Wan2.2",
        licenseSummary = "Apache 2.0 (Free & Commercial)",
        vramRequirement = "12–16 GB CUDA VRAM",
        resolutionNote = "T2V + I2V • 5–10s @ 24fps",
        estimatedSecPer10sClip = 65,
        comfyModelKey = "wan2.2_ti2v_5B_fp16.safetensors",
        supportsI2v = true,
        hfSpaceHint = "Wan-AI/Wan2.2"
    ),
    WAN_2_2_T2V_A14B(
        id = "wan_2_2_14b",
        displayName = "Wan 2.2 A14B (MoE)",
        familyName = "Wan 2.2 (Alibaba)",
        repoUrl = "https://github.com/Wan-Video/Wan2.2",
        licenseSummary = "Apache 2.0 (Free & Commercial)",
        vramRequirement = "22–26 GB VRAM (FP8) / 16 GB w/ offload",
        resolutionNote = "T2V + I2V MoE • 5–10s HD",
        estimatedSecPer10sClip = 140,
        comfyModelKey = "wan2.2_t2v_14B_fp8.safetensors",
        supportsI2v = true,
        hfSpaceHint = "Wan-AI/Wan2.2-T2V-A14B"
    ),
    LTX_VIDEO_2B(
        id = "ltx_2b",
        displayName = "LTX-Video 2B (Fast)",
        familyName = "LTX-Video (Lightricks)",
        repoUrl = "https://github.com/Lightricks/LTX-Video",
        licenseSummary = "Code: Apache 2.0 • Weights: Open-Weights License",
        vramRequirement = "12–16 GB CUDA VRAM",
        resolutionNote = "T2V + I2V • Fast 5–10s Clips",
        estimatedSecPer10sClip = 25,
        comfyModelKey = "ltx-video-2b-v0.9.5.safetensors",
        supportsI2v = true,
        hfSpaceHint = "Lightricks/ltx-video-distilled"
    ),
    LTX_VIDEO_13B(
        id = "ltx_13b",
        displayName = "LTX-Video 13B+",
        familyName = "LTX-Video (Lightricks)",
        repoUrl = "https://github.com/Lightricks/LTX-Video",
        licenseSummary = "Code: Apache 2.0 • Weights: Open-Weights License",
        vramRequirement = "24–32 GB CUDA VRAM (FP8)",
        resolutionNote = "T2V + I2V • High-Fidelity 5–10s",
        estimatedSecPer10sClip = 75,
        comfyModelKey = "ltx-video-13b-fp8.safetensors",
        supportsI2v = true,
        hfSpaceHint = "Lightricks/LTX-Video"
    );

    companion object {
        fun fromId(id: String): VideoBackendModel =
            entries.firstOrNull { it.id == id } ?: WAN_2_2_TI2V_5B
    }
}

enum class BackendServerMode(
    val id: String,
    val label: String,
    val endpointHint: String
) {
    CUSTOM_WORKER(
        id = "custom_worker",
        label = "Self-Hosted Worker",
        endpointHint = "http://192.168.1.50:8000"
    ),
    COMFYUI_LOCAL(
        id = "comfyui_local",
        label = "ComfyUI Server",
        endpointHint = "http://192.168.1.50:8188"
    ),
    HUGGINGFACE_SPACE(
        id = "huggingface_space",
        label = "Hugging Face Space",
        endpointHint = "https://lightricks-ltx-video-distilled.hf.space"
    ),
    FAL_AI(
        id = "fal_ai",
        label = "fal.ai Cloud (FAL_KEY)",
        endpointHint = "https://queue.fal.run"
    );

    companion object {
        fun fromId(id: String): BackendServerMode =
            entries.firstOrNull { it.id == id } ?: CUSTOM_WORKER
    }
}

enum class SceneClipStatus(val id: String, val label: String) {
    PENDING("pending", "Pending"),
    GENERATING("generating", "Generating"),
    COMPLETED("completed", "Clip Ready"),
    FAILED("failed", "Failed");

    companion object {
        fun fromId(id: String): SceneClipStatus =
            entries.firstOrNull { it.id == id } ?: PENDING
    }
}

enum class VideoJobStatus(val id: String, val label: String) {
    DRAFT("draft", "Draft"),
    SCRIPT_READY("script_ready", "Script Ready"),
    SCENES_READY("scenes_ready", "Scenes Ready"),
    GENERATING_CLIPS("generating_clips", "Generating Clips"),
    PAUSED("paused", "Paused (Resumable)"),
    ASSEMBLING("assembling", "Assembling MP4"),
    COMPLETED("completed", "MP4 Ready"),
    ERROR("error", "Needs Attention");

    companion object {
        fun fromId(id: String): VideoJobStatus =
            entries.firstOrNull { it.id == id } ?: DRAFT
    }
}

data class GpuHealthInfo(
    val isConnected: Boolean = false,
    val isChecking: Boolean = false,
    val gpuAvailable: Boolean = false,
    val gpuName: String = "No GPU backend connected",
    val vramSummary: String = "Android phones cannot run 5B–14B video diffusion locally",
    val loadedModelsSummary: String = "No remote model verified yet",
    val queueSummary: String = "Queue: Not connected",
    val estimatedWaitSec: Int = 0,
    val ffmpegAvailable: Boolean = false,
    val freeGpuLimitNote: String = "Free GPUs (ZeroGPU Spaces, Colab T4, local 12–16 GB GPU) support 5–10s clips per scene and may enforce queue wait times or daily GPU quotas.",
    val statusDetail: String = "Configure a free Hugging Face Space, ComfyUI server, or self-hosted Wan 2.2 / LTX-Video worker URL. Paid GPU services are never auto-enabled.",
    val checkedAt: Long = 0L
)
