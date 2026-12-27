package com.example.ai

import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "proggya_firebase_config_key"
private const val GCM_TAG_BITS = 128
private const val GCM_IV_BYTES = 12

private const val LEGACY_CONFIG_PREFS = "proggya_firebase_config"
private const val SECURE_CONFIG_PREFS = "proggya_firebase_secure_config"
private const val KEY_ENCRYPTED_PAYLOAD = "encrypted_payload"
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

private fun getOrCreateSecretKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null)
    if (existing is SecretKey) return existing

    val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    keyGen.init(spec)
    return keyGen.generateKey()
}

private fun encryptString(plain: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
    val iv = cipher.iv
    val cipherBytes = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
    val combined = ByteArray(iv.size + cipherBytes.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
}

private fun decryptString(encoded: String): String {
    val combined = Base64.decode(encoded, Base64.NO_WRAP)
    require(combined.size > GCM_IV_BYTES) { "Invalid encrypted payload." }
    val iv = combined.copyOfRange(0, GCM_IV_BYTES)
    val cipherBytes = combined.copyOfRange(GCM_IV_BYTES, combined.size)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
    return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
}

private fun buildOptions(
    projectId: String,
    appId: String,
    apiKey: String,
    senderId: String?,
    storageBucket: String?,
): FirebaseOptions = FirebaseOptions.Builder()
    .setProjectId(projectId)
    .setApplicationId(appId)
    .setApiKey(apiKey)
    .apply {
        if (!senderId.isNullOrBlank()) setGcmSenderId(senderId)
        if (!storageBucket.isNullOrBlank()) setStorageBucket(storageBucket)
    }
    .build()

private fun persistEncryptedOptions(
    context: Context,
    projectId: String,
    appId: String,
    apiKey: String,
    senderId: String?,
    storageBucket: String?,
) {
    val payload = JSONObject().apply {
        put(KEY_PROJECT_ID, projectId)
        put(KEY_APP_ID, appId)
        put(KEY_API_KEY, apiKey)
        if (!senderId.isNullOrBlank()) put(KEY_SENDER_ID, senderId)
        if (!storageBucket.isNullOrBlank()) put(KEY_STORAGE_BUCKET, storageBucket)
    }.toString()

    val encrypted = encryptString(payload)
    context.getSharedPreferences(SECURE_CONFIG_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_ENCRYPTED_PAYLOAD, encrypted)
        .commit()

    // Clear any legacy plaintext prefs once encrypted copy is committed
    context.getSharedPreferences(LEGACY_CONFIG_PREFS, Context.MODE_PRIVATE)
        .edit()
        .clear()
        .commit()
}

private fun loadSavedFirebaseOptions(context: Context): FirebaseOptions? {
    // 1. Prefer Android Keystore AES-GCM encrypted payload
    val securePrefs = context.getSharedPreferences(SECURE_CONFIG_PREFS, Context.MODE_PRIVATE)
    val encrypted = securePrefs.getString(KEY_ENCRYPTED_PAYLOAD, null)
    if (!encrypted.isNullOrBlank()) {
        val options = runCatching {
            val json = JSONObject(decryptString(encrypted))
            val projectId = json.optString(KEY_PROJECT_ID).trim()
            val appId = json.optString(KEY_APP_ID).trim()
            val apiKey = json.optString(KEY_API_KEY).trim()
            if (projectId.isBlank() || appId.isBlank() || apiKey.isBlank()) return@runCatching null
            buildOptions(
                projectId = projectId,
                appId = appId,
                apiKey = apiKey,
                senderId = json.optString(KEY_SENDER_ID).trim().ifBlank { null },
                storageBucket = json.optString(KEY_STORAGE_BUCKET).trim().ifBlank { null },
            )
        }.onFailure {
            Log.e(TAG, "Failed to decrypt saved Firebase config.")
        }.getOrNull()
        if (options != null) return options
    }

    // 2. Migrate any legacy plaintext entry into encrypted storage
    val legacyPrefs = context.getSharedPreferences(LEGACY_CONFIG_PREFS, Context.MODE_PRIVATE)
    val projectId = legacyPrefs.getString(KEY_PROJECT_ID, null)?.takeIf { it.isNotBlank() } ?: return null
    val appId = legacyPrefs.getString(KEY_APP_ID, null)?.takeIf { it.isNotBlank() } ?: return null
    val apiKey = legacyPrefs.getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() } ?: return null
    val senderId = legacyPrefs.getString(KEY_SENDER_ID, null)?.takeIf { it.isNotBlank() }
    val storageBucket = legacyPrefs.getString(KEY_STORAGE_BUCKET, null)?.takeIf { it.isNotBlank() }

    runCatching {
        persistEncryptedOptions(context, projectId, appId, apiKey, senderId, storageBucket)
    }
    return buildOptions(projectId, appId, apiKey, senderId, storageBucket)
}

fun clearImportedFirebaseConfig(context: Context): FirebaseHealthStatus {
    context.getSharedPreferences(SECURE_CONFIG_PREFS, Context.MODE_PRIVATE)
        .edit()
        .clear()
        .commit()
    context.getSharedPreferences(LEGACY_CONFIG_PREFS, Context.MODE_PRIVATE)
        .edit()
        .clear()
        .commit()
    return checkFirebaseHealth(context)
}

fun saveManualFirebaseConfig(
    context: Context,
    projectId: String,
    appId: String,
    apiKey: String,
    senderId: String = "",
    storageBucket: String = "",
): Result<FirebaseHealthStatus> = runCatching {
    val cleanProject = projectId.trim()
    val cleanAppId = appId.trim()
    val cleanApiKey = apiKey.trim()
    val cleanSender = senderId.trim()
    val cleanBucket = storageBucket.trim()

    if (cleanProject.isBlank() || cleanAppId.isBlank() || cleanApiKey.isBlank()) {
        throw IllegalArgumentException("Project ID, App ID এবং API Key — তিনটি তথ্যই প্রয়োজন।")
    }
    if (!cleanAppId.contains(":android:")) {
        throw IllegalArgumentException("সঠিক Android App ID (mobilesdk_app_id) দিন।")
    }

    persistEncryptedOptions(context, cleanProject, cleanAppId, cleanApiKey, cleanSender, cleanBucket)
    configureAppCheck(context, null)
    val health = checkFirebaseHealth(context)
    if (!health.isInitialized) {
        throw IllegalStateException(health.messageBn)
    }
    health
}

fun importGoogleServicesJson(context: Context, rawJson: String): Result<FirebaseHealthStatus> =
    runCatching {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) {
            throw IllegalArgumentException("এখানে পুরো google-services.json লেখাটি পেস্ট করুন (অথবা নিচের ম্যানুয়াল ঘরগুলোতে Project ID, App ID ও API Key দিন)।")
        }
        val root = JSONObject(trimmed)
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

        persistEncryptedOptions(context, projectId, appId, apiKey, senderId, storageBucket)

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
        effectiveOptions == null -> "এই APK-তে Firebase কনফিগারেশন (google-services.json) যুক্ত হয়নি। সেটিংসের একদম নিচে \"গোপন কী ও কনফিগারেশন\" অংশ থেকে স্থায়ীভাবে সেটআপ করুন।"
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
        // Ensure FirebaseApp is initialized from bundled resources or encrypted saved config
        if (FirebaseApp.getApps(context).isEmpty()) {
            val initialized = FirebaseApp.initializeApp(context) ?: run {
                val savedOptions = loadSavedFirebaseOptions(context)
                if (savedOptions != null) {
                    Log.i(TAG, "Initializing FirebaseApp from encrypted saved config.")
                    FirebaseApp.initializeApp(context, savedOptions)
                } else {
                    null
                }
            }
            if (initialized == null) {
                Log.e(
                    TAG,
                    "FirebaseApp.initializeApp returned null. Verify google-services.json is bundled or saved in Settings.",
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
