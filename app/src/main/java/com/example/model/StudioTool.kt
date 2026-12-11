package com.example.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoSizeSelectActual
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.AmberSpark
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.CyberFuchsia
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.RoseAlert

enum class ToolCategory(val label: String) {
    ALL("All Tools"),
    WRITING("Writing & Scripts"),
    VISUAL("Video & Visuals"),
    PRODUCTIVITY("Dev & Language")
}

enum class StudioTool(
    val id: String,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val category: ToolCategory,
    val icon: ImageVector,
    val accentColor: Color,
    val badge: String,
    val isChat: Boolean = false
) {
    CHAT(
        id = "chat",
        title = "AI Chat Assistant",
        shortTitle = "AI Chat",
        subtitle = "Multi-turn conversational workspace with persona modes",
        category = ToolCategory.PRODUCTIVITY,
        icon = Icons.Rounded.ChatBubbleOutline,
        accentColor = ElectricViolet,
        badge = "Live Chat",
        isChat = true
    ),
    STORY(
        id = "story",
        title = "AI Story Writer",
        shortTitle = "Story Writer",
        subtitle = "Craft vivid fiction, chapters, and character arcs",
        category = ToolCategory.WRITING,
        icon = Icons.Rounded.AutoStories,
        accentColor = NeonAmethyst,
        badge = "Fiction"
    ),
    DOCUMENTARY(
        id = "documentary",
        title = "AI Documentary Script",
        shortTitle = "Doc Script",
        subtitle = "Full narration, B-roll cues, and scene breakdowns",
        category = ToolCategory.WRITING,
        icon = Icons.Rounded.Movie,
        accentColor = CyanPulse,
        badge = "Production"
    ),
    IMAGE_PROMPT(
        id = "image_prompt",
        title = "AI Image Prompt",
        shortTitle = "Image Prompt",
        subtitle = "Detailed art direction, lighting, camera & variations",
        category = ToolCategory.VISUAL,
        icon = Icons.Rounded.Image,
        accentColor = CyberFuchsia,
        badge = "Art Direction"
    ),
    YOUTUBE_SEO(
        id = "youtube_seo",
        title = "AI YouTube SEO",
        shortTitle = "YouTube SEO",
        subtitle = "Viral titles, hooks, timestamps, tags & descriptions",
        category = ToolCategory.VISUAL,
        icon = Icons.Rounded.PlayCircleOutline,
        accentColor = RoseAlert,
        badge = "Creator"
    ),
    THUMBNAIL_PROMPT(
        id = "thumbnail_prompt",
        title = "AI Thumbnail Prompt",
        shortTitle = "Thumbnail",
        subtitle = "High-CTR compositions, focal expressions & text hooks",
        category = ToolCategory.VISUAL,
        icon = Icons.Rounded.PhotoSizeSelectActual,
        accentColor = AmberSpark,
        badge = "CTR Boost"
    ),
    TRANSLATOR(
        id = "translator",
        title = "AI Translator",
        shortTitle = "Translator",
        subtitle = "Nuanced multi-language translation with tone control",
        category = ToolCategory.PRODUCTIVITY,
        icon = Icons.Rounded.Translate,
        accentColor = EmeraldGlow,
        badge = "15+ Languages"
    ),
    VOICEOVER(
        id = "voiceover",
        title = "AI Voiceover Script",
        shortTitle = "Voiceover",
        subtitle = "Timed narration with [PAUSE] & emphasis cues",
        category = ToolCategory.WRITING,
        icon = Icons.Rounded.GraphicEq,
        accentColor = NeonAmethyst,
        badge = "Audio"
    ),
    CODE_ASSISTANT(
        id = "code_assistant",
        title = "AI Code Assistant",
        shortTitle = "Code Studio",
        subtitle = "Generate, debug, refactor, and explain clean code",
        category = ToolCategory.PRODUCTIVITY,
        icon = Icons.Rounded.Code,
        accentColor = CyanPulse,
        badge = "Developer"
    );

    companion object {
        fun fromId(id: String): StudioTool = entries.firstOrNull { it.id == id } ?: CHAT
    }
}

data class ToolFormData(
    val primaryInput: String = "",
    val secondaryInput: String = "",
    val optionA: String = "",
    val optionB: String = "",
    val optionC: String = ""
)

object ToolSpecs {
    data class Spec(
        val primaryLabel: String,
        val primaryPlaceholder: String,
        val secondaryLabel: String? = null,
        val secondaryPlaceholder: String? = null,
        val optionALabel: String,
        val optionAChoices: List<String>,
        val optionBLabel: String,
        val optionBChoices: List<String>,
        val optionCLabel: String? = null,
        val optionCChoices: List<String> = emptyList(),
        val sampleData: ToolFormData
    )

    fun forTool(tool: StudioTool): Spec = when (tool) {
        StudioTool.CHAT -> Spec(
            primaryLabel = "Message",
            primaryPlaceholder = "Ask anything...",
            optionALabel = "Assistant Persona",
            optionAChoices = listOf("General Strategist", "Creative Partner", "Tech Architect", "Study Tutor"),
            optionBLabel = "Response Style",
            optionBChoices = listOf("Balanced", "Concise", "Deep Dive"),
            sampleData = ToolFormData(
                primaryInput = "Help me plan a 7-day productivity system for a solo creator.",
                optionA = "General Strategist",
                optionB = "Balanced"
            )
        )

        StudioTool.STORY -> Spec(
            primaryLabel = "Story Premise or Idea",
            primaryPlaceholder = "e.g., A deep-sea diver discovers a sunken library with glowing books...",
            secondaryLabel = "Key Characters / Setting (Optional)",
            secondaryPlaceholder = "e.g., Maya, an acoustic engineer; Mariana Trench research pod",
            optionALabel = "Genre",
            optionAChoices = listOf("Sci-Fi", "Fantasy", "Mystery", "Thriller", "Drama", "Cyberpunk"),
            optionBLabel = "Tone",
            optionBChoices = listOf("Cinematic", "Suspenseful", "Poetic", "Whimsical", "Dark"),
            optionCLabel = "Length",
            optionCChoices = listOf("Flash Fiction (~350w)", "Short Story (~800w)", "Chapter 1 + Outline"),
            sampleData = ToolFormData(
                primaryInput = "An astronomer detects a repeating musical chord coming from a rogue moon passing Neptune.",
                secondaryInput = "Dr. Elena Vance, lonely orbital listening station in 2089",
                optionA = "Sci-Fi",
                optionB = "Cinematic",
                optionC = "Short Story (~800w)"
            )
        )

        StudioTool.DOCUMENTARY -> Spec(
            primaryLabel = "Documentary Subject / Topic",
            primaryPlaceholder = "e.g., How bioluminescent fungi illuminate ancient rainforests",
            secondaryLabel = "Key Angles or Facts to Cover (Optional)",
            secondaryPlaceholder = "e.g., Ecological network, night photography, indigenous folklore",
            optionALabel = "Documentary Style",
            optionAChoices = listOf("Investigative", "Nature & Cinematic", "Historical", "Tech & Future", "Biography"),
            optionBLabel = "Target Runtime",
            optionBChoices = listOf("3 Min Mini-Doc", "10 Min YouTube Doc", "20 Min Feature"),
            optionCLabel = "Production Cues",
            optionCChoices = listOf("Include B-Roll & SFX", "Narration Only"),
            sampleData = ToolFormData(
                primaryInput = "The rise and hidden engineering behind the world's deepest underwater tunnel.",
                secondaryInput = "Extreme water pressure, autonomous boring machines, human endurance",
                optionA = "Tech & Future",
                optionB = "10 Min YouTube Doc",
                optionC = "Include B-Roll & SFX"
            )
        )

        StudioTool.IMAGE_PROMPT -> Spec(
            primaryLabel = "Subject or Visual Concept",
            primaryPlaceholder = "e.g., A futuristic glass observatory floating above purple clouds",
            secondaryLabel = "Extra Details / Color Accents (Optional)",
            secondaryPlaceholder = "e.g., Volumetric mist, obsidian reflections, subtle gold rim light",
            optionALabel = "Art Style",
            optionAChoices = listOf("Photorealistic", "3D Octane Render", "Cyberpunk Concept", "Oil Painting", "Anime Studio", "Minimalist Vector"),
            optionBLabel = "Lighting & Mood",
            optionBChoices = listOf("Neon Twilight", "Golden Hour", "Dramatic Chiaroscuro", "Soft Ethereal", "Studio Rim Light"),
            optionCLabel = "Aspect & Framing",
            optionCChoices = listOf("16:9 Wide Cinema", "9:16 Vertical", "1:1 Square", "4:3 Editorial"),
            sampleData = ToolFormData(
                primaryInput = "A lone samurai standing on a neon-lit obsidian rooftop overlooking rain-slicked Tokyo",
                secondaryInput = "Purple holographic signage reflections, wet katana, swirling mist",
                optionA = "Cyberpunk Concept",
                optionB = "Neon Twilight",
                optionC = "16:9 Wide Cinema"
            )
        )

        StudioTool.YOUTUBE_SEO -> Spec(
            primaryLabel = "Video Topic or Working Title",
            primaryPlaceholder = "e.g., 5 AI workflows that save creators 10 hours a week",
            secondaryLabel = "Target Keywords / Audience (Optional)",
            secondaryPlaceholder = "e.g., content creators, automation, productivity",
            optionALabel = "Video Format",
            optionAChoices = listOf("Long-Form Video", "YouTube Shorts", "Tutorial / Walkthrough", "Podcast Clip"),
            optionBLabel = "Hook Style",
            optionBChoices = listOf("Curiosity Gap", "Bold Claim", "Problem-Solution", "Storytelling"),
            optionCLabel = "Output Focus",
            optionCChoices = listOf("Full SEO Kit", "Titles & Tags Focus"),
            sampleData = ToolFormData(
                primaryInput = "Building a complete mobile productivity workspace from scratch in 2026",
                secondaryInput = "mobile workflow, focus habits, Android setup",
                optionA = "Long-Form Video",
                optionB = "Curiosity Gap",
                optionC = "Full SEO Kit"
            )
        )

        StudioTool.THUMBNAIL_PROMPT -> Spec(
            primaryLabel = "Video Concept / Core Conflict",
            primaryPlaceholder = "e.g., Comparing a $50 budget camera vs a $5,000 cinema rig",
            secondaryLabel = "Main Subject / Emotion (Optional)",
            secondaryPlaceholder = "e.g., Creator looking shocked holding both cameras split-screen",
            optionALabel = "Thumbnail Style",
            optionAChoices = listOf("High-Contrast Split", "Dramatic Close-Up", "Clean Tech Minimal", "Before & After", "Story Mystery"),
            optionBLabel = "Color Palette",
            optionBChoices = listOf("Obsidian & Neon Purple", "Cyan vs Orange", "Red & High White", "Electric Lime & Dark"),
            optionCLabel = "Text Overlay",
            optionCChoices = listOf("2-3 Bold Words", "No Text (Pure Visual)"),
            sampleData = ToolFormData(
                primaryInput = "I tested 10 AI tools in 24 hours — only 2 actually worked",
                secondaryInput = "Glowing purple dashboard monitor behind surprised host, 24H timer badge",
                optionA = "Dramatic Close-Up",
                optionB = "Obsidian & Neon Purple",
                optionC = "2-3 Bold Words"
            )
        )

        StudioTool.TRANSLATOR -> Spec(
            primaryLabel = "Text to Translate",
            primaryPlaceholder = "Enter or paste text you want translated accurately...",
            secondaryLabel = "Context / Domain (Optional)",
            secondaryPlaceholder = "e.g., Marketing tagline, casual chat, legal notice, UI label",
            optionALabel = "Source Language",
            optionAChoices = listOf("Auto-Detect", "English", "Urdu", "Arabic", "Spanish", "French", "German", "Japanese", "Chinese", "Hindi", "Turkish"),
            optionBLabel = "Target Language",
            optionBChoices = listOf("Spanish", "Urdu", "Arabic", "French", "German", "English", "Japanese", "Chinese (Simplified)", "Korean", "Hindi", "Portuguese", "Turkish", "Italian"),
            optionCLabel = "Tone / Register",
            optionCChoices = listOf("Natural & Idiomatic", "Formal / Business", "Casual & Friendly", "Poetic / Literary", "Technical"),
            sampleData = ToolFormData(
                primaryInput = "Welcome to your creative workspace. Every great idea starts with a single spark.",
                secondaryInput = "App onboarding headline",
                optionA = "Auto-Detect",
                optionB = "Spanish",
                optionC = "Natural & Idiomatic"
            )
        )

        StudioTool.VOICEOVER -> Spec(
            primaryLabel = "Voiceover Topic or Product Message",
            primaryPlaceholder = "e.g., Launch trailer for a focus timer app for designers",
            secondaryLabel = "Call to Action / Key Points (Optional)",
            secondaryPlaceholder = "e.g., Download free today, zero distractions, dark mode",
            optionALabel = "Format",
            optionAChoices = listOf("YouTube Intro", "Commercial Ad", "Explainer Video", "TikTok / Reel Hook", "Podcast Intro"),
            optionBLabel = "Target Duration",
            optionBChoices = listOf("15 Seconds (~38w)", "30 Seconds (~75w)", "60 Seconds (~150w)", "2 Minutes (~300w)"),
            optionCLabel = "Voice Energy",
            optionCChoices = listOf("Warm & Cinematic", "Crisp & Energetic", "Calm & Authoritative", "Conversational"),
            sampleData = ToolFormData(
                primaryInput = "Introducing Nebula Focus — a serene dark workspace engineered for deep creative flow.",
                secondaryInput = "Mention distraction-free sessions and end with 'Start your first deep session today.'",
                optionA = "Commercial Ad",
                optionB = "30 Seconds (~75w)",
                optionC = "Warm & Cinematic"
            )
        )

        StudioTool.CODE_ASSISTANT -> Spec(
            primaryLabel = "Task, Feature, or Bug Description",
            primaryPlaceholder = "e.g., Write a debounce Flow extension in Kotlin with unit test ideas",
            secondaryLabel = "Existing Code Snippet (Optional)",
            secondaryPlaceholder = "Paste code to debug, refactor, or explain...",
            optionALabel = "Language / Stack",
            optionAChoices = listOf("Kotlin / Compose", "TypeScript / React", "Python", "SQL", "HTML / CSS", "Go", "Rust"),
            optionBLabel = "Task Mode",
            optionBChoices = listOf("Generate Code", "Debug & Fix", "Refactor & Optimize", "Explain Step-by-Step"),
            optionCLabel = "Output Detail",
            optionCChoices = listOf("Production + Explanation", "Concise Code Only"),
            sampleData = ToolFormData(
                primaryInput = "Create a reusable Kotlin Coroutine retry helper with exponential backoff and cancellation safety.",
                secondaryInput = "",
                optionA = "Kotlin / Compose",
                optionB = "Generate Code",
                optionC = "Production + Explanation"
            )
        )
    }

    fun defaultFormData(tool: StudioTool): ToolFormData {
        val spec = forTool(tool)
        return ToolFormData(
            primaryInput = "",
            secondaryInput = "",
            optionA = spec.optionAChoices.firstOrNull().orEmpty(),
            optionB = spec.optionBChoices.firstOrNull().orEmpty(),
            optionC = spec.optionCChoices.firstOrNull().orEmpty()
        )
    }

    fun buildPrompt(tool: StudioTool, form: ToolFormData): Pair<String, String> {
        val systemInstruction: String
        val userPrompt: String

        when (tool) {
            StudioTool.CHAT -> {
                systemInstruction = "You are a sharp, helpful AI Studio Assistant acting as ${form.optionA}. Keep your style ${form.optionB}. Be accurate, structured, and actionable."
                userPrompt = form.primaryInput
            }

            StudioTool.STORY -> {
                systemInstruction = "You are an acclaimed fiction author. Write engaging, vivid, original prose with strong sensory imagery, pacing, and believable dialogue."
                userPrompt = buildString {
                    appendLine("Write a ${form.optionA} story with a ${form.optionB} tone.")
                    appendLine("Target length: ${form.optionC}.")
                    appendLine("Premise: ${form.primaryInput}")
                    if (form.secondaryInput.isNotBlank()) {
                        appendLine("Characters & Setting: ${form.secondaryInput}")
                    }
                    appendLine("Include an evocative title at the top.")
                }
            }

            StudioTool.DOCUMENTARY -> {
                systemInstruction = "You are an award-winning documentary writer and showrunner. Structure scripts clearly with timestamps, narrator voiceover, visual B-roll directions, and sound design cues."
                userPrompt = buildString {
                    appendLine("Create a ${form.optionA} documentary script.")
                    appendLine("Runtime: ${form.optionB}.")
                    appendLine("Cue Format: ${form.optionC}.")
                    appendLine("Subject: ${form.primaryInput}")
                    if (form.secondaryInput.isNotBlank()) {
                        appendLine("Key angles/facts: ${form.secondaryInput}")
                    }
                    appendLine("Format clearly with Title, Logline, Cold Open Hook, Chapters/Acts, [NARRATOR], [B-ROLL], and [SFX/MUSIC] markers.")
                }
            }

            StudioTool.IMAGE_PROMPT -> {
                systemInstruction = "You are a senior visual director and AI image prompt engineer. Produce ultra-descriptive, unambiguous prompts with camera optics, lighting, textures, and composition."
                userPrompt = buildString {
                    appendLine("Design an AI image prompt package for:")
                    appendLine("Subject: ${form.primaryInput}")
                    if (form.secondaryInput.isNotBlank()) {
                        appendLine("Extra details: ${form.secondaryInput}")
                    }
                    appendLine("Art Style: ${form.optionA}")
                    appendLine("Lighting & Mood: ${form.optionB}")
                    appendLine("Aspect & Framing: ${form.optionC}")
                    appendLine()
                    appendLine("Provide:")
                    appendLine("1. Master Prompt (copy-ready)")
                    appendLine("2. Negative Prompt (things to exclude)")
                    appendLine("3. Camera, Lens & Lighting Breakdown")
                    appendLine("4. Three Distinct Creative Variations")
                }
            }

            StudioTool.YOUTUBE_SEO -> {
                systemInstruction = "You are a YouTube growth strategist and SEO specialist. Focus on high CTR titles, retention hooks, search-intent keywords, and clean formatting."
                userPrompt = buildString {
                    appendLine("Generate a YouTube SEO package:")
                    appendLine("Video Topic: ${form.primaryInput}")
                    if (form.secondaryInput.isNotBlank()) {
                        appendLine("Keywords / Audience: ${form.secondaryInput}")
                    }
                    appendLine("Format: ${form.optionA}")
                    appendLine("Hook Style: ${form.optionB}")
                    appendLine("Scope: ${form.optionC}")
                    appendLine()
                    appendLine("Include:")
                    appendLine("1. 5 High-CTR Title Options")
                    appendLine("2. 15-Second Opening Retention Hook")
                    appendLine("3. SEO-Optimized Video Description (with Chapter Timestamp placeholders)")
                    appendLine("4. 15 Comma-Separated Search Tags & 5 Hashtags")
                }
            }

            StudioTool.THUMBNAIL_PROMPT -> {
                systemInstruction = "You are a top YouTube thumbnail art director focused on instant mobile readability, visual contrast, curiosity gaps, and high click-through rate."
                userPrompt = buildString {
                    appendLine("Create a high-CTR Thumbnail Prompt & Art Direction plan:")
                    appendLine("Video Concept: ${form.primaryInput}")
                    if (form.secondaryInput.isNotBlank()) {
                        appendLine("Subject / Emotion: ${form.secondaryInput}")
                    }
                    appendLine("Style: ${form.optionA}")
                    appendLine("Color Palette: ${form.optionB}")
                    appendLine("Text Overlay Rule: ${form.optionC}")
                    appendLine()
                    appendLine("Provide:")
                    appendLine("1. Copy-Ready Image Generation Prompt (16:9 thumbnail)")
                    appendLine("2. 3 Bold Overlay Text Options (max 3 words each)")
                    appendLine("3. Foreground / Background Composition & Gaze Guide")
                    appendLine("4. Contrast & Mobile Readability Checklist")
                }
            }

            StudioTool.TRANSLATOR -> {
                systemInstruction = "You are a professional native-level translator and localization expert. Preserve exact meaning, idiom, cultural nuance, and requested register."
                userPrompt = buildString {
                    appendLine("Translate the following text.")
                    appendLine("Source Language: ${form.optionA}")
                    appendLine("Target Language: ${form.optionB}")
                    appendLine("Tone / Register: ${form.optionC}")
                    if (form.secondaryInput.isNotBlank()) {
                        appendLine("Context: ${form.secondaryInput}")
                    }
                    appendLine()
                    appendLine("Text:")
                    appendLine(form.primaryInput)
                    appendLine()
                    appendLine("Provide:")
                    appendLine("1. Primary Translation")
                    appendLine("2. Pronunciation / Romanization (if target uses non-Latin script, otherwise omit)")
                    appendLine("3. 2 Alternative Phrasings")
                    appendLine("4. Brief Nuance & Tone Notes")
                }
            }

            StudioTool.VOICEOVER -> {
                systemInstruction = "You are a professional voiceover scriptwriter. Write for the ear, using natural rhythm, short punchy sentences, and clear [PAUSE], [BEAT], and *emphasis* cues."
                userPrompt = buildString {
                    appendLine("Write a voiceover script:")
                    appendLine("Topic / Message: ${form.primaryInput}")
                    if (form.secondaryInput.isNotBlank()) {
                        appendLine("Key Points / CTA: ${form.secondaryInput}")
                    }
                    appendLine("Format: ${form.optionA}")
                    appendLine("Target Duration: ${form.optionB}")
                    appendLine("Voice Energy: ${form.optionC}")
                    appendLine()
                    appendLine("Include estimated word count, delivery notes, and inline [PAUSE] / [EMPHASIS] cues.")
                }
            }

            StudioTool.CODE_ASSISTANT -> {
                systemInstruction = "You are a principal software engineer. Write clean, idiomatic, bug-free, production-ready code with clear explanations and edge-case awareness."
                userPrompt = buildString {
                    appendLine("Language / Stack: ${form.optionA}")
                    appendLine("Mode: ${form.optionB}")
                    appendLine("Detail Level: ${form.optionC}")
                    appendLine("Task / Problem: ${form.primaryInput}")
                    if (form.secondaryInput.isNotBlank()) {
                        appendLine()
                        appendLine("Existing Code:")
                        appendLine("```")
                        appendLine(form.secondaryInput)
                        appendLine("```")
                    }
                }
            }
        }

        return systemInstruction to userPrompt
    }
}
