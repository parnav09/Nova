package com.example.ai

import com.example.ai.RecapPromptConfig.HighlightCategory
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
import com.example.data.remote.ApiConfigRegistry
import com.example.data.remote.VerifiedEpisodeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]+")
private val HING_WORD_SPLIT_REGEX = Regex("[^a-z]+")
private val COMMON_HINGLISH_MARKERS = setOf(
    "ko", "ne", "mein", "me", "se", "ka", "ki", "ke", "hai", "hain",
    "tha", "thi", "the", "hota", "hoti", "hote", "hua", "hui", "hue",
    "jata", "jati", "jate", "gaya", "gayi", "gaye", "kar", "karta",
    "karti", "karte", "karke", "kiya", "aur", "par", "lekin", "magar",
    "phir", "jab", "tab", "isliye", "kyunki", "apna", "apni", "apne",
    "uska", "uski", "uske", "unka", "unki", "unke", "woh", "yeh",
    "milta", "milti", "mila", "mili", "chalta", "chalti", "pata",
    "gayab", "badal", "shuru", "khatam", "baad", "pehle", "saath",
    "beech", "andar", "bahar", "ek", "kuch", "sab", "nahi", "bhi",
    "jaata", "jaati", "rahta", "rahti", "raha", "rahi", "deta", "deti",
    "diya", "leta", "leti", "liya", "liye", "sirf", "wala", "wali",
    "wale", "khud", "sabse", "zyada", "bahut", "samajh", "dost", "dushman",
    "ladai", "takat", "raaz", "waqt", "jagah", "cheez"
)
private val PAIRED_NAME_SPLIT_REGEX = Regex("\\s+(?:and|&|or)\\s+|\\s*,\\s*", RegexOption.IGNORE_CASE)
private val JSON_FENCE_REGEX = Regex("```(?:json)?\\s*([\\s\\S]*?)\\s*```", RegexOption.IGNORE_CASE)

private val GENERIC_HIGHLIGHT_STOP_PHRASES = setOf(
    "public phone booth", "phone booth", "monstrous creatures", "dangerous chain of events",
    "chain of events", "secret mission", "strange voice", "new threat", "final battle",
    "shocking truth", "turning point", "mysterious power", "hidden truth", "secret organization",
    "dark past", "deadly trap", "intense battle", "unexpected twist", "strange events",
    "mysterious stranger", "powerful enemy", "new ally", "new enemy", "key clue",
    "sudden attack", "first encounter", "true identity", "desperate battle", "high stakes"
)

data class RecapHighlight(
    val text: String,
    val category: HighlightCategory
)

data class RecapBullet(
    val epRef: String,
    val content: String,
    val highlights: List<RecapHighlight>,
    val title: String = "",
    val semanticPill: String = "Setup",
    val isMajorTwist: Boolean = false
)

data class RecapEntityChip(
    val name: String,
    val statusLine: String,
    val entityType: String = "CHARACTER",
    val roleBadge: String = "Support",
    val episodeRoleSummary: List<String> = emptyList(),
    // Additive v3-compatible fields (reusing episodeRoleSummary for "THIS EPISODE" bullets)
    val importance: String = "KEY",
    val isNew: Boolean = false,
    val archetype: String = "",
    val connections: List<String> = emptyList(),
    val statusAfter: String = "",
    val standout: String = "",
    val actTags: List<String> = emptyList()
)

/** Structured Movie Act item packed inside the single `page_unit_number = 1` row (beatsJson + shared `acts[]`). */
data class MovieActItem(
    val actNumber: Int,
    val label: String,
    val title: String,
    val content: String,
    val semanticPill: String = "Setup",
    val isMajorTwist: Boolean = false,
    val highlights: List<RecapHighlight> = emptyList()
)

/** Backward-compatible JSON array codec + in-memory LruCache for episode character chips. */
object RecapEntityCache {
    private val cache = android.util.LruCache<String, List<RecapEntityChip>>(96)

    fun decodeJsonObject(obj: JSONObject): RecapEntityChip? {
        val name = obj.optString("name", "").trim()
        if (name.isEmpty()) return null
        val summaryPts = readStringArray(obj, "episodeRoleSummary", maxItems = 4)
        val connections = readStringArray(obj, "connections", maxItems = 6)
        val actTags = readStringArray(obj, "actTags", maxItems = 4)
        val rawImp = obj.optString("importance", "").trim().uppercase()
        val importance = when (rawImp) {
            "MAIN", "KEY", "MINOR" -> rawImp
            else -> if (obj.optString("roleBadge", "").contains("lead", true) ||
                obj.optString("roleBadge", "").contains("main", true)
            ) "MAIN" else "KEY"
        }
        return RecapEntityChip(
            name = name,
            statusLine = obj.optString("statusLine", "").trim(),
            entityType = obj.optString("entityType", "CHARACTER").trim().ifBlank { "CHARACTER" },
            roleBadge = obj.optString("roleBadge", "Support").trim().ifBlank { "Support" },
            episodeRoleSummary = summaryPts,
            importance = importance,
            isNew = obj.optBoolean("isNew", false),
            archetype = obj.optString("archetype", "").trim(),
            connections = connections,
            statusAfter = obj.optString("statusAfter", "").trim(),
            standout = obj.optString("standout", "").trim(),
            actTags = actTags
        )
    }

    fun encodeJsonObject(chip: RecapEntityChip): JSONObject = JSONObject().apply {
        put("name", chip.name)
        put("statusLine", chip.statusLine)
        put("entityType", chip.entityType)
        put("roleBadge", chip.roleBadge)
        put("episodeRoleSummary", JSONArray().apply { chip.episodeRoleSummary.forEach { put(it) } })
        put("importance", chip.importance.ifBlank { "KEY" })
        if (chip.isNew) put("isNew", true)
        if (chip.archetype.isNotBlank()) put("archetype", chip.archetype)
        if (chip.connections.isNotEmpty()) {
            put("connections", JSONArray().apply { chip.connections.forEach { put(it) } })
        }
        if (chip.statusAfter.isNotBlank()) put("statusAfter", chip.statusAfter)
        if (chip.standout.isNotBlank()) put("standout", chip.standout)
        if (chip.actTags.isNotEmpty()) {
            put("actTags", JSONArray().apply { chip.actTags.forEach { put(it) } })
        }
    }

    fun encodeArray(chips: List<RecapEntityChip>): String = JSONArray().apply {
        chips.forEach { put(encodeJsonObject(it)) }
    }.toString()

    fun decodeArray(json: String?): List<RecapEntityChip> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    decodeJsonObject(obj)?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun getOrDecode(cacheKey: String, json: String?): List<RecapEntityChip> {
        if (cacheKey.isBlank()) return decodeArray(json)
        val versionedKey = "$cacheKey|${json.hashCode()}"
        cache.get(versionedKey)?.let { return it }
        val parsed = decodeArray(json)
        cache.put(versionedKey, parsed)
        return parsed
    }

    fun clear() {
        cache.evictAll()
    }

    private fun readStringArray(obj: JSONObject, key: String, maxItems: Int): List<String> {
        val arr = obj.optJSONArray(key) ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty()) add(s)
                if (size >= maxItems) break
            }
        }
    }
}

data class ParsedEpisodePage(
    val unitNumber: Int,
    val displayLabel: String,
    val hookTitle: String,
    val prevBridge: String = "",
    val pulseLines: List<String> = emptyList(),
    val beats: List<RecapBullet> = emptyList(),
    val entities: List<RecapEntityChip> = emptyList(),
    val nextUpHook: String = "",
    val isMajorTwist: Boolean = false
)

data class ParsedRecapMetadata(
    val arcTitle: String,
    val statusLine: String = "",
    val nextCheckpointSummary: String = "",
    val spoilerMode: SpoilerMode = SpoilerMode.FULL,
    val bullets: List<RecapBullet> = emptyList(),
    val legacyHighlights: List<RecapHighlight> = emptyList(),
    val recapFormatVersion: Int = 1,
    val hookTitle: String = "",
    val scopeLabel: String = "",
    val priorArcBridge: String = "",
    val tldrLines: List<String> = emptyList(),
    val entities: List<RecapEntityChip> = emptyList(),
    val cliffhangerHook: String = "",
    val tone: String = RecapTone.CINEMATIC.code,
    val episodePages: List<ParsedEpisodePage> = emptyList()
)

data class RecapGenerationTelemetry(
    val didFallback: Boolean = false,
    val didHingRewrite: Boolean = false,
    val thinkingConfigState: String = "na",
    val geminiHttpMs: Long = 0L,
    val promptTokens: Int = -1,
    val thoughtsTokens: Int = -1,
    val outputTokens: Int = -1,
    val primaryStatus: String = "unknown",
    val primaryMs: Long = 0L,
    val fallbackMs: Long = 0L,
    val finishReason: String = "UNKNOWN",
    val schemaState: String = "applied",
    val epCharsCount: Int = 0,
    val movieActsCount: Int = 0
)

data class RecapChunkCommitPayload(
    val identity: RecapIdentityKey,
    val arcTitle: String,
    val scopeLabel: String,
    val hookTitle: String,
    val cliffhangerHook: String,
    val entitiesJson: String,
    val formattedText: String,
    val highlightsJson: String,
    val compactDigestJson: String,
    val introducedNames: Set<String>,
    val modelUsed: String,
    val episodePages: List<ParsedEpisodePage> = emptyList(),
    val recapFormatVersion: Int = RecapPromptConfig.RECAP_FORMAT_VERSION_V3,
    val telemetry: RecapGenerationTelemetry = RecapGenerationTelemetry()
)

/**
 * Direct-REST Gemini Nova Recap Engine.
 * - Uses [GeminiRestClient] with [ApiConfigRegistry.current.geminiApiKey] (zero App Check dependency).
 * - Primary model: [RecapPromptConfig.PRIMARY_MODEL] (`gemini-2.5-flash` via ApiConfigProvider).
 * - Fallback model: [RecapPromptConfig.FALLBACK_MODEL] (`gemini-2.5-flash-lite` via ApiConfigProvider).
 * - Enforces [RecapIdentityKey] echo verification, strict Romanized Hinglish lock,
 *   v2 structured JSON output, and graceful legacy v1/plain-text decoding.
 */
class AiRecapEngine(
    private val restClient: GeminiRestClient = GeminiRestClient(),
    private val isOnlineCheck: (() -> Boolean)? = null
) {
    private data class FallbackCallOutcome(
        val result: GeminiGenerationResult,
        val didFallback: Boolean,
        val totalHttpMs: Long,
        val primaryStatus: String,
        val primaryMs: Long,
        val fallbackMs: Long
    )

    /**
     * Generates ONE identity-locked chunk slice `[identity.chunkStart..identity.chunkEnd]`.
     * Throws [GeminiApiException] with exact failure classification on HTTP/auth/quota/offline/format errors.
     */
    suspend fun generateIdentityLockedChunk(
        identity: RecapIdentityKey,
        mediaType: String,
        subtype: String,
        originCountry: String,
        overallCutoffEp: Int,
        isMovieWatched: Boolean,
        franchisePriorTitles: List<String>,
        crossesSeasonBoundary: Boolean,
        tone: RecapTone,
        unitWord: String,
        seriesSynopsis: String,
        verifiedEpisodes: List<VerifiedEpisodeInfo>,
        previousDigestJson: String?,
        previouslyIntroducedNames: Set<String>,
        isRetrySmaller: Boolean = false,
        onPhase: ((String) -> Unit)? = null,
        releaseYear: Int? = null,
        verifiedCastNames: List<String> = emptyList(),
        exactSeasonOrPartLabel: String? = null
    ): RecapChunkCommitPayload {
        val baseExtra = if (isRetrySmaller) {
            "STRICT JSON RETRY: Keep output compact, escape all quotes safely, and return valid JSON matching the exact schema."
        } else null

        val userPrompt = RecapPromptConfig.buildChunkPrompt(
            identity = identity,
            mediaType = mediaType,
            subtype = subtype,
            originCountry = originCountry,
            overallCutoffEp = overallCutoffEp,
            isMovieWatched = isMovieWatched,
            franchisePriorTitles = franchisePriorTitles,
            crossesSeasonBoundary = crossesSeasonBoundary,
            tone = tone,
            unitWord = unitWord,
            seriesSynopsis = seriesSynopsis,
            verifiedEpisodes = verifiedEpisodes,
            previousDigestJson = previousDigestJson,
            previouslyIntroducedNames = previouslyIntroducedNames,
            extraOverride = baseExtra,
            releaseYear = releaseYear,
            verifiedCastNames = verifiedCastNames,
            exactSeasonOrPartLabel = exactSeasonOrPartLabel
        )

        val isMovie = mediaType.equals("movie", ignoreCase = true)
        val chunkEpCount = (identity.chunkEnd - identity.chunkStart + 1).coerceAtLeast(1)
        val maxOutputTokens = RecapPromptConfig.maxOutputTokensForChunk(chunkEpCount, isMovie)
        val writeLabel = when {
            isMovie -> "Writing Act breakdown…"
            identity.chunkStart == identity.chunkEnd -> "Writing $unitWord ${identity.chunkStart}…"
            else -> "Writing $unitWord ${identity.chunkStart}–${identity.chunkEnd}…"
        }
        onPhase?.invoke(writeLabel)

        val responseSchema = RecapPromptConfig.buildResponseSchemaJson()
        val rawOutcome = callWithPrimaryAndFallback(
            userPrompt = userPrompt,
            responseSchema = responseSchema,
            chunkEpCount = chunkEpCount,
            maxOutputTokens = maxOutputTokens,
            onPhase = onPhase
        )
        var effectiveOutcome = rawOutcome
        var didHingRewrite = false
        var totalHttpMs = rawOutcome.totalHttpMs
        var parsed = parseAndVerifyV2(rawOutcome.result.rawJson, identity, unitWord)

        // Strict HING lock: zero Devanagari & scaled Romanized Hinglish marker density
        if (identity.language == RecapLanguage.HING && !passesHinglishSanity(parsed)) {
            onPhase?.invoke("Hinglish polish…")
            didHingRewrite = true
            val rewritePrompt = RecapPromptConfig.buildChunkPrompt(
                identity = identity,
                mediaType = mediaType,
                subtype = subtype,
                originCountry = originCountry,
                overallCutoffEp = overallCutoffEp,
                isMovieWatched = isMovieWatched,
                franchisePriorTitles = franchisePriorTitles,
                crossesSeasonBoundary = crossesSeasonBoundary,
                tone = tone,
                unitWord = unitWord,
                seriesSynopsis = seriesSynopsis,
                verifiedEpisodes = verifiedEpisodes,
                previousDigestJson = previousDigestJson,
                previouslyIntroducedNames = previouslyIntroducedNames,
                extraOverride = RecapPromptConfig.buildStrictHinglishOverride(),
                releaseYear = releaseYear,
                verifiedCastNames = verifiedCastNames,
                exactSeasonOrPartLabel = exactSeasonOrPartLabel
            )
            val rewriteOutcome = callWithPrimaryAndFallback(
                userPrompt = rewritePrompt,
                responseSchema = responseSchema,
                chunkEpCount = chunkEpCount,
                maxOutputTokens = maxOutputTokens,
                onPhase = onPhase
            )
            totalHttpMs += rewriteOutcome.totalHttpMs
            val rewritten = parseAndVerifyV2(rewriteOutcome.result.rawJson, identity, unitWord)
            if (!passesHinglishSanity(rewritten)) {
                throw GeminiApiException(
                    kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                    errorCode = "HINGLISH_LOCK_FAILED",
                    message = "Hinglish verification failed for ${identity.canonicalTitle}. Saved chunks are safe."
                )
            }
            parsed = rewritten
            effectiveOutcome = rewriteOutcome
        }

        val effRes = effectiveOutcome.result
        val epCharsCount = parsed.episodePages.sumOf { it.entities.size }
        val movieActsCount = if (isMovie) {
            parsed.episodePages.sumOf { it.beats.size }.coerceAtLeast(parsed.episodePages.size)
        } else 0
        val telemetry = RecapGenerationTelemetry(
            didFallback = rawOutcome.didFallback || effectiveOutcome.didFallback,
            didHingRewrite = didHingRewrite,
            thinkingConfigState = effRes.thinkingConfigState,
            geminiHttpMs = totalHttpMs,
            promptTokens = effRes.usage.promptTokens,
            thoughtsTokens = effRes.usage.thoughtsTokens,
            outputTokens = effRes.usage.outputTokens,
            primaryStatus = effRes.let { effectiveOutcome.primaryStatus },
            primaryMs = rawOutcome.primaryMs + if (didHingRewrite) effectiveOutcome.primaryMs else 0L,
            fallbackMs = rawOutcome.fallbackMs + if (didHingRewrite) effectiveOutcome.fallbackMs else 0L,
            finishReason = effRes.finishReason,
            schemaState = effRes.schemaState,
            epCharsCount = epCharsCount,
            movieActsCount = movieActsCount
        )
        return encodeChunkPayload(
            identity = identity,
            meta = parsed,
            tone = tone,
            modelUsed = effRes.modelUsed,
            priorNames = previouslyIntroducedNames,
            telemetry = telemetry
        )
    }

    private suspend fun callWithPrimaryAndFallback(
        userPrompt: String,
        responseSchema: JSONObject,
        chunkEpCount: Int,
        maxOutputTokens: Int,
        onPhase: ((String) -> Unit)? = null
    ): FallbackCallOutcome {
        // Pre-flight connectivity gate: fail fast with 1 clean sentence before touching Primary or Fallback.
        if (isOnlineCheck != null && !isOnlineCheck.invoke()) {
            throw GeminiApiException(
                kind = RecapFailureKind.OFFLINE_OR_TIMEOUT,
                httpCode = 0,
                errorCode = "OFFLINE_PREFLIGHT",
                message = "No internet connection. Auto-resumes when back online."
            )
        }
        val cfg = ApiConfigRegistry.current
        val baseUrl = cfg.geminiBaseUrl.trimEnd('/')
        val primary = cfg.geminiPrimaryModel.trim().removePrefix("models/")
        val fallback = cfg.geminiFallbackModel.trim().removePrefix("models/")
        val attempted = mutableSetOf<String>()
        val failureNotes = mutableListOf<String>()
        var lastException: GeminiApiException? = null
        var sawModelUnavailable = false
        var primaryCooldownTtlMs = 0L
        var primaryStatus = "unknown"
        var primaryMs = 0L
        var fallbackMs = 0L
        var accumulatedHttpMs = 0L

        suspend fun attempt(label: String, model: String, isFallbackModel: Boolean): GeminiGenerationResult? {
            val clean = model.trim().removePrefix("models/")
            if (clean.isEmpty() || !attempted.add(clean.lowercase())) return null
            val timeoutMs = RecapPromptConfig.readTimeoutMsForChunk(chunkEpCount, isFallbackModel)
            val callStart = android.os.SystemClock.elapsedRealtime()
            return try {
                val res = restClient.generateStructuredJson(
                    model = clean,
                    systemInstruction = RecapPromptConfig.SYSTEM_INSTRUCTION,
                    userPrompt = userPrompt,
                    responseSchemaJson = responseSchema,
                    maxOutputTokens = maxOutputTokens,
                    readTimeoutMs = timeoutMs
                )
                val dur = res.httpDurationMs.takeIf { it > 0L }
                    ?: (android.os.SystemClock.elapsedRealtime() - callStart).coerceAtLeast(0L)
                accumulatedHttpMs += dur
                if (isFallbackModel) fallbackMs += dur else {
                    primaryMs += dur
                    primaryStatus = "ok"
                }
                res
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiApiException) {
                val dur = (android.os.SystemClock.elapsedRealtime() - callStart).coerceAtLeast(0L)
                accumulatedHttpMs += dur
                if (isFallbackModel) fallbackMs += dur else {
                    primaryMs += dur
                    primaryStatus = when {
                        e.errorCode == "TIMEOUT" -> "timeout"
                        e.httpCode == 429 || e.kind == RecapFailureKind.TRANSIENT_429 -> "429"
                        e.httpCode == 503 -> "503"
                        e.httpCode == 502 -> "502"
                        e.httpCode == 504 -> "504"
                        e.kind == RecapFailureKind.MODEL_UNAVAILABLE || e.httpCode == 404 -> "404"
                        else -> e.errorCode.lowercase()
                    }
                }
                // Fail fast on invalid API key, daily quota exhaustion, or true offline errors
                if (e.kind == RecapFailureKind.AUTH_INVALID || e.kind == RecapFailureKind.QUOTA_EXHAUSTED) {
                    throw e
                }
                val isTrueOffline = e.kind == RecapFailureKind.OFFLINE_OR_TIMEOUT &&
                    e.errorCode in setOf("OFFLINE", "OFFLINE_PREFLIGHT", "NETWORK_IO")
                if (isTrueOffline) {
                    throw GeminiApiException(
                        kind = RecapFailureKind.OFFLINE_OR_TIMEOUT,
                        httpCode = e.httpCode,
                        retryAfterMs = e.retryAfterMs,
                        errorCode = e.errorCode,
                        message = "No internet connection. Auto-resumes when back online.",
                        cause = e
                    )
                }
                if (e.kind == RecapFailureKind.MODEL_UNAVAILABLE) {
                    sawModelUnavailable = true
                }
                if (!isFallbackModel) {
                    primaryCooldownTtlMs = when {
                        e.errorCode == "TIMEOUT" ||
                            e.httpCode in setOf(502, 503, 504) ||
                            e.kind == RecapFailureKind.MODEL_UNAVAILABLE ->
                            GeminiRestClient.COOLDOWN_TIMEOUT_OR_SERVER_MS
                        e.httpCode == 429 || e.kind == RecapFailureKind.TRANSIENT_429 ->
                            GeminiRestClient.COOLDOWN_RATE_LIMIT_MS
                        else -> 0L
                    }
                }
                val codeLabel = if (e.httpCode > 0) "${e.httpCode} " else ""
                failureNotes.add("$label ($clean): $codeLabel${e.message.orEmpty().trim()}")
                lastException = e
                null
            }
        }

        // Cross-drain persistent cooldown: skip a known-hung / throttled Primary immediately!
        val activeCooldown = GeminiRestClient.getActiveCooldown(baseUrl, primary)
        if (activeCooldown != null && activeCooldown.fallbackModel.isNotBlank()) {
            primaryStatus = "skipped_cooldown"
            attempt("Cooldown fallback", activeCooldown.fallbackModel, isFallbackModel = true)?.let {
                return FallbackCallOutcome(
                    result = it,
                    didFallback = true,
                    totalHttpMs = accumulatedHttpMs,
                    primaryStatus = primaryStatus,
                    primaryMs = 0L,
                    fallbackMs = fallbackMs
                )
            }
            // Cached fallback failed too — clear stale cooldown and retry normal chain
            GeminiRestClient.clearModelCooldown(baseUrl, primary)
        }

        // 1. Primary model
        attempt("Primary", primary, isFallbackModel = false)?.let {
            return FallbackCallOutcome(
                result = it,
                didFallback = false,
                totalHttpMs = accumulatedHttpMs,
                primaryStatus = primaryStatus,
                primaryMs = primaryMs,
                fallbackMs = 0L
            )
        }

        // 2. Configured fallback model — skip hop delay completely on timeout, 150ms on non-timeout hops
        if (fallback.isNotBlank() && !fallback.equals(primary, ignoreCase = true)) {
            val friendlyName = if (fallback.contains("lite", ignoreCase = true)) "Flash-Lite" else "fallback model"
            onPhase?.invoke("Switching to $friendlyName…")
            if (primaryStatus != "timeout") {
                delay(150L)
            }
            attempt("Fallback", fallback, isFallbackModel = true)?.let {
                if (primaryCooldownTtlMs > 0L) {
                    GeminiRestClient.recordModelCooldown(
                        baseUrl = baseUrl,
                        model = primary,
                        fallbackModel = it.modelUsed,
                        reason = primaryStatus,
                        ttlMs = primaryCooldownTtlMs
                    )
                }
                return FallbackCallOutcome(
                    result = it,
                    didFallback = true,
                    totalHttpMs = accumulatedHttpMs,
                    primaryStatus = primaryStatus,
                    primaryMs = primaryMs,
                    fallbackMs = fallbackMs
                )
            }
        }

        // 3. Self-healing cached GET /models discovery if either configured model returned 404 / unavailable
        if (sawModelUnavailable) {
            val discovered = restClient.discoverFallbackModel(attempted)
            if (!discovered.isNullOrBlank()) {
                onPhase?.invoke("Switching to fallback model…")
                attempt("Auto-discovered", discovered, isFallbackModel = true)?.let {
                    if (primaryCooldownTtlMs > 0L) {
                        GeminiRestClient.recordModelCooldown(
                            baseUrl = baseUrl,
                            model = primary,
                            fallbackModel = it.modelUsed,
                            reason = primaryStatus,
                            ttlMs = primaryCooldownTtlMs
                        )
                    }
                    return FallbackCallOutcome(
                        result = it,
                        didFallback = true,
                        totalHttpMs = accumulatedHttpMs,
                        primaryStatus = primaryStatus,
                        primaryMs = primaryMs,
                        fallbackMs = fallbackMs
                    )
                }
            }
        }

        val combinedMessage = if (failureNotes.isNotEmpty()) {
            failureNotes.joinToString(" | ")
        } else {
            lastException?.message ?: "Gemini recap request failed."
        }
        val finalKind = if (sawModelUnavailable && lastException?.kind == RecapFailureKind.MODEL_UNAVAILABLE) {
            RecapFailureKind.MODEL_UNAVAILABLE
        } else {
            lastException?.kind ?: RecapFailureKind.CONTENT_OR_PARSE_ERROR
        }
        throw GeminiApiException(
            kind = finalKind,
            httpCode = lastException?.httpCode ?: 0,
            retryAfterMs = lastException?.retryAfterMs,
            errorCode = if (finalKind == RecapFailureKind.MODEL_UNAVAILABLE) "MODEL_UNAVAILABLE_404"
            else (lastException?.errorCode ?: finalKind.name),
            message = combinedMessage,
            cause = lastException
        )
    }

    private fun parseAndVerifyV2(
        rawJson: String,
        identity: RecapIdentityKey,
        unitWord: String
    ): ParsedRecapMetadata {
        val cleaned = extractJsonObjectString(rawJson)
        val root = try {
            JSONObject(cleaned)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                errorCode = "JSON_PARSE_ERROR",
                message = "Could not parse recap response for $unitWord ${identity.chunkStart}–${identity.chunkEnd}.",
                cause = e
            )
        }

        // Strict RecapIdentityKey echo verification — prevents any cross-show or cross-range leakage!
        val echoWorkId = root.optString("workId", "").trim()
        val echoTitle = root.optString("canonicalTitle", "").trim()
        val echoFrom = root.optInt("coveredFrom", 0).takeIf { it > 0 }
        val echoTo = root.optInt("coveredTo", 0).takeIf { it > 0 }
        if (!identity.matchesEcho(echoWorkId, echoTitle, echoFrom, echoTo)) {
            throw GeminiApiException(
                kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                errorCode = "IDENTITY_MISMATCH",
                message = "Identity check discarded a mismatched response for ${identity.canonicalTitle}. Existing notes are untouched."
            )
        }

        val scopeLabel = root.optString("scopeLabel", "").trim().ifBlank {
            if (identity.chunkStart == identity.chunkEnd) "$unitWord ${identity.chunkStart}"
            else "$unitWord ${identity.chunkStart}–${identity.chunkEnd}"
        }
        val legacyHookTitle = root.optString("hookTitle", "").trim()
        val legacyPriorBridge = root.optString("priorArcBridge", "").trim()
        val legacyCliffhanger = root.optString("cliffhangerHook", "").trim()
        val legacyNextSummary = root.optString("nextCheckpointSummary", "").trim()

        val legacyTldrLines = buildList {
            root.optJSONArray("tldrLines")?.let { tldrArr ->
                for (i in 0 until tldrArr.length()) {
                    val line = tldrArr.optString(i, "").trim()
                    if (line.isNotEmpty()) add(line)
                }
            }
        }.take(3)

        val legacyBullets = buildList {
            root.optJSONArray("beats")?.let { beatsArr ->
                for (i in 0 until beatsArr.length()) {
                    val b = beatsArr.optJSONObject(i) ?: continue
                    val epRef = b.optString("epRef", "").trim()
                    val content = b.optString("content", "").trim()
                    if (content.isEmpty()) continue
                    val title = b.optString("title", "").trim()
                    val pill = b.optString("semanticPill", "Setup").trim().ifBlank { "Setup" }
                    val isMajorTwist = if (identity.spoilerMode == SpoilerMode.SPOILER_FREE) {
                        false
                    } else {
                        b.optBoolean("isMajorTwist", false)
                    }
                    val hlArr = b.optJSONArray("highlights")
                    val rawHighlights = buildList {
                        if (hlArr != null) {
                            for (j in 0 until hlArr.length()) {
                                val h = hlArr.optJSONObject(j) ?: continue
                                val txt = h.optString("text", "").trim()
                                val cat = HighlightCategory.fromKey(h.optString("category", "CHARACTER"))
                                if (txt.isNotEmpty()) {
                                    val parts = if (cat == HighlightCategory.CHARACTER && PAIRED_NAME_SPLIT_REGEX.containsMatchIn(txt)) {
                                        txt.split(PAIRED_NAME_SPLIT_REGEX).map { it.trim() }.filter { it.length >= 2 }
                                    } else listOf(txt)
                                    parts.forEach { piece ->
                                        if (piece.lowercase() !in GENERIC_HIGHLIGHT_STOP_PHRASES && content.contains(piece)) {
                                            add(RecapHighlight(piece, cat))
                                        }
                                    }
                                }
                            }
                        }
                    }.distinctBy { it.text.lowercase() }.take(RecapPromptConfig.MAX_HIGHLIGHTS_PER_BULLET)

                    add(
                        RecapBullet(
                            epRef = epRef.ifBlank { "$unitWord ${identity.chunkStart + i}" },
                            content = content,
                            highlights = rawHighlights,
                            title = title,
                            semanticPill = pill,
                            isMajorTwist = isMajorTwist
                        )
                    )
                }
            }
        }

        val legacyEntities = buildList {
            root.optJSONArray("entities")?.let { entArr ->
                for (i in 0 until entArr.length()) {
                    val e = entArr.optJSONObject(i) ?: continue
                    RecapEntityCache.decodeJsonObject(e)?.let { add(it) }
                }
            }
        }.take(8)

        // Primary v3 source: `episodePages[]` (1 Episode = 1 Page); synthesize cleanly from legacy `beats[]` if omitted
        val rawPagesArr = root.optJSONArray("episodePages")
        val parsedPages = buildList {
            if (rawPagesArr != null && rawPagesArr.length() > 0) {
                for (i in 0 until rawPagesArr.length()) {
                    val p = rawPagesArr.optJSONObject(i) ?: continue
                    val pUnitNum = p.optInt("unitNumber", identity.chunkStart + i).coerceAtLeast(0)
                    val pLabel = p.optString("displayLabel", "").trim()
                        .ifBlank { "$unitWord ${pUnitNum.toString().padStart(2, '0')}" }
                    val pHook = p.optString("hookTitle", "").trim().ifBlank { pLabel }
                    val pPrev = p.optString("prevBridge", "").trim()
                    val pPulse = buildList {
                        p.optJSONArray("pulseLines")?.let { arr ->
                            for (k in 0 until arr.length()) {
                                val ln = arr.optString(k, "").trim()
                                if (ln.isNotEmpty()) add(ln)
                            }
                        }
                    }.take(2)
                    val pBeats = buildList {
                        p.optJSONArray("beats")?.let { bArr ->
                            for (j in 0 until bArr.length()) {
                                val b = bArr.optJSONObject(j) ?: continue
                                val content = b.optString("content", "").trim()
                                if (content.isEmpty()) continue
                                val pill = b.optString("semanticPill", "Setup").trim().ifBlank { "Setup" }
                                val twist = if (identity.spoilerMode == SpoilerMode.SPOILER_FREE) false
                                    else b.optBoolean("isMajorTwist", false)
                                val hl = buildList {
                                    b.optJSONArray("highlights")?.let { hArr ->
                                        for (hIdx in 0 until hArr.length()) {
                                            val hObj = hArr.optJSONObject(hIdx) ?: continue
                                            val txt = hObj.optString("text", "").trim()
                                            val cat = HighlightCategory.fromKey(hObj.optString("category", "CHARACTER"))
                                            if (txt.isNotEmpty()) {
                                                val parts = if (cat == HighlightCategory.CHARACTER && PAIRED_NAME_SPLIT_REGEX.containsMatchIn(txt)) {
                                                    txt.split(PAIRED_NAME_SPLIT_REGEX).map { it.trim() }.filter { it.length >= 2 }
                                                } else listOf(txt)
                                                parts.forEach { piece ->
                                                    if (piece.lowercase() !in GENERIC_HIGHLIGHT_STOP_PHRASES && content.contains(piece)) {
                                                        add(RecapHighlight(piece, cat))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }.distinctBy { it.text.lowercase() }.take(RecapPromptConfig.MAX_HIGHLIGHTS_PER_BULLET)
                                add(
                                    RecapBullet(
                                        epRef = b.optString("epRef", pLabel).trim().ifBlank { pLabel },
                                        content = content,
                                        highlights = hl,
                                        title = b.optString("title", "").trim(),
                                        semanticPill = pill,
                                        isMajorTwist = twist
                                    )
                                )
                            }
                        }
                    }
                    val pEntities = buildList {
                        p.optJSONArray("entities")?.let { eArr ->
                            for (j in 0 until eArr.length()) {
                                val eObj = eArr.optJSONObject(j) ?: continue
                                RecapEntityCache.decodeJsonObject(eObj)?.let { add(it) }
                            }
                        }
                    }.take(10)
                    val pTwist = if (identity.spoilerMode == SpoilerMode.SPOILER_FREE) false
                        else (p.optBoolean("isMajorTwist", false) || pBeats.any { it.isMajorTwist })
                    if (pBeats.isNotEmpty()) {
                        add(
                            ParsedEpisodePage(
                                unitNumber = pUnitNum,
                                displayLabel = pLabel,
                                hookTitle = pHook,
                                prevBridge = pPrev,
                                pulseLines = pPulse,
                                beats = pBeats,
                                entities = pEntities.ifEmpty { legacyEntities },
                                nextUpHook = p.optString("nextUpHook", "").trim(),
                                isMajorTwist = pTwist
                            )
                        )
                    }
                }
            }
        }.ifEmpty {
            // Fallback synthesis for legacy v2 responses without episodePages[]
            legacyBullets.mapIndexed { idx, b ->
                val epNum = (identity.chunkStart + idx).coerceAtLeast(1)
                val label = when {
                    unitWord.equals("Act", true) -> b.epRef.uppercase().ifBlank { "ACT ${idx + 1}" }
                    unitWord.equals("Ch", true) -> "CHAPTER ${epNum.toString().padStart(2, '0')}"
                    else -> "EPISODE ${epNum.toString().padStart(2, '0')}"
                }
                ParsedEpisodePage(
                    unitNumber = epNum,
                    displayLabel = label,
                    hookTitle = b.title.ifBlank { legacyHookTitle.ifBlank { label } },
                    prevBridge = if (idx == 0) legacyPriorBridge else legacyBullets.getOrNull(idx - 1)?.content?.take(120).orEmpty(),
                    pulseLines = listOfNotNull(
                        b.content.take(110).takeIf { it.isNotBlank() },
                        legacyTldrLines.getOrNull(0)?.take(110)
                    ).distinct().take(2),
                    beats = listOf(b),
                    entities = legacyEntities.take(6),
                    nextUpHook = if (idx == legacyBullets.lastIndex) legacyCliffhanger else "",
                    isMajorTwist = if (identity.spoilerMode == SpoilerMode.SPOILER_FREE) false else b.isMajorTwist
                )
            }
        }

        // Local Kotlin derivation of legacy summary/wrapper fields from single-source `episodePages[]`
        val hasNativePages = rawPagesArr != null && rawPagesArr.length() > 0 && parsedPages.isNotEmpty()
        val bullets = if (hasNativePages) parsedPages.flatMap { it.beats } else legacyBullets
        if (bullets.isEmpty()) {
            throw GeminiApiException(
                kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                errorCode = "EMPTY_BEATS",
                message = "No episode beats returned for $unitWord ${identity.chunkStart}–${identity.chunkEnd}."
            )
        }
        val entities = if (hasNativePages) {
            val byName = LinkedHashMap<String, RecapEntityChip>()
            parsedPages.forEach { page ->
                page.entities.forEach { chip ->
                    byName[chip.name.lowercase()] = chip // freshest statusLine/roleBadge wins
                }
            }
            byName.values.toList().take(6).ifEmpty { legacyEntities }
        } else {
            legacyEntities
        }
        val firstPage = parsedPages.firstOrNull()
        val lastPage = parsedPages.lastOrNull()
        val hookTitle = legacyHookTitle.ifBlank {
            lastPage?.hookTitle?.takeIf { it.isNotBlank() } ?: scopeLabel
        }
        val priorArcBridge = legacyPriorBridge.ifBlank {
            firstPage?.prevBridge.orEmpty()
        }
        val tldrLines = legacyTldrLines.ifEmpty {
            parsedPages.asReversed()
                .flatMap { it.pulseLines }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(2)
        }
        val cliffhangerHook = legacyCliffhanger.ifBlank {
            lastPage?.nextUpHook.orEmpty()
        }
        val nextSummary = legacyNextSummary.ifBlank {
            cliffhangerHook.ifBlank { lastPage?.pulseLines?.lastOrNull().orEmpty() }
        }

        return ParsedRecapMetadata(
            arcTitle = hookTitle.ifBlank { scopeLabel },
            statusLine = tldrLines.firstOrNull().orEmpty(),
            nextCheckpointSummary = nextSummary,
            spoilerMode = identity.spoilerMode,
            bullets = bullets,
            recapFormatVersion = if (hasNativePages) {
                RecapPromptConfig.RECAP_FORMAT_VERSION_V3
            } else {
                RecapPromptConfig.RECAP_FORMAT_VERSION_V2
            },
            hookTitle = hookTitle.ifBlank { scopeLabel },
            scopeLabel = scopeLabel,
            priorArcBridge = priorArcBridge,
            tldrLines = tldrLines,
            entities = entities,
            cliffhangerHook = cliffhangerHook,
            episodePages = parsedPages
        )
    }

    private fun passesHinglishSanity(parsed: ParsedRecapMetadata): Boolean {
        val sampleText = buildString {
            append(parsed.hookTitle).append(' ')
            parsed.tldrLines.forEach { append(it).append(' ') }
            parsed.bullets.forEach { append(it.content).append(' ') }
            parsed.episodePages.forEach { page ->
                append(page.nextUpHook).append(' ')
            }
            append(parsed.cliffhangerHook)
        }
        // Zero Devanagari allowed in HING mode
        if (DEVANAGARI_REGEX.containsMatchIn(sampleText)) return false
        val rawWords = sampleText.split(Regex("[^A-Za-z]+")).filter { it.isNotEmpty() }
        if (rawWords.size < 8) return true
        // Exclude likely proper nouns (capitalized mid-sentence / title-cased tokens) from denominator
        // so short proper-noun-heavy 1-episode chunks don't trigger wasted 2nd generations.
        val lowerTokens = rawWords.map { it.lowercase() }
        val nonProperCount = rawWords.countIndexed { idx, w ->
            w[0].isLowerCase() || idx == 0 || w.lowercase() in COMMON_HINGLISH_MARKERS
        }.coerceAtLeast(1)
        val markerHits = lowerTokens.count { it in COMMON_HINGLISH_MARKERS }
        val ratio = markerHits.toFloat() / nonProperCount.toFloat()
        return when {
            nonProperCount < 8 -> true
            nonProperCount < 25 -> markerHits >= 1 && ratio >= 0.04f
            nonProperCount < 60 -> markerHits >= 2 && ratio >= 0.04f
            else -> markerHits >= 3 && ratio >= 0.045f
        }
    }

    private inline fun List<String>.countIndexed(predicate: (Int, String) -> Boolean): Int {
        var count = 0
        for (i in indices) {
            if (predicate(i, this[i])) count++
        }
        return count
    }

    private fun encodeChunkPayload(
        identity: RecapIdentityKey,
        meta: ParsedRecapMetadata,
        tone: RecapTone,
        modelUsed: String,
        priorNames: Set<String>,
        telemetry: RecapGenerationTelemetry = RecapGenerationTelemetry()
    ): RecapChunkCommitPayload {
        val introduced = priorNames.toMutableSet()
        meta.entities.forEach { if (it.name.isNotBlank()) introduced.add(it.name) }
        meta.bullets.forEach { b ->
            b.highlights.filter { it.category == HighlightCategory.CHARACTER }.forEach { introduced.add(it.text) }
        }

        val entitiesJsonArr = JSONArray().apply {
            meta.entities.forEach { put(RecapEntityCache.encodeJsonObject(it)) }
        }
        val tldrJsonArr = JSONArray().apply {
            meta.tldrLines.forEach { put(it) }
        }
        val bulletsJsonArr = JSONArray().apply {
            meta.bullets.forEach { b ->
                put(
                    JSONObject().apply {
                        put("epRef", b.epRef)
                        put("title", b.title)
                        put("semanticPill", b.semanticPill)
                        put("content", b.content)
                        put("isMajorTwist", b.isMajorTwist)
                        put(
                            "highlights",
                            JSONArray().apply {
                                b.highlights.forEach { h ->
                                    put(JSONObject().put("text", h.text).put("category", h.category.jsonKey))
                                }
                            }
                        )
                    }
                )
            }
        }

        val metadataJson = JSONObject().apply {
            put("recapFormatVersion", meta.recapFormatVersion)
            put("workId", identity.workId)
            put("canonicalTitle", identity.canonicalTitle)
            put("arcTitle", meta.arcTitle)
            put("hookTitle", meta.hookTitle)
            put("scopeLabel", meta.scopeLabel)
            put("priorArcBridge", meta.priorArcBridge)
            put("statusLine", meta.statusLine)
            put("tldrLines", tldrJsonArr)
            put("spoilerMode", identity.spoilerMode.code)
            put("tone", tone.code)
            put("cliffhangerHook", meta.cliffhangerHook)
            put("nextCheckpointSummary", meta.nextCheckpointSummary)
            put("entities", entitiesJsonArr)
            put("bullets", bulletsJsonArr)
            put("modelUsed", modelUsed)
        }.toString()

        val formattedText = buildString {
            if (meta.hookTitle.isNotBlank()) appendLine(meta.hookTitle)
            meta.tldrLines.forEach { appendLine(it) }
            meta.bullets.forEach { appendLine("${it.epRef}: ${it.content}") }
            if (meta.cliffhangerHook.isNotBlank()) appendLine(meta.cliffhangerHook)
        }.trim()

        val compactDigest = JSONObject().apply {
            put("coveredUpTo", identity.chunkEnd)
            put("tldr", meta.tldrLines.joinToString(" "))
            put("cliffhanger", meta.cliffhangerHook)
            put("summary", meta.nextCheckpointSummary.take(400))
            put("entities", entitiesJsonArr)
        }.toString()

        return RecapChunkCommitPayload(
            identity = identity,
            arcTitle = meta.arcTitle,
            scopeLabel = meta.scopeLabel,
            hookTitle = meta.hookTitle,
            cliffhangerHook = meta.cliffhangerHook,
            entitiesJson = entitiesJsonArr.toString(),
            formattedText = formattedText,
            highlightsJson = metadataJson,
            compactDigestJson = compactDigest,
            introducedNames = introduced,
            modelUsed = modelUsed,
            episodePages = meta.episodePages,
            recapFormatVersion = meta.recapFormatVersion,
            telemetry = telemetry
        )
    }

    private fun extractJsonObjectString(raw: String): String {
        val trimmed = raw.trim()
        val fenced = JSON_FENCE_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
        if (!fenced.isNullOrEmpty()) return fenced
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
    }

    companion object {
        /**
         * Preserved negative `pageIndex` namespaces — manual notes always use `>= 0`.
         */
        fun aiPageIndexFor(
            language: RecapLanguage,
            pageOffset: Int,
            spoilerMode: SpoilerMode = SpoilerMode.FULL
        ): Int {
            val base = when {
                language == RecapLanguage.EN && spoilerMode == SpoilerMode.FULL -> -1000
                language == RecapLanguage.HING && spoilerMode == SpoilerMode.FULL -> -2000
                language == RecapLanguage.EN && spoilerMode == SpoilerMode.SPOILER_FREE -> -3000
                else -> -4000
            }
            return base - pageOffset.coerceAtLeast(0)
        }

        fun aiNoteId(
            itemId: String,
            language: RecapLanguage,
            pageOffset: Int,
            spoilerMode: SpoilerMode = SpoilerMode.FULL
        ): String {
            val key = RecapPromptConfig.storageKeyFor(language, spoilerMode)
            return "${itemId}_ai_${key}_$pageOffset"
        }

        /**
         * Backward-compatible decoder supporting:
         * 1. Structured v2 JSON (`recapFormatVersion == 2`)
         * 2. Legacy v1 highlight-bullet JSON
         * 3. Plain-text fallback without crashing
         */
        fun decodeHighlightsMetadata(
            highlightsJson: String?,
            fallbackArcTitle: String
        ): ParsedRecapMetadata {
            if (highlightsJson.isNullOrBlank()) {
                return ParsedRecapMetadata(arcTitle = fallbackArcTitle, recapFormatVersion = 1)
            }
            return try {
                val root = JSONObject(highlightsJson)
                val version = root.optInt("recapFormatVersion", 1)
                val arcTitle = root.optString("arcTitle", fallbackArcTitle).ifBlank { fallbackArcTitle }
                val hookTitle = root.optString("hookTitle", arcTitle).ifBlank { arcTitle }
                val scopeLabel = root.optString("scopeLabel", "")
                val priorArcBridge = root.optString("priorArcBridge", "")
                val statusLine = root.optString("statusLine", "")
                val cliffhanger = root.optString("cliffhangerHook", "")
                val nextSummary = root.optString("nextCheckpointSummary", "")
                val spoilerMode = SpoilerMode.fromCode(root.optString("spoilerMode", "full"))
                val tone = root.optString("tone", RecapTone.CINEMATIC.code)

                val tldrLines = buildList {
                    val arr = root.optJSONArray("tldrLines")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val s = arr.optString(i, "").trim()
                            if (s.isNotEmpty()) add(s)
                        }
                    }
                }

                val entities = buildList {
                    val arr = root.optJSONArray("entities")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val name = obj.optString("name", "").trim()
                            if (name.isNotEmpty()) {
                                add(RecapEntityChip(name, obj.optString("statusLine", "").trim()))
                            }
                        }
                    }
                }

                val bullets = buildList {
                    val arr = root.optJSONArray("bullets")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val content = obj.optString("content", "").trim()
                            if (content.isEmpty()) continue
                            val hlList = buildList {
                                val hlArr = obj.optJSONArray("highlights")
                                if (hlArr != null) {
                                    for (j in 0 until hlArr.length()) {
                                        val h = hlArr.optJSONObject(j) ?: continue
                                        val txt = h.optString("text", "").trim()
                                        if (txt.isNotEmpty()) {
                                            add(
                                                RecapHighlight(
                                                    text = txt,
                                                    category = HighlightCategory.fromKey(h.optString("category"))
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            add(
                                RecapBullet(
                                    epRef = obj.optString("epRef", "").trim(),
                                    content = content,
                                    highlights = hlList,
                                    title = obj.optString("title", "").trim(),
                                    semanticPill = obj.optString("semanticPill", "Setup").trim().ifBlank { "Setup" },
                                    isMajorTwist = obj.optBoolean("isMajorTwist", false)
                                )
                            )
                        }
                    }
                }

                val legacyHighlights = buildList {
                    val arr = root.optJSONArray("highlights")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val h = arr.optJSONObject(i) ?: continue
                            val txt = h.optString("text", "").trim()
                            if (txt.isNotEmpty()) {
                                add(RecapHighlight(txt, HighlightCategory.fromKey(h.optString("category"))))
                            }
                        }
                    }
                }

                ParsedRecapMetadata(
                    arcTitle = arcTitle,
                    statusLine = statusLine,
                    nextCheckpointSummary = nextSummary,
                    spoilerMode = spoilerMode,
                    bullets = bullets,
                    legacyHighlights = legacyHighlights,
                    recapFormatVersion = version,
                    hookTitle = hookTitle,
                    scopeLabel = scopeLabel,
                    priorArcBridge = priorArcBridge,
                    tldrLines = tldrLines,
                    entities = entities,
                    cliffhangerHook = cliffhanger,
                    tone = tone
                )
            } catch (_: Exception) {
                ParsedRecapMetadata(arcTitle = fallbackArcTitle, recapFormatVersion = 1)
            }
        }
    }
}
