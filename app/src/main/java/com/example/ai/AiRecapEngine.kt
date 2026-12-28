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
    val episodeRoleSummary: List<String> = emptyList()
)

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
    val episodePages: List<ParsedEpisodePage> = emptyList()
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
        isRetrySmaller: Boolean = false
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
            extraOverride = baseExtra
        )

        val responseSchema = RecapPromptConfig.buildResponseSchemaJson()
        val rawResult = callWithPrimaryAndFallback(userPrompt, responseSchema)
        var parsed = parseAndVerifyV2(rawResult.rawJson, identity, unitWord)

        // Strict HING lock: zero Devanagari & adequate Romanized Hinglish token density
        if (identity.language == RecapLanguage.HING && !passesHinglishSanity(parsed)) {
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
                extraOverride = RecapPromptConfig.buildStrictHinglishOverride()
            )
            val rewriteResult = callWithPrimaryAndFallback(rewritePrompt, responseSchema)
            val rewritten = parseAndVerifyV2(rewriteResult.rawJson, identity, unitWord)
            if (!passesHinglishSanity(rewritten)) {
                throw GeminiApiException(
                    kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                    errorCode = "HINGLISH_LOCK_FAILED",
                    message = "Hinglish verification failed for ${identity.canonicalTitle}. Saved chunks are safe."
                )
            }
            parsed = rewritten
        }

        val payload = encodeChunkPayload(identity, parsed, tone, rawResult.modelUsed, previouslyIntroducedNames)
        return payload
    }

    private suspend fun callWithPrimaryAndFallback(
        userPrompt: String,
        responseSchema: JSONObject
    ): GeminiGenerationResult {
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
        val primary = cfg.geminiPrimaryModel.trim().removePrefix("models/")
        val fallback = cfg.geminiFallbackModel.trim().removePrefix("models/")
        val attempted = mutableSetOf<String>()
        val failureNotes = mutableListOf<String>()
        var lastException: GeminiApiException? = null
        var sawModelUnavailable = false

        suspend fun attempt(label: String, model: String): GeminiGenerationResult? {
            val clean = model.trim().removePrefix("models/")
            if (clean.isEmpty() || !attempted.add(clean.lowercase())) return null
            return try {
                restClient.generateStructuredJson(
                    model = clean,
                    systemInstruction = RecapPromptConfig.SYSTEM_INSTRUCTION,
                    userPrompt = userPrompt,
                    responseSchemaJson = responseSchema
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiApiException) {
                // Fail fast on invalid API key, daily quota exhaustion, or lost connectivity (no duplicate fallback error)
                if (e.kind == RecapFailureKind.AUTH_INVALID || e.kind == RecapFailureKind.QUOTA_EXHAUSTED) {
                    throw e
                }
                if (e.kind == RecapFailureKind.OFFLINE_OR_TIMEOUT) {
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
                val codeLabel = if (e.httpCode > 0) "${e.httpCode} " else ""
                failureNotes.add("$label ($clean): $codeLabel${e.message.orEmpty().trim()}")
                lastException = e
                null
            }
        }

        // 1. Primary model
        attempt("Primary", primary)?.let { return it }

        // 2. Configured fallback model (short delay before switching)
        if (fallback.isNotBlank() && !fallback.equals(primary, ignoreCase = true)) {
            delay(700L)
            attempt("Fallback", fallback)?.let { return it }
        }

        // 3. Self-healing cached GET /models discovery if either configured model returned 404 / unavailable
        if (sawModelUnavailable) {
            val discovered = restClient.discoverFallbackModel(attempted)
            if (!discovered.isNullOrBlank()) {
                attempt("Auto-discovered", discovered)?.let { return it }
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

        val hookTitle = root.optString("hookTitle", "").trim()
        val scopeLabel = root.optString("scopeLabel", "").trim().ifBlank {
            if (identity.chunkStart == identity.chunkEnd) "$unitWord ${identity.chunkStart}"
            else "$unitWord ${identity.chunkStart}–${identity.chunkEnd}"
        }
        val priorArcBridge = root.optString("priorArcBridge", "").trim()
        val cliffhangerHook = root.optString("cliffhangerHook", "").trim()
        val nextSummary = root.optString("nextCheckpointSummary", "").trim()

        val tldrArr = root.optJSONArray("tldrLines")
        val tldrLines = buildList {
            if (tldrArr != null) {
                for (i in 0 until tldrArr.length()) {
                    val line = tldrArr.optString(i, "").trim()
                    if (line.isNotEmpty()) add(line)
                }
            }
        }.take(3)

        val beatsArr = root.optJSONArray("beats")
        val bullets = buildList {
            if (beatsArr != null) {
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
                                    // Split paired names defensively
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

        if (bullets.isEmpty()) {
            throw GeminiApiException(
                kind = RecapFailureKind.CONTENT_OR_PARSE_ERROR,
                errorCode = "EMPTY_BEATS",
                message = "No episode beats returned for $unitWord ${identity.chunkStart}–${identity.chunkEnd}."
            )
        }

        val entArr = root.optJSONArray("entities")
        val entities = buildList {
            if (entArr != null) {
                for (i in 0 until entArr.length()) {
                    val e = entArr.optJSONObject(i) ?: continue
                    val n = e.optString("name", "").trim()
                    val s = e.optString("statusLine", "").trim()
                    val eType = e.optString("entityType", "CHARACTER").trim().ifBlank { "CHARACTER" }
                    val rBadge = e.optString("roleBadge", "Support").trim().ifBlank { "Support" }
                    val summaryArr = e.optJSONArray("episodeRoleSummary")
                    val rolePoints = buildList {
                        if (summaryArr != null) {
                            for (k in 0 until summaryArr.length()) {
                                val pt = summaryArr.optString(k, "").trim()
                                if (pt.isNotEmpty()) add(pt)
                            }
                        }
                    }.take(4)
                    if (n.isNotEmpty()) add(RecapEntityChip(n, s, eType, rBadge, rolePoints))
                }
            }
        }.take(6)

        // Parse native `episodePages[]` (1 Episode = 1 Page); synthesize cleanly from `beats[]` if omitted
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
                                            if (txt.isNotEmpty() && content.contains(txt)) {
                                                add(RecapHighlight(txt, HighlightCategory.fromKey(hObj.optString("category", "CHARACTER"))))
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
                                val name = eObj.optString("name", "").trim()
                                if (name.isEmpty()) continue
                                val pts = buildList {
                                    eObj.optJSONArray("episodeRoleSummary")?.let { sArr ->
                                        for (sIdx in 0 until sArr.length()) {
                                            val line = sArr.optString(sIdx, "").trim()
                                            if (line.isNotEmpty()) add(line)
                                        }
                                    }
                                }.take(4)
                                add(
                                    RecapEntityChip(
                                        name = name,
                                        statusLine = eObj.optString("statusLine", "").trim(),
                                        entityType = eObj.optString("entityType", "CHARACTER").trim().ifBlank { "CHARACTER" },
                                        roleBadge = eObj.optString("roleBadge", "Support").trim().ifBlank { "Support" },
                                        episodeRoleSummary = pts
                                    )
                                )
                            }
                        }
                    }.take(6)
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
                                entities = pEntities.ifEmpty { entities },
                                nextUpHook = p.optString("nextUpHook", "").trim(),
                                isMajorTwist = pTwist
                            )
                        )
                    }
                }
            }
        }.ifEmpty {
            // Fallback synthesis: emit one solo EPISODE-6-style page per beat
            bullets.mapIndexed { idx, b ->
                val epNum = (identity.chunkStart + idx).coerceAtLeast(1)
                val label = when {
                    unitWord.equals("Act", true) -> b.epRef.uppercase().ifBlank { "ACT ${idx + 1}" }
                    unitWord.equals("Ch", true) -> "CHAPTER ${epNum.toString().padStart(2, '0')}"
                    else -> "EPISODE ${epNum.toString().padStart(2, '0')}"
                }
                ParsedEpisodePage(
                    unitNumber = epNum,
                    displayLabel = label,
                    hookTitle = b.title.ifBlank { hookTitle.ifBlank { label } },
                    prevBridge = if (idx == 0) priorArcBridge else bullets.getOrNull(idx - 1)?.content?.take(120).orEmpty(),
                    pulseLines = listOfNotNull(
                        b.content.take(110).takeIf { it.isNotBlank() },
                        tldrLines.getOrNull(0)?.take(110)
                    ).distinct().take(2),
                    beats = listOf(b),
                    entities = entities.take(6),
                    nextUpHook = if (idx == bullets.lastIndex) cliffhangerHook else "",
                    isMajorTwist = if (identity.spoilerMode == SpoilerMode.SPOILER_FREE) false else b.isMajorTwist
                )
            }
        }

        return ParsedRecapMetadata(
            arcTitle = hookTitle.ifBlank { scopeLabel },
            statusLine = tldrLines.firstOrNull().orEmpty(),
            nextCheckpointSummary = nextSummary,
            spoilerMode = identity.spoilerMode,
            bullets = bullets,
            recapFormatVersion = if (rawPagesArr != null && rawPagesArr.length() > 0) {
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
            append(parsed.cliffhangerHook)
        }
        // Zero Devanagari allowed in HING mode
        if (DEVANAGARI_REGEX.containsMatchIn(sampleText)) return false
        val tokens = sampleText.lowercase().split(HING_WORD_SPLIT_REGEX).filter { it.isNotEmpty() }
        if (tokens.size < 8) return true
        val markerHits = tokens.count { it in COMMON_HINGLISH_MARKERS }
        return markerHits >= 3 && (markerHits.toFloat() / tokens.size.toFloat()) >= 0.05f
    }

    private fun encodeChunkPayload(
        identity: RecapIdentityKey,
        meta: ParsedRecapMetadata,
        tone: RecapTone,
        modelUsed: String,
        priorNames: Set<String>
    ): RecapChunkCommitPayload {
        val introduced = priorNames.toMutableSet()
        meta.entities.forEach { if (it.name.isNotBlank()) introduced.add(it.name) }
        meta.bullets.forEach { b ->
            b.highlights.filter { it.category == HighlightCategory.CHARACTER }.forEach { introduced.add(it.text) }
        }

        val entitiesJsonArr = JSONArray().apply {
            meta.entities.forEach {
                put(JSONObject().put("name", it.name).put("statusLine", it.statusLine))
            }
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
            put("recapFormatVersion", RecapPromptConfig.RECAP_FORMAT_VERSION_V2)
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
            episodePages = meta.episodePages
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
