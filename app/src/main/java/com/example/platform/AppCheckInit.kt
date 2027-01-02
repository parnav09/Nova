package com.example.platform

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/** Result of attempting to obtain or initialize the default [FirebaseApp]. */
data class FirebaseInitResult(
    val app: FirebaseApp?,
    val reason: String? = null
)

@Volatile
var lastFirebaseInitReason: String? = null
    private set

private fun currentProcessNameSafe(context: Context): String {
    return try {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            android.app.Application.getProcessName()
        } else {
            val pid = android.os.Process.myPid()
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName ?: "unknown"
        }
    } catch (_: Exception) {
        "unknown"
    }
}

private fun readStringResAcrossPackages(
    context: Context,
    name: String,
    packages: List<String>
): String? {
    val res = context.resources
    for (pkg in packages) {
        if (pkg.isBlank()) continue
        val id = res.getIdentifier(name, "string", pkg)
        if (id != 0) {
            val value = runCatching { res.getString(id) }.getOrNull()?.trim()
            if (!value.isNullOrEmpty()) return value
        }
    }
    return null
}

private const val BUNDLED_FIREBASE_CONFIG_ASSET = "nova_firebase_config.json"

private fun buildFirebaseOptions(
    appId: String,
    apiKey: String,
    projectId: String? = null,
    senderId: String? = null,
    storageBucket: String? = null,
    databaseUrl: String? = null
): com.google.firebase.FirebaseOptions {
    val builder = com.google.firebase.FirebaseOptions.Builder()
        .setApplicationId(appId)
        .setApiKey(apiKey)
    if (!projectId.isNullOrBlank()) builder.setProjectId(projectId)
    if (!senderId.isNullOrBlank()) builder.setGcmSenderId(senderId)
    if (!storageBucket.isNullOrBlank()) builder.setStorageBucket(storageBucket)
    if (!databaseUrl.isNullOrBlank()) builder.setDatabaseUrl(databaseUrl)
    return builder.build()
}

private fun loadFirebaseOptionsFromAsset(
    context: Context,
    targetPackage: String
): Pair<com.google.firebase.FirebaseOptions?, String?> {
    return try {
        val raw = context.assets.open(BUNDLED_FIREBASE_CONFIG_ASSET)
            .bufferedReader()
            .use { it.readText() }
        val root = org.json.JSONObject(raw)
        val projectInfo = root.optJSONObject("project_info")
        val projectId = projectInfo?.optString("project_id", "")?.trim().orEmpty()
        val senderId = projectInfo?.optString("project_number", "")?.trim().orEmpty()
        val storageBucket = projectInfo?.optString("storage_bucket", "")?.trim().orEmpty()
        val databaseUrl = projectInfo?.optString("firebase_url", "")?.trim().orEmpty()

        val clients = root.optJSONArray("client")
            ?: return null to "Asset $BUNDLED_FIREBASE_CONFIG_ASSET missing client array"
        if (clients.length() == 0) {
            return null to "Asset $BUNDLED_FIREBASE_CONFIG_ASSET has empty client array"
        }
        var selected: org.json.JSONObject? = null
        for (i in 0 until clients.length()) {
            val c = clients.optJSONObject(i) ?: continue
            val pkg = c.optJSONObject("client_info")
                ?.optJSONObject("android_client_info")
                ?.optString("package_name", "")
                ?.trim()
            if (pkg == targetPackage || pkg == BuildConfig.APPLICATION_ID) {
                selected = c
                break
            }
        }
        if (selected == null) selected = clients.optJSONObject(0)
        val appId = selected?.optJSONObject("client_info")
            ?.optString("mobilesdk_app_id", "")
            ?.trim()
            .orEmpty()
        val apiKey = selected?.optJSONArray("api_key")
            ?.optJSONObject(0)
            ?.optString("current_key", "")
            ?.trim()
            .orEmpty()
        if (appId.isBlank() || apiKey.isBlank()) {
            return null to "Asset $BUNDLED_FIREBASE_CONFIG_ASSET missing mobilesdk_app_id or current_key"
        }
        val opts = buildFirebaseOptions(
            appId = appId,
            apiKey = apiKey,
            projectId = projectId,
            senderId = senderId,
            storageBucket = storageBucket,
            databaseUrl = databaseUrl
        )
        opts to null
    } catch (e: Exception) {
        null to "asset=$BUNDLED_FIREBASE_CONFIG_ASSET (${e::class.java.simpleName}: ${e.message})"
    }
}

/**
 * Safely returns an existing [FirebaseApp] or attempts to initialize the default app.
 * Falls back to:
 *  1. Direct resource lookup across candidate packages if [FirebaseApp.initializeApp] returns null.
 *  2. Bundled `assets/nova_firebase_config.json` (mirrored from `app/google-services.json`)
 *     when generated google-services string resources are absent from the running APK.
 * Always re-checks live state (never caches a stale false boolean) and records the exact cause.
 */
fun ensureFirebaseAppWithDiagnostics(context: Context): FirebaseInitResult {
    val appContext = context.applicationContext ?: context
    val candidatePackages = listOf(
        appContext.packageName,
        context.packageName,
        BuildConfig.APPLICATION_ID,
        "com.example"
    ).distinct()
    val proc = currentProcessNameSafe(appContext)

    return try {
        FirebaseApp.getApps(appContext).firstOrNull()?.let { existing ->
            lastFirebaseInitReason = null
            return FirebaseInitResult(existing, null)
        }

        // 1. Standard resource-based Firebase initialization.
        val standardApp = FirebaseApp.initializeApp(appContext)
        if (standardApp != null) {
            lastFirebaseInitReason = null
            Log.i(TAG, "FirebaseApp initialized via default resources (name=${standardApp.name}, proc=$proc).")
            return FirebaseInitResult(standardApp, null)
        }

        // 2. Fallback: read generated google-services string resources directly across candidate packages.
        val appId = readStringResAcrossPackages(appContext, "google_app_id", candidatePackages)
        val apiKey = readStringResAcrossPackages(appContext, "google_api_key", candidatePackages)
        val projectId = readStringResAcrossPackages(appContext, "project_id", candidatePackages)
        val senderId = readStringResAcrossPackages(appContext, "gcm_defaultSenderId", candidatePackages)
        val storageBucket = readStringResAcrossPackages(appContext, "google_storage_bucket", candidatePackages)
        val databaseUrl = readStringResAcrossPackages(appContext, "firebase_database_url", candidatePackages)

        if (!appId.isNullOrBlank() && !apiKey.isNullOrBlank()) {
            val opts = buildFirebaseOptions(
                appId = appId,
                apiKey = apiKey,
                projectId = projectId,
                senderId = senderId,
                storageBucket = storageBucket,
                databaseUrl = databaseUrl
            )
            val fallbackApp = FirebaseApp.initializeApp(appContext, opts)
            lastFirebaseInitReason = null
            Log.i(TAG, "FirebaseApp initialized via explicit resource FirebaseOptions fallback (pkg=${appContext.packageName}, proj=$projectId, proc=$proc).")
            return FirebaseInitResult(fallbackApp, null)
        }

        // 3. Final fallback: load bundled copy of app/google-services.json from assets/.
        val (assetOptions, assetError) = loadFirebaseOptionsFromAsset(appContext, appContext.packageName)
        if (assetOptions != null) {
            val assetApp = FirebaseApp.initializeApp(appContext, assetOptions)
            lastFirebaseInitReason = null
            Log.i(TAG, "FirebaseApp initialized via bundled asset fallback ($BUNDLED_FIREBASE_CONFIG_ASSET, pkg=${appContext.packageName}, proj=${assetOptions.projectId}, proc=$proc).")
            return FirebaseInitResult(assetApp, null)
        }

        val reason = buildString {
            append("Missing Firebase resources in running APK ")
            append("(google_app_id=${!appId.isNullOrBlank()}, ")
            append("google_api_key=${!apiKey.isNullOrBlank()}, ")
            append("project_id=${!projectId.isNullOrBlank()}, ")
            if (!assetError.isNullOrBlank()) append("$assetError, ")
            append("pkg=${appContext.packageName}, ")
            append("appId=${BuildConfig.APPLICATION_ID}, ")
            append("proc=$proc)")
        }
        lastFirebaseInitReason = reason
        Log.e(TAG, "FirebaseApp.initializeApp returned null: $reason")
        FirebaseInitResult(null, reason)
    } catch (e: Exception) {
        val reason = "${e::class.java.simpleName}: ${e.message ?: "unknown"} (pkg=${appContext.packageName}, proc=$proc)"
        lastFirebaseInitReason = reason
        Log.e(TAG, "FirebaseApp initialization threw Exception: $reason", e)
        FirebaseInitResult(null, reason)
    } catch (e: LinkageError) {
        val reason = "${e::class.java.simpleName}: ${e.message ?: "linkage failure"} (pkg=${appContext.packageName}, proc=$proc)"
        lastFirebaseInitReason = reason
        Log.e(TAG, "FirebaseApp initialization threw LinkageError: $reason", e)
        FirebaseInitResult(null, reason)
    }
}

/**
 * Safely returns an existing FirebaseApp or attempts to initialize the default app.
 * Returns null (never throws) when Firebase configuration is missing or mismatched.
 */
fun ensureFirebaseApp(context: Context): FirebaseApp? =
    ensureFirebaseAppWithDiagnostics(context).app

/** True when at least one FirebaseApp is initialized in this process. */
fun isFirebaseInitialized(context: Context): Boolean {
    return try {
        val appContext = context.applicationContext ?: context
        FirebaseApp.getApps(appContext).isNotEmpty()
    } catch (e: Exception) {
        Log.w(TAG, "Unable to query FirebaseApp state", e)
        false
    }
}

private const val DEBUG_LOG_TAG = "AppCheckDebug"

/**
 * Reads the persisted App Check debug secret for the active [FirebaseApp], if any.
 * Returns null in release builds so debug tokens are never exposed.
 */
fun getStoredAppCheckDebugToken(context: Context): String? {
    if (!BuildConfig.DEBUG) return null
    return try {
        val firebaseApp = ensureFirebaseApp(context) ?: return null
        val prefs = context.applicationContext.getSharedPreferences(
            "$DEBUG_STORE_PREFIX${firebaseApp.persistenceKey}",
            Context.MODE_PRIVATE
        )
        prefs.getString(DEBUG_SECRET_KEY, null)?.takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        Log.w(DEBUG_LOG_TAG, "Unable to read stored App Check debug token", e)
        null
    }
}

/**
 * Configures Firebase App Check before any UI or Firebase AI Logic operations.
 * Must be called in MainActivity.onCreate() with the launch Intent so debug tokens
 * delivered via Intent extras are persisted synchronously before attestation.
 * Never crashes launch if Firebase config is absent or mismatched.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val initResult = ensureFirebaseAppWithDiagnostics(context)
        val firebaseApp = initResult.app
        if (firebaseApp == null) {
            Log.w(TAG, "Skipping App Check setup; FirebaseApp unavailable: ${initResult.reason}")
            return
        }

        val appCheck = FirebaseAppCheck.getInstance(firebaseApp)
        if (BuildConfig.DEBUG) {
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX${firebaseApp.persistenceKey}",
                Context.MODE_PRIVATE
            )
            val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.takeIf { it.isNotBlank() }
            val existingToken = prefs.getString(DEBUG_SECRET_KEY, null)?.takeIf { it.isNotBlank() }
            val activeToken = when {
                intentToken != null -> {
                    // Synchronous commit() avoids racing DebugAppCheckProviderFactory startup.
                    prefs.edit().putString(DEBUG_SECRET_KEY, intentToken).commit()
                    Log.d(TAG, "App Check debug secret persisted from Intent extra.")
                    intentToken
                }
                existingToken != null -> existingToken
                else -> {
                    val generated = java.util.UUID.randomUUID().toString()
                    prefs.edit().putString(DEBUG_SECRET_KEY, generated).commit()
                    Log.d(TAG, "Generated and persisted local App Check debug secret.")
                    generated
                }
            }
            Log.d(DEBUG_LOG_TAG, "Firebase App Check debug token: $activeToken")

            val debugFactory = runCatching {
                val clazz = Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                clazz.getMethod("getInstance").invoke(null) as com.google.firebase.appcheck.AppCheckProviderFactory
            }.getOrNull()
            if (debugFactory != null) {
                appCheck.installAppCheckProviderFactory(debugFactory)
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            } else {
                Log.w(TAG, "DebugAppCheckProviderFactory unavailable on classpath.")
            }
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    appCheck.installAppCheckProviderFactory(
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
