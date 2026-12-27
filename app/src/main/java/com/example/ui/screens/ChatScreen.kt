package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DesignServices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.AgentMode
import com.example.data.model.LanguageOption
import com.example.ui.components.AttachmentPickerSheet
import com.example.ui.components.ChatInputBar
import com.example.ui.components.ChatMessageItem
import com.example.ui.components.DesignStudioDialog
import com.example.ui.components.LanguagePickerSheet
import com.example.ui.components.ProggyaHistoryDrawer
import com.example.ui.components.WelcomeEmptyState
import com.example.ui.theme.ProggyaTheme
import com.example.ui.viewmodel.ChatViewModel
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()

    // Zero-permission Photo Picker (Google Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        viewModel.attachFromUris(uris)
    }

    // Zero-permission Camera capture preview
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview(),
    ) { bitmap ->
        if (bitmap != null) {
            viewModel.attachCameraBitmap(bitmap)
        }
    }

    // Zero-permission Document / File Picker (SAF)
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        viewModel.attachFromUris(uris)
    }

    // Runtime permission flow for microphone voice input
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.onAudioPermissionGranted()
        } else {
            viewModel.onAudioPermissionDenied()
        }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(uiState.messages.size, uiState.messages.lastOrNull()?.content?.length) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    val glowPrimary = ProggyaTheme.extended.glowPrimary
    val glowSecondary = ProggyaTheme.extended.glowSecondary
    val bgColor = MaterialTheme.colorScheme.background

    if (uiState.showSettings) {
        SettingsProfileScreen(
            userProfile = uiState.userProfile,
            selectedLanguage = uiState.selectedLanguage,
            isDarkTheme = uiState.isDarkTheme,
            webSearchEnabled = uiState.webSearchEnabled,
            autoSpeakEnabled = voiceState.autoSpeakEnabled,
            sessionCount = uiState.sessions.size,
            firebaseHealth = uiState.firebaseHealth,
            onBack = viewModel::closeSettings,
            onSaveProfile = viewModel::saveUserProfile,
            onToggleTheme = viewModel::toggleTheme,
            onToggleWebSearch = viewModel::toggleWebSearch,
            onToggleAutoSpeak = viewModel::toggleAutoSpeak,
            onToggleAutoRetry = viewModel::toggleAutoRetry,
            onOpenLanguagePicker = { viewModel.setShowLanguageSheet(true) },
            onRefreshFirebaseHealth = viewModel::refreshFirebaseHealth,
            onImportFirebaseConfig = viewModel::importFirebaseConfigFromUri,
            onSaveFirebaseJsonText = viewModel::importFirebaseConfigFromText,
            onSaveManualFirebaseConfig = viewModel::saveManualFirebaseConfig,
            onClearSavedFirebaseConfig = viewModel::clearSavedFirebaseConfig,
            onClearAllChats = viewModel::clearAllChats,
            onRunAgentTask = viewModel::runAgentTask,
        )

        if (uiState.showLanguageSheet) {
            LanguagePickerSheet(
                selected = uiState.selectedLanguage,
                onSelect = viewModel::selectLanguage,
                onDismiss = { viewModel.setShowLanguageSheet(false) },
            )
        }
        return
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ProggyaHistoryDrawer(
                sessions = uiState.sessions,
                activeSessionId = uiState.activeSessionId,
                isDarkTheme = uiState.isDarkTheme,
                userDisplayName = uiState.userProfile.displayName,
                userYoutubeHandle = uiState.userProfile.youtubeHandle,
                onNewChat = {
                    viewModel.startNewChat()
                    scope.launch { drawerState.close() }
                },
                onSelectSession = { id ->
                    viewModel.selectSession(id)
                    scope.launch { drawerState.close() }
                },
                onDeleteSession = viewModel::deleteSession,
                onToggleTheme = viewModel::toggleTheme,
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    viewModel.openSettings()
                },
            )
        },
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(color = bgColor)
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(glowPrimary, Color.Transparent),
                            center = Offset(size.width * 0.2f, size.height * 0.08f),
                            radius = size.width * 0.95f,
                        ),
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(glowSecondary, Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.3f),
                            radius = size.width * 0.7f,
                        ),
                    )
                },
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                ProggyaTopBar(
                    agentMode = uiState.agentMode,
                    webSearchEnabled = uiState.webSearchEnabled,
                    selectedLanguage = uiState.selectedLanguage,
                    autoSpeakEnabled = voiceState.autoSpeakEnabled,
                    onMenuClick = { scope.launch { drawerState.open() } },
                    onModeChange = viewModel::setAgentMode,
                    onToggleWebSearch = viewModel::toggleWebSearch,
                    onLanguageClick = { viewModel.setShowLanguageSheet(true) },
                    onToggleAutoSpeak = viewModel::toggleAutoSpeak,
                )
            },
            bottomBar = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    ChatInputBar(
                        inputText = uiState.inputText,
                        pendingAttachments = uiState.pendingAttachments,
                        isProcessingAttachment = uiState.isProcessingAttachment,
                        isGenerating = uiState.isGenerating,
                        voiceState = voiceState,
                        onInputChange = viewModel::updateInputText,
                        onAttachClick = { viewModel.setShowAttachmentSheet(true) },
                        onRemoveAttachment = viewModel::removeAttachment,
                        onMicClick = {
                            val hasPermission = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            viewModel.toggleVoiceInput(
                                hasAudioPermission = hasPermission,
                                requestPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            )
                        },
                        onSendClick = { viewModel.sendPrompt() },
                        onStopGeneration = viewModel::stopGeneration,
                        modifier = Modifier.widthIn(max = 840.dp),
                    )
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp),
                ) {
                    val activeError = uiState.errorBanner ?: voiceState.voiceError
                    AnimatedVisibility(
                        visible = activeError != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        if (activeError != null) {
                            ErrorBanner(
                                message = activeError,
                                onDismiss = viewModel::dismissError,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }

                    if (uiState.messages.isEmpty()) {
                        WelcomeEmptyState(
                            onStarterPromptClick = { prompt, targetMode ->
                                viewModel.sendPrompt(overrideText = prompt, forcedMode = targetMode)
                            },
                            onOpenAttachments = { viewModel.setShowAttachmentSheet(true) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            items(uiState.messages, key = { it.id }) { message ->
                                ChatMessageItem(
                                    message = message,
                                    isSpeaking = voiceState.speakingMessageId == message.id,
                                    isGeneratingGlobal = uiState.isGenerating,
                                    onSpeakClick = { viewModel.toggleSpeakMessage(message) },
                                    onRetryRefineClick = { viewModel.retryAndRefineMessage(message) },
                                    onOpenDesignPreview = { design -> viewModel.openDesignPreview(design) },
                                )
                            }
                            item {
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.showAttachmentSheet) {
        AttachmentPickerSheet(
            onDismiss = { viewModel.setShowAttachmentSheet(false) },
            onPickPhoto = {
                viewModel.setShowAttachmentSheet(false)
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onTakePhoto = {
                viewModel.setShowAttachmentSheet(false)
                cameraLauncher.launch(null)
            },
            onPickFile = {
                viewModel.setShowAttachmentSheet(false)
                filePickerLauncher.launch(
                    arrayOf(
                        "application/pdf",
                        "text/*",
                        "application/json",
                        "application/xml",
                        "image/*",
                        "audio/*",
                        "*/*",
                    ),
                )
            },
        )
    }

    if (uiState.showLanguageSheet) {
        LanguagePickerSheet(
            selected = uiState.selectedLanguage,
            onSelect = viewModel::selectLanguage,
            onDismiss = { viewModel.setShowLanguageSheet(false) },
        )
    }

    uiState.activeDesignPreview?.let { design ->
        DesignStudioDialog(
            design = design,
            onDismiss = viewModel::closeDesignPreview,
            onRefineDesign = { feedback -> viewModel.refineDesign(design, feedback) },
        )
    }
}

@Composable
private fun ProggyaTopBar(
    agentMode: AgentMode,
    webSearchEnabled: Boolean,
    selectedLanguage: LanguageOption,
    autoSpeakEnabled: Boolean,
    onMenuClick: () -> Unit,
    onModeChange: (AgentMode) -> Unit,
    onToggleWebSearch: () -> Unit,
    onLanguageClick: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
) {
    Surface(
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onMenuClick,
                    modifier = Modifier.testTag("open_drawer_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = stringResource(R.string.cd_open_drawer),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(modifier = Modifier.weight(1f))

                // Live Internet Web Search toggle pill
                Surface(
                    onClick = onToggleWebSearch,
                    shape = CircleShape,
                    color = if (webSearchEnabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (webSearchEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.testTag("web_search_toggle"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = stringResource(R.string.cd_web_toggle),
                            tint = if (webSearchEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.web_toggle),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (webSearchEnabled) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (webSearchEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }

                // Language picker pill
                Surface(
                    onClick = onLanguageClick,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.testTag("language_picker_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = stringResource(R.string.cd_select_language),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = selectedLanguage.nativeName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                }

                // Auto-speak toggle button
                IconButton(
                    onClick = onToggleAutoSpeak,
                    modifier = Modifier.testTag("auto_speak_toggle"),
                ) {
                    Icon(
                        imageVector = if (autoSpeakEnabled) {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        },
                        contentDescription = stringResource(R.string.cd_auto_speak),
                        tint = if (autoSpeakEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Clean 3-mode agent switcher: Fast | Deep Solve | Design Studio
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        ModePillOption(
                            label = stringResource(R.string.mode_fast),
                            icon = Icons.Rounded.Bolt,
                            selected = agentMode == AgentMode.FAST,
                            onClick = { onModeChange(AgentMode.FAST) },
                            tag = "mode_fast_button",
                        )
                        ModePillOption(
                            label = stringResource(R.string.mode_deep),
                            icon = Icons.Rounded.AutoAwesome,
                            selected = agentMode == AgentMode.DEEP_SOLVE,
                            onClick = { onModeChange(AgentMode.DEEP_SOLVE) },
                            tag = "mode_deep_button",
                        )
                        ModePillOption(
                            label = stringResource(R.string.mode_design),
                            icon = Icons.Rounded.DesignServices,
                            selected = agentMode == AgentMode.DESIGN,
                            onClick = { onModeChange(AgentMode.DESIGN) },
                            tag = "mode_design_button",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModePillOption(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Surface(
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "বন্ধ করুন",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
