package com.example.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AutonomousAiEngine
import com.example.ai.FirebaseHealthStatus
import com.example.ai.checkFirebaseHealth
import com.example.ai.clearImportedFirebaseConfig
import com.example.ai.configureAppCheck
import com.example.ai.importGoogleServicesJson
import com.example.ai.saveManualFirebaseConfig
import com.example.data.local.ChatDatabase
import com.example.data.local.ChatRepository
import com.example.data.local.ProfilePreferences
import com.example.data.local.UserProfile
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
    val showSettings: Boolean = false,
    val activeDesignPreview: GeneratedDesign? = null,
    val userProfile: UserProfile = UserProfile(),
    val firebaseHealth: FirebaseHealthStatus = FirebaseHealthStatus(
        isInitialized = false,
        projectId = null,
        appId = null,
        hasGoogleServicesRes = false,
        messageBn = "পরীক্ষা করা হচ্ছে…",
    ),
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ChatRepository(ChatDatabase.getInstance(application).chatDao())
    private val profilePrefs = ProfilePreferences(application)
    private val aiEngine = AutonomousAiEngine()

    private val initialProfile = profilePrefs.profile.value
    private val initialLanguage = SupportedLanguages.ALL.firstOrNull {
        it.code == initialProfile.preferredLanguageCode
    } ?: SupportedLanguages.AUTO

    private val _activeSessionId = MutableStateFlow<String?>(null)
    private val _inputText = MutableStateFlow("")
    private val _pendingAttachments = MutableStateFlow<List<PendingAttachment>>(emptyList())
    private val _selectedLanguage = MutableStateFlow(initialLanguage)
    private val _agentMode = MutableStateFlow(AgentMode.DEEP_SOLVE)
    private val _webSearchEnabled = MutableStateFlow(initialProfile.defaultWebSearch)
    private val _streamingMessage = MutableStateFlow<ChatMessage?>(null)
    private val _isGenerating = MutableStateFlow(false)
    private val _isProcessingAttachment = MutableStateFlow(false)
    private val _isDarkTheme = MutableStateFlow(initialProfile.darkTheme)
    private val _errorBanner = MutableStateFlow<String?>(null)
    private val _showAttachmentSheet = MutableStateFlow(false)
    private val _showLanguageSheet = MutableStateFlow(false)
    private val _showSettings = MutableStateFlow(false)
    private val _activeDesignPreview = MutableStateFlow<GeneratedDesign?>(null)
    private val _firebaseHealth = MutableStateFlow(checkFirebaseHealth(application))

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
    ).also {
        it.setAutoSpeak(initialProfile.autoSpeakDefault)
    }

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

    private data class ChromePart1(
        val isGenerating: Boolean,
        val isProcessingAttachment: Boolean,
        val isDarkTheme: Boolean,
        val errorBanner: String?,
    )

    private data class ChromePart2(
        val showAttachmentSheet: Boolean,
        val showLanguageSheet: Boolean,
        val showSettings: Boolean,
        val activeDesignPreview: GeneratedDesign?,
    )

    private data class ChromeControls(
        val isGenerating: Boolean,
        val isProcessingAttachment: Boolean,
        val isDarkTheme: Boolean,
        val errorBanner: String?,
        val showAttachmentSheet: Boolean,
        val showLanguageSheet: Boolean,
        val showSettings: Boolean,
        val activeDesignPreview: GeneratedDesign?,
        val userProfile: UserProfile,
        val firebaseHealth: FirebaseHealthStatus,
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
        ChromePart1(generating, processing, dark, error)
    }

    private val chromePart2 = combine(
        _showAttachmentSheet,
        _showLanguageSheet,
        _showSettings,
        _activeDesignPreview,
    ) { attachSheet, langSheet, settings, preview ->
        ChromePart2(attachSheet, langSheet, settings, preview)
    }

    private val chromeControlsFlow = combine(
        chromePart1,
        chromePart2,
        profilePrefs.profile,
        _firebaseHealth,
    ) { p1, p2, profile, health ->
        ChromeControls(
            isGenerating = p1.isGenerating,
            isProcessingAttachment = p1.isProcessingAttachment,
            isDarkTheme = p1.isDarkTheme,
            errorBanner = p1.errorBanner,
            showAttachmentSheet = p2.showAttachmentSheet,
            showLanguageSheet = p2.showLanguageSheet,
            showSettings = p2.showSettings,
            activeDesignPreview = p2.activeDesignPreview,
            userProfile = profile,
            firebaseHealth = health,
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
            showSettings = chrome.showSettings,
            activeDesignPreview = chrome.activeDesignPreview,
            userProfile = chrome.userProfile,
            firebaseHealth = chrome.firebaseHealth,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ChatScreenUiState(
            selectedLanguage = initialLanguage,
            webSearchEnabled = initialProfile.defaultWebSearch,
            isDarkTheme = initialProfile.darkTheme,
            userProfile = initialProfile,
            firebaseHealth = _firebaseHealth.value,
        ),
    )

    fun updateInputText(text: String) {
        _inputText.value = text
    }

    fun setAgentMode(mode: AgentMode) {
        _agentMode.value = mode
    }

    fun toggleWebSearch() {
        val next = !_webSearchEnabled.value
        _webSearchEnabled.value = next
        profilePrefs.updateWebSearch(next)
    }

    fun selectLanguage(language: LanguageOption) {
        _selectedLanguage.value = language
        _showLanguageSheet.value = false
        profilePrefs.updateLanguage(language.code)
    }

    fun toggleTheme() {
        val next = !_isDarkTheme.value
        _isDarkTheme.value = next
        profilePrefs.updateDarkTheme(next)
    }

    fun toggleAutoRetry() {
        val current = profilePrefs.profile.value
        profilePrefs.saveProfile(current.copy(autoRetryEnabled = !current.autoRetryEnabled))
    }

    fun openSettings() {
        refreshFirebaseHealth()
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
    }

    fun saveUserProfile(updated: UserProfile) {
        profilePrefs.saveProfile(updated)
        _isDarkTheme.value = updated.darkTheme
        _webSearchEnabled.value = updated.defaultWebSearch
        voiceManager.setAutoSpeak(updated.autoSpeakDefault)
        SupportedLanguages.ALL.firstOrNull { it.code == updated.preferredLanguageCode }?.let {
            _selectedLanguage.value = it
        }
    }

    fun refreshFirebaseHealth() {
        var health = checkFirebaseHealth(getApplication())
        if (!health.isInitialized && (health.hasGoogleServicesRes || health.hasImportedConfig)) {
            configureAppCheck(getApplication(), null)
            health = checkFirebaseHealth(getApplication())
        }
        _firebaseHealth.value = health
    }

    fun importFirebaseConfigFromUri(uri: Uri, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                val content = getApplication<Application>().contentResolver
                    .openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    ?: throw IllegalStateException("ফাইলটি পড়া যায়নি।")
                importGoogleServicesJson(getApplication(), content).getOrThrow()
            }
            result.onSuccess { health ->
                _firebaseHealth.value = health
                _errorBanner.value = null
                onResult(true, "Firebase সফলভাবে সংযুক্ত হয়েছে!")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "সঠিক google-services.json ফাইল নির্বাচন করুন।"
                onResult(false, msg)
            }
        }
    }

    fun importFirebaseConfigFromText(rawJson: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = importGoogleServicesJson(getApplication(), rawJson)
            result.onSuccess { health ->
                _firebaseHealth.value = health
                _errorBanner.value = null
                onResult(true, "গোপন কী স্থায়ীভাবে সংরক্ষিত ও সংযুক্ত হয়েছে!")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "সঠিক google-services.json লেখা পেস্ট করুন।"
                onResult(false, msg)
            }
        }
    }

    fun saveManualFirebaseConfig(
        projectId: String,
        appId: String,
        apiKey: String,
        senderId: String,
        onResult: (Boolean, String) -> Unit,
    ) {
        viewModelScope.launch {
            val result = saveManualFirebaseConfig(
                context = getApplication(),
                projectId = projectId,
                appId = appId,
                apiKey = apiKey,
                senderId = senderId,
            )
            result.onSuccess { health ->
                _firebaseHealth.value = health
                _errorBanner.value = null
                onResult(true, "গোপন কী স্থায়ীভাবে সংরক্ষিত ও সংযুক্ত হয়েছে!")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "সঠিক Project ID, App ID এবং API Key দিন।"
                onResult(false, msg)
            }
        }
    }

    fun clearSavedFirebaseConfig(onResult: (String) -> Unit) {
        viewModelScope.launch {
            _firebaseHealth.value = clearImportedFirebaseConfig(getApplication())
            onResult("সংরক্ষিত গোপন কী মুছে ফেলা হয়েছে।")
        }
    }

    fun runAgentTask(prompt: String, mode: AgentMode) {
        _showSettings.value = false
        _webSearchEnabled.value = true
        profilePrefs.updateWebSearch(true)
        sendPrompt(overrideText = prompt, forcedMode = mode)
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

    fun clearAllChats() {
        stopGeneration()
        voiceManager.stopSpeaking()
        viewModelScope.launch {
            repository.clearAllSessions()
            _activeSessionId.value = null
            _errorBanner.value = null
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
            var health = checkFirebaseHealth(getApplication())
            if (!health.isInitialized) {
                configureAppCheck(getApplication(), null)
                health = checkFirebaseHealth(getApplication())
            }
            _firebaseHealth.value = health
            if (!health.isInitialized) {
                persistError(assistantMsgId, sessionId, startMs, health.messageBn)
                return
            }

            val profile = profilePrefs.profile.value
            val userContext = buildUserContext(profile)
            val maxAttempts = if (profile.autoRetryEnabled) 3 else 1

            val finalResult = when (mode) {
                AgentMode.FAST -> aiEngine.runFastChat(
                    promptText = promptText,
                    attachments = attachments,
                    history = history,
                    language = language,
                    webEnabled = webEnabled,
                    userContext = userContext,
                    onProgress = progressHandler,
                )
                AgentMode.DEEP_SOLVE -> aiEngine.runDeepAutonomousSolve(
                    promptText = promptText,
                    attachments = attachments,
                    history = history,
                    language = language,
                    webEnabled = webEnabled,
                    previousAnswerToImprove = previousAnswerToImprove,
                    maxAttempts = maxAttempts,
                    userContext = userContext,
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
        val next = !voiceState.value.autoSpeakEnabled
        voiceManager.setAutoSpeak(next)
        profilePrefs.updateAutoSpeak(next)
    }

    private fun buildUserContext(profile: UserProfile): String? {
        val parts = mutableListOf<String>()
        if (profile.displayName.isNotBlank()) parts.add("Name: ${profile.displayName}")
        if (profile.bio.isNotBlank()) parts.add("Role/Bio: ${profile.bio}")
        if (profile.youtubeHandle.isNotBlank()) parts.add("Public YouTube channel: ${profile.youtubeHandle}")
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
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
