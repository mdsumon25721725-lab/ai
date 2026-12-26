package com.example.data.model

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable

enum class AgentMode(val labelBn: String, val descriptionBn: String) {
    FAST("দ্রুত", "তাৎক্ষণিক ও ওয়েব-সমর্থিত উত্তর"),
    DEEP_SOLVE("গভীর বিশ্লেষণ", "পরিকল্পনা, স্ব-যাচাই ও পুনরায় চেষ্টা"),
    DESIGN("ডিজাইন", "অ্যাপ ও ওয়েবসাইট ডিজাইন তৈরি"),
}

@Immutable
data class LanguageOption(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val bcp47Tag: String,
)

object SupportedLanguages {
    val AUTO = LanguageOption("auto", "অটো", "Auto Detect", "bn-BD")

    val ALL: List<LanguageOption> = listOf(
        AUTO,
        LanguageOption("bn", "বাংলা", "Bengali", "bn-BD"),
        LanguageOption("en", "English", "English", "en-US"),
        LanguageOption("hi", "हिन्दी", "Hindi", "hi-IN"),
        LanguageOption("ar", "العربية", "Arabic", "ar-SA"),
        LanguageOption("ur", "اردو", "Urdu", "ur-PK"),
        LanguageOption("es", "Español", "Spanish", "es-ES"),
        LanguageOption("fr", "Français", "French", "fr-FR"),
        LanguageOption("de", "Deutsch", "German", "de-DE"),
        LanguageOption("pt", "Português", "Portuguese", "pt-BR"),
        LanguageOption("ru", "Русский", "Russian", "ru-RU"),
        LanguageOption("zh", "中文", "Chinese", "zh-CN"),
        LanguageOption("ja", "日本語", "Japanese", "ja-JP"),
        LanguageOption("ko", "한국어", "Korean", "ko-KR"),
        LanguageOption("tr", "Türkçe", "Turkish", "tr-TR"),
    )

    fun findByCode(code: String): LanguageOption =
        ALL.firstOrNull { it.code == code } ?: AUTO
}

enum class AttachmentKind {
    IMAGE,
    PDF,
    TEXT_FILE,
    AUDIO,
    BINARY_DOCUMENT,
}

@Immutable
data class PendingAttachment(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: AttachmentKind,
    val uri: Uri? = null,
    val bitmap: Bitmap? = null,
    val inlineBytes: ByteArray? = null,
    val extractedText: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PendingAttachment) return false
        return id == other.id && name == other.name && mimeType == other.mimeType && sizeBytes == other.sizeBytes
    }

    override fun hashCode(): Int = id.hashCode()
}

@Immutable
data class SavedAttachmentMeta(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: AttachmentKind,
    val uriString: String? = null,
)

@Immutable
data class WebSource(
    val title: String,
    val uri: String,
    val domain: String,
)

enum class DesignTarget(val labelBn: String) {
    APP("মোবাইল অ্যাপ"),
    WEBSITE("ওয়েবসাইট"),
}

@Immutable
data class GeneratedDesign(
    val title: String,
    val targetType: DesignTarget,
    val summary: String,
    val htmlCode: String,
    val paletteHex: List<String> = emptyList(),
)

enum class StepStatus {
    RUNNING,
    SUCCEEDED,
    RETRYING,
    FAILED,
}

enum class StepKind {
    PLAN,
    WEB_SEARCH,
    EXECUTE,
    VERIFY,
    RETRY,
    DESIGN,
    FINAL,
}

@Immutable
data class AgentStep(
    val id: String,
    val kind: StepKind,
    val title: String,
    val detail: String,
    val status: StepStatus,
    val attemptNumber: Int = 1,
    val confidenceScore: Int? = null,
)

@Immutable
data class AgentTrace(
    val mode: AgentMode,
    val attemptsUsed: Int = 1,
    val maxAttempts: Int = 3,
    val confidenceScore: Int? = null,
    val verified: Boolean = false,
    val isRunning: Boolean = false,
    val webEnabled: Boolean = true,
    val searchQueries: List<String> = emptyList(),
    val steps: List<AgentStep> = emptyList(),
    val planSummary: String? = null,
    val modelUsed: String? = null,
)

@Immutable
data class ChatMessage(
    val id: String,
    val sessionId: String,
    val role: MessageRole,
    val content: String,
    val timestampMs: Long,
    val attachments: List<SavedAttachmentMeta> = emptyList(),
    val trace: AgentTrace? = null,
    val webSources: List<WebSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val generatedDesign: GeneratedDesign? = null,
    val isStreaming: Boolean = false,
    val errorMessage: String? = null,
)

enum class MessageRole {
    USER,
    ASSISTANT,
}

@Immutable
data class ChatSession(
    val id: String,
    val title: String,
    val updatedAtMs: Long,
    val messageCount: Int = 0,
)

@Immutable
data class VoiceUiState(
    val isListening: Boolean = false,
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val speakingMessageId: String? = null,
    val isTtsReady: Boolean = false,
    val autoSpeakEnabled: Boolean = false,
    val voiceError: String? = null,
)

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.1f MB", mb)
}
