package com.example.ai

import com.example.data.remote.ApiConfigProvider
import com.example.data.remote.ApiConfigRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Structured error thrown by [GeminiRestClient] with exact failure classification
 * so [RecapQueueCoordinator] applies accurate circuit breakers & backoff without leaking secrets.
 */
class GeminiApiException(
    val kind: RecapFailureKind,
    val httpCode: Int = 0,
    val retryAfterMs: Long? = null,
    val errorCode: String = kind.name,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

data class GeminiUsageStats(
    val promptTokens: Int = -1,
    val thoughtsTokens: Int = -1,
    val outputTokens: Int = -1
)

data class GeminiGenerationResult(
    val rawJson: String,
    val modelUsed: String,
    val usage: GeminiUsageStats = GeminiUsageStats(),
    val thinkingConfigState: String = "na",
    val httpDurationMs: Long = 0L,
    val finishReason: String = "UNKNOWN",
    val schemaState: String = "applied"
)

/**
 * Direct OkHttp Gemini REST API client authenticating exclusively via [ApiConfigProvider.geminiApiKey]
 * (`x-goog-api-key` header — zero URL-query leakage, zero Logcat key printing, zero App Check dependency).
 */
class GeminiRestClient(
    private val configProvider: () -> ApiConfigProvider = { ApiConfigRegistry.current }
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun generateStructuredJson(
        model: String,
        systemInstruction: String,
        userPrompt: String,
        responseSchemaJson: JSONObject,
        temperature: Float = 0.25f,
        maxOutputTokens: Int = 4096,
        readTimeoutMs: Long = RecapPromptConfig.PRIMARY_TIMEOUT_MS
    ): GeminiGenerationResult = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        val apiKey = cfg.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            throw GeminiApiException(
                kind = RecapFailureKind.AUTH_INVALID,
                httpCode = 401,
                errorCode = "MISSING_API_KEY",
                message = "No Gemini API key configured. Add a BYOK key in Profile or configure GEMINI_API_KEY."
            )
        }

        val cleanBase = cfg.geminiBaseUrl.trimEnd('/')
        val cleanModel = model.trim().removePrefix("models/")
        val endpoint = "$cleanBase/models/$cleanModel:generateContent"
        val isGemini3 = cleanModel.startsWith("gemini-3.", ignoreCase = true) ||
            cleanModel.startsWith("gemini-3-", ignoreCase = true)
        val modelKey = "$cleanBase|${cleanModel.lowercase()}"
        val nowWall = System.currentTimeMillis()
        val thinkingRejectedAt = thinkingRejectedModels[modelKey]
        val isThinkingCachedRejected = thinkingRejectedAt != null && (nowWall - thinkingRejectedAt) < MODEL_CACHE_TTL_MS
        var tryThinkingConfig = isGemini3 && !isThinkingCachedRejected
        var wasThinkingStripped = isGemini3 && isThinkingCachedRejected
        val schemaRejectedAt = schemaRejectedModels[modelKey]
        val isSchemaCachedRejected = schemaRejectedAt != null && (nowWall - schemaRejectedAt) < MODEL_CACHE_TTL_MS
        var tryResponseSchema = !isSchemaCachedRejected
        var wasSchemaStripped = isSchemaCachedRejected

        val callClient = sharedHttpClient.newBuilder()
            .readTimeout(readTimeoutMs.coerceIn(15_000L, 120_000L), TimeUnit.MILLISECONDS)
            .build()

        val httpStartMs = android.os.SystemClock.elapsedRealtime()
        while (true) {
            val bodyJson = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction))
                    )
                )
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        // Gemini 3.5+ / 3.6+ reject or ignore custom temperature parameters.
                        if (!isGemini3) {
                            put("temperature", temperature.toDouble())
                        }
                        if (tryThinkingConfig) {
                            put("thinkingConfig", JSONObject().put("thinkingLevel", "low"))
                        }
                        put("maxOutputTokens", maxOutputTokens)
                        put("responseMimeType", "application/json")
                        if (tryResponseSchema) {
                            put("responseSchema", responseSchemaJson)
                        }
                    }
                )
            }

            val request = Request.Builder()
                .url(endpoint)
                .addHeader("x-goog-api-key", apiKey)
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()

            val response = try {
                callClient.newCall(request).execute()
            } catch (e: UnknownHostException) {
                throw GeminiApiException(
                    kind = RecapFailureKind.OFFLINE_OR_TIMEOUT,
                    errorCode = "OFFLINE",
                    message = "No internet connection. Recap will auto-resume when back online.",
                    cause = e
                )
            } catch (e: SocketTimeoutException) {
                throw GeminiApiException(
                    kind = RecapFailureKind.OFFLINE_OR_TIMEOUT,
                    errorCode = "TIMEOUT",
                    message = "Gemini request timed out. Saved chunks are safe.",
                    cause = e
                )
            } catch (e: IOException) {
                throw GeminiApiException(
                    kind = RecapFailureKind.OFFLINE_OR_TIMEOUT,
                    errorCode = "NETWORK_IO",
                    message = "Network error while contacting Gemini. Saved chunks are safe.",
                    cause = e
                )
            }

            val shouldRetry = response.use { res ->
                val rawBody = res.body?.string().orEmpty()
                val retryAfterMs = parseRetryAfterMs(res.header("Retry-After"))
                if (!res.isSuccessful) {
                    if (tryThinkingConfig && res.code == 400 && isThinkingConfigRejection(rawBody)) {
                        thinkingRejectedModels[modelKey] = System.currentTimeMillis()
                        tryThinkingConfig = false
                        wasThinkingStripped = true
                        return@use true
                    }
                    if (tryResponseSchema && res.code == 400 && isResponseSchemaRejection(rawBody)) {
                        schemaRejectedModels[modelKey] = System.currentTimeMillis()
                        tryResponseSchema = false
                        wasSchemaStripped = true
                        return@use true
                    }
                    throw classifyHttpError(res.code, rawBody, retryAfterMs)
                }
                val text = extractCandidateText(rawBody)
                    ?: throw GeminiApiException(
                        kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                        httpCode = res.code,
                        errorCode = "EMPTY_RESPONSE",
                        message = "Gemini returned an empty or blocked response for this chunk."
                    )
                val usage = extractUsageStats(rawBody)
                val finishReason = extractFinishReason(rawBody)
                val thinkingState = when {
                    tryThinkingConfig -> "applied"
                    wasThinkingStripped -> "stripped"
                    else -> "na"
                }
                val schemaState = when {
                    tryResponseSchema -> "applied"
                    wasSchemaStripped -> "stripped"
                    else -> "na"
                }
                val elapsedMs = (android.os.SystemClock.elapsedRealtime() - httpStartMs).coerceAtLeast(0L)
                return@withContext GeminiGenerationResult(
                    rawJson = text,
                    modelUsed = cleanModel,
                    usage = usage,
                    thinkingConfigState = thinkingState,
                    httpDurationMs = elapsedMs,
                    finishReason = finishReason,
                    schemaState = schemaState
                )
            }
            if (!shouldRetry) break
        }
        throw GeminiApiException(
            kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
            errorCode = "EMPTY_RESPONSE",
            message = "Gemini returned an empty response."
        )
    }

    /**
     * Queries `GET {geminiBaseUrl}/models` (authenticated with `x-goog-api-key`) once per cache
     * window and picks the strongest available `generateContent` Gemini Flash/Flash-Lite model
     * not in [excludeModels].
     */
    suspend fun discoverFallbackModel(excludeModels: Set<String>): String? = withContext(Dispatchers.IO) {
        val cfg = configProvider()
        val apiKey = cfg.geminiApiKey.trim()
        if (apiKey.isEmpty()) return@withContext null
        val cleanBase = cfg.geminiBaseUrl.trimEnd('/')
        val cacheKey = "$cleanBase|${apiKey.hashCode()}"
        val now = System.currentTimeMillis()
        val cached = cachedModelsByKey[cacheKey]
        val available = if (cached != null && now - cached.fetchedAtMs < MODEL_CACHE_TTL_MS) {
            cached.models
        } else {
            val fetched = fetchAvailableGenerateContentModels(cleanBase, apiKey)
            if (fetched.isNotEmpty()) {
                cachedModelsByKey[cacheKey] = CachedModelList(fetched, now)
            }
            fetched
        }
        val excludedNormalized = excludeModels.map { it.trim().removePrefix("models/").lowercase() }.toSet()
        pickBestDiscoveredModel(available, excludedNormalized)
    }

    private fun fetchAvailableGenerateContentModels(baseUrl: String, apiKey: String): List<String> {
        val req = Request.Builder()
            .url("$baseUrl/models?pageSize=200")
            .addHeader("x-goog-api-key", apiKey)
            .get()
            .build()
        return runCatching {
            sharedHttpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                val raw = res.body?.string().orEmpty()
                val arr = JSONObject(raw).optJSONArray("models") ?: return@use emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                        var supportsGenerate = false
                        for (m in 0 until methods.length()) {
                            if (methods.optString(m).equals("generateContent", ignoreCase = true)) {
                                supportsGenerate = true
                                break
                            }
                        }
                        if (!supportsGenerate) continue
                        val name = obj.optString("name", "").trim().removePrefix("models/")
                        if (name.startsWith("gemini-", ignoreCase = true)) {
                            add(name)
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun extractCandidateText(responseBody: String): String? {
        return try {
            val root = JSONObject(responseBody)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val first = candidates.optJSONObject(0) ?: return null
            val content = first.optJSONObject("content") ?: return null
            val parts = content.optJSONArray("parts") ?: return null
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i)?.optString("text", "")
                if (!p.isNullOrEmpty()) sb.append(p)
            }
            sb.toString().trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractFinishReason(responseBody: String): String {
        return try {
            val candidates = JSONObject(responseBody).optJSONArray("candidates") ?: return "UNKNOWN"
            if (candidates.length() == 0) return "UNKNOWN"
            candidates.optJSONObject(0)?.optString("finishReason", "")?.trim()?.ifBlank { "UNKNOWN" } ?: "UNKNOWN"
        } catch (_: Exception) {
            "UNKNOWN"
        }
    }

    private fun extractUsageStats(responseBody: String): GeminiUsageStats {
        return try {
            val usage = JSONObject(responseBody).optJSONObject("usageMetadata") ?: return GeminiUsageStats()
            GeminiUsageStats(
                promptTokens = if (usage.has("promptTokenCount")) usage.optInt("promptTokenCount", -1) else -1,
                thoughtsTokens = if (usage.has("thoughtsTokenCount")) usage.optInt("thoughtsTokenCount", -1) else -1,
                outputTokens = if (usage.has("candidatesTokenCount")) usage.optInt("candidatesTokenCount", -1) else -1
            )
        } catch (_: Exception) {
            GeminiUsageStats()
        }
    }

    private data class CachedModelList(
        val models: List<String>,
        val fetchedAtMs: Long
    )

    data class ModelCooldownEntry(
        val untilMs: Long,
        val fallbackModel: String,
        val reason: String
    )

    companion object {
        private const val MODEL_CACHE_TTL_MS = 6L * 3_600_000L
        const val COOLDOWN_TIMEOUT_OR_SERVER_MS = 20L * 60_000L
        const val COOLDOWN_RATE_LIMIT_MS = 10L * 60_000L
        private val KEY_REDACT_REGEX = Regex("AIza[0-9A-Za-z_\\-]{10,}")
        private val GEMINI_VERSION_REGEX = Regex("^gemini-(\\d+)(?:\\.(\\d+))?")
        private val cachedModelsByKey = java.util.concurrent.ConcurrentHashMap<String, CachedModelList>()
        private val thinkingRejectedModels = java.util.concurrent.ConcurrentHashMap<String, Long>()
        private val schemaRejectedModels = java.util.concurrent.ConcurrentHashMap<String, Long>()
        private val cooldownLock = Any()
        private val modelCooldowns = java.util.concurrent.ConcurrentHashMap<String, ModelCooldownEntry>()
        @Volatile
        private var cooldownsLoadedFromPrefs = false

        private fun cooldownKey(baseUrl: String, model: String): String =
            "${baseUrl.trimEnd('/')}|${model.trim().removePrefix("models/").lowercase()}"

        private fun ensureCooldownsLoaded() {
            if (cooldownsLoadedFromPrefs) return
            synchronized(cooldownLock) {
                if (cooldownsLoadedFromPrefs) return
                val raw = com.example.data.remote.GeminiByokKeyStore.getModelCooldownsJson()
                val now = System.currentTimeMillis()
                if (raw.isNotBlank()) {
                    runCatching {
                        val obj = JSONObject(raw)
                        val keys = obj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val entry = obj.optJSONObject(k) ?: continue
                            val until = entry.optLong("untilMs", 0L)
                            val fallback = entry.optString("fallbackModel", "").trim()
                            val reason = entry.optString("reason", "").trim()
                            if (until > now && fallback.isNotEmpty()) {
                                modelCooldowns[k] = ModelCooldownEntry(until, fallback, reason)
                            }
                        }
                    }
                }
                cooldownsLoadedFromPrefs = true
            }
        }

        private fun persistCooldownsLocked() {
            val now = System.currentTimeMillis()
            val out = JSONObject()
            val iterator = modelCooldowns.entries.iterator()
            while (iterator.hasNext()) {
                val (k, v) = iterator.next()
                if (v.untilMs <= now) {
                    iterator.remove()
                } else {
                    out.put(
                        k,
                        JSONObject()
                            .put("untilMs", v.untilMs)
                            .put("fallbackModel", v.fallbackModel)
                            .put("reason", v.reason)
                    )
                }
            }
            com.example.data.remote.GeminiByokKeyStore.saveModelCooldownsJson(out.toString())
        }

        fun getActiveCooldown(baseUrl: String, model: String): ModelCooldownEntry? {
            ensureCooldownsLoaded()
            val key = cooldownKey(baseUrl, model)
            val entry = modelCooldowns[key] ?: return null
            if (entry.untilMs <= System.currentTimeMillis()) {
                synchronized(cooldownLock) {
                    modelCooldowns.remove(key)
                    persistCooldownsLocked()
                }
                return null
            }
            return entry
        }

        fun recordModelCooldown(baseUrl: String, model: String, fallbackModel: String, reason: String, ttlMs: Long) {
            val cleanFallback = fallbackModel.trim().removePrefix("models/")
            if (cleanFallback.isEmpty()) return
            ensureCooldownsLoaded()
            val key = cooldownKey(baseUrl, model)
            synchronized(cooldownLock) {
                modelCooldowns[key] = ModelCooldownEntry(
                    untilMs = System.currentTimeMillis() + ttlMs.coerceAtLeast(60_000L),
                    fallbackModel = cleanFallback,
                    reason = reason
                )
                persistCooldownsLocked()
            }
        }

        fun clearModelCooldown(baseUrl: String, model: String) {
            ensureCooldownsLoaded()
            val key = cooldownKey(baseUrl, model)
            synchronized(cooldownLock) {
                modelCooldowns.remove(key)
                persistCooldownsLocked()
            }
        }

        fun clearAllModelCooldowns() {
            synchronized(cooldownLock) {
                modelCooldowns.clear()
                cooldownsLoadedFromPrefs = true
                com.example.data.remote.GeminiByokKeyStore.clearModelCooldowns()
            }
        }

        /** Shared singleton client preserving HTTP/2 + TLS connection pool across worker runs. */
        val sharedHttpClient: OkHttpClient by lazy {
            com.example.data.remote.NovaHttpPool.baseClient.newBuilder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(RecapPromptConfig.PRIMARY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .writeTimeout(25, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        internal fun isThinkingConfigRejection(rawBody: String): Boolean {
            val lower = rawBody.lowercase()
            return lower.contains("thinkingconfig") ||
                lower.contains("thinking_config") ||
                lower.contains("thinkinglevel") ||
                lower.contains("thinking_level") ||
                lower.contains("thinkingbudget") ||
                lower.contains("thinking_budget") ||
                (lower.contains("unknown name") && lower.contains("thinking"))
        }

        internal fun isResponseSchemaRejection(rawBody: String): Boolean {
            val lower = rawBody.lowercase()
            return lower.contains("responseschema") ||
                lower.contains("response_schema") ||
                lower.contains("schema") && (lower.contains("invalid") || lower.contains("unknown") || lower.contains("unsupported") || lower.contains("enum"))
        }

        /**
         * Ranks available `generateContent` Gemini models:
         * - Skips image/tts/audio/embedding/vision/live/tuning models and deprecated 1.x/2.0/2.5 IDs.
         * - Prefers non-lite Flash (e.g. `gemini-3.6-flash`) over Flash-Lite (e.g. `gemini-3.5-flash-lite`).
         * - Within the same tier, prefers higher version numbers and non-preview/non-exp releases.
         */
        internal fun pickBestDiscoveredModel(
            availableModels: List<String>,
            excludedLower: Set<String>
        ): String? {
            val disallowedTokens = listOf(
                "image", "tts", "audio", "embedding", "embed", "live", "aqa",
                "imagen", "veo", "computer-use", "robotics", "thinking-exp", "native-audio"
            )
            return availableModels
                .map { it.trim().removePrefix("models/") }
                .filter { model ->
                    val low = model.lowercase()
                    low !in excludedLower &&
                        low.contains("flash") &&
                        disallowedTokens.none { low.contains(it) } &&
                        !low.startsWith("gemini-1.") &&
                        !low.startsWith("gemini-1-") &&
                        !low.startsWith("gemini-2.0") &&
                        !low.startsWith("gemini-2.5")
                }
                .maxByOrNull { model ->
                    val low = model.lowercase()
                    val match = GEMINI_VERSION_REGEX.find(low)
                    val major = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val minor = match?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                    val tierBonus = when {
                        !low.contains("lite") && !low.contains("8b") -> 100
                        else -> 50
                    }
                    val stabilityBonus = when {
                        low.contains("exp") -> 0
                        low.contains("preview") -> 10
                        else -> 25
                    }
                    major * 10_000 + minor * 1_000 + tierBonus + stabilityBonus
                }
        }

        internal fun redactKey(text: String): String =
            text.replace(KEY_REDACT_REGEX, "[redacted]")

        /**
         * Distinguishes true invalid-key auth errors (401 or key-specific 403), unavailable/deprecated
         * models (404 / NOT_FOUND), non-key 403s, and burst 429 vs daily quota.
         */
        internal fun classifyHttpError(
            code: Int,
            rawBody: String,
            retryAfterMs: Long?
        ): GeminiApiException {
            val lower = rawBody.lowercase()
            val parsedError = runCatching { JSONObject(rawBody).optJSONObject("error") }.getOrNull()
            val status = parsedError?.optString("status", "")?.trim().orEmpty().uppercase()
            val apiMsg = parsedError?.optString("message", "")?.trim().orEmpty()
            val reasonTokens = buildSet {
                val details = parsedError?.optJSONArray("details")
                if (details != null) {
                    for (i in 0 until details.length()) {
                        val r = details.optJSONObject(i)?.optString("reason", "")?.trim().orEmpty()
                        if (r.isNotEmpty()) add(r.uppercase())
                    }
                }
            }

            // Preserve full useful 404/model diagnostic text while strictly redacting API keys.
            val sanitizedFull = redactKey(apiMsg).replace(Regex("\\s+"), " ").trim()
            val safeHint = sanitizedFull.take(400)
            val isModelUnavailable = code == 404 ||
                status == "NOT_FOUND" ||
                lower.contains("no longer available") ||
                lower.contains("not found for api version") ||
                lower.contains("not supported for generatecontent") ||
                lower.contains("model is not available") ||
                lower.contains("deprecated")

            return when {
                code == 401 ||
                    status == "UNAUTHENTICATED" ||
                    "API_KEY_INVALID" in reasonTokens ||
                    "API_KEY_EXPIRED" in reasonTokens ||
                    lower.contains("api key not valid") ||
                    lower.contains("api key expired") ||
                    lower.contains("invalid api key") -> GeminiApiException(
                    kind = RecapFailureKind.AUTH_INVALID,
                    httpCode = code,
                    errorCode = if (code == 401) "HTTP_401" else "API_KEY_INVALID",
                    message = "Invalid or expired Gemini API key. Update your key to continue."
                )

                isModelUnavailable -> GeminiApiException(
                    kind = RecapFailureKind.MODEL_UNAVAILABLE,
                    httpCode = if (code > 0) code else 404,
                    errorCode = "MODEL_UNAVAILABLE_404",
                    message = if (safeHint.isNotBlank()) "Model unavailable ($code): $safeHint"
                    else "Configured Gemini model is unavailable ($code). Update models in Profile → AI Recaps."
                )

                code == 429 -> {
                    val isDailyQuota = lower.contains("per day") ||
                        lower.contains("daily") ||
                        lower.contains("billing") ||
                        (lower.contains("quota exceeded") && lower.contains("day")) ||
                        "QUOTA_EXHAUSTED" in reasonTokens
                    if (isDailyQuota) {
                        GeminiApiException(
                            kind = RecapFailureKind.QUOTA_EXHAUSTED,
                            httpCode = code,
                            retryAfterMs = retryAfterMs,
                            errorCode = "DAILY_QUOTA",
                            message = "Daily Gemini quota reached. Paused safely until reset."
                        )
                    } else {
                        GeminiApiException(
                            kind = RecapFailureKind.TRANSIENT_429,
                            httpCode = code,
                            retryAfterMs = retryAfterMs,
                            errorCode = "HTTP_429",
                            message = "Rate limit paused. Will auto-resume shortly."
                        )
                    }
                }

                code == 403 -> {
                    val isQuotaOrBilling = lower.contains("quota") ||
                        lower.contains("billing") ||
                        lower.contains("limit") ||
                        "BILLING_DISABLED" in reasonTokens
                    if (isQuotaOrBilling) {
                        GeminiApiException(
                            kind = RecapFailureKind.QUOTA_EXHAUSTED,
                            httpCode = code,
                            errorCode = "HTTP_403_QUOTA",
                            message = "Gemini billing or quota limit blocked this request."
                        )
                    } else {
                        GeminiApiException(
                            kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                            httpCode = code,
                            errorCode = "HTTP_403_POLICY",
                            message = if (safeHint.isNotBlank()) "Access restricted: $safeHint"
                            else "Request blocked by API policy or region restriction."
                        )
                    }
                }

                code in setOf(500, 502, 503, 504) -> GeminiApiException(
                    kind = RecapFailureKind.OFFLINE_OR_TIMEOUT,
                    httpCode = code,
                    retryAfterMs = retryAfterMs,
                    errorCode = "HTTP_$code",
                    message = "Gemini is temporarily busy ($code). Will retry automatically."
                )

                else -> GeminiApiException(
                    kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                    httpCode = code,
                    errorCode = "HTTP_$code",
                    message = if (safeHint.isNotBlank()) "Recap request error ($code): $safeHint"
                    else "Recap request error ($code)."
                )
            }
        }

        internal fun parseRetryAfterMs(header: String?): Long? {
            val clean = header?.trim().orEmpty()
            if (clean.isEmpty()) return null
            clean.toLongOrNull()?.let { sec ->
                return (sec.coerceIn(5L, 3600L)) * 1000L
            }
            return null
        }
    }
}
