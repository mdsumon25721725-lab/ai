package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AutonomousAiEngine
import com.example.data.local.ChatDatabase
import com.example.data.local.ChatRepository
import com.example.data.model.AgentMode
import com.example.data.model.ChatMessage
import com.example.data.model.ChatSession
import com.example.data.model.GeneratedDesign
import com.example.data.model.LanguageOption
import com.example.data.model.MessageRole
import com.example.data.model.PendingAttachment
import com.example.data.model.SavedAttachmentMeta
import com.example.data.model.SupportedLanguages
import com.example.data.model.VoiceUiState
import com.example.media.AttachmentProcessor
import com.example.media.VoiceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "ChatViewModel"

data class ChatScreenUiState(
    val activeSessionId: String? = null,
    val sessions: List<ChatSession> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val pendingAttachments: List<PendingAttachment> = emptyList(),
    val selectedLanguage: LanguageOption = SupportedLanguages.AUTO,
    val agentMode: AgentMode = AgentMode.DEEP_SOLVE,
    val webSearchEnabled: Boolean = true,
    val isGenerating: Boolean = false,
    val isProcessingAttachment: Boolean = false,
    val isDarkTheme: Boolean = true,
    val errorBanner: String? = null,
    val showAttachmentSheet: Boolean = false,
    val showLanguageSheet: Boolean = false,
    val activeDesignPreview: GeneratedDesign? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ChatRepository(ChatDatabase.getInstance(application).chatDao())
    private val aiEngine = AutonomousAiEngine()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    private val _inputText = MutableStateFlow("")
    private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
    private val _selectedLanguage = MutableStateFlow(SupportedLanguages.AUTO)
    private val _agentMode = MutableStateFlow(AgentMode.DEEP_SOLVE)
    private val _webSearchEnabled = MutableStateFlow(true)
    private val _streamingMessage = MutableStateFlow<ChatMessage?>(null)
    private val _isGenerating = MutableStateFlow(false)
    private val _isProcessingAttachment = MutableStateFlow(false)
    private val _isDarkTheme = MutableStateFlow(true)
    private val _errorBanner = MutableStateFlow<String?>(null)
    private val _showAttachmentSheet = MutableStateFlow(false)
    private val _showLanguageSheet = MutableStateFlow(false)
    private val _activeDesignPreview = MutableStateFlow<GeneratedDesign?>(null)

    private var generationJob: Job? = null

    val voiceManager = VoiceManager(
        context = application,
        onFinalTranscript = { transcript ->
            if (transcript.isNotBlank()) {
                _inputText.update { existing ->
                    if (existing.isBlank()) transcript else "$existing $transcript"
                }
            }
        },
    )

    val voiceState: StateFlow<VoiceUiState> = voiceManager.state

    private val sessionsFlow: StateFlow<List<ChatSession>> = repository.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val persistedMessagesFlow: StateFlow<List<ChatMessage>> = _activeSessionId
        .flatMapLatest { sessionId ->
            if (sessionId == null) flowOf(emptyList()) else repository.observeMessages(sessionId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private data class CoreControls(
        val inputText: String,
        val attachments: List<PendingAttachment>,
        val language: LanguageOption,
        val mode: AgentMode,
        val webSearchEnabled: Boolean,
    )

    private data class ChromeControls(
        val isGenerating: Boolean,
        val isProcessingAttachment: Boolean,
        val isDarkTheme: Boolean,
        val errorBanner: String?,
        val showAttachmentSheet: Boolean,
        val showLanguageSheet: Boolean,
        val activeDesignPreview: GeneratedDesign?,
    )

    private val coreControlsFlow = combine(
        _inputText,
        _pendingAttachments,
        _selectedLanguage,
        _agentMode,
        _webSearchEnabled,
    ) { input, attachments, language, mode, webEnabled ->
        CoreControls(input, attachments, language, mode, webEnabled)
    }

    private val chromePart1 = combine(
        _isGenerating,
        _isProcessingAttachment,
        _isDarkTheme,
        _errorBanner,
    ) { generating, processing, dark, error ->
        listOf<Any?>(generating, processing, dark, error)
    }

    private val chromePart2 = combine(
        _showAttachmentSheet,
        _showLanguageSheet,
        _activeDesignPreview,
    ) { attachSheet, langSheet, preview ->
        Triple(attachSheet, langSheet, preview)
    }

    private val chromeControlsFlow = combine(chromePart1, chromePart2) { p1, p2 ->
        ChromeControls(
            isGenerating = p1[0] as Boolean,
            isProcessingAttachment = p1[1] as Boolean,
            isDarkTheme = p1[2] as Boolean,
            errorBanner = p1[3] as String?,
            showAttachmentSheet = p2.first,
            showLanguageSheet = p2.second,
            activeDesignPreview = p2.third,
        )
    }

    val uiState: StateFlow<ChatScreenUiState> = combine(
        _activeSessionId,
        sessionsFlow,
        persistedMessagesFlow,
        _streamingMessage,
        combine(coreControlsFlow, chromeControlsFlow) { core, chrome -> core to chrome },
    ) { sessionId, sessions, persisted, streaming, (core, chrome) ->
        val mergedMessages = if (streaming != null && streaming.sessionId == sessionId) {
            val idx = persisted.indexOfFirst { it.id == streaming.id }
            if (idx >= 0) {
                persisted.toMutableList().apply { set(idx, streaming) }
            } else {
                persisted + streaming
            }
        } else {
            persisted
        }
        ChatScreenUiState(
            activeSessionId = sessionId,
            sessions = sessions,
            messages = mergedMessages,
            inputText = core.inputText,
            pendingAttachments = core.attachments,
            selectedLanguage = core.language,
            agentMode = core.mode,
            webSearchEnabled = core.webSearchEnabled,
            isGenerating = chrome.isGenerating,
            isProcessingAttachment = chrome.isProcessingAttachment,
            isDarkTheme = chrome.isDarkTheme,
            errorBanner = chrome.errorBanner,
            showAttachmentSheet = chrome.showAttachmentSheet,
            showLanguageSheet = chrome.showLanguageSheet,
            activeDesignPreview = chrome.activeDesignPreview,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ChatScreenUiState())

    fun updateInputText(text: String) {
        _inputText.value = text
    }

    fun setAgentMode(mode: AgentMode) {
        _agentMode.value = mode
    }

    fun toggleWebSearch() {
        _webSearchEnabled.update { !it }
    }

    fun selectLanguage(language: LanguageOption) {
        _selectedLanguage.value = language
        _showLanguageSheet.value = false
    }

    fun toggleTheme() {
        _isDarkTheme.update { !it }
    }

    fun setShowAttachmentSheet(show: Boolean) {
        _showAttachmentSheet.value = show
    }

    fun setShowLanguageSheet(show: Boolean) {
        _showLanguageSheet.value = show
    }

    fun openDesignPreview(design: GeneratedDesign) {
        _activeDesignPreview.value = design
    }

    fun closeDesignPreview() {
        _activeDesignPreview.value = null
    }

    fun dismissError() {
        _errorBanner.value = null
        voiceManager.clearVoiceError()
    }

    fun startNewChat() {
        stopGeneration()
        voiceManager.stopSpeaking()
        _activeSessionId.value = null
        _inputText.value = ""
        _pendingAttachments.value = emptyList()
        _errorBanner.value = null
    }

    fun selectSession(sessionId: String) {
        if (_activeSessionId.value == sessionId) return
        stopGeneration()
        voiceManager.stopSpeaking()
        _activeSessionId.value = sessionId
        _pendingAttachments.value = emptyList()
        _errorBanner.value = null
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            if (_activeSessionId.value == sessionId) {
                _activeSessionId.value = null
            }
        }
    }

    fun attachFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _showAttachmentSheet.value = false
        viewModelScope.launch {
            _isProcessingAttachment.value = true
            uris.forEach { uri ->
                AttachmentProcessor.processUri(getApplication(), uri)
                    .onSuccess { attachment -> _pendingAttachments.update { it + attachment } }
                    .onFailure { e ->
                        Log.e(TAG, "Failed to process attachment URI", e)
                        _errorBanner.value = e.localizedMessage ?: "ফাইল বা ছবিটি যুক্ত করা যায়নি।"
                    }
            }
            _isProcessingAttachment.value = false
        }
    }

    fun attachCameraBitmap(bitmap: Bitmap) {
        _showAttachmentSheet.value = false
        viewModelScope.launch {
            _isProcessingAttachment.value = true
            AttachmentProcessor.processCameraBitmap(getApplication(), bitmap)
                .onSuccess { attachment -> _pendingAttachments.update { it + attachment } }
                .onFailure { e ->
                    Log.e(TAG, "Failed to process camera bitmap", e)
                    _errorBanner.value = e.localizedMessage ?: "ক্যামেরার ছবি প্রক্রিয়াজাত করা যায়নি।"
                }
            _isProcessingAttachment.value = false
        }
    }

    fun removeAttachment(id: String) {
        _pendingAttachments.update { list -> list.filterNot { it.id == id } }
    }

    fun sendPrompt(overrideText: String? = null, forcedMode: AgentMode? = null) {
        if (_isGenerating.value) return
        val promptText = (overrideText ?: _inputText.value).trim()
        val attachmentsToSend = if (overrideText == null) _pendingAttachments.value else emptyList()
        if (promptText.isBlank() && attachmentsToSend.isEmpty()) return

        if (forcedMode != null) _agentMode.value = forcedMode
        val mode = forcedMode ?: _agentMode.value
        val language = _selectedLanguage.value
        val webEnabled = _webSearchEnabled.value

        if (overrideText == null) {
            _inputText.value = ""
            _pendingAttachments.value = emptyList()
        }
        _errorBanner.value = null
        voiceManager.stopSpeaking()

        generationJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sessionId = _activeSessionId.value ?: UUID.randomUUID().toString().also { newId ->
                repository.createOrUpdateSession(
                    ChatSession(id = newId, title = buildSessionTitle(promptText, attachmentsToSend), updatedAtMs = now),
                )
                _activeSessionId.value = newId
            }

            val historyBeforeSend = repository.getMessagesOnce(sessionId)
            val savedMetas = attachmentsToSend.map {
                SavedAttachmentMeta(it.name, it.mimeType, it.sizeBytes, it.kind, it.uri?.toString())
            }

            val userMessage = ChatMessage(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                role = MessageRole.USER,
                content = promptText.ifBlank { "সংযুক্ত ফাইল/ছবিটি বিশ্লেষণ করো।" },
                timestampMs = now,
                attachments = savedMetas,
            )
            repository.saveMessage(userMessage)
            if (historyBeforeSend.isEmpty()) {
                repository.updateSessionTitle(sessionId, buildSessionTitle(promptText, attachmentsToSend))
            }

            executeAgentTurn(
                sessionId = sessionId,
                promptText = promptText,
                attachments = attachmentsToSend,
                history = historyBeforeSend,
                mode = mode,
                language = language,
                webEnabled = webEnabled,
                previousAnswerToImprove = null,
                previousDesignToRefine = null,
            )
        }
    }

    fun refineDesign(design: GeneratedDesign, feedback: String) {
        if (_isGenerating.value || feedback.isBlank()) return
        val sessionId = _activeSessionId.value ?: return
        _agentMode.value = AgentMode.DESIGN
        _errorBanner.value = null

        generationJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val historyBeforeSend = repository.getMessagesOnce(sessionId)
            repository.saveMessage(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    sessionId = sessionId,
                    role = MessageRole.USER,
                    content = "ডিজাইন পরিবর্তন (${design.title}): $feedback",
                    timestampMs = now,
                ),
            )
            executeAgentTurn(
                sessionId = sessionId,
                promptText = feedback,
                attachments = emptyList(),
                history = historyBeforeSend,
                mode = AgentMode.DESIGN,
                language = _selectedLanguage.value,
                webEnabled = _webSearchEnabled.value,
                previousAnswerToImprove = null,
                previousDesignToRefine = design,
            )
        }
    }

    fun retryAndRefineMessage(assistantMessage: ChatMessage) {
        if (_isGenerating.value) return
        val sessionId = assistantMessage.sessionId
        _errorBanner.value = null
        voiceManager.stopSpeaking()

        generationJob = viewModelScope.launch {
            val allMessages = repository.getMessagesOnce(sessionId)
            val idx = allMessages.indexOfFirst { it.id == assistantMessage.id }
            val precedingUserMsg = if (idx > 0) {
                allMessages.subList(0, idx).lastOrNull { it.role == MessageRole.USER }
            } else {
                allMessages.lastOrNull { it.role == MessageRole.USER }
            }
            val promptText = precedingUserMsg?.content ?: "পূর্বের প্রশ্নটি আরও গভীরভাবে বিশ্লেষণ ও যাচাই করো।"
            val historyBefore = if (idx > 1) allMessages.subList(0, idx - 1) else emptyList()
            val restoredAttachments = precedingUserMsg?.attachments.orEmpty().mapNotNull { meta ->
                val uri = meta.uriString?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return@mapNotNull null
                AttachmentProcessor.processUri(getApplication(), uri).getOrNull()
            }

            val targetMode = if (assistantMessage.generatedDesign != null) AgentMode.DESIGN else AgentMode.DEEP_SOLVE
            executeAgentTurn(
                sessionId = sessionId,
                promptText = promptText,
                attachments = restoredAttachments,
                history = historyBefore,
                mode = targetMode,
                language = _selectedLanguage.value,
                webEnabled = _webSearchEnabled.value,
                previousAnswerToImprove = assistantMessage.content.ifBlank { null },
                previousDesignToRefine = assistantMessage.generatedDesign,
            )
        }
    }

    private suspend fun executeAgentTurn(
        sessionId: String,
        promptText: String,
        attachments: List<PendingAttachment>,
        history: List<ChatMessage>,
        mode: AgentMode,
        language: LanguageOption,
        webEnabled: Boolean,
        previousAnswerToImprove: String?,
        previousDesignToRefine: GeneratedDesign?,
    ) {
        val assistantMsgId = UUID.randomUUID().toString()
        val startMs = System.currentTimeMillis()
        _isGenerating.value = true

        _streamingMessage.value = ChatMessage(
            id = assistantMsgId,
            sessionId = sessionId,
            role = MessageRole.ASSISTANT,
            content = "",
            timestampMs = startMs,
            isStreaming = true,
        )

        val progressHandler: (com.example.ai.AgentProgressUpdate) -> Unit = { update ->
            _streamingMessage.value = ChatMessage(
                id = assistantMsgId,
                sessionId = sessionId,
                role = MessageRole.ASSISTANT,
                content = update.content,
                timestampMs = startMs,
                trace = update.trace,
                webSources = update.webSources,
                searchQueries = update.searchQueries,
                generatedDesign = update.generatedDesign,
                isStreaming = true,
            )
        }

        try {
            val finalResult = when (mode) {
                AgentMode.FAST -> aiEngine.runFastChat(
                    promptText = promptText,
                    attachments = attachments,
                    history = history,
                    language = language,
                    webEnabled = webEnabled,
                    onProgress = progressHandler,
                )
                AgentMode.DEEP_SOLVE -> aiEngine.runDeepAutonomousSolve(
                    promptText = promptText,
                    attachments = attachments,
                    history = history,
                    language = language,
                    webEnabled = webEnabled,
                    previousAnswerToImprove = previousAnswerToImprove,
                    onProgress = progressHandler,
                )
                AgentMode.DESIGN -> aiEngine.runDesignStudio(
                    promptText = promptText,
                    attachments = attachments,
                    history = history,
                    language = language,
                    webEnabled = webEnabled,
                    previousDesignToRefine = previousDesignToRefine,
                    onProgress = progressHandler,
                )
            }

            val completedMessage = ChatMessage(
                id = assistantMsgId,
                sessionId = sessionId,
                role = MessageRole.ASSISTANT,
                content = finalResult.content,
                timestampMs = startMs,
                trace = finalResult.trace,
                webSources = finalResult.webSources,
                searchQueries = finalResult.searchQueries,
                generatedDesign = finalResult.generatedDesign,
                isStreaming = false,
            )
            repository.saveMessage(completedMessage)
            _streamingMessage.value = null

            if (voiceState.value.autoSpeakEnabled && completedMessage.content.isNotBlank()) {
                voiceManager.speakMessage(assistantMsgId, completedMessage.content, language)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI generation timed out", e)
            val errMsg = "সময়সীমা শেষ হয়েছে। ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"
            persistError(assistantMsgId, sessionId, startMs, errMsg)
        } catch (e: CancellationException) {
            val partial = _streamingMessage.value?.content.orEmpty()
            if (partial.isNotBlank()) {
                repository.saveMessage(
                    ChatMessage(
                        id = assistantMsgId,
                        sessionId = sessionId,
                        role = MessageRole.ASSISTANT,
                        content = partial,
                        timestampMs = startMs,
                        trace = _streamingMessage.value?.trace?.copy(isRunning = false),
                        webSources = _streamingMessage.value?.webSources.orEmpty(),
                        searchQueries = _streamingMessage.value?.searchQueries.orEmpty(),
                    ),
                )
            }
            _streamingMessage.value = null
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI generation failed", e)
            val errMsg = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "এআই উত্তর তৈরি করতে সমস্যা হয়েছে। অনুগ্রহ করে আবার চেষ্টা করুন।"
            persistError(assistantMsgId, sessionId, startMs, errMsg)
        } finally {
            _isGenerating.value = false
        }
    }

    private suspend fun persistError(id: String, sessionId: String, startMs: Long, errMsg: String) {
        val current = _streamingMessage.value
        repository.saveMessage(
            ChatMessage(
                id = id,
                sessionId = sessionId,
                role = MessageRole.ASSISTANT,
                content = current?.content.orEmpty(),
                timestampMs = startMs,
                trace = current?.trace?.copy(isRunning = false),
                webSources = current?.webSources.orEmpty(),
                searchQueries = current?.searchQueries.orEmpty(),
                errorMessage = errMsg,
            ),
        )
        _streamingMessage.value = null
        _errorBanner.value = errMsg
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        _isGenerating.value = false
        _streamingMessage.value = null
    }

    fun toggleVoiceInput(hasAudioPermission: Boolean, requestPermission: () -> Unit) {
        if (voiceState.value.isListening) {
            voiceManager.stopListening()
            return
        }
        if (!hasAudioPermission) {
            requestPermission()
            return
        }
        voiceManager.startListening(_selectedLanguage.value)
    }

    fun onAudioPermissionGranted() {
        voiceManager.startListening(_selectedLanguage.value)
    }

    fun onAudioPermissionDenied() {
        _errorBanner.value = "ভয়েস ইনপুট ব্যবহার করতে মাইক্রোফোন অনুমতি প্রয়োজন।"
    }

    fun toggleSpeakMessage(message: ChatMessage) {
        voiceManager.speakMessage(message.id, message.content, _selectedLanguage.value)
    }

    fun toggleAutoSpeak() {
        voiceManager.toggleAutoSpeak()
    }

    private fun buildSessionTitle(promptText: String, attachments: List<PendingAttachment>): String {
        val clean = promptText.replace("\n", " ").trim()
        if (clean.isNotEmpty()) return if (clean.length > 36) clean.take(36) + "…" else clean
        if (attachments.isNotEmpty()) return "বিশ্লেষণ: ${attachments.first().name.take(26)}"
        return "নতুন কথোপকথন"
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
