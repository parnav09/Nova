package com.example.data.remote

import android.content.Context
import com.example.BuildConfig
import com.example.domain.TmdbEndpoints

/**
 * BYOK-ready API configuration abstraction.
 * Network clients read credentials, endpoints, and Gemini model IDs exclusively through this
 * interface so custom user keys and model defaults can be swapped cleanly in one place.
 */
interface ApiConfigProvider {
    val tmdbApiKey: String
    val tmdbBaseUrl: String
    val tmdbImageBaseUrl: String
    val aniListGraphQlUrl: String
    val aniListProxyUrl: String?
    val isUsingProxy: Boolean
    val workerOrigin: String?

    /** Resolved Gemini API key: 1) private BYOK override, 2) BuildConfig.GEMINI_API_KEY. */
    val geminiApiKey: String
    val hasGeminiApiKey: Boolean
        get() = geminiApiKey.isNotBlank()
    val geminiBaseUrl: String
    val geminiPrimaryModel: String
    val geminiFallbackModel: String
}

/**
 * Private SharedPreferences store for the user's optional BYOK Gemini API key override.
 * Never exported to JSON backups, never printed to Logcat, and never wiped on transient errors.
 */
object GeminiByokKeyStore {
    private const val PREFS_NAME = "nova_private_api_keys"
    private const val KEY_GEMINI_BYOK = "gemini_api_key_byok"
    private const val KEY_GEMINI_PRIMARY_MODEL = "gemini_primary_model_override"
    private const val KEY_GEMINI_FALLBACK_MODEL = "gemini_fallback_model_override"

    @Volatile
    private var cachedCustomKey: String = ""

    @Volatile
    private var cachedPrimaryModelOverride: String = ""

    @Volatile
    private var cachedFallbackModelOverride: String = ""

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        cachedCustomKey = prefs.getString(KEY_GEMINI_BYOK, null)?.trim().orEmpty()
        cachedPrimaryModelOverride = prefs.getString(KEY_GEMINI_PRIMARY_MODEL, null)?.trim().orEmpty()
        cachedFallbackModelOverride = prefs.getString(KEY_GEMINI_FALLBACK_MODEL, null)?.trim().orEmpty()
    }

    fun getCustomKey(context: Context? = null): String {
        if (context != null && cachedCustomKey.isEmpty()) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            cachedCustomKey = prefs.getString(KEY_GEMINI_BYOK, null)?.trim().orEmpty()
        }
        return cachedCustomKey
    }

    fun saveCustomKey(context: Context, rawKey: String) {
        val cleaned = rawKey.trim()
        cachedCustomKey = cleaned
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            if (cleaned.isEmpty()) remove(KEY_GEMINI_BYOK) else putString(KEY_GEMINI_BYOK, cleaned)
        }.apply()
    }

    fun clearCustomKey(context: Context) {
        cachedCustomKey = ""
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_GEMINI_BYOK).apply()
    }

    fun getPrimaryModelOverride(context: Context? = null): String {
        if (context != null && cachedPrimaryModelOverride.isEmpty()) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            cachedPrimaryModelOverride = prefs.getString(KEY_GEMINI_PRIMARY_MODEL, null)?.trim().orEmpty()
        }
        return cachedPrimaryModelOverride
    }

    fun getFallbackModelOverride(context: Context? = null): String {
        if (context != null && cachedFallbackModelOverride.isEmpty()) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            cachedFallbackModelOverride = prefs.getString(KEY_GEMINI_FALLBACK_MODEL, null)?.trim().orEmpty()
        }
        return cachedFallbackModelOverride
    }

    fun saveModelOverrides(context: Context, primaryModel: String, fallbackModel: String) {
        val cleanPrimary = primaryModel.trim().removePrefix("models/")
        val cleanFallback = fallbackModel.trim().removePrefix("models/")
        cachedPrimaryModelOverride = cleanPrimary
        cachedFallbackModelOverride = cleanFallback
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            if (cleanPrimary.isEmpty()) remove(KEY_GEMINI_PRIMARY_MODEL)
            else putString(KEY_GEMINI_PRIMARY_MODEL, cleanPrimary)
            if (cleanFallback.isEmpty()) remove(KEY_GEMINI_FALLBACK_MODEL)
            else putString(KEY_GEMINI_FALLBACK_MODEL, cleanFallback)
        }.apply()
    }

    fun hasCustomKey(context: Context? = null): Boolean = getCustomKey(context).isNotBlank()

    fun hasBuildConfigKey(): Boolean = runCatching { BuildConfig.GEMINI_API_KEY.trim().isNotEmpty() }.getOrDefault(false)

    fun maskForUi(key: String): String {
        val clean = key.trim()
        if (clean.isEmpty()) return ""
        return if (clean.length <= 8) "••••" else "••••${clean.takeLast(4)}"
    }
}

/**
 * Default implementation backed by BuildConfig / environment secrets + optional BYOK override.
 */
class BuildConfigApiConfigProvider : ApiConfigProvider {
    override val tmdbApiKey: String
        get() = runCatching { BuildConfig.TMDB_API_KEY }.getOrDefault("")

    override val tmdbBaseUrl: String
        get() = TmdbEndpoints.apiBaseUrl

    override val tmdbImageBaseUrl: String
        get() = TmdbEndpoints.imageBaseUrl

    override val aniListGraphQlUrl: String
        get() = DEFAULT_ANILIST_GRAPHQL_URL

    override val aniListProxyUrl: String?
        get() = TmdbEndpoints.aniListProxyUrl

    override val isUsingProxy: Boolean
        get() = TmdbEndpoints.isUsingProxy

    override val workerOrigin: String?
        get() = TmdbEndpoints.workerOrigin

    override val geminiApiKey: String
        get() {
            val custom = GeminiByokKeyStore.getCustomKey()
            if (custom.isNotBlank()) return custom
            return runCatching { BuildConfig.GEMINI_API_KEY.trim() }.getOrDefault("")
        }

    override val geminiBaseUrl: String
        get() = DEFAULT_GEMINI_BASE_URL

    override val geminiPrimaryModel: String
        get() = GeminiByokKeyStore.getPrimaryModelOverride().ifBlank { DEFAULT_GEMINI_PRIMARY_MODEL }

    override val geminiFallbackModel: String
        get() = GeminiByokKeyStore.getFallbackModelOverride().ifBlank { DEFAULT_GEMINI_FALLBACK_MODEL }

    companion object {
        const val DEFAULT_ANILIST_GRAPHQL_URL = "https://graphql.anilist.co"
        const val DEFAULT_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        const val DEFAULT_GEMINI_PRIMARY_MODEL = "gemini-3.6-flash"
        const val DEFAULT_GEMINI_FALLBACK_MODEL = "gemini-3.5-flash-lite"
    }
}

/**
 * Process-wide registry allowing future BYOK settings or tests to swap the active [ApiConfigProvider]
 * atomically with zero changes to network client call sites.
 */
object ApiConfigRegistry {
    @Volatile
    private var provider: ApiConfigProvider = BuildConfigApiConfigProvider()

    val current: ApiConfigProvider
        get() = provider

    fun install(newProvider: ApiConfigProvider) {
        provider = newProvider
    }

    fun resetToDefault() {
        provider = BuildConfigApiConfigProvider()
    }
}
