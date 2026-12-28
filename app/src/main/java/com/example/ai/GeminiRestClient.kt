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

data class GeminiGenerationResult(
    val rawJson: String,
    val modelUsed: String
)

/**
 * Direct OkHttp Gemini REST API client authenticating exclusively via [ApiConfigProvider.geminiApiKey]
 * (`x-goog-api-key` header — zero URL-query leakage, zero Logcat key printing, zero App Check dependency).
 */
class GeminiRestClient(
    private val configProvider: () -> ApiConfigProvider = { ApiConfigRegistry.current }
) {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun generateStructuredJson(
        model: String,
        systemInstruction: String,
        userPrompt: String,
        responseSchemaJson: JSONObject,
        temperature: Float = 0.25f,
        maxOutputTokens: Int = 8192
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
                    put("temperature", temperature.toDouble())
                    put("maxOutputTokens", maxOutputTokens)
                    put("responseMimeType", "application/json")
                    put("responseSchema", responseSchemaJson)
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
            httpClient.newCall(request).execute()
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

        response.use { res ->
            val rawBody = res.body?.string().orEmpty()
            val retryAfterMs = parseRetryAfterMs(res.header("Retry-After"))
            if (!res.isSuccessful) {
                throw classifyHttpError(res.code, rawBody, retryAfterMs)
            }
            val text = extractCandidateText(rawBody)
                ?: throw GeminiApiException(
                    kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                    httpCode = res.code,
                    errorCode = "EMPTY_RESPONSE",
                    message = "Gemini returned an empty or blocked response for this chunk."
                )
            GeminiGenerationResult(rawJson = text, modelUsed = cleanModel)
        }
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

    companion object {
        /**
         * Distinguishes true invalid-key auth errors (401 or key-specific 403) from non-key 403s
         * (region restriction, model permission, residual billing/quota) and burst 429 vs daily quota.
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

            // Never leak raw API keys or excessive response payloads into UI messages
            val safeHint = apiMsg.take(140).replace(Regex("AIza[0-9A-Za-z_\\-]{10,}"), "[redacted]")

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

                code == 429 -> {
                    val isDailyQuota = lower.contains("per day") ||
                        lower.contains("daily") ||
                        lower.contains("billing") ||
                        lower.contains("quota exceeded") && lower.contains("day") ||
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
