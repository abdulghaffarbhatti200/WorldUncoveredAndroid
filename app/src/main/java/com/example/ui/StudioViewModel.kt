package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiStreamEvent
import com.example.data.ai.AiTextRouter
import com.example.data.local.ChatMessageEntity
import com.example.data.local.StudioDatabase
import com.example.data.local.StudioProjectEntity
import com.example.data.local.StudioRepository
import com.example.diagnostics.AiTextProviderMode
import com.example.diagnostics.BackendConfigStore
import com.example.diagnostics.SavedBackendConfigs
import com.example.model.StudioTool
import com.example.model.ToolFormData
import com.example.model.ToolSpecs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "StudioViewModel"

sealed interface GenerationUiState {
    data object Idle : GenerationUiState
    data object Loading : GenerationUiState
    data class Streaming(val text: String, val modelName: String) : GenerationUiState
    data class Success(
        val text: String,
        val modelName: String,
        val savedProjectId: Long? = null
    ) : GenerationUiState
    data class Error(val message: String) : GenerationUiState
}

data class ChatUiState(
    val persona: String = "General Strategist",
    val style: String = "Balanced",
    val draftInput: String = "",
    val isLoading: Boolean = false,
    val streamingReply: String = "",
    val streamingModel: String = "",
    val errorMessage: String? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val database = StudioDatabase.getInstance(application)
    private val repository = StudioRepository(
        database.projectDao(),
        database.chatDao(),
        database.videoDao()
    )
    private val configStore = BackendConfigStore(application)
    private val aiTextRouter = AiTextRouter(application)

    val textProviderConfigs: StateFlow<SavedBackendConfigs> = BackendConfigStore.liveConfigs

    init {
        configStore.load()
    }

    fun setAiTextProviderMode(mode: AiTextProviderMode) {
        val current = configStore.load()
        configStore.save(current.copy(aiTextProviderModeId = mode.id))
    }

    val allProjects: StateFlow<List<StudioProjectEntity>> = repository.allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentProjects: StateFlow<List<StudioProjectEntity>> = repository.recentProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val chatMessages: StateFlow<List<ChatMessageEntity>> = repository.chatMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _toolForms = MutableStateFlow(
        StudioTool.entries.associateWith { ToolSpecs.defaultFormData(it) }
    )
    val toolForms: StateFlow<Map<StudioTool, ToolFormData>> = _toolForms.asStateFlow()

    private val _toolStates = MutableStateFlow(
        StudioTool.entries.associateWith<StudioTool, GenerationUiState> { GenerationUiState.Idle }
    )
    val toolStates: StateFlow<Map<StudioTool, GenerationUiState>> = _toolStates.asStateFlow()

    private val _chatUiState = MutableStateFlow(ChatUiState())
    val chatUiState: StateFlow<ChatUiState> = _chatUiState.asStateFlow()

    private val _historyQuery = MutableStateFlow("")
    val historyQuery: StateFlow<String> = _historyQuery.asStateFlow()

    private val _historyToolFilter = MutableStateFlow<StudioTool?>(null)
    val historyToolFilter: StateFlow<StudioTool?> = _historyToolFilter.asStateFlow()

    private val _pinnedOnly = MutableStateFlow(false)
    val pinnedOnly: StateFlow<Boolean> = _pinnedOnly.asStateFlow()

    val filteredHistory: StateFlow<List<StudioProjectEntity>> = combine(
        allProjects,
        _historyQuery,
        _historyToolFilter,
        _pinnedOnly
    ) { projects, query, toolFilter, pinned ->
        projects.filter { project ->
            val matchesTool = toolFilter == null || project.toolId == toolFilter.id
            val matchesPinned = !pinned || project.isPinned
            val q = query.trim()
            val matchesQuery = q.isEmpty() ||
                project.title.contains(q, ignoreCase = true) ||
                project.inputSummary.contains(q, ignoreCase = true) ||
                project.outputContent.contains(q, ignoreCase = true)
            matchesTool && matchesPinned && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val activeJobs = mutableMapOf<StudioTool, Job>()
    private var chatJob: Job? = null

    fun updateForm(tool: StudioTool, transform: (ToolFormData) -> ToolFormData) {
        _toolForms.update { map ->
            val current = map[tool] ?: ToolSpecs.defaultFormData(tool)
            map + (tool to transform(current))
        }
    }

    fun loadSampleForm(tool: StudioTool) {
        val sample = ToolSpecs.forTool(tool).sampleData
        _toolForms.update { it + (tool to sample) }
    }

    fun clearToolOutput(tool: StudioTool) {
        activeJobs[tool]?.cancel()
        _toolStates.update { it + (tool to GenerationUiState.Idle) }
    }

    fun stopGeneration(tool: StudioTool) {
        activeJobs[tool]?.cancel()
        val current = _toolStates.value[tool]
        if (current is GenerationUiState.Streaming && current.text.isNotBlank()) {
            _toolStates.update {
                it + (tool to GenerationUiState.Success(current.text, current.modelName))
            }
        } else {
            _toolStates.update { it + (tool to GenerationUiState.Idle) }
        }
    }

    fun generateForTool(tool: StudioTool) {
        val form = _toolForms.value[tool] ?: return
        if (form.primaryInput.isBlank()) {
            _toolStates.update {
                it + (tool to GenerationUiState.Error("Please enter your prompt or topic first."))
            }
            return
        }

        activeJobs[tool]?.cancel()
        val (systemPrompt, userPrompt) = ToolSpecs.buildPrompt(tool, form)

        activeJobs[tool] = viewModelScope.launch {
            _toolStates.update { it + (tool to GenerationUiState.Loading) }
            try {
                var finalText = ""
                var finalModel = ""
                aiTextRouter.streamGeneration(systemPrompt, userPrompt).collect { event ->
                    when (event) {
                        is AiStreamEvent.Chunk -> {
                            _toolStates.update {
                                it + (tool to GenerationUiState.Streaming(event.accumulatedText, event.modelName))
                            }
                        }
                        is AiStreamEvent.Completed -> {
                            finalText = event.fullText
                            finalModel = event.modelName
                        }
                    }
                }

                if (finalText.isNotBlank()) {
                    val autoSavedId = saveProjectInternal(tool, form, finalText, finalModel)
                    _toolStates.update {
                        it + (tool to GenerationUiState.Success(finalText, finalModel, autoSavedId))
                    }
                } else {
                    _toolStates.update {
                        it + (tool to GenerationUiState.Error("Model returned an empty response."))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Generation timed out for ${tool.id}", e)
                _toolStates.update {
                    it + (tool to GenerationUiState.Error("Request timed out after failover. Please retry with a shorter prompt."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Generation failed for ${tool.id}", e)
                _toolStates.update {
                    it + (tool to GenerationUiState.Error(e.localizedMessage ?: "Failed to generate content."))
                }
            }
        }
    }

    fun saveToolResultManually(tool: StudioTool, onSaved: () -> Unit) {
        val state = _toolStates.value[tool]
        val form = _toolForms.value[tool] ?: return
        val contentText = when (state) {
            is GenerationUiState.Success -> state.text
            is GenerationUiState.Streaming -> state.text
            else -> ""
        }
        val modelName = when (state) {
            is GenerationUiState.Success -> state.modelName
            is GenerationUiState.Streaming -> state.modelName
            else -> "gemini-4-hydrogen"
        }
        if (contentText.isBlank()) return

        viewModelScope.launch {
            val id = saveProjectInternal(tool, form, contentText, modelName)
            _toolStates.update {
                it + (tool to GenerationUiState.Success(contentText, modelName, id))
            }
            onSaved()
        }
    }

    private suspend fun saveProjectInternal(
        tool: StudioTool,
        form: ToolFormData,
        output: String,
        modelUsed: String
    ): Long {
        val cleanTitle = form.primaryInput
            .lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.take(56)
            ?.let { if (form.primaryInput.length > 56) "$it..." else it }
            ?: tool.title

        val summary = buildString {
            append(form.optionA)
            if (form.optionB.isNotBlank()) append(" • ${form.optionB}")
        }

        return repository.saveProject(
            StudioProjectEntity(
                toolId = tool.id,
                title = cleanTitle,
                inputSummary = summary,
                primaryInput = form.primaryInput,
                secondaryInput = form.secondaryInput,
                optionA = form.optionA,
                optionB = form.optionB,
                optionC = form.optionC,
                outputContent = output,
                modelUsed = modelUsed
            )
        )
    }

    fun openProjectInTool(project: StudioProjectEntity): StudioTool {
        val tool = StudioTool.fromId(project.toolId)
        if (!tool.isChat) {
            _toolForms.update {
                it + (tool to ToolFormData(
                    primaryInput = project.primaryInput,
                    secondaryInput = project.secondaryInput,
                    optionA = project.optionA,
                    optionB = project.optionB,
                    optionC = project.optionC
                ))
            }
            _toolStates.update {
                it + (tool to GenerationUiState.Success(
                    text = project.outputContent,
                    modelName = project.modelUsed,
                    savedProjectId = project.id
                ))
            }
        }
        return tool
    }

    fun toggleProjectPin(project: StudioProjectEntity) {
        viewModelScope.launch {
            repository.togglePin(project.id, project.isPinned)
        }
    }

    fun deleteProject(projectId: Long) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
        }
    }

    fun setHistoryQuery(query: String) {
        _historyQuery.value = query
    }

    fun setHistoryToolFilter(tool: StudioTool?) {
        _historyToolFilter.value = tool
    }

    fun togglePinnedOnly() {
        _pinnedOnly.update { !it }
    }

    // --- Chat Assistant Controls ---

    fun updateChatDraft(text: String) {
        _chatUiState.update { it.copy(draftInput = text, errorMessage = null) }
    }

    fun updateChatPersona(persona: String) {
        _chatUiState.update { it.copy(persona = persona) }
    }

    fun updateChatStyle(style: String) {
        _chatUiState.update { it.copy(style = style) }
    }

    fun sendChatMessage(overridePrompt: String? = null) {
        val current = _chatUiState.value
        val messageText = (overridePrompt ?: current.draftInput).trim()
        if (messageText.isBlank() || current.isLoading) return

        val existingHistory = chatMessages.value
        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            _chatUiState.update {
                it.copy(
                    draftInput = if (overridePrompt == null) "" else it.draftInput,
                    isLoading = true,
                    streamingReply = "",
                    errorMessage = null
                )
            }

            repository.appendChatMessage(
                ChatMessageEntity(
                    role = "user",
                    content = messageText,
                    persona = current.persona
                )
            )

            val systemPrompt = "You are AI Studio's ${current.persona}. " +
                "Respond in a ${current.style} manner. Use clean headings and bullet points where helpful."

            try {
                var fullReply = ""
                var modelUsed = ""
                aiTextRouter.streamChatReply(
                    systemInstruction = systemPrompt,
                    historyMessages = existingHistory,
                    userMessage = messageText
                ).collect { event ->
                    when (event) {
                        is AiStreamEvent.Chunk -> {
                            _chatUiState.update {
                                it.copy(
                                    streamingReply = event.accumulatedText,
                                    streamingModel = event.modelName
                                )
                            }
                        }
                        is AiStreamEvent.Completed -> {
                            fullReply = event.fullText
                            modelUsed = event.modelName
                        }
                    }
                }

                if (fullReply.isNotBlank()) {
                    repository.appendChatMessage(
                        ChatMessageEntity(
                            role = "model",
                            content = fullReply,
                            persona = current.persona,
                            modelUsed = modelUsed
                        )
                    )
                }
                _chatUiState.update {
                    it.copy(isLoading = false, streamingReply = "", streamingModel = "")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat reply timed out", e)
                _chatUiState.update {
                    it.copy(
                        isLoading = false,
                        streamingReply = "",
                        errorMessage = "Response timed out. Please try again."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat generation failed", e)
                _chatUiState.update {
                    it.copy(
                        isLoading = false,
                        streamingReply = "",
                        errorMessage = e.localizedMessage ?: "Failed to generate reply."
                    )
                }
            }
        }
    }

    fun stopChatGeneration() {
        chatJob?.cancel()
        val partial = _chatUiState.value.streamingReply
        val model = _chatUiState.value.streamingModel
        val persona = _chatUiState.value.persona
        viewModelScope.launch {
            if (partial.isNotBlank()) {
                repository.appendChatMessage(
                    ChatMessageEntity(
                        role = "model",
                        content = partial,
                        persona = persona,
                        modelUsed = model
                    )
                )
            }
            _chatUiState.update { it.copy(isLoading = false, streamingReply = "") }
        }
    }

    fun saveChatMessageAsProject(message: ChatMessageEntity, onSaved: () -> Unit) {
        viewModelScope.launch {
            val cleanTitle = message.content
                .lineSequence()
                .firstOrNull { it.isNotBlank() }
                ?.replace("#", "")
                ?.trim()
                ?.take(52)
                ?: "AI Chat Insight"
            repository.saveProject(
                StudioProjectEntity(
                    toolId = StudioTool.CHAT.id,
                    title = cleanTitle,
                    inputSummary = "${message.persona} • Chat Export",
                    primaryInput = cleanTitle,
                    secondaryInput = "",
                    optionA = message.persona,
                    optionB = "Chat Session",
                    optionC = "",
                    outputContent = message.content,
                    modelUsed = message.modelUsed.ifBlank { "gemini-4-hydrogen" }
                )
            )
            onSaved()
        }
    }

    fun clearChatHistory() {
        chatJob?.cancel()
        viewModelScope.launch {
            repository.clearChat()
            _chatUiState.update {
                it.copy(isLoading = false, streamingReply = "", errorMessage = null)
            }
        }
    }
}
