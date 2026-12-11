package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.FreeLlmApiService
import com.example.diagnostics.AiTextProviderMode
import com.example.ui.FreeLlmSettingsCardState
import com.example.ui.components.GlassActionChip
import com.example.ui.components.GlassBadge
import com.example.ui.components.SelectableGlassChip
import com.example.ui.components.StudioGradientButton
import com.example.ui.theme.AmberSpark
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldGlow
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel

@Composable
fun FreeLlmSettingsCard(
    state: FreeLlmSettingsCardState,
    onBaseUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onSelectFallbackModel: (String) -> Unit,
    onToggleAutoFallback: (Boolean) -> Unit,
    onSelectTextProviderMode: (AiTextProviderMode) -> Unit,
    onFetchModels: () -> Unit,
    onTestConnection: () -> Unit,
    onCopyText: (String) -> Unit = {},
    onDownloadText: (String, String, String) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var showApiKey by remember { mutableStateOf(false) }
    var showRepoSetup by remember { mutableStateOf(false) }
    var selectedSetupTarget by remember { mutableStateOf(0) } // 0=Termux, 1=PC/Source, 2=Docker

    val probe = state.lastProbe
    val statusBadgeText = when {
        state.isTesting -> "Testing..."
        probe == null -> "Not Tested"
        probe.isConnected -> "Connected (${probe.latencyMs}ms)"
        else -> "Disconnected"
    }
    val statusBadgeColor = when {
        state.isTesting -> CyanPulse
        probe == null -> AmberSpark
        probe.isConnected -> EmeraldGlow
        else -> RoseAlert
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = ObsidianElevated.copy(alpha = 0.72f),
        unfocusedContainerColor = ObsidianElevated.copy(alpha = 0.50f),
        focusedBorderColor = CyanPulse,
        unfocusedBorderColor = GlassBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        focusedLabelColor = CyanPulse,
        unfocusedLabelColor = TextMuted
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = statusBadgeColor.copy(alpha = 0.45f)
            )
            .testTag("settings_freellm_card")
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.AltRoute,
                    contentDescription = null,
                    tint = CyanPulse,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "FreeLLMAPI — OpenAI Text Router",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            GlassBadge(
                text = statusBadgeText,
                accentColor = statusBadgeColor,
                leadingIcon = if (probe?.isConnected == true) Icons.Rounded.CheckCircle else null
            )
        }

        Text(
            text = "Separate OpenAI-compatible multi-provider text router (/v1/chat/completions & /v1/models) for documentary scripts, scene prompts, titles, descriptions, and SEO. Does not replace Wan 2.2, LTX-Video, NiftyVid, Seedance, or Kling video generators.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        // Backend Key Isolation Note
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianElevated.copy(alpha = 0.65f))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = EmeraldGlow,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (state.isSecretsKeyPresent) {
                    "FREELMAPI_API_KEY detected via BuildConfig Secrets. Upstream provider keys stay encrypted on your FreeLLMAPI backend server."
                } else {
                    "Security: Upstream LLM provider keys stay on your self-hosted FreeLLMAPI server backend. Only enter your optional unified router token (freellmapi-...) or set FREELMAPI_API_KEY in AI Studio Secrets."
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (state.isSecretsKeyPresent) EmeraldGlow else TextSecondary,
                modifier = Modifier.weight(1f)
            )
        }

        // Active AI Text Provider Mode
        Text(
            text = "Active AI Text Provider (Scripts, Scenes, Titles & SEO)",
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
                    selected = state.textProviderMode == mode,
                    accentColor = if (mode == AiTextProviderMode.FREELMAPI) CyanPulse else NeonAmethyst,
                    onClick = { onSelectTextProviderMode(mode) },
                    modifier = Modifier.testTag("text_provider_${mode.id}")
                )
            }
        }

        OutlinedTextField(
            value = state.baseUrl,
            onValueChange = onBaseUrlChange,
            label = { Text("API Base URL (OpenAI /v1)") },
            placeholder = { Text("http://192.168.1.50:3001/v1", color = TextMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_freellm_url_input")
        )

        // One-tap URL presets matching official FreeLLMAPI deployment targets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple("Termux Local", "http://127.0.0.1:3001/v1", "freellm_preset_termux"),
                Triple("Emulator Host", "http://10.0.2.2:3001/v1", "freellm_preset_emulator"),
                Triple("Desktop App (31415)", "http://10.0.2.2:31415/v1", "freellm_preset_desktop")
            ).forEach { (label, presetUrl, tag) ->
                SelectableGlassChip(
                    label = label,
                    selected = state.baseUrl.trim().equals(presetUrl, ignoreCase = true),
                    accentColor = CyanPulse,
                    onClick = { onBaseUrlChange(presetUrl) },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        OutlinedTextField(
            value = state.apiKey,
            onValueChange = onApiKeyChange,
            label = {
                Text(
                    if (state.isSecretsKeyPresent && state.apiKey.isBlank()) {
                        "Unified API Key (Using Secrets FREELMAPI_API_KEY)"
                    } else {
                        "Unified API Key (Optional Override)"
                    }
                )
            },
            placeholder = { Text("freellmapi-...", color = TextMuted) },
            singleLine = true,
            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showApiKey = !showApiKey }) {
                    Icon(
                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                        tint = TextMuted
                    )
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_freellm_key_input")
        )

        // Model selection + Fetch Models
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Model Selection (${state.selectedModel})",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
                modifier = Modifier.weight(1f)
            )
            GlassActionChip(
                icon = Icons.Rounded.Refresh,
                label = if (state.isFetchingModels) "Loading..." else "Fetch /v1/models",
                accentColor = CyanPulse,
                onClick = { if (!state.isFetchingModels) onFetchModels() },
                testTag = "fetch_freellm_models_button"
            )
        }

        // Router virtual presets (automatic selection strategies)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FreeLlmApiService.BUILT_IN_ROUTER_PRESETS.forEach { (modelId, _) ->
                SelectableGlassChip(
                    label = modelId,
                    selected = state.selectedModel == modelId,
                    accentColor = CyanPulse,
                    onClick = { onSelectModel(modelId) },
                    modifier = Modifier.testTag("freellm_model_chip_${modelId.replace(":", "_")}")
                )
            }
        }

        // Dynamically fetched models from /v1/models
        val catalogModels = state.availableModels.filter { !it.isVirtualRouter }
        if (catalogModels.isNotEmpty()) {
            Text(
                text = "Server Catalog Models (${catalogModels.size})",
                style = MaterialTheme.typography.labelSmall,
                color = NeonAmethyst
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                catalogModels.take(24).forEach { modelInfo ->
                    SelectableGlassChip(
                        label = modelInfo.id,
                        selected = state.selectedModel == modelInfo.id,
                        accentColor = if (modelInfo.executionStatus == "ready") EmeraldGlow else AmberSpark,
                        onClick = { onSelectModel(modelInfo.id) }
                    )
                }
            }
        }

        // Automatic Model Fallback Switch & Fallback Strategy
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianElevated.copy(alpha = 0.6f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Automatic Model Fallback",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Auto-retries ${state.fallbackModel} → auto on 429/5xx/timeout",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            Switch(
                checked = state.autoFallback,
                onCheckedChange = onToggleAutoFallback,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = CyanPulse,
                    checkedTrackColor = CyanPulse.copy(alpha = 0.35f)
                ),
                modifier = Modifier.testTag("freellm_auto_fallback_switch")
            )
        }

        if (state.autoFallback) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Fallback:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                listOf("auto:reliable", "auto", "auto:balanced", "auto:fast").forEach { fb ->
                    SelectableGlassChip(
                        label = fb,
                        selected = state.fallbackModel == fb,
                        accentColor = NeonAmethyst,
                        onClick = { onSelectFallbackModel(fb) }
                    )
                }
            }
        }

        // Honest status / probe output box
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianElevated.copy(alpha = 0.78f))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = state.modelsStatusNote,
                style = MaterialTheme.typography.labelSmall,
                color = CyanPulse
            )
            if (probe != null) {
                if (probe.routedVia.isNotBlank()) {
                    Text(
                        text = "X-Routed-Via: ${probe.routedVia} (fallbacks: ${probe.fallbackAttempts})",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = NeonAmethyst
                    )
                }
                Text(
                    text = probe.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (probe.isConnected) EmeraldGlow else RoseAlert
                )
            }
        }

        StudioGradientButton(
            text = if (state.isTesting) "Testing FreeLLMAPI..." else "Test FreeLLMAPI Connection",
            icon = Icons.Rounded.WifiFind,
            isLoading = state.isTesting,
            enabled = !state.isTesting,
            onClick = onTestConnection,
            testTag = "test_freellm_button"
        )

        // Collapsible Repo Setup Guide & Exportable Scripts (Termux / PC Source / Docker)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianElevated.copy(alpha = 0.72f))
                .clickable { showRepoSetup = !showRepoSetup }
                .testTag("freellm_repo_setup_toggle")
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.Code,
                    contentDescription = null,
                    tint = CyanPulse,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "FreeLLMAPI Server Setup (Termux / Docker / PC)",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = if (showRepoSetup) "Hide" else "Setup Scripts",
                style = MaterialTheme.typography.labelSmall,
                color = CyanPulse
            )
        }

        AnimatedVisibility(visible = showRepoSetup) {
            val scriptText = when (selectedSetupTarget) {
                0 -> FreeLlmApiService.buildTermuxSetupScript()
                1 -> FreeLlmApiService.buildServerLanSetupScript()
                else -> FreeLlmApiService.buildDockerSetupSnippet()
            }
            val scriptFilename = when (selectedSetupTarget) {
                0 -> "setup_freellmapi_termux.sh"
                1 -> "setup_freellmapi_server.sh"
                else -> "setup_freellmapi_docker.sh"
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianElevated.copy(alpha = 0.85f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Run FreeLLMAPI directly on this phone via Termux (F-Droid, Node >=22.13), via Desktop App (port 31415), or on your PC/Docker with HOST_BIND=0.0.0.0:",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Android Termux" to 0,
                        "PC / Linux Source" to 1,
                        "Docker Compose" to 2
                    ).forEach { (label, idx) ->
                        SelectableGlassChip(
                            label = label,
                            selected = selectedSetupTarget == idx,
                            accentColor = CyanPulse,
                            onClick = { selectedSetupTarget = idx }
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianElevated)
                        .padding(10.dp)
                ) {
                    Text(
                        text = scriptText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = TextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionChip(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy Script",
                        onClick = { onCopyText(scriptText) },
                        testTag = "copy_freellm_setup_button",
                        modifier = Modifier.weight(1f)
                    )
                    GlassActionChip(
                        icon = Icons.Rounded.Download,
                        label = "Save .sh",
                        onClick = { onDownloadText("freellmapi", scriptFilename, scriptText) },
                        testTag = "download_freellm_setup_button",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
