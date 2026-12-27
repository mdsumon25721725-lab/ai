package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

data class FirebaseHealthStatus(
    val isInitialized: Boolean,
    val projectId: String?,
    val appId: String?,
    val hasGoogleServicesRes: Boolean,
    val messageBn: String,
)

fun checkFirebaseHealth(context: Context): FirebaseHealthStatus {
    val appIdRes = context.resources.getIdentifier("google_app_id", "string", context.packageName)
    val apiKeyRes = context.resources.getIdentifier("google_api_key", "string", context.packageName)
    val projectIdRes = context.resources.getIdentifier("project_id", "string", context.packageName)
    val hasRes = appIdRes != 0 && apiKeyRes != 0 && projectIdRes != 0
    val projectId = if (projectIdRes != 0) runCatching { context.getString(projectIdRes) }.getOrNull() else null
    val appId = if (appIdRes != 0) runCatching { context.getString(appIdRes) }.getOrNull() else null
    val initialized = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    val messageBn = when {
        initialized -> "Firebase AI Logic সংযুক্ত ও প্রস্তুত।"
        !hasRes -> "এই APK-তে Firebase কনফিগারেশন (google-services.json) যুক্ত হয়নি। AI Studio থেকে সরাসরি APK ডাউনলোড করুন অথবা GitHub Secrets-এ GOOGLE_SERVICES_JSON যোগ করে পুনরায় বিল্ড করুন।"
        else -> "Firebase শুরু করা যায়নি। অ্যাপটি বন্ধ করে আবার চালু করুন।"
    }
    return FirebaseHealthStatus(
        isInitialized = initialized,
        projectId = projectId,
        appId = appId,
        hasGoogleServicesRes = hasRes,
        messageBn = messageBn,
    )
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        // Ensure FirebaseApp is initialized before App Check or Firebase.ai calls
        if (FirebaseApp.getApps(context).isEmpty()) {
            val initialized = FirebaseApp.initializeApp(context)
            if (initialized == null) {
                Log.e(
                    TAG,
                    "FirebaseApp.initializeApp returned null. Verify app/google-services.json is bundled in this build.",
                )
                return
            }
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE,
                )
                // Synchronous commit ensures the secret is written before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName,
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
