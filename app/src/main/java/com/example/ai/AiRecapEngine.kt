package com.example.ai

import android.content.Context
import android.util.Log
import com.example.ai.RecapPromptConfig.HighlightCategory
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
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

private const val TAG = "AiRecapEngine"

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]+")
private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
private val STREAM_EP_REF_REGEX = Regex("\"epRef\"\\s*:\\s*\"((?:Ep|Ch|Part|Act)\\s*\\d+)\"", RegexOption.IGNORE_CASE)
private val EP_NUMBER_REGEX = Regex("(?:Ep|Episode|Ch|Chapter)\\s*0*(\\d+)", RegexOption.IGNORE_CASE)
private val PAIRED_NAME_SPLIT_REGEX = Regex("\\s+(?:and|&|or)\\s+|\\s*,\\s*", RegexOption.IGNORE_CASE)

private val GENERIC_HIGHLIGHT_STOP_PHRASES = setOf(
    "public phone booth",
    "phone booth",
    "monstrous creatures",
    "monstrous creature",
    "dangerous chain of events",
    "chain of events",
    "secret mission",
    "strange voice",
    "new threat",
    "final battle",
    "shocking truth",
    "turning point",
    "mysterious power",
    "hidden truth",
    "secret organization",
    "dark past",
    "deadly trap",
    "intense battle",
    "unexpected twist",
    "strange events",
    "mysterious stranger",
    "powerful enemy",
    "new ally",
    "new enemy",
    "key clue",
    "sudden attack",
    "first encounter",
    "true identity",
    "desperate battle",
    "high stakes",
    "ominous warning"
)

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
    val highlightsJson: String,
    val introducedNames: Set<String> = emptySet()
)

data class ParsedRecapMetadata(
    val arcTitle: String,
    val statusLine: String = "",
    val nextCheckpointSummary: String = "",
    val spoilerMode: SpoilerMode = SpoilerMode.FULL,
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
 * - Primary: gemini-4-hydrogen (ThinkingLevel.LOW, generous 90s timeout)
 * - Failover: gemini-3.5-flash-lite (ThinkingLevel.MINIMAL, generous 120s timeout)
 * - Enforces per-episode bullets (no bundled ranges), first-mention full canonical names,
 *   spoiler mode compliance, exact substring highlights, paired-name splitting,
 *   generic-phrase filtering, and priority tie-breaking.
 */
class AiRecapEngine(private val appContext: Context? = null) {

    private val highlightSchema: Schema = Schema.obj(
        mapOf(
            "text" to Schema.string("Exact single-entity character-for-character substring of bullet.content. Split paired names and factions."),
            "category" to Schema.string("One of: CHARACTER, TWIST, POWER, CRITICAL, LOCATION")
        )
    )

    private val bulletSchema: Schema = Schema.obj(
        mapOf(
            "epRef" to Schema.string("Single episode/chapter label, e.g. Ep 1, Ep 2, Ch 3. Never bundle ranges."),
            "content" to Schema.string("1-2 crisp sentences (15-32 words). Use full canonical names on first mention."),
            "highlights" to Schema.array(highlightSchema)
        )
    )

    private val pageSchema: Schema = Schema.obj(
        mapOf(
            "pageIndex" to Schema.integer("1-based page index"),
            "arcTitle" to Schema.string("Concise arc/batch heading (3-6 words)"),
            "fromEp" to Schema.integer("First episode/chapter covered by this page"),
            "toEp" to Schema.integer("Last episode/chapter covered by this page"),
            "statusLine" to Schema.string("1 concise line showing where the story stands at toEp"),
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
            "nextCheckpointSummary" to Schema.string("2-3 crisp lines including introduced full character names for continuity"),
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
                temperature = 0.25f
                maxOutputTokens = 8192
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
     * Generates checkpointed per-episode recap page(s) for [fromEp..toEp] with generous timeouts,
     * live streaming phase callbacks ("Writing Ep X…"), exact 3-step retry backoff, and
     * automatic failover to gemini-3.5-flash-lite on transient errors.
     */
    suspend fun generateArcChunkPages(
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
        spoilerMode: SpoilerMode = SpoilerMode.FULL,
        seriesSynopsis: String,
        verifiedEpisodes: List<VerifiedEpisodeInfo>,
        previousRecapSummary: String?,
        previouslyIntroducedNames: Set<String> = emptySet(),
        onProgressPhase: ((String) -> Unit)? = null
    ): List<RecapPagePayload> {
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
            spoilerMode = spoilerMode,
            seriesSynopsis = seriesSynopsis,
            verifiedEpisodesChunk = verifiedEpisodes,
            previousRecapSummary = previousRecapSummary,
            previouslyIntroducedNames = previouslyIntroducedNames
        )

        val backoffSchedule = listOf(2_000L, 5_000L, 12_000L)
        var lastError: Throwable? = null
        for (attempt in 0..backoffSchedule.size) {
            currentCoroutineContext().ensureActive()
            try {
                val rawJson = runWithFallback(prompt, onProgressPhase)
                return parseChunkPages(
                    rawJson = rawJson,
                    fromEp = fromEp,
                    toEp = toEp,
                    overallCutoffEp = overallCutoffEp,
                    unitWord = unitWord,
                    language = language,
                    spoilerMode = spoilerMode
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
                onProgressPhase?.invoke("Fetching episodes…")
                delay(backoffMs)
            }
        }
        throw lastError ?: IllegalStateException("Recap generation failed")
    }

    /** Backwards-compatible single-payload wrapper. */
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
        spoilerMode: SpoilerMode = SpoilerMode.FULL,
        seriesSynopsis: String,
        verifiedEpisodes: List<VerifiedEpisodeInfo>,
        previousRecapSummary: String?
    ): RecapPagePayload = generateArcChunkPages(
        title = title,
        source = source,
        providerId = providerId,
        mediaType = mediaType,
        originCountry = originCountry,
        seasonNumber = seasonNumber,
        fromEp = fromEp,
        toEp = toEp,
        overallCutoffEp = overallCutoffEp,
        isPartial = isPartial,
        unitWord = unitWord,
        language = language,
        spoilerMode = spoilerMode,
        seriesSynopsis = seriesSynopsis,
        verifiedEpisodes = verifiedEpisodes,
        previousRecapSummary = previousRecapSummary
    ).first()

    private suspend fun runWithFallback(
        prompt: String,
        onProgressPhase: ((String) -> Unit)?
    ): String {
        try {
            return withTimeout(RecapPromptConfig.PRIMARY_TIMEOUT_MS) {
                streamToText(primaryModel, prompt, onProgressPhase)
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
            streamToText(fallbackModel, prompt, onProgressPhase)
        }
    }

    private suspend fun streamToText(
        model: GenerativeModel,
        prompt: String,
        onProgressPhase: ((String) -> Unit)?
    ): String {
        val sb = StringBuilder()
        var lastEmittedEpRef: String? = null
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                sb.append(delta)
                if (onProgressPhase != null) {
                    val tailStart = (sb.length - 220).coerceAtLeast(0)
                    val tail = sb.substring(tailStart)
                    val latestRef = STREAM_EP_REF_REGEX.findAll(tail).lastOrNull()?.groupValues?.getOrNull(1)
                    if (latestRef != null && latestRef != lastEmittedEpRef) {
                        lastEmittedEpRef = latestRef
                        onProgressPhase("Writing $latestRef…")
                    }
                }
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

    private fun normalizeEpRefLabel(raw: String, fallback: String, unitWord: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return fallback
        val singleMatch = Regex("^(?:episode|ep\\.?)\\s*0*(\\d+)$", RegexOption.IGNORE_CASE).matchEntire(trimmed)
        if (singleMatch != null) return "$unitWord ${singleMatch.groupValues[1]}"
        val chMatch = Regex("^(?:chapter|ch\\.?)\\s*0*(\\d+)$", RegexOption.IGNORE_CASE).matchEntire(trimmed)
        if (chMatch != null) return "$unitWord ${chMatch.groupValues[1]}"
        return trimmed
    }

    private data class ParsedPageCandidate(
        val fromEp: Int,
        val toEp: Int,
        val arcTitle: String,
        val statusLine: String,
        val bullets: List<RecapBullet>,
        val orderIndex: Int
    )

    private fun parseChunkPages(
        rawJson: String,
        fromEp: Int,
        toEp: Int,
        overallCutoffEp: Int,
        unitWord: String,
        language: RecapLanguage,
        spoilerMode: SpoilerMode
    ): List<RecapPagePayload> {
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

        // Strict upper-bound progress cutoff validation.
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
                    val rawRef = sanitizeDevanagariIfHing(bObj.optString("epRef", "").trim(), language)
                    val epRef = normalizeEpRefLabel(rawRef, "$unitWord ${(pFrom + bIdx).coerceAtMost(pTo)}", unitWord)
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

        // Deduplicate overlapping fromEp..toEp ranges keeping highest-signal (tie-break latest).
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
        if (orderedPages.isEmpty()) {
            throw IllegalStateException("Model returned no structured recap bullets for $fallbackTitle.")
        }

        // Split any overly dense page (> 6 individual bullets) into clean 5-episode batch cards.
        val normalizedPages = mutableListOf<ParsedPageCandidate>()
        orderedPages.forEach { candidate ->
            if (candidate.bullets.size <= RecapPromptConfig.EPISODES_PER_PAGE + 1) {
                normalizedPages.add(candidate)
            } else {
                val slices = candidate.bullets.chunked(RecapPromptConfig.EPISODES_PER_PAGE)
                slices.forEachIndexed { sliceIdx, subBullets ->
                    val firstNum = EP_NUMBER_REGEX.find(subBullets.first().epRef)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        ?: (candidate.fromEp + sliceIdx * RecapPromptConfig.EPISODES_PER_PAGE).coerceAtMost(candidate.toEp)
                    val lastNum = EP_NUMBER_REGEX.find(subBullets.last().epRef)?.groupValues?.getOrNull(1)?.toIntOrNull()
                        ?: (firstNum + subBullets.size - 1).coerceAtMost(candidate.toEp)
                    normalizedPages.add(
                        candidate.copy(
                            fromEp = firstNum.coerceIn(safeFromEp, safeToEp),
                            toEp = lastNum.coerceIn(firstNum.coerceIn(safeFromEp, safeToEp), safeToEp),
                            arcTitle = if (slices.size > 1 && candidate.arcTitle.isNotBlank()) {
                                "${candidate.arcTitle} (${sliceIdx + 1})"
                            } else candidate.arcTitle,
                            bullets = subBullets
                        )
                    )
                }
            }
        }

        return normalizedPages.mapIndexed { idx, page ->
            val pRangeTitle = if (page.fromEp == page.toEp) "$unitWord ${page.fromEp}" else "$unitWord ${page.fromEp}–${page.toEp}"
            val resolvedArcTitle = page.arcTitle.ifBlank { pRangeTitle }
            val resolvedStatusLine = page.statusLine
            val checkpointNote = if (idx == normalizedPages.lastIndex) nextCheckpointSummary else ""
            val introduced = page.bullets
                .flatMap { it.highlights }
                .filter { it.category == HighlightCategory.CHARACTER }
                .map { it.text.trim() }
                .filter { it.length >= 2 }
                .toSet()

            val formattedText = buildString {
                if (resolvedStatusLine.isNotBlank()) {
                    appendLine(resolvedStatusLine)
                }
                page.bullets.forEachIndexed { bIdx, b ->
                    if (bIdx > 0) append('\n')
                    append("• [${b.epRef}] ${b.content}")
                }
            }.trim()

            val metaJson = encodePageMetadata(
                arcTitle = resolvedArcTitle,
                statusLine = resolvedStatusLine,
                nextCheckpointSummary = checkpointNote,
                bullets = page.bullets,
                spoilerMode = spoilerMode
            )

            RecapPagePayload(
                fromEp = page.fromEp,
                toEp = page.toEp,
                arcTitle = resolvedArcTitle,
                statusLine = resolvedStatusLine,
                bullets = page.bullets,
                nextCheckpointSummary = checkpointNote,
                formattedText = formattedText,
                highlightsJson = metaJson,
                introducedNames = introduced
            )
        }
    }

    companion object {
        const val FIREBASE_NOT_READY_MESSAGE =
            "AI Recap is unavailable because Firebase isn't initialized for this build. Your manual notes are safe."

        /**
         * Stable pageIndex namespaces guarantee AI recaps NEVER collide with Manual notes
         * (pageIndex >= 0), another language, or the other SpoilerMode.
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
            val suffix = if (spoilerMode == SpoilerMode.SPOILER_FREE) "_sf" else ""
            return "${itemId}_ai_${language.code}${suffix}_${pageOffset.coerceAtLeast(0)}"
        }

        /**
         * Splits [startFromEp..targetEp] into per-episode focused chunks.
         * - 1..30 eps: 5 eps/call -> instant checkpointed arc cards with crisp per-episode accuracy.
         * - 31..100 eps: 10 eps/call (split into 5-ep cards after parse).
         * - 100+ eps: 15 eps/call (split into 5-ep cards after parse).
         */
        fun planArcChunks(
            startFromEp: Int,
            targetEp: Int,
            startingPageOffset: Int
        ): List<ArcChunkPlan> {
            if (targetEp < startFromEp || targetEp <= 0) return emptyList()
            val chunkSize = when {
                targetEp <= 30 -> RecapPromptConfig.CHUNK_SIZE_SHORT
                targetEp <= 100 -> RecapPromptConfig.CHUNK_SIZE_MEDIUM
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
         * Enforces:
         * - Exact character-for-character substring matching
         * - Generic stop-phrase rejection (no "public phone booth", "monstrous creatures", etc.)
         * - Automatic splitting of paired CHARACTER spans ("Oboro and Kabuto" -> "Oboro", "Kabuto")
         * - Non-overlapping spans with priority CRITICAL > TWIST > POWER > CHARACTER > LOCATION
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
                val cat = HighlightCategory.fromKey(h.optString("category", "LOCATION"))

                // Split paired character names automatically into separate CHARACTER spans.
                if (cat == HighlightCategory.CHARACTER && PAIRED_NAME_SPLIT_REGEX.containsMatchIn(text)) {
                    val parts = text.split(PAIRED_NAME_SPLIT_REGEX)
                        .map { it.trim().trimEnd('.', ',', ';', ':') }
                        .filter { it.length >= 2 && bulletContent.contains(it, ignoreCase = false) && !isGenericPhrase(it) }
                    if (parts.size >= 2) {
                        parts.forEach { part ->
                            candidates.add(RecapHighlight(text = part, category = HighlightCategory.CHARACTER))
                        }
                        continue
                    }
                }

                if (isGenericPhrase(text)) continue
                if (!bulletContent.contains(text, ignoreCase = false)) continue
                candidates.add(RecapHighlight(text = text, category = cat))
            }
            if (candidates.isEmpty()) return emptyList()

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

        private fun isGenericPhrase(text: String): Boolean {
            val normalized = text.lowercase()
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
            if (normalized.length < 2) return true
            if (normalized in GENERIC_HIGHLIGHT_STOP_PHRASES) return true
            if (GENERIC_HIGHLIGHT_STOP_PHRASES.any { it.length >= 10 && normalized.contains(it) }) return true
            return false
        }

        fun encodePageMetadata(
            arcTitle: String,
            statusLine: String,
            nextCheckpointSummary: String,
            bullets: List<RecapBullet>,
            spoilerMode: SpoilerMode = SpoilerMode.FULL
        ): String {
            val root = JSONObject()
            root.put("schema", 3)
            root.put("spoilerMode", spoilerMode.code)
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
                    val spoilerMode = SpoilerMode.fromCode(obj.optString("spoilerMode", SpoilerMode.FULL.code))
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
                        spoilerMode = spoilerMode,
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
                if (text.isNotEmpty() && !isGenericPhrase(text)) {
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
