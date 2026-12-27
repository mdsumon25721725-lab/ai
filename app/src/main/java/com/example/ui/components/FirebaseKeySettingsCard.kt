package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.FirebaseHealthStatus

@Composable
fun FirebaseKeySettingsCard(
    firebaseHealth: FirebaseHealthStatus,
    onPickJsonFile: () -> Unit,
    onSaveJsonText: (String) -> Unit,
    onSaveManualConfig: (
        projectId: String,
        appId: String,
        apiKey: String,
        senderId: String,
    ) -> Unit,
    onClearSavedKey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var jsonInput by remember { mutableStateOf("") }
    var showJsonPlain by remember { mutableStateOf(false) }

    var showManualFields by remember { mutableStateOf(false) }
    var projectIdInput by remember { mutableStateOf("") }
    var appIdInput by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var senderIdInput by remember { mutableStateOf("") }
    var showApiKeyPlain by remember { mutableStateOf(false) }

    var showClearConfirm by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth(),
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
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "গোপন কী ও Firebase সেটআপ",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "এখানে সেট করা কী স্ক্রিনে লুকানো ও ফোনের এনক্রিপ্টেড স্টোরেজে স্থায়ীভাবে সংরক্ষিত থাকবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Live encrypted status badge
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = when {
                    firebaseHealth.hasImportedConfig || firebaseHealth.isInitialized ->
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    else ->
                        MaterialTheme.colorScheme.surfaceContainerHigh
                },
                border = BorderStroke(
                    1.dp,
                    if (firebaseHealth.hasImportedConfig || firebaseHealth.isInitialized) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (firebaseHealth.isInitialized) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Outlined.Lock
                        },
                        contentDescription = null,
                        tint = if (firebaseHealth.isInitialized) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                firebaseHealth.hasImportedConfig -> "কী স্থায়ীভাবে সংরক্ষিত ও লুকানো আছে (এনক্রিপ্টেড)"
                                firebaseHealth.hasGoogleServicesRes -> "APK-তেই বিল্ট-ইন Firebase কনফিগ যুক্ত আছে"
                                else -> "কোনো গোপন কী এখনো সেটআপ করা হয়নি"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (firebaseHealth.hasImportedConfig && !firebaseHealth.projectId.isNullOrBlank()) {
                            Text(
                                text = "Project: ${firebaseHealth.projectId} • Key: ••••••••",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Option 1: Pick google-services.json file directly
            OutlinedButton(
                onClick = onPickJsonFile,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pick_firebase_json_bottom_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("google-services.json ফাইল সিলেক্ট করুন")
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Option 2: Paste masked google-services.json text
            OutlinedTextField(
                value = jsonInput,
                onValueChange = { jsonInput = it },
                label = { Text("google-services.json লেখা পেস্ট করুন") },
                placeholder = { Text("{\"project_info\": ...}") },
                visualTransformation = if (showJsonPlain) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(
                        onClick = { showJsonPlain = !showJsonPlain },
                        modifier = Modifier.testTag("toggle_json_visibility_button"),
                    ) {
                        Icon(
                            imageVector = if (showJsonPlain) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = if (showJsonPlain) "লুকান" else "দেখুন",
                        )
                    }
                },
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("firebase_json_secret_input"),
            )

            Button(
                onClick = {
                    val value = jsonInput
                    jsonInput = ""
                    showJsonPlain = false
                    onSaveJsonText(value)
                },
                enabled = jsonInput.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_firebase_json_text_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Save,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("স্থায়ীভাবে সংরক্ষণ করুন")
            }

            // Option 3: Expandable masked manual fields
            TextButton(
                onClick = { showManualFields = !showManualFields },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("toggle_manual_firebase_fields_button"),
            ) {
                Text(
                    text = if (showManualFields) "ম্যানুয়াল কী ঘর লুকান" else "আলাদাভাবে Project ID / App ID / API Key দিন",
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (showManualFields) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                )
            }

            AnimatedVisibility(visible = showManualFields) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedTextField(
                        value = projectIdInput,
                        onValueChange = { projectIdInput = it },
                        label = { Text("Project ID") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_project_id_input"),
                    )
                    OutlinedTextField(
                        value = appIdInput,
                        onValueChange = { appIdInput = it },
                        label = { Text("App ID (mobilesdk_app_id)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_app_id_input"),
                    )
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("API Key (গোপন)") },
                        singleLine = true,
                        visualTransformation = if (showApiKeyPlain) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showApiKeyPlain = !showApiKeyPlain },
                                modifier = Modifier.testTag("toggle_api_key_visibility_button"),
                            ) {
                                Icon(
                                    imageVector = if (showApiKeyPlain) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = if (showApiKeyPlain) "লুকান" else "দেখুন",
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_api_key_input"),
                    )
                    OutlinedTextField(
                        value = senderIdInput,
                        onValueChange = { senderIdInput = it },
                        label = { Text("Sender ID / Project Number (ঐচ্ছিক)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_sender_id_input"),
                    )
                    Button(
                        onClick = {
                            val p = projectIdInput
                            val a = appIdInput
                            val k = apiKeyInput
                            val s = senderIdInput
                            projectIdInput = ""
                            appIdInput = ""
                            apiKeyInput = ""
                            senderIdInput = ""
                            showApiKeyPlain = false
                            onSaveManualConfig(p, a, k, s)
                        },
                        enabled = projectIdInput.isNotBlank() && appIdInput.isNotBlank() && apiKeyInput.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_manual_firebase_config_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("গোপন কী স্থায়ীভাবে সেভ করুন")
                    }
                }
            }

            if (firebaseHealth.hasImportedConfig) {
                Spacer(modifier = Modifier.height(2.dp))
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("clear_saved_firebase_key_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("সংরক্ষিত কী মুছে ফেলুন")
                }
            }

            Text(
                text = "নিরাপত্তা নোট: এই কী GitHub বা কোডে সেভ হয় না—শুধু আপনার ফোনের এনক্রিপ্টেড প্রাইভেট স্টোরেজে থাকে এবং অ্যাপ আপডেট করলেও মুছে যাবে না (ডেটা ক্লিয়ার বা আনইনস্টল করলে আবার দিতে হবে)।",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("সংরক্ষিত গোপন কী মুছবেন?") },
            text = { Text("এটি মুছে ফেললে বিল্ট-ইন google-services.json না থাকা অবস্থায় AI কাজ করা বন্ধ হবে।") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearSavedKey()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.testTag("confirm_clear_firebase_key"),
                ) {
                    Text("মুছে ফেলুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("বাতিল")
                }
            },
        )
    }
}
