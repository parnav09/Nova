package com.example.ai

import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
import com.example.data.local.SeasonUnitEntity
import com.example.data.local.VaultWorkView
import com.example.domain.NovaTextUtils

/**
 * Immutable identity lock bound to every `recap_job_queue` row, Gemini prompt payload,
 * in-flight REST request, and atomic Room commit transaction.
 * Guarantees zero cross-show, cross-unit, cross-stream, or cross-generation mixing.
 */
data class RecapIdentityKey(
    val workId: String,
    val primarySource: String,
    val primaryProviderId: String,
    val canonicalTitle: String,
    val unitId: String,
    val seasonNumber: Int,
    val partNumber: Int,
    val episodeOffset: Int,
    val chunkStart: Int,
    val chunkEnd: Int,
    val storageKey: String,
    val generationId: Long
) {
    val language: RecapLanguage
        get() = RecapLanguage.fromCode(storageKey)

    val spoilerMode: SpoilerMode
        get() = SpoilerMode.fromStorageKey(storageKey)

    val normalizedCanonicalTitle: String
        get() = NovaTextUtils.normalizeTitle(canonicalTitle)

    fun matchesEcho(echoWorkId: String?, echoTitle: String?, echoFrom: Int?, echoTo: Int?): Boolean {
        if (!echoWorkId.isNullOrBlank() && echoWorkId.trim() != workId) return false
        if (!echoTitle.isNullOrBlank()) {
            val expectedNorm = normalizedCanonicalTitle
            val actualNorm = NovaTextUtils.normalizeTitle(echoTitle)
            if (expectedNorm.isNotEmpty() && actualNorm.isNotEmpty() &&
                actualNorm != expectedNorm &&
                !actualNorm.contains(expectedNorm) &&
                !expectedNorm.contains(actualNorm)
            ) {
                return false
            }
        }
        if (echoFrom != null && echoFrom > 0 && echoFrom != chunkStart) return false
        if (echoTo != null && echoTo > 0 && echoTo != chunkEnd) return false
        return true
    }

    companion object {
        const val CATEGORY_RECAP_PAUSED = "recap_job_paused"

        fun healthHashFor(workId: String, storageKey: String): String =
            "recap_paused:${workId}:${storageKey.lowercase()}"
    }
}

object RecapJobState {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val PAUSED_RATE_LIMIT = "PAUSED_RATE_LIMIT"
    const val PAUSED_QUOTA = "PAUSED_QUOTA"
    const val PAUSED_OFFLINE = "PAUSED_OFFLINE"
    const val PAUSED_AUTH = "PAUSED_AUTH"
    const val PAUSED_FORMAT_ERROR = "PAUSED_FORMAT_ERROR"
    const val COMPLETED = "COMPLETED"
    const val CANCELLED = "CANCELLED"

    val pausedStates: Set<String> = setOf(
        PAUSED_RATE_LIMIT,
        PAUSED_QUOTA,
        PAUSED_OFFLINE,
        PAUSED_AUTH,
        PAUSED_FORMAT_ERROR
    )

    val activeStates: Set<String> = pausedStates + setOf(QUEUED, RUNNING)
}

enum class RecapFailureKind {
    TRANSIENT_429,
    QUOTA_EXHAUSTED,
    AUTH_INVALID,
    MODEL_UNAVAILABLE,
    OFFLINE_OR_TIMEOUT,
    CONTENT_OR_PARSE_ERROR
}

enum class RecapTone(val code: String, val label: String) {
    CRISP("crisp", "Crisp"),
    CINEMATIC("cinematic", "Cinematic"),
    DEEP_LORE("deep_lore", "Deep Lore");

    companion object {
        fun fromCode(raw: String?): RecapTone = when (raw?.trim()?.lowercase()) {
            "crisp" -> CRISP
            "deep_lore", "deep" -> DEEP_LORE
            else -> CINEMATIC
        }
    }
}

/**
 * Planned chunk slice bound cleanly to a single [SeasonUnitEntity] boundary
 * (so split-cours and season transitions never merge across units).
 */
data class RecapChunkSlice(
    val unitId: String,
    val seasonNumber: Int,
    val partNumber: Int,
    val episodeOffset: Int,
    val chunkStart: Int,
    val chunkEnd: Int,
    val crossesSeasonBoundary: Boolean,
    val isRetrySmaller: Boolean = false
)

object RecapChunkPlanner {

    fun chunkSizeFor(mediaType: String, subtype: String, isRetrySmaller: Boolean = false): Int {
        val mt = mediaType.trim().lowercase()
        val sub = subtype.trim().lowercase()
        return when {
            mt == "movie" -> 1
            mt == "manga" || sub in setOf("manga", "manhwa", "manhua") -> if (isRetrySmaller) 8 else 10
            sub == "kdrama" || sub.contains("korean") -> if (isRetrySmaller) 2 else 3
            else -> if (isRetrySmaller) 4 else 5
        }
    }

    /**
     * Plans the exact next single chunk slice `[fromCount..chunkEnd]` honoring
     * media-aware chunk sizes and splitting cleanly at [SeasonUnitEntity] boundaries.
     */
    fun planNextChunk(
        work: VaultWorkView,
        fromCount: Int,
        targetCount: Int,
        isRetrySmaller: Boolean = false
    ): RecapChunkSlice {
        val activeUnit = work.activeUnit
        if (work.isMovie) {
            return RecapChunkSlice(
                unitId = activeUnit?.unitId ?: "${work.workId}_movie",
                seasonNumber = activeUnit?.seasonNumber ?: 1,
                partNumber = activeUnit?.partNumber ?: 0,
                episodeOffset = 0,
                chunkStart = 1,
                chunkEnd = 1,
                crossesSeasonBoundary = false,
                isRetrySmaller = isRetrySmaller
            )
        }
        val safeStart = fromCount.coerceAtLeast(1)
        val safeTarget = targetCount.coerceAtLeast(safeStart)
        val maxChunk = chunkSizeFor(work.mediaType, work.subtype, isRetrySmaller)
        val sortedUnits = work.units.sortedWith(
            compareBy({ it.seasonNumber }, { it.partNumber }, { it.sortOrder })
        )
        // Find unit matching the active unit's offset range, or fall back to active unit
        val unitForStart: SeasonUnitEntity? = activeUnit ?: sortedUnits.lastOrNull()
        val unitOffset = unitForStart?.episodeOffset ?: 0
        val unitLocalEndCap = unitForStart?.totalEpisodes?.takeIf { it > 0 }?.let { it + unitOffset }
        val rawEnd = (safeStart + maxChunk - 1).coerceAtMost(safeTarget)
        val clampedEnd = if (unitLocalEndCap != null && safeStart <= unitLocalEndCap && rawEnd > unitLocalEndCap) {
            unitLocalEndCap
        } else {
            rawEnd
        }
        val crossesBoundary = safeStart == 1 && (unitForStart?.seasonNumber ?: 1) > 1
        return RecapChunkSlice(
            unitId = unitForStart?.unitId ?: "${work.workId}_s${work.season}_p${work.partNumber}",
            seasonNumber = unitForStart?.seasonNumber ?: work.season,
            partNumber = unitForStart?.partNumber ?: work.partNumber,
            episodeOffset = unitOffset,
            chunkStart = safeStart,
            chunkEnd = clampedEnd,
            crossesSeasonBoundary = crossesBoundary,
            isRetrySmaller = isRetrySmaller
        )
    }

    /**
     * Builds the strict ordered 4-stream priority list for a user progress update:
     * P1: active (language, spoilerMode)
     * P2: same language, opposite spoilerMode
     * P3: secondary language, FULL
     * P4: secondary language, SPOILER_FREE
     */
    fun orderedStreams(
        activeLanguage: RecapLanguage,
        activeSpoilerMode: SpoilerMode,
        allFourStreams: Boolean
    ): List<Pair<RecapLanguage, SpoilerMode>> {
        val primary = activeLanguage to activeSpoilerMode
        if (!allFourStreams) return listOf(primary)
        val oppositeSpoiler = if (activeSpoilerMode == SpoilerMode.FULL) SpoilerMode.SPOILER_FREE else SpoilerMode.FULL
        val secondaryLang = if (activeLanguage == RecapLanguage.EN) RecapLanguage.HING else RecapLanguage.EN
        return listOf(
            primary,
            activeLanguage to oppositeSpoiler,
            secondaryLang to SpoilerMode.FULL,
            secondaryLang to SpoilerMode.SPOILER_FREE
        )
    }
}
