package com.example.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class UserProfile(
    val displayName: String = "",
    val email: String = "",
    val bio: String = "",
    val youtubeHandle: String = "",
    val preferredLanguageCode: String = "auto",
    val defaultWebSearch: Boolean = true,
    val autoSpeakDefault: Boolean = false,
    val darkTheme: Boolean = true,
    val autoRetryEnabled: Boolean = true,
)

class ProfilePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "proggya_user_profile",
        Context.MODE_PRIVATE,
    )

    private val _profile = MutableStateFlow(loadProfile())
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    private fun loadProfile(): UserProfile = UserProfile(
        displayName = prefs.getString(KEY_NAME, "").orEmpty(),
        email = prefs.getString(KEY_EMAIL, "").orEmpty(),
        bio = prefs.getString(KEY_BIO, "").orEmpty(),
        youtubeHandle = prefs.getString(KEY_YOUTUBE, "").orEmpty(),
        preferredLanguageCode = prefs.getString(KEY_LANG, "auto") ?: "auto",
        defaultWebSearch = prefs.getBoolean(KEY_WEB, true),
        autoSpeakDefault = prefs.getBoolean(KEY_AUTO_SPEAK, false),
        darkTheme = prefs.getBoolean(KEY_DARK_THEME, true),
        autoRetryEnabled = prefs.getBoolean(KEY_AUTO_RETRY, true),
    )

    fun saveProfile(updated: UserProfile) {
        prefs.edit()
            .putString(KEY_NAME, updated.displayName.trim())
            .putString(KEY_EMAIL, updated.email.trim())
            .putString(KEY_BIO, updated.bio.trim())
            .putString(KEY_YOUTUBE, updated.youtubeHandle.trim())
            .putString(KEY_LANG, updated.preferredLanguageCode)
            .putBoolean(KEY_WEB, updated.defaultWebSearch)
            .putBoolean(KEY_AUTO_SPEAK, updated.autoSpeakDefault)
            .putBoolean(KEY_DARK_THEME, updated.darkTheme)
            .putBoolean(KEY_AUTO_RETRY, updated.autoRetryEnabled)
            .apply()
        _profile.value = updated.copy(
            displayName = updated.displayName.trim(),
            email = updated.email.trim(),
            bio = updated.bio.trim(),
            youtubeHandle = updated.youtubeHandle.trim(),
        )
    }

    fun updateDarkTheme(dark: Boolean) {
        saveProfile(_profile.value.copy(darkTheme = dark))
    }

    fun updateLanguage(code: String) {
        saveProfile(_profile.value.copy(preferredLanguageCode = code))
    }

    fun updateWebSearch(enabled: Boolean) {
        saveProfile(_profile.value.copy(defaultWebSearch = enabled))
    }

    fun updateAutoSpeak(enabled: Boolean) {
        saveProfile(_profile.value.copy(autoSpeakDefault = enabled))
    }

    private companion object {
        const val KEY_NAME = "display_name"
        const val KEY_EMAIL = "email"
        const val KEY_BIO = "bio"
        const val KEY_YOUTUBE = "youtube_handle"
        const val KEY_LANG = "preferred_language"
        const val KEY_WEB = "default_web_search"
        const val KEY_AUTO_SPEAK = "auto_speak_default"
        const val KEY_DARK_THEME = "dark_theme"
        const val KEY_AUTO_RETRY = "auto_retry_enabled"
    }
}
