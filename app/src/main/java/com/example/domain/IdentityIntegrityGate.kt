package com.example.domain

import com.example.data.remote.UnifiedMediaSummary
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

enum class IdentityRejectReason {
    MEDIA_TYPE_MISMATCH,
    TITLE_MISMATCH,
    YEAR_MISMATCH
}

data class IdentityCheckResult(
    val isVerified: Boolean,
    val confidence: Float,
    val reason: IdentityRejectReason? = null,
    val detail: String = ""
)

data class QuarantineRecord(
    val canonicalKey: String,
    val expectedTitle: String,
    val receivedTitle: String,
    val reason: String,
    val detectedAtMs: Long,
    val catalogVersion: Int,
    val recheckAttempts: Int = 0,
    val lastRecheckAtMs: Long = 0L
) {
    fun shouldRecheck(nowMs: Long, currentCatalogVersion: Int): Boolean {
        if (currentCatalogVersion > catalogVersion) return true
        if (recheckAttempts >= 1) return false
        return (nowMs - maxOf(detectedAtMs, lastRecheckAtMs)) >= IdentityIntegrityGate.RECHECK_COOLDOWN_MS
    }

    fun toJson(): String = JSONObject().apply {
        put("canonicalKey", canonicalKey)
        put("expectedTitle", expectedTitle)
        put("receivedTitle", receivedTitle)
        put("reason", reason)
        put("detectedAtMs", detectedAtMs)
        put("catalogVersion", catalogVersion)
        put("recheckAttempts", recheckAttempts)
        put("lastRecheckAtMs", lastRecheckAtMs)
    }.toString()

    companion object {
        fun fromJson(raw: String?): QuarantineRecord? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val o = JSONObject(raw)
                QuarantineRecord(
                    canonicalKey = o.optString("canonicalKey"),
                    expectedTitle = o.optString("expectedTitle"),
                    receivedTitle = o.optString("receivedTitle"),
                    reason = o.optString("reason"),
                    detectedAtMs = o.optLong("detectedAtMs", 0L),
                    catalogVersion = o.optInt("catalogVersion", 1),
                    recheckAttempts = o.optInt("recheckAttempts", 0),
                    lastRecheckAtMs = o.optLong("lastRecheckAtMs", 0L)
                )
            }.getOrNull()
        }
    }
}

/**
 * Global Identity Integrity Gate protecting ALL franchises (MCU, DC, Star Wars, Naruto,
 * One Piece, JJK, etc.) and ALL providers (TMDB & AniList) from silent ID typos, reassigned IDs,
 * or bad cross-API artwork fallbacks.
 */
object IdentityIntegrityGate {
    const val RECHECK_COOLDOWN_MS = 24L * 60L * 60_000L
    const val QUARANTINE_SETTING_PREFIX = "quarantined_mismatch:"

    private val FILLER_TOKENS = setOf("the", "a", "an", "of", "and", "part", "season", "vol", "volume", "cour", "tv", "movie", "film", "series", "marvels")

    fun verifyProviderMatch(
        expectedTitle: String,
        expectedMediaType: String,
        expectedReleaseDate: String = "",
        expectedAltTitles: List<String> = emptyList(),
        candidate: UnifiedMediaSummary
    ): IdentityCheckResult {
        // 1. Broad media-type compatibility (never let a movie overwrite a TV series or manga overwrite anime)
        val expFamily = broadFamily(expectedMediaType)
        val candFamily = broadFamily(UniversalSearchEngine.resolveMediaType(candidate))
        if (expFamily != candFamily) {
            return IdentityCheckResult(
                isVerified = false,
                confidence = 0f,
                reason = IdentityRejectReason.MEDIA_TYPE_MISMATCH,
                detail = "Expected $expFamily but provider returned $candFamily for '${candidate.title}'"
            )
        }

        // If the expected title is empty (brand new manual entry by ID), accept after type check
        if (expectedTitle.isBlank()) {
            return IdentityCheckResult(isVerified = true, confidence = 0.8f, detail = "No expected title constraint")
        }

        // 2. Title / alias similarity across expected titles vs candidate titles (English, Romaji, altTitles)
        val expectedPool = (listOf(expectedTitle) + expectedAltTitles)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        val candidatePool = (listOfNotNull(candidate.title, candidate.englishTitle, candidate.romajiTitle) + candidate.altTitles)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        var bestSim = 0f
        for (exp in expectedPool) {
            for (cand in candidatePool) {
                val sim = titleSimilarity(exp, cand)
                if (sim > bestSim) bestSim = sim
                if (bestSim >= 0.99f) break
            }
            if (bestSim >= 0.99f) break
        }

        if (bestSim < 0.55f) {
            return IdentityCheckResult(
                isVerified = false,
                confidence = bestSim,
                reason = IdentityRejectReason.TITLE_MISMATCH,
                detail = "Title mismatch: expected '$expectedTitle', received '${candidate.title}' (sim=${"%.2f".format(Locale.US, bestSim)})"
            )
        }

        // 3. Release year sanity (tolerant of ±2 years for production delays; blocks unrelated remakes/entries)
        val expYear = UniversalSearchEngine.extractYear(expectedReleaseDate)
        val candYear = UniversalSearchEngine.extractYear(candidate.releaseDate)
        if (expYear != null && candYear != null) {
            val diff = abs(expYear - candYear)
            if (diff >= 4 && bestSim < 0.92f) {
                return IdentityCheckResult(
                    isVerified = false,
                    confidence = bestSim * 0.5f,
                    reason = IdentityRejectReason.YEAR_MISMATCH,
                    detail = "Year mismatch: expected $expYear, received $candYear for '${candidate.title}'"
                )
            }
            if (diff >= 10 && bestSim < 0.99f) {
                return IdentityCheckResult(
                    isVerified = false,
                    confidence = bestSim * 0.4f,
                    reason = IdentityRejectReason.YEAR_MISMATCH,
                    detail = "Large year gap: expected $expYear, received $candYear for '${candidate.title}'"
                )
            }
        }

        return IdentityCheckResult(
            isVerified = true,
            confidence = bestSim,
            detail = "Verified '${candidate.title}' (sim=${"%.2f".format(Locale.US, bestSim)})"
        )
    }

    /** Stricter verification gate for cross-API poster/backdrop recovery. */
    fun verifyFallbackArtwork(
        expectedTitle: String,
        expectedMediaType: String,
        expectedReleaseDate: String = "",
        expectedAltTitles: List<String> = emptyList(),
        candidate: UnifiedMediaSummary
    ): IdentityCheckResult {
        val base = verifyProviderMatch(expectedTitle, expectedMediaType, expectedReleaseDate, expectedAltTitles, candidate)
        if (!base.isVerified) return base
        return if (base.confidence >= 0.72f) {
            base
        } else {
            IdentityCheckResult(
                isVerified = false,
                confidence = base.confidence,
                reason = IdentityRejectReason.TITLE_MISMATCH,
                detail = "Fallback artwork rejected due to low title confidence (${"%.2f".format(Locale.US, base.confidence)}) for '${candidate.title}'"
            )
        }
    }

    /**
     * Strict gate for optional timeline extras (OVA, OAD, ONA, Special, Recap, Filler, One-Shot, Side Story).
     * Rejects unrelated franchises, wrong media families, suspicious episode counts, or blank titles
     * rather than silently attaching bad data to a franchise timeline.
     */
    fun verifyTimelineExtra(
        franchiseName: String,
        franchiseAliases: List<String> = emptyList(),
        expectedMediaFamily: String,
        candidateTitle: String,
        candidateFormat: String,
        candidateMediaType: String,
        candidateEpisodeCount: Int? = null,
        explicitBlueprintMember: Boolean = false
    ): IdentityCheckResult {
        val cleanTitle = candidateTitle.trim()
        if (cleanTitle.isBlank()) {
            return IdentityCheckResult(
                isVerified = false,
                confidence = 0f,
                reason = IdentityRejectReason.TITLE_MISMATCH,
                detail = "Extra has blank title"
            )
        }
        // Reject impossible episode counts for known short extra formats (e.g. an OVA with 500 eps is bad data)
        val fmt = candidateFormat.trim().uppercase(Locale.ROOT)
        if (candidateEpisodeCount != null && fmt in setOf("OVA", "OAD", "SPECIAL", "RECAP", "ONE_SHOT") && candidateEpisodeCount > 120) {
            return IdentityCheckResult(
                isVerified = false,
                confidence = 0f,
                reason = IdentityRejectReason.MEDIA_TYPE_MISMATCH,
                detail = "Suspicious episode count ($candidateEpisodeCount) for $fmt '$cleanTitle'"
            )
        }
        val candFamily = broadFamily(candidateMediaType)
        val expFamily = broadFamily(expectedMediaFamily)
        // Movies may belong inside show/anime timelines and series inside movie franchises; block manga <-> video mix-ups
        if ((expFamily == "manga") != (candFamily == "manga")) {
            return IdentityCheckResult(
                isVerified = false,
                confidence = 0f,
                reason = IdentityRejectReason.MEDIA_TYPE_MISMATCH,
                detail = "Extra media family mismatch: expected $expFamily, got $candFamily for '$cleanTitle'"
            )
        }
        if (explicitBlueprintMember) {
            return IdentityCheckResult(
                isVerified = true,
                confidence = 0.96f,
                detail = "Verified blueprint member '$cleanTitle'"
            )
        }
        // For live-graph extras, require recognizable franchise token overlap against parent franchise name/aliases
        val franchisePool = (listOf(franchiseName) + franchiseAliases)
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (franchisePool.isEmpty()) {
            return IdentityCheckResult(isVerified = false, confidence = 0f, reason = IdentityRejectReason.TITLE_MISMATCH, detail = "Missing franchise identity")
        }
        val candNorm = UniversalSearchEngine.normalizeForMatch(cleanTitle)
        val candTokens = significantTokens(candNorm)
        var best = 0f
        for (fp in franchisePool) {
            val sim = titleSimilarity(fp, cleanTitle)
            if (sim > best) best = sim
            val fpNorm = UniversalSearchEngine.normalizeForMatch(fp)
            val fpTokens = significantTokens(fpNorm)
            if (fpTokens.isNotEmpty() && candTokens.isNotEmpty()) {
                val overlap = fpTokens.intersect(candTokens).size.toFloat() / fpTokens.size.toFloat()
                val contained = candNorm.contains(fpNorm) && fpNorm.length >= 4
                if (contained) best = maxOf(best, 0.85f)
                else if (overlap >= 0.6f) best = maxOf(best, 0.68f)
            }
        }
        return if (best >= 0.55f) {
            IdentityCheckResult(isVerified = true, confidence = best, detail = "Verified extra '$cleanTitle' for '$franchiseName'")
        } else {
            IdentityCheckResult(
                isVerified = false,
                confidence = best,
                reason = IdentityRejectReason.TITLE_MISMATCH,
                detail = "Unverified extra '$cleanTitle' rejected for franchise '$franchiseName' (score=${"%.2f".format(Locale.US, best)})"
            )
        }
    }

    fun broadFamily(rawMediaType: String): String = when (rawMediaType.trim().lowercase(Locale.ROOT)) {
        "movie", "film" -> "movie"
        "manga", "manhwa", "manhua", "novel", "light_novel" -> "manga"
        else -> "show" // anime & live-action TV series unify safely across AniList <-> TMDB
    }

    fun titleSimilarity(aRaw: String, bRaw: String): Float {
        val aNorm = UniversalSearchEngine.normalizeForMatch(aRaw)
        val bNorm = UniversalSearchEngine.normalizeForMatch(bRaw)
        if (aNorm.isEmpty() || bNorm.isEmpty()) return 0f
        val aCompact = aNorm.replace(" ", "")
        val bCompact = bNorm.replace(" ", "")
        if (aNorm == bNorm || aCompact == bCompact) return 1.0f

        // Strong compact prefix/containment (handles "VisionQuest" vs "Vision Quest: Season 1", "JJK" vs subtitle)
        val shorterCompact = if (aCompact.length <= bCompact.length) aCompact else bCompact
        val longerCompact = if (aCompact.length <= bCompact.length) bCompact else aCompact
        if (shorterCompact.length >= 6 && longerCompact.startsWith(shorterCompact)) {
            val ratio = shorterCompact.length.toFloat() / longerCompact.length.toFloat()
            return (0.72f + ratio * 0.25f).coerceAtMost(0.97f)
        }
        if (shorterCompact.length >= 7 && longerCompact.contains(shorterCompact)) {
            val ratio = shorterCompact.length.toFloat() / longerCompact.length.toFloat()
            if (ratio >= 0.55f) return (0.65f + ratio * 0.28f).coerceAtMost(0.93f)
        }

        // Token Jaccard & significant-word overlap
        val aTokens = significantTokens(aNorm)
        val bTokens = significantTokens(bNorm)
        if (aTokens.isNotEmpty() && bTokens.isNotEmpty()) {
            val inter = aTokens.intersect(bTokens).size.toFloat()
            val union = aTokens.union(bTokens).size.toFloat()
            val jaccard = inter / union
            val minSize = min(aTokens.size, bTokens.size).toFloat()
            val containment = inter / minSize
            if (jaccard >= 0.65f) return jaccard.coerceAtLeast(0.75f)
            if (minSize >= 2f && containment >= 0.99f && (inter / maxOf(aTokens.size, bTokens.size).toFloat()) >= 0.5f) {
                return 0.78f
            }
            if (jaccard >= 0.45f) return jaccard
        }

        // Small edit-distance tolerance for spelling variants on titles len >= 6
        if (shorterCompact.length >= 6 && kotlin.math.abs(aCompact.length - bCompact.length) <= 2) {
            val d = levenshtein(aCompact, bCompact, maxDist = 2)
            if (d <= 2) {
                return (1.0f - (d.toFloat() / longerCompact.length.toFloat())).coerceAtLeast(0.72f)
            }
        }
        return 0f
    }

    private fun significantTokens(norm: String): Set<String> {
        val raw = norm.split(" ").filter { it.isNotBlank() }
        val filtered = raw.filter { it !in FILLER_TOKENS }.toSet()
        return filtered.ifEmpty { raw.toSet() }
    }

    private fun levenshtein(a: String, b: String, maxDist: Int): Int {
        if (a == b) return 0
        if (abs(a.length - b.length) > maxDist) return maxDist + 1
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                val v = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > maxDist) return maxDist + 1
            curr.copyInto(prev)
        }
        return prev[b.length]
    }
}
