package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.StudioProjectEntity
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.SavedBackendConfigs
import com.example.model.StudioTool
import com.example.model.ToolFormData
import com.example.model.ToolSpecs
import com.example.ui.GenerationUiState
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiveStreamingDot
import com.example.ui.components.OutputActionBar
import com.example.ui.components.SelectableGlassChip
import com.example.ui.components.StopStreamingButton
import com.example.ui.components.StudioGradientButton
import com.example.ui.theme.AmberSpark
import com.example.ui.theme.CyanPulse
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

@Composable
fun GeneratorToolScreen(
    tool: StudioTool,
    form: ToolFormData,
    uiState: GenerationUiState,
    toolHistory: List<StudioProjectEntity>,
    onUpdateForm: ((ToolFormData) -> ToolFormData) -> Unit,
    onLoadSample: () -> Unit,
    onGenerate: () -> Unit,
    onStop: () -> Unit,
    onClearOutput: () -> Unit,
    onCopy: (String) -> Unit,
    onDownload: (String, String) -> Unit,
    onShare: (String, String) -> Unit,
    onSaveManual: () -> Unit,
    onOpenSavedProject: (StudioProjectEntity) -> Unit,
    textProviderConfigs: SavedBackendConfigs = SavedBackendConfigs(),
    onSelectTextProviderMode: (AiTextProviderMode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeTextMode = AiTextProviderMode.fromId(textProviderConfigs.aiTextProviderModeId)
    val spec = remember(tool) { ToolSpecs.forTool(tool) }
    val isGenerating = uiState is GenerationUiState.Loading || uiState is GenerationUiState.Streaming

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        val isWide = maxWidth >= 860.dp

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ToolHeaderCard(tool = tool, onLoadSample = onLoadSample)
                    ToolInputFormCard(
                        tool = tool,
                        spec = spec,
                        form = form,
                        isGenerating = isGenerating,
                        textProviderConfigs = textProviderConfigs,
                        onSelectTextProviderMode = onSelectTextProviderMode,
                        onUpdateForm = onUpdateForm,
                        onGenerate = onGenerate,
                        onStop = onStop
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutputStudioCard(
                        tool = tool,
                        uiState = uiState,
                        activeTextMode = activeTextMode,
                        onClear = onClearOutput,
                        onCopy = onCopy,
                        onDownload = { text -> onDownload(tool.id, text) },
                        onShare = { text -> onShare(tool.title, text) },
                        onSave = onSaveManual
                    )
                    if (toolHistory.isNotEmpty()) {
                        ToolRecentStrip(
                            tool = tool,
                            items = toolHistory,
                            onSelect = onOpenSavedProject
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ToolHeaderCard(tool = tool, onLoadSample = onLoadSample)
                ToolInputFormCard(
                    tool = tool,
                    spec = spec,
                    form = form,
                    isGenerating = isGenerating,
                    textProviderConfigs = textProviderConfigs,
                    onSelectTextProviderMode = onSelectTextProviderMode,
                    onUpdateForm = onUpdateForm,
                    onGenerate = onGenerate,
                    onStop = onStop
                )
                OutputStudioCard(
                    tool = tool,
                    uiState = uiState,
                    activeTextMode = activeTextMode,
                    onClear = onClearOutput,
                    onCopy = onCopy,
                    onDownload = { text -> onDownload(tool.id, text) },
                    onShare = { text -> onShare(tool.title, text) },
                    onSave = onSaveManual
                )
                if (toolHistory.isNotEmpty()) {
                    ToolRecentStrip(
                        tool = tool,
                        items = toolHistory,
                        onSelect = onOpenSavedProject
                    )
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun ToolHeaderCard(
    tool: StudioTool,
    onLoadSample: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                borderAccent = tool.accentColor.copy(alpha = 0.4f)
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tool.accentColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = tool.icon,
                contentDescription = tool.title,
                tint = tool.accentColor,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            onClick = onLoadSample,
            shape = RoundedCornerShape(12.dp),
            color = ObsidianElevated,
            border = BorderStroke(1.dp, GlassBorderSubtle),
            modifier = Modifier.testTag("load_sample_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = "Fill sample input",
                    tint = NeonAmethyst,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Sample",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun ToolInputFormCard(
    tool: StudioTool,
    spec: ToolSpecs.Spec,
    form: ToolFormData,
    isGenerating: Boolean,
    textProviderConfigs: SavedBackendConfigs,
    onSelectTextProviderMode: (AiTextProviderMode) -> Unit,
    onUpdateForm: ((ToolFormData) -> ToolFormData) -> Unit,
    onGenerate: () -> Unit,
    onStop: () -> Unit
) {
    val activeTextMode = AiTextProviderMode.fromId(textProviderConfigs.aiTextProviderModeId)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(shape = RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Primary Prompt Input
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = spec.primaryLabel,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            OutlinedTextField(
                value = form.primaryInput,
                onValueChange = { value -> onUpdateForm { it.copy(primaryInput = value) } },
                placeholder = {
                    Text(
                        text = spec.primaryPlaceholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted
                    )
                },
                minLines = 3,
                maxLines = 7,
                shape = RoundedCornerShape(16.dp),
                colors = studioFieldColors(tool.accentColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tool_primary_input")
            )
        }

        // Secondary Optional Input
        if (spec.secondaryLabel != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = spec.secondaryLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = form.secondaryInput,
                    onValueChange = { value -> onUpdateForm { it.copy(secondaryInput = value) } },
                    placeholder = {
                        Text(
                            text = spec.secondaryPlaceholder.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    },
                    minLines = 2,
                    maxLines = 6,
                    shape = RoundedCornerShape(16.dp),
                    colors = studioFieldColors(tool.accentColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tool_secondary_input")
                )
            }
        }

        // Option A Selector Chips
        OptionChipRow(
            label = spec.optionALabel,
            choices = spec.optionAChoices,
            selected = form.optionA,
            accentColor = tool.accentColor,
            onSelect = { chosen -> onUpdateForm { it.copy(optionA = chosen) } }
        )

        // Option B Selector Chips
        OptionChipRow(
            label = spec.optionBLabel,
            choices = spec.optionBChoices,
            selected = form.optionB,
            accentColor = NeonAmethyst,
            onSelect = { chosen -> onUpdateForm { it.copy(optionB = chosen) } }
        )

        // Option C Selector Chips
        if (spec.optionCLabel != null && spec.optionCChoices.isNotEmpty()) {
            OptionChipRow(
                label = spec.optionCLabel,
                choices = spec.optionCChoices,
                selected = form.optionC,
                accentColor = tool.accentColor,
                onSelect = { chosen -> onUpdateForm { it.copy(optionC = chosen) } }
            )
        }

        // AI Text Provider Selector (Firebase Gemini vs FreeLLMAPI Router)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "AI Text Provider",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiTextProviderMode.entries.forEach { mode ->
                    SelectableGlassChip(
                        label = mode.label,
                        selected = activeTextMode == mode,
                        accentColor = if (mode == AiTextProviderMode.FREELMAPI) CyanPulse else tool.accentColor,
                        onClick = { onSelectTextProviderMode(mode) },
                        modifier = Modifier.testTag("tool_text_provider_${mode.id}")
                    )
                }
            }
            if (activeTextMode != AiTextProviderMode.FIREBASE_GEMINI) {
                val hint = if (textProviderConfigs.freeLlmBaseUrl.isBlank()) {
                    "Configure FreeLLMAPI Base URL in API Settings (Auto mode falls back to Gemini)."
                } else {
                    "Model: ${textProviderConfigs.freeLlmModel} • Fallback: ${if (textProviderConfigs.freeLlmAutoFallback) textProviderConfigs.freeLlmFallbackModel else "Off"}"
                }
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (textProviderConfigs.freeLlmBaseUrl.isBlank()) AmberSpark else CyanPulse
                )
            }
        }

        // Generate / Stop CTA
        val ctaLabel = when {
            isGenerating -> "Generating..."
            activeTextMode == AiTextProviderMode.FREELMAPI -> "Generate with FreeLLMAPI"
            activeTextMode == AiTextProviderMode.AUTO_FREELMAPI_GEMINI -> "Generate (Auto Router)"
            else -> "Generate with Gemini"
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioGradientButton(
                text = ctaLabel,
                onClick = onGenerate,
                enabled = !isGenerating && form.primaryInput.isNotBlank(),
                isLoading = isGenerating,
                modifier = Modifier.weight(1f),
                testTag = "tool_generate_button"
            )
            if (isGenerating) {
                StopStreamingButton(onClick = onStop)
            }
        }
    }
}

@Composable
private fun OptionChipRow(
    label: String,
    choices: List<String>,
    selected: String,
    accentColor: androidx.compose.ui.graphics.Color,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            choices.forEach { choice ->
                SelectableGlassChip(
                    label = choice,
                    selected = selected == choice,
                    accentColor = accentColor,
                    onClick = { onSelect(choice) }
                )
            }
        }
    }
}

@Composable
private fun OutputStudioCard(
    tool: StudioTool,
    uiState: GenerationUiState,
    activeTextMode: AiTextProviderMode,
    onClear: () -> Unit,
    onCopy: (String) -> Unit,
    onDownload: (String) -> Unit,
    onShare: (String) -> Unit,
    onSave: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(22.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = GlassBorder
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = NeonAmethyst,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Generated Output",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }

            when (uiState) {
                is GenerationUiState.Streaming -> LiveStreamingDot()
                is GenerationUiState.Success -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassBadge(text = uiState.modelName, accentColor = EmeraldGlow)
                        Icon(
                            imageVector = Icons.Rounded.ClearAll,
                            contentDescription = "Clear output",
                            tint = TextMuted,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable(onClick = onClear)
                        )
                    }
                }
                else -> {}
            }
        }

        when (uiState) {
            is GenerationUiState.Idle -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianElevated.copy(alpha = 0.5f))
                        .padding(22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Fill out the inputs above (or tap Sample) and hit Generate with Gemini. Results stream in real time and auto-save locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                }
            }

            is GenerationUiState.Loading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = NeonAmethyst,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Connecting to ${activeTextMode.label}...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            is GenerationUiState.Streaming -> {
                OutputTextContainer(
                    text = uiState.text,
                    isCodeOrPrompt = tool == StudioTool.CODE_ASSISTANT ||
                        tool == StudioTool.IMAGE_PROMPT ||
                        tool == StudioTool.THUMBNAIL_PROMPT
                )
            }

            is GenerationUiState.Success -> {
                OutputTextContainer(
                    text = uiState.text,
                    isCodeOrPrompt = tool == StudioTool.CODE_ASSISTANT ||
                        tool == StudioTool.IMAGE_PROMPT ||
                        tool == StudioTool.THUMBNAIL_PROMPT
                )
                val wordCount = remember(uiState.text) {
                    uiState.text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                }
                Text(
                    text = "$wordCount words • ${uiState.text.length} chars",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                OutputActionBar(
                    onCopy = { onCopy(uiState.text) },
                    onDownload = { onDownload(uiState.text) },
                    onShare = { onShare(uiState.text) },
                    onSave = onSave,
                    isSaved = uiState.savedProjectId != null
                )
            }

            is GenerationUiState.Error -> {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = RoseAlert.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, RoseAlert.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Error",
                            tint = RoseAlert,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = uiState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseAlert
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputTextContainer(
    text: String,
    isCodeOrPrompt: Boolean
) {
    SelectionContainer {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianElevated.copy(alpha = 0.68f))
                .padding(14.dp)
                .testTag("tool_output_text")
        ) {
            Text(
                text = text,
                style = if (isCodeOrPrompt) {
                    MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily)
                } else {
                    MaterialTheme.typography.bodyLarge
                },
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun ToolRecentStrip(
    tool: StudioTool,
    items: List<StudioProjectEntity>,
    onSelect: (StudioProjectEntity) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(shape = RoundedCornerShape(20.dp), containerColor = GlassSurface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Recent ${tool.shortTitle} History",
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary
        )
        items.take(4).forEach { project ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated.copy(alpha = 0.58f))
                    .clickable { onSelect(project) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = project.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "${project.inputSummary} • ${ExportHelper.formatRelativeTime(project.updatedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1
                    )
                }
                Text(
                    text = "Load",
                    style = MaterialTheme.typography.labelMedium,
                    color = tool.accentColor
                )
            }
        }
    }
}

@Composable
private fun studioFieldColors(accentColor: androidx.compose.ui.graphics.Color) =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accentColor.copy(alpha = 0.85f),
        unfocusedBorderColor = GlassBorderSubtle,
        focusedContainerColor = ObsidianElevated.copy(alpha = 0.55f),
        unfocusedContainerColor = ObsidianElevated.copy(alpha = 0.42f),
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = NeonAmethyst
    )
