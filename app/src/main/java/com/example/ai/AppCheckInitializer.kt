package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import org.json.JSONObject

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private const val FIREBASE_CONFIG_PREFS = "proggya_firebase_config"
private const val KEY_PROJECT_ID = "project_id"
private const val KEY_APP_ID = "application_id"
private const val KEY_API_KEY = "api_key"
private const val KEY_SENDER_ID = "gcm_sender_id"
private const val KEY_STORAGE_BUCKET = "storage_bucket"

data class FirebaseHealthStatus(
    val isInitialized: Boolean,
    val projectId: String?,
    val appId: String?,
    val hasGoogleServicesRes: Boolean,
    val hasImportedConfig: Boolean = false,
    val messageBn: String,
)

private fun loadSavedFirebaseOptions(context: Context): FirebaseOptions? {
    val prefs = context.getSharedPreferences(FIREBASE_CONFIG_PREFS, Context.MODE_PRIVATE)
    val projectId = prefs.getString(KEY_PROJECT_ID, null)?.takeIf { it.isNotBlank() } ?: return null
    val appId = prefs.getString(KEY_APP_ID, null)?.takeIf { it.isNotBlank() } ?: return null
    val apiKey = prefs.getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() } ?: return null
    val senderId = prefs.getString(KEY_SENDER_ID, null)?.takeIf { it.isNotBlank() }
    val storageBucket = prefs.getString(KEY_STORAGE_BUCKET, null)?.takeIf { it.isNotBlank() }

    return FirebaseOptions.Builder()
        .setProjectId(projectId)
        .setApplicationId(appId)
        .setApiKey(apiKey)
        .apply {
            if (senderId != null) setGcmSenderId(senderId)
            if (storageBucket != null) setStorageBucket(storageBucket)
        }
        .build()
}

fun importGoogleServicesJson(context: Context, rawJson: String): Result<FirebaseHealthStatus> =
    runCatching {
        val root = JSONObject(rawJson.trim())
        val projectInfo = root.getJSONObject("project_info")
        val projectId = projectInfo.optString("project_id").trim()
        val senderId = projectInfo.optString("project_number").trim()
        val storageBucket = projectInfo.optString("storage_bucket").trim()
        val clients = root.optJSONArray("client")
            ?: throw IllegalArgumentException("ফাইলটিতে client তথ্য পাওয়া যায়নি।")

        var matchedClient: JSONObject? = null
        for (i in 0 until clients.length()) {
            val client = clients.optJSONObject(i) ?: continue
            val pkg = client.optJSONObject("client_info")
                ?.optJSONObject("android_client_info")
                ?.optString("package_name")
                ?.trim()
            if (pkg == context.packageName) {
                matchedClient = client
                break
            }
        }
        val selectedClient = matchedClient
            ?: throw IllegalArgumentException("এই ফাইলটি ${context.packageName} প্যাকেজের জন্য নয়।")

        val appId = selectedClient.getJSONObject("client_info")
            .optString("mobilesdk_app_id")
            .trim()
        val apiKey = selectedClient.optJSONArray("api_key")
            ?.optJSONObject(0)
            ?.optString("current_key")
            ?.trim()
            .orEmpty()

        if (projectId.isBlank() || appId.isBlank() || apiKey.isBlank()) {
            throw IllegalArgumentException("google-services.json ফাইলটি অসম্পূর্ণ।")
        }

        context.getSharedPreferences(FIREBASE_CONFIG_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROJECT_ID, projectId)
            .putString(KEY_APP_ID, appId)
            .putString(KEY_API_KEY, apiKey)
            .putString(KEY_SENDER_ID, senderId)
            .putString(KEY_STORAGE_BUCKET, storageBucket)
            .commit()

        configureAppCheck(context, null)
        val health = checkFirebaseHealth(context)
        if (!health.isInitialized) {
            throw IllegalStateException(health.messageBn)
        }
        health
    }

fun checkFirebaseHealth(context: Context): FirebaseHealthStatus {
    val resOptions = runCatching { FirebaseOptions.fromResource(context) }.getOrNull()
    val savedOptions = loadSavedFirebaseOptions(context)
    val effectiveOptions = resOptions ?: savedOptions
    val hasRes = resOptions != null
    val hasImported = savedOptions != null
    val initialized = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    val messageBn = when {
        initialized -> "Firebase AI Logic সংযুক্ত ও প্রস্তুত।"
        effectiveOptions == null -> "এই APK-তে Firebase কনফিগারেশন (google-services.json) যুক্ত হয়নি। AI Studio থেকে সরাসরি APK ডাউনলোড করুন, GitHub Secrets-এ GOOGLE_SERVICES_JSON যোগ করে পুনরায় বিল্ড করুন, অথবা সেটিংস থেকে google-services.json ফাইলটি যুক্ত করুন।"
        else -> "Firebase শুরু করা যায়নি। অ্যাপটি বন্ধ করে আবার চালু করুন।"
    }
    return FirebaseHealthStatus(
        isInitialized = initialized,
        projectId = effectiveOptions?.projectId,
        appId = effectiveOptions?.applicationId,
        hasGoogleServicesRes = hasRes,
        hasImportedConfig = hasImported,
        messageBn = messageBn,
    )
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        // Ensure FirebaseApp is initialized from bundled resources or imported google-services.json
        if (FirebaseApp.getApps(context).isEmpty()) {
            val initialized = FirebaseApp.initializeApp(context) ?: run {
                val savedOptions = loadSavedFirebaseOptions(context)
                if (savedOptions != null) {
                    Log.i(TAG, "Initializing FirebaseApp from user-imported google-services.json config.")
                    FirebaseApp.initializeApp(context, savedOptions)
                } else {
                    null
                }
            }
            if (initialized == null) {
                Log.e(
                    TAG,
                    "FirebaseApp.initializeApp returned null. Verify app/google-services.json is bundled or imported.",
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
