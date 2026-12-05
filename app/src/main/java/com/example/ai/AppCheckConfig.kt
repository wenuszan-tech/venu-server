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

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Ensures the default [FirebaseApp] is initialized, falling back to explicit resource lookup
 * for the strings generated from `app/google-services.json` if `FirebaseApp.initializeApp(ctx)`
 * returns null. Returns null if `google-services.json` resources were absent at build time.
 */
fun ensureFirebaseInitialized(context: Context): FirebaseApp? {
    val appContext = context.applicationContext ?: context
    FirebaseApp.getApps(appContext).firstOrNull()?.let { return it }

    // 1. Standard resource-based initialization
    FirebaseApp.initializeApp(appContext)?.let { return it }

    // 2. Fallback: look up generated google-services string resources directly by package name
    val applicationId = readStringResource(appContext, "google_app_id")
    val apiKey = readStringResource(appContext, "google_api_key")
    if (applicationId.isNullOrBlank() || apiKey.isNullOrBlank()) {
        Log.e(
            TAG,
            "Firebase resources (google_app_id / google_api_key) missing in package ${appContext.packageName}. " +
                "Ensure app/google-services.json is present when building the APK."
        )
        return null
    }

    val builder = FirebaseOptions.Builder()
        .setApplicationId(applicationId)
        .setApiKey(apiKey)

    readStringResource(appContext, "project_id")?.takeIf { it.isNotBlank() }?.let {
        builder.setProjectId(it)
    }
    readStringResource(appContext, "gcm_defaultSenderId")?.takeIf { it.isNotBlank() }?.let {
        builder.setGcmSenderId(it)
    }
    readStringResource(appContext, "google_storage_bucket")?.takeIf { it.isNotBlank() }?.let {
        builder.setStorageBucket(it)
    }

    return runCatching {
        FirebaseApp.initializeApp(appContext, builder.build())
    }.onFailure { e ->
        Log.e(TAG, "Explicit FirebaseApp.initializeApp(context, options) failed", e)
    }.getOrNull()
}

private fun readStringResource(context: Context, name: String): String? {
    val packages = listOf(context.packageName, "com.example").distinct()
    for (pkg in packages) {
        val resId = context.resources.getIdentifier(name, "string", pkg)
        if (resId != 0) {
            return runCatching { context.getString(resId) }.getOrNull()
        }
    }
    return null
}

/**
 * Configures Firebase App Check before Compose UI, ViewModels, or Firebase AI calls run.
 * Must be invoked from MainActivity.onCreate() with the launch Intent so debug tokens are
 * persisted synchronously via commit() before DebugAppCheckProviderFactory initializes.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        // 1. Ensure FirebaseApp is initialized
        val firebaseApp = ensureFirebaseInitialized(context)
        if (firebaseApp == null) {
            Log.e(TAG, "Skipping App Check setup because default FirebaseApp could not be initialized.")
            return
        }

        if (BuildConfig.DEBUG) {
            // 2. Debug: Read debug token from Intent extra
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = firebaseApp.persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // CRITICAL: MUST use commit() so the secret is persisted synchronously
                // before DebugAppCheckProviderFactory initializes.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            // 3. Release: Safely look up recaptcha_site_key resource
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance(firebaseApp).installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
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
