package com.example.ai

import android.content.Context
import android.util.Log
import com.example.ai.RecapPromptConfig.HighlightCategory
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.data.remote.VerifiedEpisodeInfo
import com.example.platform.ensureFirebaseAppWithDiagnostics
import com.example.platform.isFirebaseInitialized
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min
import kotlin.random.Random

private const val TAG = "AiRecapEngine"

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]+")
private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class RecapHighlight(
    val text: String,
    val category: HighlightCategory
)

data class RecapBullet(
    val epRef: String,
    val content: String,
    val highlights: List<RecapHighlight>
)

data class RecapPagePayload(
    val fromEp: Int,
    val toEp: Int,
    val arcTitle: String,
    val statusLine: String,
    val bullets: List<RecapBullet>,
    val nextCheckpointSummary: String,
    val formattedText: String,
    val highlightsJson: String
)

data class ParsedRecapMetadata(
    val arcTitle: String,
    val statusLine: String = "",
    val nextCheckpointSummary: String = "",
    val bullets: List<RecapBullet> = emptyList(),
    val legacyHighlights: List<RecapHighlight> = emptyList()
)

data class ArcChunkPlan(
    val pageOffset: Int,
    val fromEp: Int,
    val toEp: Int
)

/**
 * Gemini-powered Nova Recap Engine using Firebase AI Logic + App Check.
 * - Primary: gemini-4-hydrogen (ThinkingLevel.LOW, 25s timeout)
 * - Failover: gemini-3.5-flash-lite (ThinkingLevel.MINIMAL, 35s timeout)
 * - Enforces exact JSON output schema, exact substring highlights, non-overlapping spans,
 *   and tie-breaker priority (CRITICAL > TWIST > POWER > CHARACTER > LOCATION).
 */
class AiRecapEngine(private val appContext: Context? = null) {

    private val highlightSchema: Schema = Schema.obj(
        mapOf(
            "text" to Schema.string("Exact character-for-character substring of bullet.content"),
            "category" to Schema.string("One of: CHARACTER, TWIST, POWER, CRITICAL, LOCATION")
        )
    )

    private val bulletSchema: Schema = Schema.obj(
        mapOf(
            "epRef" to Schema.string("Episode/chapter reference label, e.g. Ep 1–4"),
            "content" to Schema.string("1-2 crisp sentences (15-35 words), key point only"),
            "highlights" to Schema.array(highlightSchema)
        )
    )

    private val pageSchema: Schema = Schema.obj(
        mapOf(
            "pageIndex" to Schema.integer("1-based page index"),
            "arcTitle" to Schema.string("Short arc heading"),
            "fromEp" to Schema.integer("First episode/chapter covered by this page"),
            "toEp" to Schema.integer("Last episode/chapter covered by this page"),
            "statusLine" to Schema.string("1 line showing where the story stands at toEp"),
            "bullets" to Schema.array(bulletSchema)
        )
    )

    private val recapSchema: Schema = Schema.obj(
        mapOf(
            "mediaTitle" to Schema.string("Exact media title"),
            "mediaType" to Schema.string("One of: ANIME, SERIES, KDRAMA, MOVIE, MANGA"),
            "source" to Schema.string("One of: anilist, tmdb"),
            "providerId" to Schema.string("Exact provider ID string"),
            "language" to Schema.string("One of: en, hing"),
            "coveredFromEp" to Schema.integer("Start episode/chapter covered"),
            "coveredToEp" to Schema.integer("End episode/chapter covered"),
            "isPartial" to Schema.boolean("True if coveredToEp is below overall cutoff"),
            "nextCheckpointSummary" to Schema.string("2-3 crisp lines for the next resume call"),
            "pages" to Schema.array(pageSchema)
        )
    )

    private val sharedSystemInstruction: Content by lazy {
        content { text(RecapPromptConfig.SYSTEM_INSTRUCTION) }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = recapSchema
                temperature = 0.30f
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedSystemInstruction
        )

    private val primaryModel: GenerativeModel by lazy {
        createModel(RecapPromptConfig.PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(RecapPromptConfig.FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    /**
     * Generates a single checkpointed arc chunk with retries, exponential backoff, and
     * automatic failover from gemini-4-hydrogen to gemini-3.5-flash-lite on transient errors.
     */
    suspend fun generateArcChunk(
        title: String,
        source: String,
        providerId: String,
        mediaType: String,
        originCountry: String,
        seasonNumber: Int,
        fromEp: Int,
        toEp: Int,
        overallCutoffEp: Int,
        isPartial: Boolean,
        unitWord: String,
        language: RecapLanguage,
        seriesSynopsis: String,
        verifiedEpisodes: List<VerifiedEpisodeInfo>,
        previousRecapSummary: String?
    ): RecapPagePayload {
        val ctx = appContext
        if (ctx != null && !isFirebaseInitialized(ctx)) {
            val initResult = ensureFirebaseAppWithDiagnostics(ctx)
            if (initResult.app == null) {
                val detail = initResult.reason?.takeIf { it.isNotBlank() }
                val msg = if (detail != null) "$FIREBASE_NOT_READY_MESSAGE ($detail)" else FIREBASE_NOT_READY_MESSAGE
                throw IllegalStateException(msg)
            }
        }
        val prompt = RecapPromptConfig.buildArcPrompt(
            title = title,
            source = source,
            providerId = providerId,
            mediaType = mediaType,
            originCountry = originCountry,
            seasonNumber = seasonNumber,
            fromEpisode = fromEp,
            toEpisode = toEp,
            overallCutoffEp = overallCutoffEp,
            isPartial = isPartial,
            unitWord = unitWord,
            language = language,
            seriesSynopsis = seriesSynopsis,
            verifiedEpisodesChunk = verifiedEpisodes,
            previousRecapSummary = previousRecapSummary
        )

        val backoffSchedule = listOf(2_000L, 5_000L, 12_000L)
        var lastError: Throwable? = null
        for (attempt in 0..backoffSchedule.size) {
            currentCoroutineContext().ensureActive()
            try {
                val rawJson = runWithFallback(prompt)
                return parseChunkResponse(
                    rawJson = rawJson,
                    fromEp = fromEp,
                    toEp = toEp,
                    overallCutoffEp = overallCutoffEp,
                    unitWord = unitWord,
                    language = language
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
                val retryable = isTransientAiFailure(e) || e is TimeoutCancellationException
                if (!retryable || attempt >= backoffSchedule.size) {
                    Log.e(TAG, "Recap chunk $fromEp-$toEp failed (attempt=${attempt + 1}, retryable=$retryable)", e)
                    throw e
                }
                val backoffMs = backoffSchedule[attempt]
                Log.w(TAG, "Rate-limit/transient error on chunk $fromEp-$toEp; backing off ${backoffMs}ms", e)
                delay(backoffMs)
            }
        }
        throw lastError ?: IllegalStateException("Recap generation failed")
    }

    private suspend fun runWithFallback(prompt: String): String {
        try {
            return withTimeout(RecapPromptConfig.PRIMARY_TIMEOUT_MS) {
                streamToText(primaryModel, prompt)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to ${RecapPromptConfig.FALLBACK_MODEL}", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; failing over to ${RecapPromptConfig.FALLBACK_MODEL}", e)
        }
        return withTimeout(RecapPromptConfig.FALLBACK_TIMEOUT_MS) {
            streamToText(fallbackModel, prompt)
        }
    }

    private suspend fun streamToText(model: GenerativeModel, prompt: String): String {
        val sb = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                sb.append(delta)
            }
        }
        val out = sb.toString().trim()
        if (out.isBlank()) {
            throw IllegalStateException("Gemini returned an empty recap response.")
        }
        return out
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        val genericMsg = e.message.orEmpty().lowercase()
        if (
            "app check" in genericMsg ||
            "default firebaseapp is not initialized" in genericMsg ||
            "firebase isn't initialized" in genericMsg ||
            "isn't initialized" in genericMsg ||
            "isn't configured" in genericMsg ||
            "missing firebase resources" in genericMsg ||
            NON_TRANSIENT_HTTP_REGEX.containsMatchIn(genericMsg)
        ) {
            return false
        }
        return TRANSIENT_HTTP_REGEX.containsMatchIn(genericMsg) ||
            TRANSIENT_PHRASES.any { it in genericMsg }
    }

    private fun sanitizeDevanagariIfHing(text: String, language: RecapLanguage): String {
        if (language != RecapLanguage.HING || text.isEmpty()) return text
        if (!DEVANAGARI_REGEX.containsMatchIn(text)) return text
        Log.w(TAG, "Stripped stray Devanagari characters from HING recap output")
        return DEVANAGARI_REGEX.replace(text, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    private data class ParsedPageCandidate(
        val fromEp: Int,
        val toEp: Int,
        val arcTitle: String,
        val statusLine: String,
        val bullets: List<RecapBullet>,
        val orderIndex: Int
    )

    private fun parseChunkResponse(
        rawJson: String,
        fromEp: Int,
        toEp: Int,
        overallCutoffEp: Int,
        unitWord: String,
        language: RecapLanguage
    ): RecapPagePayload {
        val cleaned = rawJson
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val root = runCatching { JSONObject(cleaned) }.getOrNull()
            ?: run {
                val start = cleaned.indexOf('{')
                val end = cleaned.lastIndexOf('}')
                if (start >= 0 && end > start) JSONObject(cleaned.substring(start, end + 1))
                else throw IllegalStateException("Model returned malformed JSON for recap.")
            }

        // Validate root coveredFromEp / coveredToEp against the user's strict upper-bound cutoff.
        val hardCutoff = overallCutoffEp.coerceAtLeast(1)
        val rawCoveredFrom = if (root.has("coveredFromEp") && !root.isNull("coveredFromEp")) {
            root.optInt("coveredFromEp", fromEp)
        } else fromEp
        val rawCoveredTo = if (root.has("coveredToEp") && !root.isNull("coveredToEp")) {
            root.optInt("coveredToEp", toEp)
        } else toEp
        if (rawCoveredTo > hardCutoff) {
            throw IllegalStateException("Recap exceeded progress cutoff ($unitWord $rawCoveredTo > $unitWord $hardCutoff).")
        }
        val safeFromEp = if (rawCoveredFrom in fromEp..toEp) rawCoveredFrom else fromEp
        val safeToEp = if (rawCoveredTo in safeFromEp..toEp) rawCoveredTo else toEp

        val fallbackTitle = if (safeFromEp == safeToEp) "$unitWord $safeFromEp" else "$unitWord $safeFromEp–$safeToEp"
        val nextCheckpointSummary = sanitizeDevanagariIfHing(
            root.optString("nextCheckpointSummary", "").trim(),
            language
        )

        val pagesArr = root.optJSONArray("pages")
        val rawPages = mutableListOf<ParsedPageCandidate>()
        if (pagesArr != null && pagesArr.length() > 0) {
            for (pIdx in 0 until pagesArr.length()) {
                val pObj = pagesArr.optJSONObject(pIdx) ?: continue
                val pFromRaw = if (pObj.has("fromEp") && !pObj.isNull("fromEp")) pObj.optInt("fromEp", safeFromEp) else safeFromEp
                val pToRaw = if (pObj.has("toEp") && !pObj.isNull("toEp")) pObj.optInt("toEp", safeToEp) else safeToEp
                // Drop any page whose range exceeds the user's progress cutoff.
                if (pFromRaw > hardCutoff || pToRaw > hardCutoff) {
                    Log.w(TAG, "Dropped out-of-bounds recap page $pFromRaw-$pToRaw (cutoff=$hardCutoff)")
                    continue
                }
                val pFrom = pFromRaw.coerceIn(safeFromEp, safeToEp)
                val pTo = pToRaw.coerceIn(pFrom, safeToEp)
                val pArcTitle = sanitizeDevanagariIfHing(pObj.optString("arcTitle", "").trim(), language)
                val pStatusLine = sanitizeDevanagariIfHing(pObj.optString("statusLine", "").trim(), language)
                val bArr = pObj.optJSONArray("bullets") ?: continue
                val pageBullets = mutableListOf<RecapBullet>()
                for (bIdx in 0 until bArr.length()) {
                    val bObj = bArr.optJSONObject(bIdx) ?: continue
                    val rawContent = bObj.optString("content", "").trim()
                    val content = sanitizeDevanagariIfHing(rawContent, language)
                    if (content.isBlank()) continue
                    val epRef = sanitizeDevanagariIfHing(
                        bObj.optString("epRef", "").trim().ifBlank { fallbackTitle },
                        language
                    )
                    val cleanHighlights = sanitizeBulletHighlights(
                        bulletContent = content,
                        rawHighlights = bObj.optJSONArray("highlights")
                    )
                    pageBullets.add(
                        RecapBullet(
                            epRef = epRef,
                            content = content,
                            highlights = cleanHighlights
                        )
                    )
                }
                if (pageBullets.isNotEmpty()) {
                    rawPages.add(
                        ParsedPageCandidate(
                            fromEp = pFrom,
                            toEp = pTo,
                            arcTitle = pArcTitle,
                            statusLine = pStatusLine,
                            bullets = pageBullets,
                            orderIndex = pIdx
                        )
                    )
                }
            }
        }

        // Deduplicate duplicate/overlapping fromEp..toEp ranges keeping highest-signal (tie-break latest).
        val acceptedPages = mutableListOf<ParsedPageCandidate>()
        val ranked = rawPages.sortedWith(
            compareByDescending<ParsedPageCandidate> { it.bullets.size }
                .thenByDescending { it.orderIndex }
        )
        for (candidate in ranked) {
            val overlapsExisting = acceptedPages.any { existing ->
                candidate.fromEp <= existing.toEp && existing.fromEp <= candidate.toEp
            }
            if (!overlapsExisting) {
                acceptedPages.add(candidate)
            } else {
                Log.w(TAG, "Deduplicated overlapping recap page ${candidate.fromEp}-${candidate.toEp}")
            }
        }
        val orderedPages = acceptedPages.sortedWith(compareBy({ it.fromEp }, { it.toEp }))
        val collectedBullets = orderedPages.flatMap { it.bullets }
        val resolvedArcTitle = orderedPages.firstOrNull { it.arcTitle.isNotBlank() }?.arcTitle ?: fallbackTitle
        val resolvedStatusLine = orderedPages.firstOrNull { it.statusLine.isNotBlank() }?.statusLine.orEmpty()

        if (collectedBullets.isEmpty()) {
            throw IllegalStateException("Model returned no structured recap bullets for $fallbackTitle.")
        }

        val formattedText = buildString {
            if (resolvedStatusLine.isNotBlank()) {
                appendLine(resolvedStatusLine)
            }
            collectedBullets.forEachIndexed { idx, b ->
                if (idx > 0) append('\n')
                append("• [${b.epRef}] ${b.content}")
            }
        }.trim()

        val metaJson = encodePageMetadata(
            arcTitle = resolvedArcTitle,
            statusLine = resolvedStatusLine,
            nextCheckpointSummary = nextCheckpointSummary,
            bullets = collectedBullets
        )

        return RecapPagePayload(
            fromEp = safeFromEp,
            toEp = safeToEp,
            arcTitle = resolvedArcTitle,
            statusLine = resolvedStatusLine,
            bullets = collectedBullets,
            nextCheckpointSummary = nextCheckpointSummary,
            formattedText = formattedText,
            highlightsJson = metaJson
        )
    }

    companion object {
        const val FIREBASE_NOT_READY_MESSAGE =
            "AI Recap is unavailable because Firebase isn't initialized for this build. Your manual notes are safe."

        /**
         * Stable pageIndex namespaces guarantee AI recaps NEVER collide with Manual notes
         * (pageIndex >= 0) or with another language's cached recap.
         */
        fun aiPageIndexFor(language: RecapLanguage, pageOffset: Int): Int {
            val base = if (language == RecapLanguage.HING) -2000 else -1000
            return base - pageOffset.coerceAtLeast(0)
        }

        fun aiNoteId(itemId: String, language: RecapLanguage, pageOffset: Int): String =
            "${itemId}_ai_${language.code}_${pageOffset.coerceAtLeast(0)}"

        /**
         * Splits [startFromEp..targetEp] into balanced arc chunks.
         * Short series (<= 26 eps) produce a compact single page.
         * Longer series chunk cleanly into 24–30 ep checkpoints so interrupted runs resume safely.
         */
        fun planArcChunks(
            startFromEp: Int,
            targetEp: Int,
            startingPageOffset: Int
        ): List<ArcChunkPlan> {
            if (targetEp < startFromEp || targetEp <= 0) return emptyList()
            val span = targetEp - startFromEp + 1
            val chunkSize = when {
                targetEp <= RecapPromptConfig.SHORT_SERIES_MAX_EPS -> span
                targetEp <= 120 -> RecapPromptConfig.CHUNK_SIZE_MEDIUM
                else -> RecapPromptConfig.CHUNK_SIZE_LONG
            }
            val plans = mutableListOf<ArcChunkPlan>()
            var cur = startFromEp
            var offset = startingPageOffset
            while (cur <= targetEp) {
                val end = min(cur + chunkSize - 1, targetEp)
                plans.add(ArcChunkPlan(pageOffset = offset, fromEp = cur, toEp = end))
                cur = end + 1
                offset++
            }
            return plans
        }

        /**
         * Enforces exact character-for-character substring matching, max 4 highlights per bullet,
         * non-overlapping spans, and tie-breaker priority:
         * CRITICAL > TWIST > POWER > CHARACTER > LOCATION.
         */
        fun sanitizeBulletHighlights(
            bulletContent: String,
            rawHighlights: JSONArray?
        ): List<RecapHighlight> {
            if (rawHighlights == null || bulletContent.isBlank()) return emptyList()
            val candidates = mutableListOf<RecapHighlight>()
            for (i in 0 until rawHighlights.length()) {
                val h = rawHighlights.optJSONObject(i) ?: continue
                val text = h.optString("text", h.optString("phrase", "")).trim()
                if (text.length < 2) continue
                // Exact character-for-character substring required by spec.
                if (!bulletContent.contains(text, ignoreCase = false)) continue
                val cat = HighlightCategory.fromKey(h.optString("category", "LOCATION"))
                candidates.add(RecapHighlight(text = text, category = cat))
            }
            if (candidates.isEmpty()) return emptyList()
            // Deduplicate identical substrings keeping highest-priority category.
            val deduped = candidates
                .groupBy { it.text }
                .map { (_, group) -> group.maxBy { it.category.priority } }
                .sortedWith(
                    compareByDescending<RecapHighlight> { it.category.priority }
                        .thenByDescending { it.text.length }
                )

            val occupied = BooleanArray(bulletContent.length)
            val accepted = mutableListOf<RecapHighlight>()
            for (h in deduped) {
                if (accepted.size >= RecapPromptConfig.MAX_HIGHLIGHTS_PER_BULLET) break
                val startIdx = bulletContent.indexOf(h.text, ignoreCase = false)
                if (startIdx < 0) continue
                val endIdx = (startIdx + h.text.length).coerceAtMost(bulletContent.length)
                var overlaps = false
                for (pos in startIdx until endIdx) {
                    if (occupied[pos]) {
                        overlaps = true
                        break
                    }
                }
                if (!overlaps) {
                    for (pos in startIdx until endIdx) occupied[pos] = true
                    accepted.add(h)
                }
            }
            return accepted
        }

        fun encodePageMetadata(
            arcTitle: String,
            statusLine: String,
            nextCheckpointSummary: String,
            bullets: List<RecapBullet>
        ): String {
            val root = JSONObject()
            root.put("schema", 2)
            root.put("arcTitle", arcTitle)
            root.put("statusLine", statusLine)
            root.put("nextCheckpointSummary", nextCheckpointSummary)
            val bArr = JSONArray()
            bullets.forEach { b ->
                val hArr = JSONArray()
                b.highlights.forEach { h ->
                    hArr.put(JSONObject().apply {
                        put("text", h.text)
                        put("category", h.category.jsonKey)
                    })
                }
                bArr.put(JSONObject().apply {
                    put("epRef", b.epRef)
                    put("content", b.content)
                    put("highlights", hArr)
                })
            }
            root.put("bullets", bArr)
            return root.toString()
        }

        fun decodeHighlightsMetadata(rawJson: String?, fallbackTitle: String): ParsedRecapMetadata {
            if (rawJson.isNullOrBlank()) {
                return ParsedRecapMetadata(arcTitle = fallbackTitle)
            }
            return runCatching {
                val trimmed = rawJson.trim()
                if (trimmed.startsWith("[")) {
                    ParsedRecapMetadata(
                        arcTitle = fallbackTitle,
                        legacyHighlights = parseHighlightsArray(JSONArray(trimmed))
                    )
                } else {
                    val obj = JSONObject(trimmed)
                    val title = obj.optString("arcTitle", "").trim().ifBlank { fallbackTitle }
                    val statusLine = obj.optString("statusLine", "").trim()
                    val nextCheckpoint = obj.optString("nextCheckpointSummary", "").trim()
                    val bullets = mutableListOf<RecapBullet>()
                    obj.optJSONArray("bullets")?.let { bArr ->
                        for (i in 0 until bArr.length()) {
                            val b = bArr.optJSONObject(i) ?: continue
                            val content = b.optString("content", "").trim()
                            if (content.isBlank()) continue
                            bullets.add(
                                RecapBullet(
                                    epRef = b.optString("epRef", "").trim(),
                                    content = content,
                                    highlights = sanitizeBulletHighlights(content, b.optJSONArray("highlights"))
                                )
                            )
                        }
                    }
                    val legacy = obj.optJSONArray("highlights")?.let { parseHighlightsArray(it) }.orEmpty()
                    ParsedRecapMetadata(
                        arcTitle = title,
                        statusLine = statusLine,
                        nextCheckpointSummary = nextCheckpoint,
                        bullets = bullets,
                        legacyHighlights = legacy
                    )
                }
            }.getOrDefault(ParsedRecapMetadata(arcTitle = fallbackTitle))
        }

        private fun parseHighlightsArray(arr: JSONArray): List<RecapHighlight> = buildList {
            for (i in 0 until arr.length()) {
                val h = arr.optJSONObject(i) ?: continue
                val text = h.optString("text", h.optString("phrase", "")).trim()
                if (text.isNotEmpty()) {
                    add(
                        RecapHighlight(
                            text = text,
                            category = HighlightCategory.fromKey(h.optString("category", "LOCATION"))
                        )
                    )
                }
            }
        }
    }
}
