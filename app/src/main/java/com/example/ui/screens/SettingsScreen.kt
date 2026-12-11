package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.ApiBackendId
import com.example.diagnostics.ApiLogEntry
import com.example.diagnostics.ApiLogLevel
import com.example.diagnostics.ApiUsageSummary
import com.example.ui.BackendConnectionCardState
import com.example.ui.SettingsUiState
import com.example.ui.components.GlassActionChip
import com.example.ui.components.GlassBadge
import com.example.ui.components.SelectableGlassChip
import com.example.ui.components.StudioGradientButton
import com.example.ui.theme.AmberSpark
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.ElectricViolet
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
import com.example.video.BackendServerMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LogFilterMode { ALL, ERRORS_ONLY, GEMINI, FREELMAPI, WAN_2_2, LTX_VIDEO, COMFYUI, NIFTYVID }

@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    logs: List<ApiLogEntry>,
    usageByBackend: Map<ApiBackendId, ApiUsageSummary>,
    onUpdateWanUrl: (String) -> Unit,
    onUpdateWanMode: (BackendServerMode) -> Unit,
    onUpdateLtxUrl: (String) -> Unit,
    onUpdateLtxMode: (BackendServerMode) -> Unit,
    onApplyDefaultLtxFreeSpace: () -> Unit,
    onUpdateComfyUrl: (String) -> Unit,
    onUpdateFreeLlmUrl: (String) -> Unit = {},
    onUpdateFreeLlmKey: (String) -> Unit = {},
    onUpdateFreeLlmModel: (String) -> Unit = {},
    onUpdateFreeLlmFallbackModel: (String) -> Unit = {},
    onToggleFreeLlmAutoFallback: (Boolean) -> Unit = {},
    onSelectAiTextProviderMode: (AiTextProviderMode) -> Unit = {},
    onFetchFreeLlmModels: () -> Unit = {},
    onTestFreeLlm: () -> Unit = {},
    onTestGemini: () -> Unit,
    onTestWan: () -> Unit,
    onTestLtx: () -> Unit,
    onTestComfy: () -> Unit,
    onTestAll: () -> Unit,
    onClearLogs: () -> Unit,
    onDismissBanner: () -> Unit,
    onBuildReport: () -> String,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var logFilter by remember { mutableStateOf(LogFilterMode.ALL) }
    var showFreeGuide by remember { mutableStateOf(true) }
    var showWorkerCode by remember { mutableStateOf(false) }

    val filteredLogs = remember(logs, logFilter) {
        when (logFilter) {
            LogFilterMode.ALL -> logs
            LogFilterMode.ERRORS_ONLY -> logs.filter { it.level == ApiLogLevel.ERROR }
            LogFilterMode.GEMINI -> logs.filter { it.backendId == ApiBackendId.GEMINI_AI }
            LogFilterMode.FREELMAPI -> logs.filter { it.backendId == ApiBackendId.FREELMAPI }
            LogFilterMode.WAN_2_2 -> logs.filter { it.backendId == ApiBackendId.WAN_2_2 }
            LogFilterMode.LTX_VIDEO -> logs.filter { it.backendId == ApiBackendId.LTX_VIDEO }
            LogFilterMode.COMFYUI -> logs.filter { it.backendId == ApiBackendId.COMFYUI }
            LogFilterMode.NIFTYVID -> logs.filter { it.backendId == ApiBackendId.NIFTYVID }
        }
    }

    val errorCountTotal = remember(logs) { logs.count { it.level == ApiLogLevel.ERROR } }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Optional feedback banner
            val banner = uiState.bannerMessage
            if (!banner.isNullOrBlank()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(
                                shape = RoundedCornerShape(14.dp),
                                containerColor = GlassSurfaceStrong,
                                borderAccent = EmeraldGlow.copy(alpha = 0.5f)
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissBanner) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = TextMuted)
                        }
                    }
                }
            }

            // Hero Summary & Test All
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(
                            shape = RoundedCornerShape(22.dp),
                            containerColor = GlassSurfaceStrong,
                            borderAccent = ElectricViolet.copy(alpha = 0.5f)
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassBadge(
                            text = "Free-First Architecture",
                            accentColor = EmeraldGlow,
                            leadingIcon = Icons.Rounded.Hub
                        )
                        GlassBadge(
                            text = "Zero Auto-Billing",
                            accentColor = CyanPulse
                        )
                    }
                    Text(
                        text = "API & Backend Settings",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Inspect real integration status, test Gemini & free open-weight video backends (Wan 2.2, LTX-Video, ComfyUI), and monitor live API usage & errors. No fake statuses or paid billing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    StudioGradientButton(
                        text = "Test All Backends Now",
                        icon = Icons.Rounded.WifiFind,
                        isLoading = uiState.gemini.isTesting || uiState.freeLlmApi.isTesting || uiState.wan22.isTesting || uiState.ltxVideo.isTesting || uiState.comfyUi.isTesting,
                        onClick = onTestAll,
                        testTag = "test_all_backends_button"
                    )
                }
            }

            // 1. Gemini API — Firebase AI Logic
            item {
                GeminiSettingsCard(
                    uiState = uiState,
                    onTestGemini = onTestGemini
                )
            }

            // FreeLLMAPI — Separate OpenAI Text Model Router
            item {
                FreeLlmSettingsCard(
                    state = uiState.freeLlmApi,
                    onBaseUrlChange = onUpdateFreeLlmUrl,
                    onApiKeyChange = onUpdateFreeLlmKey,
                    onSelectModel = onUpdateFreeLlmModel,
                    onSelectFallbackModel = onUpdateFreeLlmFallbackModel,
                    onToggleAutoFallback = onToggleFreeLlmAutoFallback,
                    onSelectTextProviderMode = onSelectAiTextProviderMode,
                    onFetchModels = onFetchFreeLlmModels,
                    onTestConnection = onTestFreeLlm,
                    onCopyText = onCopyText,
                    onDownloadText = onDownloadText
                )
            }

            // 2. Wan 2.2 — GPU Worker
            item {
                VideoBackendSettingsCard(
                    title = "2. Wan 2.2 — GPU Worker",
                    subtitle = "Open-weight Alibaba Wan 2.2 (TI2V-5B / A14B, Apache 2.0) for real Text-to-Video & Image-to-Video.",
                    icon = Icons.Rounded.MovieCreation,
                    accentColor = CyanPulse,
                    cardState = uiState.wan22,
                    availableModes = listOf(
                        BackendServerMode.CUSTOM_WORKER,
                        BackendServerMode.HUGGINGFACE_SPACE,
                        BackendServerMode.FAL_AI
                    ),
                    urlPlaceholder = "http://192.168.1.50:8000 or https://wan-ai-wan2-2.hf.space",
                    cardTestTag = "settings_wan_card",
                    urlTestTag = "settings_wan_url_input",
                    buttonTestTag = "test_wan_button",
                    onUrlChange = onUpdateWanUrl,
                    onModeChange = onUpdateWanMode,
                    onTest = onTestWan
                )
            }

            // 3. LTX-Video — Backend Connection
            item {
                VideoBackendSettingsCard(
                    title = "3. LTX-Video — Backend Connection",
                    subtitle = "Fast Lightricks LTX-Video (2B / 13B) via free Hugging Face Space or self-hosted GPU worker.",
                    icon = Icons.Rounded.Speed,
                    accentColor = NeonAmethyst,
                    cardState = uiState.ltxVideo,
                    availableModes = listOf(
                        BackendServerMode.HUGGINGFACE_SPACE,
                        BackendServerMode.CUSTOM_WORKER,
                        BackendServerMode.FAL_AI
                    ),
                    urlPlaceholder = "https://lightricks-ltx-video-distilled.hf.space",
                    cardTestTag = "settings_ltx_card",
                    urlTestTag = "settings_ltx_url_input",
                    buttonTestTag = "test_ltx_button",
                    extraAction = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SelectableGlassChip(
                                label = "Fill Free LTX Space URL Hint",
                                selected = uiState.ltxVideo.url.contains("lightricks-ltx-video", ignoreCase = true),
                                accentColor = NeonAmethyst,
                                onClick = onApplyDefaultLtxFreeSpace,
                                modifier = Modifier.testTag("fill_ltx_free_hint_button")
                            )
                        }
                    },
                    onUrlChange = onUpdateLtxUrl,
                    onModeChange = onUpdateLtxMode,
                    onTest = onTestLtx
                )
            }

            // 4. ComfyUI — Server Connection
            item {
                VideoBackendSettingsCard(
                    title = "4. ComfyUI — Server Connection",
                    subtitle = "Local PC, Google Colab, or LAN ComfyUI server (/system_stats, /queue, Wan 2.2 & LTX-Video workflows + VHS_VideoCombine).",
                    icon = Icons.Rounded.Memory,
                    accentColor = EmeraldGlow,
                    cardState = uiState.comfyUi,
                    availableModes = emptyList(),
                    urlPlaceholder = "http://192.168.1.50:8188",
                    cardTestTag = "settings_comfy_card",
                    urlTestTag = "settings_comfy_url_input",
                    buttonTestTag = "test_comfy_button",
                    onUrlChange = onUpdateComfyUrl,
                    onModeChange = {},
                    onTest = onTestComfy
                )
            }

            // Optional Third-Party Secrets Info (Never Invents or Exposes Keys)
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(
                            shape = RoundedCornerShape(18.dp),
                            containerColor = GlassSurface,
                            borderAccent = GlassBorderSubtle
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AmberSpark.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = AmberSpark,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Optional Secret: FAL_KEY", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            GlassBadge(
                                text = if (uiState.isFalKeyPresentInSecrets) "In BuildConfig" else "Not Set",
                                accentColor = if (uiState.isFalKeyPresentInSecrets) AmberSpark else TextMuted
                            )
                        }
                        Text(
                            text = uiState.falKeyStatusNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // How to Connect Free Services Guide + Copyable worker_server.py
            item {
                FreeServicesGuideCard(
                    expanded = showFreeGuide,
                    showWorkerCode = showWorkerCode,
                    workerScript = uiState.workerPythonScript,
                    onToggleExpanded = { showFreeGuide = !showFreeGuide },
                    onToggleWorkerCode = { showWorkerCode = !showWorkerCode },
                    onCopyText = onCopyText,
                    onDownloadText = onDownloadText
                )
            }

            // 5. API Usage & Error Logs Header + Summary
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassPanel(shape = RoundedCornerShape(20.dp))
                        .testTag("settings_logs_section")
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
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = NeonAmethyst,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "5. API Usage & Error Logs",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        GlassBadge(
                            text = if (errorCountTotal == 0) "${logs.size} Events" else "$errorCountTotal Errors",
                            accentColor = if (errorCountTotal == 0) EmeraldGlow else RoseAlert
                        )
                    }

                    // Per-backend usage counters
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ApiBackendId.entries.forEach { backendId ->
                            val stat = usageByBackend[backendId] ?: ApiUsageSummary(backendId)
                            if (backendId != ApiBackendId.FAL_AI || stat.totalCalls > 0) {
                                UsageCounterRow(stat = stat)
                            }
                        }
                    }

                    // Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val chips = listOf(
                            LogFilterMode.ALL to "All (${logs.size})",
                            LogFilterMode.ERRORS_ONLY to "Errors ($errorCountTotal)",
                            LogFilterMode.GEMINI to "Gemini",
                            LogFilterMode.FREELMAPI to "FreeLLMAPI",
                            LogFilterMode.WAN_2_2 to "Wan 2.2",
                            LogFilterMode.LTX_VIDEO to "LTX",
                            LogFilterMode.COMFYUI to "ComfyUI",
                            LogFilterMode.NIFTYVID to "NiftyVid"
                        )
                        chips.forEach { (mode, label) ->
                            SelectableGlassChip(
                                label = label,
                                selected = logFilter == mode,
                                accentColor = if (mode == LogFilterMode.ERRORS_ONLY) RoseAlert else ElectricViolet,
                                onClick = { logFilter = mode },
                                modifier = Modifier.testTag("log_filter_${mode.name.lowercase()}")
                            )
                        }
                    }

                    // Export & Clear Logs
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionChip(
                            icon = Icons.Rounded.ContentCopy,
                            label = "Copy Logs",
                            onClick = { onCopyText(onBuildReport()) },
                            testTag = "copy_api_logs_button",
                            modifier = Modifier.weight(1f)
                        )
                        GlassActionChip(
                            icon = Icons.Rounded.Download,
                            label = "Export .txt",
                            onClick = { onDownloadText("diagnostics", "wai_api_diagnostics.txt", onBuildReport()) },
                            testTag = "export_api_logs_button",
                            modifier = Modifier.weight(1f)
                        )
                        GlassActionChip(
                            icon = Icons.Rounded.DeleteOutline,
                            label = "Clear",
                            accentColor = RoseAlert,
                            onClick = onClearLogs,
                            testTag = "clear_api_logs_button",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (filteredLogs.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassPanel(shape = RoundedCornerShape(18.dp), containerColor = GlassSurface)
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (logs.isEmpty()) "No API events recorded yet" else "No matching log entries",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "Tap any Test Connection button above or run any AI / Video generation tool to inspect live latency, requests, and errors.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                items(filteredLogs, key = { it.id }) { entry ->
                    ApiLogEntryCard(entry = entry)
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun GeminiSettingsCard(
    uiState: SettingsUiState,
    onTestGemini: () -> Unit
) {
    val g = uiState.gemini
    val probe = g.lastProbe
    val statusBadgeText = when {
        g.isTesting -> "Testing..."
        probe == null -> "Not Tested"
        probe.isConnected -> "Connected (${probe.latencyMs}ms)"
        else -> "Failed"
    }
    val statusBadgeColor = when {
        g.isTesting -> CyanPulse
        probe == null -> AmberSpark
        probe.isConnected -> EmeraldGlow
        else -> RoseAlert
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = statusBadgeColor.copy(alpha = 0.45f)
            )
            .testTag("settings_gemini_card")
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = ElectricViolet,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "1. Gemini API — Firebase AI Logic",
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
            text = "Keyless cloud integration via Firebase AI Logic & Firebase App Check (zero hardcoded API keys).",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Text(
            text = "Firebase App: ${if (g.firebaseAppInitialized) "Initialized" else "Not Initialized"} • Project: ${g.firebaseProjectId}",
            style = MaterialTheme.typography.labelSmall,
            color = CyanPulse
        )
        Text(
            text = "Models: ${g.primaryModel} (primary) → ${g.fallbackModel} (fallback)",
            style = MaterialTheme.typography.labelSmall,
            color = NeonAmethyst
        )
        Text(
            text = "Security: ${g.appCheckProvider}",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )

        if (probe != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated.copy(alpha = 0.78f))
                    .padding(10.dp)
            ) {
                Text(
                    text = probe.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (probe.isConnected) EmeraldGlow else RoseAlert
                )
            }
        }

        StudioGradientButton(
            text = if (g.isTesting) "Testing Gemini API..." else "Test Gemini Connection",
            icon = Icons.Rounded.WifiFind,
            isLoading = g.isTesting,
            enabled = !g.isTesting,
            onClick = onTestGemini,
            testTag = "test_gemini_button"
        )
    }
}

@Composable
private fun VideoBackendSettingsCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    cardState: BackendConnectionCardState,
    availableModes: List<BackendServerMode>,
    urlPlaceholder: String,
    cardTestTag: String,
    urlTestTag: String,
    buttonTestTag: String,
    extraAction: (@Composable () -> Unit)? = null,
    onUrlChange: (String) -> Unit,
    onModeChange: (BackendServerMode) -> Unit,
    onTest: () -> Unit
) {
    val health = cardState.health
    val badgeText = when {
        cardState.isTesting -> "Testing..."
        health.checkedAt == 0L -> "Not Tested"
        health.isConnected && health.gpuAvailable -> "GPU Connected"
        health.isConnected -> "Connected (Limited)"
        else -> "Disconnected"
    }
    val badgeColor = when {
        cardState.isTesting -> CyanPulse
        health.checkedAt == 0L -> AmberSpark
        health.isConnected && health.gpuAvailable -> EmeraldGlow
        health.isConnected -> AmberSpark
        else -> RoseAlert
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                containerColor = GlassSurfaceStrong,
                borderAccent = badgeColor.copy(alpha = 0.42f)
            )
            .testTag(cardTestTag)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(imageVector = icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            GlassBadge(
                text = badgeText,
                accentColor = badgeColor,
                leadingIcon = if (health.isConnected && health.gpuAvailable) Icons.Rounded.CheckCircle else null
            )
        }

        Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)

        if (availableModes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableModes.forEach { mode ->
                    SelectableGlassChip(
                        label = mode.label,
                        selected = cardState.serverMode == mode,
                        accentColor = accentColor,
                        onClick = { onModeChange(mode) }
                    )
                }
            }
        }

        OutlinedTextField(
            value = cardState.url,
            onValueChange = onUrlChange,
            label = {
                Text(
                    if (cardState.serverMode == BackendServerMode.FAL_AI) "fal.ai Queue Base URL (Optional)"
                    else "Server / Space URL"
                )
            },
            placeholder = { Text(urlPlaceholder, color = TextMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ObsidianElevated.copy(alpha = 0.72f),
                unfocusedContainerColor = ObsidianElevated.copy(alpha = 0.50f),
                focusedBorderColor = accentColor,
                unfocusedBorderColor = GlassBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedLabelColor = accentColor,
                unfocusedLabelColor = TextMuted
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(urlTestTag)
        )

        if (extraAction != null) {
            extraAction()
        }

        // Honest status breakdown box
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianElevated.copy(alpha = 0.75f))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = health.gpuName,
                style = MaterialTheme.typography.labelLarge,
                color = if (health.checkedAt > 0L && !health.isConnected) RoseAlert else TextPrimary
            )
            if (health.checkedAt > 0L) {
                Text("VRAM: ${health.vramSummary}", style = MaterialTheme.typography.labelSmall, color = CyanPulse)
                Text("Models: ${health.loadedModelsSummary}", style = MaterialTheme.typography.labelSmall, color = NeonAmethyst)
                Text(health.queueSummary, style = MaterialTheme.typography.labelSmall, color = AmberSpark)
            }
            Text(health.statusDetail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }

        StudioGradientButton(
            text = if (cardState.isTesting) "Testing Connection..." else "Test Connection",
            icon = Icons.Rounded.WifiFind,
            isLoading = cardState.isTesting,
            enabled = !cardState.isTesting,
            onClick = onTest,
            testTag = buttonTestTag
        )
    }
}

@Composable
private fun FreeServicesGuideCard(
    expanded: Boolean,
    showWorkerCode: Boolean,
    workerScript: String,
    onToggleExpanded: () -> Unit,
    onToggleWorkerCode: () -> Unit,
    onCopyText: (String) -> Unit,
    onDownloadText: (String, String, String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassPanel(
                shape = RoundedCornerShape(20.dp),
                containerColor = GlassSurface,
                borderAccent = CyanPulse.copy(alpha = 0.38f)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggleExpanded)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CloudQueue, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("How to Connect Free Services ($0)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            }
            Text(
                text = if (expanded) "Hide" else "Show Guide",
                style = MaterialTheme.typography.labelMedium,
                color = CyanPulse
            )
        }

        if (expanded) {
            FreeGuideRow(
                title = "1. Gemini AI (Free via Firebase AI Logic)",
                body = "Already built in with Firebase App Check. All 9 tools, 5-minute documentary scripts, and 30-scene breakdowns run free with zero API key setup."
            )
            FreeGuideRow(
                title = "2. Hugging Face ZeroGPU Spaces (Free Cloud GPU)",
                body = "Use public or duplicated Spaces like lightricks-ltx-video-distilled.hf.space or Wan-AI/Wan2.2. Select Hugging Face Space mode, paste the direct *.hf.space URL, and wake the Space in a browser if you see HTTP 503."
            )
            FreeGuideRow(
                title = "3. ComfyUI on Your PC / Free Colab T4 (12–16 GB VRAM)",
                body = "Install ComfyUI + Wan 2.2 / LTX-Video weights + ComfyUI-VideoHelperSuite (VHS_VideoCombine). Run: python main.py --listen 0.0.0.0 --port 8188 and enter http://<PC-LAN-IP>:8188."
            )
            FreeGuideRow(
                title = "4. Self-Hosted FastAPI GPU Worker (Wan 2.2 + LTX + FFmpeg)",
                body = "Run the included Python FastAPI worker on any Linux/Windows CUDA PC, Google Colab T4, or Kaggle GPU and connect with HTTP (LAN or Cloudflare Tunnel)."
            )
            FreeGuideRow(
                title = "5. FreeLLMAPI OpenAI Text Router (Scripts, Scenes & SEO)",
                body = "Deploy https://github.com/tashfeenahmed/freellmapi (npm start / Docker) to aggregate free Groq, Cerebras, OpenRouter, Mistral, and Gemini keys securely on your own server. Enter its /v1 Base URL above to route documentary scripts, scene prompts, titles, descriptions, and SEO with automatic failover."
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianElevated.copy(alpha = 0.72f))
                    .clickable(onClick = onToggleWorkerCode)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = CyanPulse, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("worker_server.py (Wan 2.2 + LTX-Video + FFmpeg)", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                }
                Text(if (showWorkerCode) "Hide Code" else "View / Export", style = MaterialTheme.typography.labelSmall, color = CyanPulse)
            }

            if (showWorkerCode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianElevated)
                        .padding(12.dp)
                ) {
                    Text(
                        text = workerScript,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = TextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionChip(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy worker.py",
                        onClick = { onCopyText(workerScript) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassActionChip(
                        icon = Icons.Rounded.Download,
                        label = "Download .py",
                        onClick = { onDownloadText("worker", "worker_server.py", workerScript) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FreeGuideRow(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianElevated.copy(alpha = 0.56f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        Text(body, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

@Composable
private fun UsageCounterRow(stat: ApiUsageSummary) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianElevated.copy(alpha = 0.62f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stat.backendId.displayName, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            if (!stat.lastError.isNullOrBlank()) {
                Text(
                    text = "Last error: ${stat.lastError}",
                    style = MaterialTheme.typography.labelSmall,
                    color = RoseAlert,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${stat.successCalls} ok",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = EmeraldGlow
            )
            Text(
                text = "${stat.errorCalls} err",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (stat.errorCalls > 0) RoseAlert else TextMuted
            )
            if (stat.lastLatencyMs > 0L) {
                Text(
                    text = "${stat.lastLatencyMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanPulse
                )
            }
        }
    }
}

@Composable
private fun ApiLogEntryCard(entry: ApiLogEntry) {
    val levelColor = when (entry.level) {
        ApiLogLevel.SUCCESS -> EmeraldGlow
        ApiLogLevel.ERROR -> RoseAlert
        ApiLogLevel.INFO -> CyanPulse
    }
    val timeText = remember(entry.timestampMs) {
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestampMs))
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = GlassSurfaceStrong.copy(alpha = 0.68f),
        border = BorderStroke(1.dp, levelColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (entry.level == ApiLogLevel.ERROR) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                        contentDescription = entry.level.name,
                        tint = levelColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${entry.backendId.displayName} • ${entry.operation}",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                GlassBadge(
                    text = if (entry.latencyMs > 0L) "$timeText • ${entry.latencyMs}ms" else timeText,
                    accentColor = levelColor
                )
            }
            Text(
                text = entry.detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (entry.level == ApiLogLevel.ERROR) RoseAlert else TextSecondary
            )
        }
    }
}
