package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Web
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.R
import com.example.ai.FirebaseHealthStatus
import com.example.data.local.UserProfile
import com.example.data.model.AgentMode
import com.example.data.model.LanguageOption
import com.example.ui.components.FirebaseKeySettingsCard
import com.example.ui.theme.ProggyaTheme
import kotlinx.coroutines.launch

@Composable
fun SettingsProfileScreen(
    userProfile: UserProfile,
    selectedLanguage: LanguageOption,
    isDarkTheme: Boolean,
    webSearchEnabled: Boolean,
    autoSpeakEnabled: Boolean,
    sessionCount: Int,
    firebaseHealth: FirebaseHealthStatus,
    onBack: () -> Unit,
    onSaveProfile: (UserProfile) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleWebSearch: () -> Unit,
    onToggleAutoSpeak: () -> Unit,
    onToggleAutoRetry: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onRefreshFirebaseHealth: () -> Unit,
    onImportFirebaseConfig: (Uri, (Boolean, String) -> Unit) -> Unit,
    onSaveFirebaseJsonText: (String, (Boolean, String) -> Unit) -> Unit,
    onSaveManualFirebaseConfig: (String, String, String, String, (Boolean, String) -> Unit) -> Unit,
    onClearSavedFirebaseConfig: ((String) -> Unit) -> Unit,
    onClearAllChats: () -> Unit,
    onRunAgentTask: (prompt: String, mode: AgentMode) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var nameInput by remember(userProfile.displayName) { mutableStateOf(userProfile.displayName) }
    var emailInput by remember(userProfile.email) { mutableStateOf(userProfile.email) }
    var bioInput by remember(userProfile.bio) { mutableStateOf(userProfile.bio) }
    var youtubeInput by remember(userProfile.youtubeHandle) { mutableStateOf(userProfile.youtubeHandle) }
    var showClearDialog by remember { mutableStateOf(false) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "মাইক্রোফোন অনুমতি দেওয়া হয়েছে।" else "মাইক্রোফোন অনুমতি বাতিল করা হয়েছে।",
            )
        }
    }

    val firebaseConfigLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onImportFirebaseConfig(uri) { _, message ->
                scope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            }
        }
    }

    // Re-check live permission status whenever user returns from Android App Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val glowPrimary = ProggyaTheme.extended.glowPrimary
    val glowSecondary = ProggyaTheme.extended.glowSecondary
    val bgColor = MaterialTheme.colorScheme.background

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(color = bgColor)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowPrimary, Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.06f),
                        radius = size.width * 0.9f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowSecondary, Color.Transparent),
                        center = Offset(size.width * 0.9f, size.height * 0.35f),
                        radius = size.width * 0.75f,
                    ),
                )
            },
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        topBar = {
            Surface(
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "ফিরে যান",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_and_profile),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Profile Header & Editable A–Z Details
                item(key = "profile_section") {
                    SectionCard(
                        icon = Icons.Outlined.Person,
                        title = "আমার প্রোফাইল (A–Z)",
                        subtitle = "আপনার নাম, পরিচিতি ও চ্যানেল তথ্য সংরক্ষণ করুন যেন প্রজ্ঞা AI আরও ভালোভাবে সাহায্য করতে পারে।",
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                modifier = Modifier.size(56.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = nameInput.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "P",
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = nameInput.trim().ifBlank { "প্রজ্ঞা AI ব্যবহারকারী" },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = youtubeInput.trim()
                                        .ifBlank { emailInput.trim().ifBlank { "প্রোফাইল তথ্য সম্পূর্ণ করুন" } },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text("পূর্ণ নাম") },
                            placeholder = { Text("যেমন: সুমন আহমেদ") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_name_input"),
                        )

                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text("ইমেইল (ঐচ্ছিক)") },
                            placeholder = { Text("example@email.com") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_email_input"),
                        )

                        OutlinedTextField(
                            value = bioInput,
                            onValueChange = { bioInput = it },
                            label = { Text("পরিচিতি ও কাজের ধরন (Bio)") },
                            placeholder = { Text("যেমন: কনটেন্ট ক্রিয়েটর, ডেভেলপার, শিক্ষার্থী…") },
                            maxLines = 3,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_bio_input"),
                        )

                        OutlinedTextField(
                            value = youtubeInput,
                            onValueChange = { youtubeInput = it },
                            label = { Text("YouTube চ্যানেল হ্যান্ডেল বা লিংক") },
                            placeholder = { Text("@yourchannel অথবা https://youtube.com/...") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("profile_youtube_input"),
                        )

                        Button(
                            onClick = {
                                val updated = userProfile.copy(
                                    displayName = nameInput.trim(),
                                    email = emailInput.trim(),
                                    bio = bioInput.trim(),
                                    youtubeHandle = youtubeInput.trim(),
                                )
                                onSaveProfile(updated)
                                scope.launch {
                                    snackbarHostState.showSnackbar("প্রোফাইল সফলভাবে সংরক্ষিত হয়েছে।")
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_profile_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Save,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("প্রোফাইল সংরক্ষণ করুন")
                        }
                    }
                }

                // 2. YouTube Channel & Quick AI Agent Tasks (honestly scoped)
                item(key = "youtube_agent_section") {
                    val effectiveHandle = youtubeInput.trim().ifBlank { userProfile.youtubeHandle.trim() }
                    SectionCard(
                        icon = Icons.Outlined.PlayCircleOutline,
                        title = "YouTube ও দ্রুত এজেন্ট কাজ",
                        subtitle = "পাবলিক চ্যানেল বিশ্লেষণ, ভিডিও স্ক্রিপ্ট, স্টোরিবোর্ড এবং ডিজাইন কাজ এক ক্লিকে শুরু করুন।",
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "নিরাপত্তা ও Google Play নীতিমালার কারণে ব্যক্তিগত YouTube অ্যাকাউন্ট লগইন, সরাসরি ভিডিও আপলোড বা পুরো ফোনের অনিয়ন্ত্রিত অ্যাক্সেস এই অ্যাপে সক্রিয় নেই। তবে আপনার পাবলিক YouTube হ্যান্ডেল/লিংক দিয়ে লাইভ ওয়েব বিশ্লেষণ, ভিডিও স্ক্রিপ্ট, স্টোরিবোর্ড ও ওয়েব/থাম্বনেইল ডিজাইন করতে পারবেন।",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }

                        QuickAgentTaskTile(
                            icon = Icons.Outlined.Public,
                            title = if (effectiveHandle.isNotBlank()) "YouTube চ্যানেল বিশ্লেষণ ($effectiveHandle)" else "YouTube চ্যানেল গ্রোথ বিশ্লেষণ",
                            subtitle = "লাইভ ওয়েব সার্চ করে কনটেন্ট কৌশল ও উন্নতির পরামর্শ তৈরি করবে",
                            tag = "task_youtube_analyze",
                            onClick = {
                                val prompt = if (effectiveHandle.isNotBlank()) {
                                    "আমার YouTube চ্যানেল $effectiveHandle ওয়েবে খুঁজে বিশ্লেষণ করো এবং ভিউ ও সাবস্ক্রাইবার বাড়ানোর জন্য বিস্তারিত কর্মপরিকল্পনা, ১০টি ভিডিও আইডিয়া ও SEO টিপস দাও।"
                                } else {
                                    "একটি নতুন বাংলা YouTube চ্যানেল দ্রুত গ্রো করার জন্য কনটেন্ট স্ট্র্যাটেজি, ১০টি ট্রেন্ডিং ভিডিও আইডিয়া ও SEO চেকলিস্ট তৈরি করো।"
                                }
                                onRunAgentTask(prompt, AgentMode.DEEP_SOLVE)
                            },
                        )

                        QuickAgentTaskTile(
                            icon = Icons.Outlined.MovieCreation,
                            title = "ভিডিও স্ক্রিপ্ট ও স্টোরিবোর্ড তৈরি",
                            subtitle = "হুক, দৃশ্য-বিবরণ, ভয়েসওভার ও ক্যাপশনসহ সম্পূর্ণ পরিকল্পনা",
                            tag = "task_video_script",
                            onClick = {
                                val contextNote = if (effectiveHandle.isNotBlank()) " ($effectiveHandle চ্যানেলের জন্য)" else ""
                                onRunAgentTask(
                                    "একটি আকর্ষণীয় টেক/শিক্ষামূলক YouTube ও শর্টস ভিডিওর সম্পূর্ণ স্ক্রিপ্ট, দৃশ্য অনুযায়ী স্টোরিবোর্ড, ব্যাকগ্রাউন্ড মিউজিক নির্দেশনা এবং টাইটেল/ডেসক্রিপশন তৈরি করো$contextNote।",
                                    AgentMode.DEEP_SOLVE,
                                )
                            },
                        )

                        QuickAgentTaskTile(
                            icon = Icons.Outlined.Web,
                            title = "থাম্বনেইল ও ভিডিও পোর্টফোলিও ডিজাইন",
                            subtitle = "লাইভ ইন্টারেক্টিভ HTML প্রিভিউসহ ওয়েব ও থাম্বনেইল লেআউট",
                            tag = "task_thumbnail_design",
                            onClick = {
                                val titleNote = if (effectiveHandle.isNotBlank()) "$effectiveHandle এর" else "একজন ক্রিয়েটরের"
                                onRunAgentTask(
                                    "$titleNote জন্য আধুনিক ডার্ক-গ্লাস স্টাইলের YouTube চ্যানেল পোর্টফোলিও ও ভিডিও থাম্বনেইল শোকেস ওয়েবসাইট ডিজাইন করো যেখানে প্রিভিউ, ক্যাটাগরি ফিল্টার ও কন্টাক্ট বাটন থাকবে।",
                                    AgentMode.DESIGN,
                                )
                            },
                        )

                        QuickAgentTaskTile(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "সর্বশেষ AI ও টেক গবেষণা",
                            subtitle = "আজকের ইন্টারনেট তথ্য যাচাই করে সংক্ষিপ্ত প্রতিবেদন",
                            tag = "task_ai_research",
                            onClick = {
                                onRunAgentTask(
                                    "সর্বশেষ AI টুলস, Android ডেভেলপমেন্ট ও YouTube ক্রিয়েটর ট্রেন্ড সম্পর্কে লাইভ ইন্টারনেট তথ্য যাচাই করে সংক্ষিপ্ত ও কাজের উপযোগী রিপোর্ট দাও।",
                                    AgentMode.DEEP_SOLVE,
                                )
                            },
                        )
                    }
                }

                // 3. App & Agent Preferences
                item(key = "preferences_section") {
                    SectionCard(
                        icon = Icons.Outlined.Settings,
                        title = "অ্যাপ ও এজেন্ট পছন্দ",
                        subtitle = "থিম, ভাষা, লাইভ ওয়েব সার্চ ও স্বয়ংক্রিয় যাচাই নিয়ন্ত্রণ করুন।",
                    ) {
                        SwitchPreferenceRow(
                            icon = Icons.Outlined.DarkMode,
                            title = "ডার্ক থিম",
                            subtitle = "চোখের আরামের জন্য অরোরা ডার্ক মোড",
                            checked = isDarkTheme,
                            onCheckedChange = { onToggleTheme() },
                            tag = "pref_dark_theme_switch",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        SwitchPreferenceRow(
                            icon = Icons.Outlined.Public,
                            title = "ডিফল্ট লাইভ ওয়েব সার্চ",
                            subtitle = "নতুন চ্যাটে ইন্টারনেট তথ্য যাচাই চালু থাকবে",
                            checked = webSearchEnabled,
                            onCheckedChange = { onToggleWebSearch() },
                            tag = "pref_web_search_switch",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        SwitchPreferenceRow(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = "স্বয়ংক্রিয় ভয়েস পড়া",
                            subtitle = "এআই উত্তর শেষ হলে নিজেই পড়ে শোনাবে",
                            checked = autoSpeakEnabled,
                            onCheckedChange = { onToggleAutoSpeak() },
                            tag = "pref_auto_speak_switch",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        SwitchPreferenceRow(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "স্বয়ংক্রিয় পুনঃচেষ্টা (Retry)",
                            subtitle = "গভীর মোডে প্রয়োজন হলে ৩ বার পর্যন্ত যাচাই ও উন্নতি করবে",
                            checked = userProfile.autoRetryEnabled,
                            onCheckedChange = { onToggleAutoRetry() },
                            tag = "pref_auto_retry_switch",
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenLanguagePicker)
                                .padding(vertical = 10.dp)
                                .testTag("pref_language_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ভাষা নির্বাচন",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${selectedLanguage.nativeName} (${selectedLanguage.englishName})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "পরিবর্তন",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                // 4. Real Android Permissions & Phone Access Status
                item(key = "permissions_section") {
                    SectionCard(
                        icon = Icons.Outlined.Security,
                        title = "ফোন অনুমতি ও নিরাপত্তা",
                        subtitle = "অ্যাপটি কেবল প্রয়োজনীয় ও নিরাপদ অনুমতিই ব্যবহার করে।",
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Mic,
                                contentDescription = null,
                                tint = if (hasMicPermission) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "মাইক্রোফোন (ভয়েস ইনপুট)",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (hasMicPermission) "অনুমোদিত — ভয়েস কমান্ড প্রস্তুত" else "অনুমতি প্রয়োজন",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasMicPermission) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                )
                            }
                            if (!hasMicPermission) {
                                TextButton(
                                    onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                    modifier = Modifier.testTag("request_mic_permission_button"),
                                ) {
                                    Text("অনুমতি দিন")
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = "অনুমোদিত",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        PermissionInfoRow(Icons.Outlined.PhotoLibrary, "গ্যালারি ছবি", "জিরো-পারমিশন Android Photo Picker")
                        PermissionInfoRow(Icons.Outlined.PhotoCamera, "ক্যামেরা ক্যাপচার", "ব্যবহারকারীর অনুমতিতে তাৎক্ষণিক ছবি তোলা")
                        PermissionInfoRow(Icons.Outlined.FolderOpen, "ফাইল ও ডকুমেন্ট", "নিরাপদ SAF ডকুমেন্ট পিকার")

                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                runCatching { context.startActivity(intent) }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_app_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("অ্যান্ড্রয়েড অ্যাপ অনুমতি সেটিংস খুলুন")
                        }
                    }
                }

                // 5. Firebase Diagnostics & Data Management
                item(key = "diagnostics_section") {
                    SectionCard(
                        icon = Icons.Outlined.Info,
                        title = "সিস্টেম ও Firebase অবস্থা",
                        subtitle = "AI সংযোগ স্বাস্থ্য, সংস্করণ ও সংরক্ষিত ডেটা পরিচালনা।",
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (firebaseHealth.isInitialized) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (firebaseHealth.isInitialized) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                } else {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                                },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (firebaseHealth.isInitialized) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.ErrorOutline
                                        },
                                        contentDescription = null,
                                        tint = if (firebaseHealth.isInitialized) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = if (firebaseHealth.isInitialized) "Firebase সংযুক্ত" else "Firebase কনফিগারেশন অনুপস্থিত",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (firebaseHealth.isInitialized) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = onRefreshFirebaseHealth,
                                        modifier = Modifier.testTag("refresh_firebase_health_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Refresh,
                                            contentDescription = "আবার পরীক্ষা করুন",
                                            tint = if (firebaseHealth.isInitialized) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.error
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = firebaseHealth.messageBn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (firebaseHealth.isInitialized) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    },
                                )
                                if (!firebaseHealth.projectId.isNullOrBlank()) {
                                    Text(
                                        text = "Project ID: ${firebaseHealth.projectId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (firebaseHealth.isInitialized) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                                        },
                                    )
                                }
                                if (!firebaseHealth.isInitialized) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Button(
                                        onClick = {
                                            firebaseConfigLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("import_google_services_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.FolderOpen,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("google-services.json ফাইল যুক্ত করুন")
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "অ্যাপ সংস্করণ: ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "সংরক্ষিত চ্যাট: ${sessionCount}টি",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        OutlinedButton(
                            onClick = { showClearDialog = true },
                            enabled = sessionCount > 0,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (sessionCount > 0) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clear_all_chats_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("সব চ্যাট ইতিহাস মুছুন")
                        }
                    }
                }

                // 6. Permanent Hidden Secret Key & Firebase Setup (at the very bottom of Settings)
                item(key = "secret_key_section") {
                    FirebaseKeySettingsCard(
                        firebaseHealth = firebaseHealth,
                        onPickJsonFile = {
                            firebaseConfigLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                        },
                        onSaveJsonText = { rawJson ->
                            onSaveFirebaseJsonText(rawJson) { _, message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            }
                        },
                        onSaveManualConfig = { projectId, appId, apiKey, senderId ->
                            onSaveManualFirebaseConfig(projectId, appId, apiKey, senderId) { _, message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            }
                        },
                        onClearSavedKey = {
                            onClearSavedFirebaseConfig { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            }
                        },
                    )
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("সব চ্যাট ইতিহাস মুছবেন?") },
            text = { Text("এই কাজটি করলে আপনার ডিভাইসে সংরক্ষিত সকল কথোপকথন স্থায়ীভাবে মুছে যাবে।") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearAllChats()
                        scope.launch {
                            snackbarHostState.showSnackbar("সব চ্যাট ইতিহাস মুছে ফেলা হয়েছে।")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("confirm_clear_all_chats"),
                ) {
                    Text("মুছে ফেলুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("বাতিল")
                }
            },
        )
    }
}

@Composable
private fun SectionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun QuickAgentTaskTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SwitchPreferenceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
private fun PermissionInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
    }
}
