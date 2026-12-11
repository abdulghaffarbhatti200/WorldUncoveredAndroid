package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.ApiDiagnosticsTracker
import com.example.model.StudioTool
import com.example.ui.NiftyVidViewModel
import com.example.ui.SettingsViewModel
import com.example.ui.StudioViewModel
import com.example.ui.VideoStudioViewModel
import com.example.ui.components.GlassBadge
import com.example.ui.components.StudioSidebarContent
import com.example.ui.screens.ChatToolScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GeneratorToolScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.NiftyVidScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.video.VideoStudioScreen
import com.example.ui.theme.AiStudioTheme
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorderSubtle
import com.example.ui.theme.GlassSurfaceStrong
import com.example.ui.theme.NeonAmethyst
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.StudioAmbientBackground
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.glassPanel
import com.example.util.ExportHelper
import kotlinx.coroutines.launch
import java.io.File

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_VIDEO_STUDIO = "video_studio"
const val ROUTE_NIFTYVID = "niftyvid"
const val ROUTE_HISTORY = "history"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_TOOL = "tool/{toolId}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels.
        configureAppCheck(this, intent)
        ApiDiagnosticsTracker.init(this)

        enableEdgeToEdge()
        setContent {
            AiStudioTheme {
                AiStudioApp()
            }
        }
    }
}

@Composable
fun AiStudioApp(
    viewModel: StudioViewModel = viewModel(),
    videoViewModel: VideoStudioViewModel = viewModel(),
    settingsViewModel: SettingsViewModel = viewModel(),
    niftyVidViewModel: NiftyVidViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val routePattern = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD
    val activeToolId = backStackEntry?.arguments?.getString("toolId")
    val currentLogicalRoute = when {
        routePattern.startsWith("tool") -> "tool"
        routePattern == ROUTE_VIDEO_STUDIO -> "video_studio"
        routePattern == ROUTE_NIFTYVID -> "niftyvid"
        routePattern == ROUTE_HISTORY -> "history"
        routePattern == ROUTE_SETTINGS -> "settings"
        else -> "dashboard"
    }

    val allProjects by viewModel.allProjects.collectAsStateWithLifecycle()
    val recentProjects by viewModel.recentProjects.collectAsStateWithLifecycle()
    val filteredHistory by viewModel.filteredHistory.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val chatUiState by viewModel.chatUiState.collectAsStateWithLifecycle()
    val toolForms by viewModel.toolForms.collectAsStateWithLifecycle()
    val toolStates by viewModel.toolStates.collectAsStateWithLifecycle()
    val historyQuery by viewModel.historyQuery.collectAsStateWithLifecycle()
    val historyToolFilter by viewModel.historyToolFilter.collectAsStateWithLifecycle()
    val pinnedOnly by viewModel.pinnedOnly.collectAsStateWithLifecycle()

    val videoProjects by videoViewModel.allVideoProjects.collectAsStateWithLifecycle()
    val activeVideoProject by videoViewModel.activeProject.collectAsStateWithLifecycle()
    val activeVideoScenes by videoViewModel.activeScenes.collectAsStateWithLifecycle()
    val gpuHealth by videoViewModel.gpuHealth.collectAsStateWithLifecycle()
    val videoPipelineState by videoViewModel.pipelineState.collectAsStateWithLifecycle()

    val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val apiLogs by settingsViewModel.apiLogs.collectAsStateWithLifecycle()
    val apiUsage by settingsViewModel.usageByBackend.collectAsStateWithLifecycle()
    val textProviderConfigs by viewModel.textProviderConfigs.collectAsStateWithLifecycle()

    val niftyUiState by niftyVidViewModel.uiState.collectAsStateWithLifecycle()

    // SAF document export for text (.md, .srt, .sh)
    var pendingDownloadText by remember { mutableStateOf("") }
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null && pendingDownloadText.isNotEmpty()) {
            val saved = ExportHelper.writeTextToUri(context, uri, pendingDownloadText)
            if (saved) {
                scope.launch {
                    snackbarHostState.showSnackbar("Downloaded file to device storage")
                }
            }
        }
    }

    // SAF MP4 export
    var pendingMp4File by remember { mutableStateOf<File?>(null) }
    val createMp4Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        val src = pendingMp4File
        if (uri != null && src != null && src.exists()) {
            val saved = ExportHelper.copyFileToUri(context, src, uri)
            if (saved) {
                scope.launch {
                    snackbarHostState.showSnackbar("Exported MP4 to device storage")
                }
            }
        }
    }

    val triggerDownload: (String, String) -> Unit = { toolId, contentText ->
        pendingDownloadText = contentText
        val suggestedName = ExportHelper.buildDownloadFileName(toolId, contentText.take(30))
        createDocumentLauncher.launch(suggestedName)
    }

    val triggerNamedTextDownload: (String, String, String) -> Unit = { _, fileName, contentText ->
        pendingDownloadText = contentText
        createDocumentLauncher.launch(fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
    }

    val triggerMp4Download: (File) -> Unit = { file ->
        pendingMp4File = file
        createMp4Launcher.launch(file.name)
    }

    val triggerCopy: (String) -> Unit = { contentText ->
        if (ExportHelper.copyToClipboard(context, "AI Studio Output", contentText)) {
            scope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
        }
    }

    val navigateToDashboard: () -> Unit = {
        navController.navigate(ROUTE_DASHBOARD) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToVideoStudio: () -> Unit = {
        navController.navigate(ROUTE_VIDEO_STUDIO) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToHistory: () -> Unit = {
        navController.navigate(ROUTE_HISTORY) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToSettings: () -> Unit = {
        navController.navigate(ROUTE_SETTINGS) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToNiftyVid: () -> Unit = {
        navController.navigate(ROUTE_NIFTYVID) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateToTool: (StudioTool) -> Unit = { tool ->
        navController.navigate("tool/${tool.id}") {
            launchSingleTop = true
        }
    }

    StudioAmbientBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isPermanentSidebar = maxWidth >= 920.dp

            val mainScaffold: @Composable (showMenuButton: Boolean) -> Unit = { showMenuButton ->
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    topBar = {
                        StudioTopBar(
                            currentLogicalRoute = currentLogicalRoute,
                            activeToolId = activeToolId,
                            activeTextProviderMode = AiTextProviderMode.fromId(textProviderConfigs.aiTextProviderModeId),
                            showMenuButton = showMenuButton,
                            onOpenMenu = { scope.launch { drawerState.open() } },
                            onOpenSettings = navigateToSettings,
                            onBack = { navController.popBackStack() }
                        )
                    },
                    bottomBar = {
                        if (!isPermanentSidebar) {
                            StudioBottomBar(
                                currentLogicalRoute = currentLogicalRoute,
                                activeToolId = activeToolId,
                                onDashboard = navigateToDashboard,
                                onVideoStudio = navigateToVideoStudio,
                                onChat = { navigateToTool(StudioTool.CHAT) },
                                onHistory = navigateToHistory
                            )
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        composable(ROUTE_DASHBOARD) {
                            DashboardScreen(
                                recentProjects = recentProjects,
                                totalSavedCount = allProjects.size,
                                videoProjectsCount = videoProjects.size,
                                onOpenVideoStudio = navigateToVideoStudio,
                                onOpenNiftyVid = navigateToNiftyVid,
                                onSelectTool = navigateToTool,
                                onOpenProject = { project ->
                                    val targetTool = viewModel.openProjectInTool(project)
                                    navigateToTool(targetTool)
                                },
                                onTogglePin = { viewModel.toggleProjectPin(it) },
                                onDeleteProject = { viewModel.deleteProject(it) },
                                onViewAllHistory = navigateToHistory
                            )
                        }

                        composable(ROUTE_VIDEO_STUDIO) {
                            VideoStudioScreen(
                                projects = videoProjects,
                                activeProject = activeVideoProject,
                                activeScenes = activeVideoScenes,
                                gpuHealth = gpuHealth,
                                pipelineState = videoPipelineState,
                                onCreateProject = videoViewModel::createProject,
                                onOpenProject = videoViewModel::openProject,
                                onCloseProject = videoViewModel::closeProjectToList,
                                onDeleteProject = videoViewModel::deleteProject,
                                onUpdateProject = videoViewModel::updateProjectSettings,
                                onGenerateScript = videoViewModel::generateFiveMinuteScript,
                                onBreakdownScenes = videoViewModel::breakdownIntoScenes,
                                onUpdateScenePrompt = videoViewModel::updateScenePrompt,
                                onSetSceneGenerationMode = videoViewModel::setSceneGenerationMode,
                                onSetSceneClipDuration = videoViewModel::setSceneClipDuration,
                                onRegenerateScenePrompt = videoViewModel::regenerateScenePrompt,
                                onRetrySceneClip = videoViewModel::retrySingleScene,
                                onAttachReferenceImage = videoViewModel::attachReferenceImageForScene,
                                onProbeGpu = videoViewModel::probeGpuBackend,
                                onTestSampleClip = videoViewModel::testSampleFiveSecondClip,
                                onStartOrResumeBatch = videoViewModel::startOrResumeClipBatch,
                                onPauseBatch = videoViewModel::pauseClipBatch,
                                onCancelBatch = videoViewModel::cancelClipBatch,
                                onImportSceneClip = videoViewModel::importClipForScene,
                                onSynthesizeVoiceover = videoViewModel::synthesizeFreeVoiceover,
                                onAttachLocalAudio = videoViewModel::attachLocalAudio,
                                onAssembleMp4 = videoViewModel::assembleFinalMp4,
                                onAssembleRemoteFfmpeg = videoViewModel::assembleViaRemoteFfmpeg,
                                onBuildSrt = videoViewModel::buildSrtSubtitles,
                                onBuildFfmpegScript = videoViewModel::buildFfmpegScript,
                                onBuildWorkerScript = videoViewModel::buildFreeWorkerScript,
                                onCopyText = triggerCopy,
                                onDownloadText = triggerNamedTextDownload,
                                onDownloadMp4 = triggerMp4Download,
                                onShareMp4 = { title, file ->
                                    ExportHelper.shareVideoFile(context, title, file)
                                },
                                onDismissMessage = videoViewModel::clearBannerMessages,
                                textProviderConfigs = textProviderConfigs,
                                onSelectTextProvider = videoViewModel::setAiTextProviderMode,
                                onGenerateSeo = videoViewModel::generateTitlesDescriptionAndSeo
                            )
                        }

                        composable(ROUTE_HISTORY) {
                            HistoryScreen(
                                projects = filteredHistory,
                                searchQuery = historyQuery,
                                selectedToolFilter = historyToolFilter,
                                pinnedOnly = pinnedOnly,
                                onSearchChange = viewModel::setHistoryQuery,
                                onSelectToolFilter = viewModel::setHistoryToolFilter,
                                onTogglePinnedOnly = viewModel::togglePinnedOnly,
                                onOpenInTool = { project ->
                                    val targetTool = viewModel.openProjectInTool(project)
                                    navigateToTool(targetTool)
                                },
                                onTogglePin = viewModel::toggleProjectPin,
                                onDeleteProject = viewModel::deleteProject,
                                onCopy = triggerCopy,
                                onDownload = triggerDownload,
                                onShare = { title, contentText ->
                                    ExportHelper.shareText(context, title, contentText)
                                }
                            )
                        }

                        composable(ROUTE_SETTINGS) {
                            SettingsScreen(
                                uiState = settingsUiState,
                                logs = apiLogs,
                                usageByBackend = apiUsage,
                                onUpdateWanUrl = settingsViewModel::updateWanUrl,
                                onUpdateWanMode = settingsViewModel::updateWanMode,
                                onUpdateLtxUrl = settingsViewModel::updateLtxUrl,
                                onUpdateLtxMode = settingsViewModel::updateLtxMode,
                                onApplyDefaultLtxFreeSpace = settingsViewModel::applyDefaultLtxFreeSpaceHint,
                                onUpdateComfyUrl = settingsViewModel::updateComfyUrl,
                                onUpdateFreeLlmUrl = settingsViewModel::updateFreeLlmBaseUrl,
                                onUpdateFreeLlmKey = settingsViewModel::updateFreeLlmApiKey,
                                onUpdateFreeLlmModel = settingsViewModel::updateFreeLlmModel,
                                onUpdateFreeLlmFallbackModel = settingsViewModel::updateFreeLlmFallbackModel,
                                onToggleFreeLlmAutoFallback = settingsViewModel::updateFreeLlmAutoFallback,
                                onSelectAiTextProviderMode = settingsViewModel::updateAiTextProviderMode,
                                onFetchFreeLlmModels = settingsViewModel::fetchFreeLlmModels,
                                onTestFreeLlm = settingsViewModel::testFreeLlmConnection,
                                onTestGemini = settingsViewModel::testGeminiConnection,
                                onTestWan = settingsViewModel::testWanConnection,
                                onTestLtx = settingsViewModel::testLtxConnection,
                                onTestComfy = settingsViewModel::testComfyConnection,
                                onTestAll = settingsViewModel::testAllConnections,
                                onClearLogs = settingsViewModel::clearApiLogs,
                                onDismissBanner = settingsViewModel::dismissBanner,
                                onBuildReport = settingsViewModel::buildDiagnosticsReport,
                                onCopyText = triggerCopy,
                                onDownloadText = triggerNamedTextDownload
                            )
                        }

                        composable(ROUTE_NIFTYVID) {
                            NiftyVidScreen(
                                uiState = niftyUiState,
                                onPickImage = niftyVidViewModel::onImagePicked,
                                onMotionPromptChange = niftyVidViewModel::updateMotionPrompt,
                                onSelectCameraMotion = niftyVidViewModel::selectCameraMotion,
                                onDurationChange = niftyVidViewModel::updateDurationSec,
                                onStepsChange = niftyVidViewModel::updateSteps,
                                onSelectBackendMode = niftyVidViewModel::selectBackendMode,
                                onBackendUrlChange = niftyVidViewModel::updateBackendUrl,
                                onOriginHeaderChange = niftyVidViewModel::updateOriginHeader,
                                onHfTokenChange = niftyVidViewModel::updateHfReadToken,
                                onApplySamplePrompt = niftyVidViewModel::applySampleMotionPrompt,
                                onPolishWithGemini = niftyVidViewModel::polishMotionPromptWithGemini,
                                onTestConnection = niftyVidViewModel::testConnection,
                                onGenerate = niftyVidViewModel::generateVideo,
                                onCancel = niftyVidViewModel::cancelGeneration,
                                onSelectClip = niftyVidViewModel::selectHistoryClip,
                                onDeleteClip = niftyVidViewModel::deleteHistoryClip,
                                onDismissMessage = niftyVidViewModel::dismissMessages,
                                onCopyText = triggerCopy,
                                onDownloadText = triggerNamedTextDownload,
                                onDownloadMp4 = triggerMp4Download,
                                onShareMp4 = { title, file ->
                                    ExportHelper.shareVideoFile(context, title, file)
                                }
                            )
                        }

                        composable(
                            route = ROUTE_TOOL,
                            arguments = listOf(navArgument("toolId") { type = NavType.StringType })
                        ) { entry ->
                            val toolId = entry.arguments?.getString("toolId") ?: StudioTool.CHAT.id
                            val tool = StudioTool.fromId(toolId)

                            if (tool.isChat) {
                                ChatToolScreen(
                                    messages = chatMessages,
                                    chatState = chatUiState,
                                    onDraftChange = viewModel::updateChatDraft,
                                    onSelectPersona = viewModel::updateChatPersona,
                                    onSelectStyle = viewModel::updateChatStyle,
                                    onSendMessage = viewModel::sendChatMessage,
                                    onStopGenerating = viewModel::stopChatGeneration,
                                    onClearChat = viewModel::clearChatHistory,
                                    onCopyText = triggerCopy,
                                    onSaveMessage = { msg ->
                                        viewModel.saveChatMessageAsProject(msg) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Reply saved to Projects")
                                            }
                                        }
                                    },
                                    onDownloadText = triggerDownload
                                )
                            } else {
                                val form = toolForms[tool] ?: return@composable
                                val state = toolStates[tool] ?: return@composable
                                val toolHistory = remember(allProjects, tool.id) {
                                    allProjects.filter { it.toolId == tool.id }
                                }
                                GeneratorToolScreen(
                                    tool = tool,
                                    form = form,
                                    uiState = state,
                                    toolHistory = toolHistory,
                                    onUpdateForm = { transform -> viewModel.updateForm(tool, transform) },
                                    onLoadSample = { viewModel.loadSampleForm(tool) },
                                    onGenerate = { viewModel.generateForTool(tool) },
                                    onStop = { viewModel.stopGeneration(tool) },
                                    onClearOutput = { viewModel.clearToolOutput(tool) },
                                    onCopy = triggerCopy,
                                    onDownload = triggerDownload,
                                    onShare = { title, text ->
                                        ExportHelper.shareText(context, title, text)
                                    },
                                    onSaveManual = {
                                        viewModel.saveToolResultManually(tool) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Saved to Projects")
                                            }
                                        }
                                    },
                                    onOpenSavedProject = { project ->
                                        viewModel.openProjectInTool(project)
                                    },
                                    textProviderConfigs = textProviderConfigs,
                                    onSelectTextProviderMode = viewModel::setAiTextProviderMode
                                )
                            }
                        }
                    }
                }
            }

            if (isPermanentSidebar) {
                PermanentNavigationDrawer(
                    drawerContent = {
                        PermanentDrawerSheet(
                            drawerContainerColor = Color.Transparent
                        ) {
                            StudioSidebarContent(
                                currentRoute = currentLogicalRoute,
                                activeToolId = activeToolId,
                                savedCount = allProjects.size,
                                videoJobsCount = videoProjects.size,
                                onNavigateDashboard = navigateToDashboard,
                                onNavigateVideoStudio = navigateToVideoStudio,
                                onNavigateNiftyVid = navigateToNiftyVid,
                                onNavigateHistory = navigateToHistory,
                                onNavigateSettings = navigateToSettings,
                                onSelectTool = navigateToTool
                            )
                        }
                    }
                ) {
                    mainScaffold(false)
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = Color.Transparent
                        ) {
                            StudioSidebarContent(
                                currentRoute = currentLogicalRoute,
                                activeToolId = activeToolId,
                                savedCount = allProjects.size,
                                videoJobsCount = videoProjects.size,
                                onNavigateDashboard = {
                                    scope.launch { drawerState.close() }
                                    navigateToDashboard()
                                },
                                onNavigateVideoStudio = {
                                    scope.launch { drawerState.close() }
                                    navigateToVideoStudio()
                                },
                                onNavigateNiftyVid = {
                                    scope.launch { drawerState.close() }
                                    navigateToNiftyVid()
                                },
                                onNavigateHistory = {
                                    scope.launch { drawerState.close() }
                                    navigateToHistory()
                                },
                                onNavigateSettings = {
                                    scope.launch { drawerState.close() }
                                    navigateToSettings()
                                },
                                onSelectTool = { tool ->
                                    scope.launch { drawerState.close() }
                                    navigateToTool(tool)
                                }
                            )
                        }
                    }
                ) {
                    mainScaffold(true)
                }
            }
        }
    }
}

@Composable
private fun StudioTopBar(
    currentLogicalRoute: String,
    activeToolId: String?,
    activeTextProviderMode: AiTextProviderMode,
    showMenuButton: Boolean,
    onOpenMenu: () -> Unit,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit
) {
    val activeTool = activeToolId?.let { StudioTool.fromId(it) }
    val title = when (currentLogicalRoute) {
        "video_studio" -> "Text-to-Video Studio"
        "niftyvid" -> "NiftyVid AI Video Generator"
        "history" -> "Saved Projects"
        "settings" -> "API & Backend Settings"
        "tool" -> activeTool?.title ?: "AI Tool"
        else -> stringResource(R.string.app_name)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .glassPanel(
                shape = RoundedCornerShape(18.dp),
                containerColor = GlassSurfaceStrong.copy(alpha = 0.78f),
                borderAccent = GlassBorderSubtle
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (currentLogicalRoute != "dashboard") {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("topbar_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.nav_back),
                    tint = TextPrimary
                )
            }
        } else if (showMenuButton) {
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier.testTag("topbar_menu_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = stringResource(R.string.nav_open_menu),
                    tint = TextPrimary
                )
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (currentLogicalRoute != "settings") {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("topbar_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "API and Backend Settings",
                    tint = TextSecondary
                )
            }
        }

        if (showMenuButton && currentLogicalRoute != "dashboard") {
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier.testTag("topbar_drawer_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = stringResource(R.string.nav_open_menu),
                    tint = TextSecondary
                )
            }
        } else {
            val badgeLabel = when (activeTextProviderMode) {
                AiTextProviderMode.FREELMAPI -> "FreeLLMAPI"
                AiTextProviderMode.AUTO_FREELMAPI_GEMINI -> "Auto Router"
                AiTextProviderMode.FIREBASE_GEMINI -> "Gemini"
            }
            GlassBadge(
                text = badgeLabel,
                accentColor = NeonAmethyst,
                leadingIcon = Icons.Rounded.AutoAwesome,
                modifier = Modifier.padding(end = 6.dp)
            )
        }
    }
}

@Composable
private fun StudioBottomBar(
    currentLogicalRoute: String,
    activeToolId: String?,
    onDashboard: () -> Unit,
    onVideoStudio: () -> Unit,
    onChat: () -> Unit,
    onHistory: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(ObsidianDark.copy(alpha = 0.92f))
            .navigationBarsPadding()
    ) {
        NavigationBar(
            containerColor = Color.Transparent,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0, 0, 0, 0)
        ) {
            NavigationBarItem(
                selected = currentLogicalRoute == "dashboard",
                onClick = onDashboard,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.SpaceDashboard,
                        contentDescription = "Dashboard"
                    )
                },
                label = { Text("Studio") },
                colors = studioNavItemColors(),
                modifier = Modifier.testTag("bottom_nav_dashboard")
            )
            NavigationBarItem(
                selected = currentLogicalRoute == "video_studio",
                onClick = onVideoStudio,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.MovieCreation,
                        contentDescription = "Video Studio"
                    )
                },
                label = { Text("Video") },
                colors = studioNavItemColors(),
                modifier = Modifier.testTag("bottom_nav_video")
            )
            NavigationBarItem(
                selected = currentLogicalRoute == "tool" && activeToolId == StudioTool.CHAT.id,
                onClick = onChat,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.ChatBubbleOutline,
                        contentDescription = "AI Chat"
                    )
                },
                label = { Text("Chat") },
                colors = studioNavItemColors(),
                modifier = Modifier.testTag("bottom_nav_chat")
            )
            NavigationBarItem(
                selected = currentLogicalRoute == "history",
                onClick = onHistory,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.FolderSpecial,
                        contentDescription = "Saved Projects"
                    )
                },
                label = { Text("Projects") },
                colors = studioNavItemColors(),
                modifier = Modifier.testTag("bottom_nav_history")
            )
        }
    }
}

@Composable
private fun studioNavItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = NeonAmethyst,
    selectedTextColor = TextPrimary,
    indicatorColor = ElectricViolet.copy(alpha = 0.24f),
    unselectedIconColor = TextMuted,
    unselectedTextColor = TextMuted
)
