package com.example.domain

import com.example.data.local.VaultWorkView
import com.example.data.remote.LightweightAiringSchedule
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure-Kotlin Vault Metadata Verification Engine.
 *
 * Classifies saved items into tiered background check cadences, detects stale/mismatched
 * provider metadata (total episodes, aired count, airing status, release date, next episode),
 * and produces safe, reviewable [VaultFixProposal] records without ever touching user notes,
 * AI recaps, ratings, tags, manual progress values, or metadata-locked items.
 */
object VaultVerificationEngine {

    const val ONE_DAY_MS = 24L * 60L * 60_000L
    const val CATEGORY_FIX_PENDING = "vault_fix_pending"
    const val CATEGORY_FIX_AUTO = "vault_fix_auto"

    enum class VerificationTier {
        /** Ongoing/airing items in Watching or Plan — checked ~every 24 hours. */
        ONGOING_DAILY,
        /** Non-ongoing or unverified entries — receive one verification pass, then marked final. */
        ONE_TIME_PASS,
        /** Already verified final, unsupported media/source, or no provider ID. */
        FINAL_SKIP,
        /** User/system locked against automated metadata overwrites. */
        LOCKED_SKIP
    }

    data class MetadataFieldDiff(
        val field: String,
        val before: String,
        val after: String
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("field", field)
            put("before", before)
            put("after", after)
        }

        companion object {
            fun fromJson(obj: JSONObject): MetadataFieldDiff = MetadataFieldDiff(
                field = obj.optString("field"),
                before = obj.optString("before"),
                after = obj.optString("after")
            )
        }
    }

    data class VaultFixProposal(
        val itemId: String,
        val title: String,
        val mediaType: String,
        val currentStatus: String,
        val proposedStatus: String,
        val currentTotalEpisodes: Int?,
        val proposedTotalEpisodes: Int?,
        val currentAiredCount: Int?,
        val proposedAiredCount: Int?,
        val currentAiringStatus: String,
        val proposedAiringStatus: String,
        val currentIsOngoing: Boolean,
        val proposedIsOngoing: Boolean,
        val currentNextAiringAt: Long?,
        val proposedNextAiringAt: Long?,
        val currentNextAiringEp: Int?,
        val proposedNextAiringEp: Int?,
        val currentReleaseDate: String,
        val proposedReleaseDate: String,
        val markVerifiedFinal: Boolean,
        val autoApplied: Boolean,
        val message: String,
        val diffs: List<MetadataFieldDiff>,
        val checkedAtMs: Long
    ) {
        val logHash: String get() = "vault_fix_$itemId"

        fun toJson(): String = JSONObject().apply {
            put("itemId", itemId)
            put("title", title)
            put("mediaType", mediaType)
            put("currentStatus", currentStatus)
            put("proposedStatus", proposedStatus)
            if (currentTotalEpisodes != null) put("currentTotalEpisodes", currentTotalEpisodes) else put("currentTotalEpisodes", JSONObject.NULL)
            if (proposedTotalEpisodes != null) put("proposedTotalEpisodes", proposedTotalEpisodes) else put("proposedTotalEpisodes", JSONObject.NULL)
            if (currentAiredCount != null) put("currentAiredCount", currentAiredCount) else put("currentAiredCount", JSONObject.NULL)
            if (proposedAiredCount != null) put("proposedAiredCount", proposedAiredCount) else put("proposedAiredCount", JSONObject.NULL)
            put("currentAiringStatus", currentAiringStatus)
            put("proposedAiringStatus", proposedAiringStatus)
            put("currentIsOngoing", currentIsOngoing)
            put("proposedIsOngoing", proposedIsOngoing)
            if (currentNextAiringAt != null) put("currentNextAiringAt", currentNextAiringAt) else put("currentNextAiringAt", JSONObject.NULL)
            if (proposedNextAiringAt != null) put("proposedNextAiringAt", proposedNextAiringAt) else put("proposedNextAiringAt", JSONObject.NULL)
            if (currentNextAiringEp != null) put("currentNextAiringEp", currentNextAiringEp) else put("currentNextAiringEp", JSONObject.NULL)
            if (proposedNextAiringEp != null) put("proposedNextAiringEp", proposedNextAiringEp) else put("proposedNextAiringEp", JSONObject.NULL)
            put("currentReleaseDate", currentReleaseDate)
            put("proposedReleaseDate", proposedReleaseDate)
            put("markVerifiedFinal", markVerifiedFinal)
            put("autoApplied", autoApplied)
            put("message", message)
            put("checkedAtMs", checkedAtMs)
            val arr = JSONArray()
            diffs.forEach { arr.put(it.toJson()) }
            put("diffs", arr)
        }.toString()

        companion object {
            fun fromJson(raw: String): VaultFixProposal? {
                if (raw.isBlank()) return null
                return runCatching {
                    val o = JSONObject(raw)
                    val itemId = o.optString("itemId")
                    if (itemId.isBlank()) return null
                    val diffArr = o.optJSONArray("diffs") ?: JSONArray()
                    val diffs = buildList {
                        for (i in 0 until diffArr.length()) {
                            diffArr.optJSONObject(i)?.let { add(MetadataFieldDiff.fromJson(it)) }
                        }
                    }
                    VaultFixProposal(
                        itemId = itemId,
                        title = o.optString("title"),
                        mediaType = o.optString("mediaType", "anime"),
                        currentStatus = o.optString("currentStatus", "watchlist"),
                        proposedStatus = o.optString("proposedStatus", "watchlist"),
                        currentTotalEpisodes = if (o.isNull("currentTotalEpisodes")) null else o.optInt("currentTotalEpisodes"),
                        proposedTotalEpisodes = if (o.isNull("proposedTotalEpisodes")) null else o.optInt("proposedTotalEpisodes"),
                        currentAiredCount = if (o.isNull("currentAiredCount")) null else o.optInt("currentAiredCount"),
                        proposedAiredCount = if (o.isNull("proposedAiredCount")) null else o.optInt("proposedAiredCount"),
                        currentAiringStatus = o.optString("currentAiringStatus", "unknown"),
                        proposedAiringStatus = o.optString("proposedAiringStatus", "unknown"),
                        currentIsOngoing = o.optBoolean("currentIsOngoing", false),
                        proposedIsOngoing = o.optBoolean("proposedIsOngoing", false),
                        currentNextAiringAt = if (o.isNull("currentNextAiringAt")) null else o.optLong("currentNextAiringAt"),
                        proposedNextAiringAt = if (o.isNull("proposedNextAiringAt")) null else o.optLong("proposedNextAiringAt"),
                        currentNextAiringEp = if (o.isNull("currentNextAiringEp")) null else o.optInt("currentNextAiringEp"),
                        proposedNextAiringEp = if (o.isNull("proposedNextAiringEp")) null else o.optInt("proposedNextAiringEp"),
                        currentReleaseDate = o.optString("currentReleaseDate"),
                        proposedReleaseDate = o.optString("proposedReleaseDate"),
                        markVerifiedFinal = o.optBoolean("markVerifiedFinal", false),
                        autoApplied = o.optBoolean("autoApplied", false),
                        message = o.optString("message"),
                        diffs = diffs,
                        checkedAtMs = o.optLong("checkedAtMs", 0L)
                    )
                }.getOrNull()
            }
        }
    }

    fun isSupportedProviderItem(item: VaultWorkView): Boolean {
        val src = item.source.trim().lowercase()
        val type = item.mediaType.trim().lowercase()
        if (src !in setOf("anilist", "tmdb")) return false
        if (item.providerId.isBlank()) return false
        // Lightweight schedule endpoint verifies anime, series, movies (release dates), and manga/manhwa (chapters/status)
        return type in setOf("anime", "series", "movie", "manga", "manhwa", "webtoon")
    }

    fun isActivelyAiringLike(item: VaultWorkView, nowMs: Long): Boolean {
        val st = item.airingStatus.trim().lowercase()
        val nextAt = item.nextAiringAt
        return item.isOngoing ||
            st in setOf("airing", "releasing", "ongoing") ||
            (nextAt != null && nextAt > nowMs)
    }

    fun classifyTier(item: VaultWorkView, nowMs: Long): VerificationTier {
        if (item.deletedAt != null) return VerificationTier.FINAL_SKIP
        if (item.metadataLock) return VerificationTier.LOCKED_SKIP
        if (!isSupportedProviderItem(item)) return VerificationTier.FINAL_SKIP

        val status = item.status.trim().lowercase()
        val airingLike = isActivelyAiringLike(item, nowMs)
        val isUpcomingMovie = item.isMovie &&
            item.airingStatus.trim().lowercase() in setOf("upcoming", "not_yet_released")

        return when {
            status in setOf("watching", "watchlist") && (airingLike || isUpcomingMovie) -> VerificationTier.ONGOING_DAILY
            !item.isMetadataVerifiedFinal -> VerificationTier.ONE_TIME_PASS
            else -> VerificationTier.FINAL_SKIP
        }
    }

    fun isDueForCheck(
        item: VaultWorkView,
        nowMs: Long,
        force: Boolean = false
    ): Boolean {
        val tier = classifyTier(item, nowMs)
        if (tier == VerificationTier.LOCKED_SKIP || tier == VerificationTier.FINAL_SKIP) {
            // When user taps "Verify Vault now", still re-check unlocked supported items that aren't finalized
            // or ongoing items even if checked recently.
            if (!force || tier == VerificationTier.LOCKED_SKIP || !isSupportedProviderItem(item) || item.deletedAt != null) {
                return false
            }
            return true
        }
        if (force) return true
        return when (tier) {
            VerificationTier.ONGOING_DAILY -> (nowMs - item.lastMetadataCheckAt) >= ONE_DAY_MS
            VerificationTier.ONE_TIME_PASS -> !item.isMetadataVerifiedFinal
            else -> false
        }
    }

    fun pickVerificationBatch(
        items: List<VaultWorkView>,
        nowMs: Long,
        maxBatch: Int,
        force: Boolean = false
    ): List<VaultWorkView> {
        return items
            .filter { isDueForCheck(it, nowMs, force) }
            .sortedWith(
                compareBy<VaultWorkView> { item ->
                    when (classifyTier(item, nowMs)) {
                        VerificationTier.ONGOING_DAILY -> 0
                        VerificationTier.ONE_TIME_PASS -> if (item.status in setOf("watching", "watchlist")) 1 else 2
                        else -> 3
                    }
                }.thenBy { it.lastMetadataCheckAt }
            )
            .take(maxBatch.coerceAtLeast(1))
    }

    /**
     * Evaluates a live provider schedule against the stored [VaultWorkView].
     * Returns null when metadata already matches cleanly.
     *
     * Also returns [shouldMarkFinal] = true when the provider reports a finished/cancelled/ended
     * state so the caller can persist `isMetadataVerifiedFinal = true` even when no diff exists.
     */
    data class VerificationEvaluation(
        val proposal: VaultFixProposal?,
        val shouldMarkFinal: Boolean
    )

    fun evaluateFix(
        item: VaultWorkView,
        sched: LightweightAiringSchedule,
        nowMs: Long,
        autoApplied: Boolean
    ): VerificationEvaluation {
        val rawStatus = sched.airingStatus.trim().lowercase().ifBlank { "unknown" }
        val proposedAiringStatus = if (rawStatus != "unknown") rawStatus else item.airingStatus.trim().lowercase().ifBlank { "unknown" }
        val providerHasFutureDrop = sched.nextAiringAtUtcMs != null && sched.nextAiringAtUtcMs > nowMs
        val isActivelyAiring = sched.isOngoing ||
            proposedAiringStatus in setOf("airing", "releasing", "ongoing") ||
            providerHasFutureDrop
        val proposedIsOngoing = when {
            isActivelyAiring -> true
            proposedAiringStatus in setOf("finished", "ended", "cancelled", "canceled") -> false
            else -> item.isOngoing
        }

        val proposedTotal = sched.totalEpisodes?.takeIf { it > 0 } ?: item.totalEpisodes
        val rawAired = sched.airedCount?.takeIf { it >= 0 }
            ?: sched.nextAiringEp?.takeIf { it > 1 }?.minus(1)
            ?: item.airedCount

        // Strict airing safety guard: while a title is actively airing or has a future drop,
        // never store airedCount >= totalEpisodes (keeps episode picker & recap bounds accurate).
        val proposedAired: Int? = when {
            rawAired == null -> null
            isActivelyAiring && proposedTotal != null && proposedTotal > 0 ->
                rawAired.coerceAtMost((proposedTotal - 1).coerceAtLeast(0))
            !isActivelyAiring && proposedAiringStatus in setOf("finished", "ended") && proposedTotal != null && proposedTotal > 0 ->
                rawAired.coerceAtMost(proposedTotal)
            else -> rawAired
        }

        val proposedNextAt = when {
            providerHasFutureDrop -> sched.nextAiringAtUtcMs
            !isActivelyAiring -> null
            else -> item.nextAiringAt
        }
        val proposedNextEp = when {
            providerHasFutureDrop -> sched.nextAiringEp ?: item.nextAiringEp
            !isActivelyAiring -> null
            else -> item.nextAiringEp
        }
        val proposedReleaseDate = sched.releaseDate.ifBlank { item.releaseDate }

        val isUpcomingNow = TrackingEngine.isUnreleased(
            airingStatus = proposedAiringStatus,
            isOngoing = proposedIsOngoing,
            airedCount = proposedAired,
            total = proposedTotal,
            releaseDate = proposedReleaseDate
        )

        val currentStatusNorm = item.status.trim().lowercase()
        val watched = item.primaryProgress

        // Reconciliation rules (never wipe user notes, manual progress, ratings, tags, or On Hold / Dropped choices):
        val proposedStatus = when {
            isUpcomingNow -> "watchlist"
            currentStatusNorm == "completed" && !item.isMovie -> {
                when {
                    // Verified total is strictly greater than watched -> move Completed -> Watching
                    proposedTotal != null && proposedTotal > watched -> "watching"
                    // Still actively airing with unknown total but more episodes already aired than watched
                    proposedTotal == null && isActivelyAiring && proposedAired != null && proposedAired > watched -> "watching"
                    // Verified total < watched (or matches watched): KEEP Completed; only fix stored total/aired
                    else -> "completed"
                }
            }
            // Keep watching, watchlist, onhold, dropped intact
            else -> currentStatusNorm
        }

        val isReading = item.mediaType.trim().lowercase() in setOf("manga", "manhwa", "manhua", "webtoon", "comic", "novel", "light_novel")
        val diffs = buildList {
            if (!item.isMovie && proposedTotal != item.totalEpisodes && proposedTotal != null) {
                add(
                    MetadataFieldDiff(
                        field = if (isReading) "Chapters" else "Total",
                        before = item.totalEpisodes?.toString() ?: "?",
                        after = proposedTotal.toString()
                    )
                )
            }
            if (!item.isMovie && proposedAired != item.airedCount && proposedAired != null) {
                add(
                    MetadataFieldDiff(
                        field = if (isReading) "Released" else "Aired",
                        before = item.airedCount?.toString() ?: "?",
                        after = proposedAired.toString()
                    )
                )
            }
            if (!proposedAiringStatus.equals(item.airingStatus, ignoreCase = true) && proposedAiringStatus != "unknown") {
                add(
                    MetadataFieldDiff(
                        field = "Status",
                        before = formatAiringLabel(item.airingStatus, item.isOngoing),
                        after = formatAiringLabel(proposedAiringStatus, proposedIsOngoing)
                    )
                )
            } else if (proposedIsOngoing != item.isOngoing) {
                add(
                    MetadataFieldDiff(
                        field = "Status",
                        before = if (item.isOngoing) "Airing" else "Finished",
                        after = if (proposedIsOngoing) "Airing" else "Finished"
                    )
                )
            }
            if (proposedStatus != currentStatusNorm) {
                add(
                    MetadataFieldDiff(
                        field = "Section",
                        before = formatSectionLabel(currentStatusNorm),
                        after = formatSectionLabel(proposedStatus)
                    )
                )
            }
            if (proposedReleaseDate != item.releaseDate && proposedReleaseDate.isNotBlank()) {
                add(
                    MetadataFieldDiff(
                        field = "Release",
                        before = item.releaseDate.ifBlank { "—" },
                        after = proposedReleaseDate
                    )
                )
            }
        }

        val shouldMarkFinal = !isActivelyAiring &&
            !isUpcomingNow &&
            proposedAiringStatus in setOf("finished", "ended", "cancelled", "canceled", "released")

        // If only background schedule timestamps changed silently (no user-visible metadata diff),
        // don't spam the inbox with a fix card.
        if (diffs.isEmpty()) {
            return VerificationEvaluation(
                proposal = null,
                shouldMarkFinal = shouldMarkFinal
            )
        }

        val summaryMessage = if (autoApplied) {
            "Updated verified provider details automatically; your progress and notes are untouched."
        } else {
            "Sorry for the mismatch—we spotted updated episode details for this entry."
        }

        return VerificationEvaluation(
            proposal = VaultFixProposal(
                itemId = item.id,
                title = item.title,
                mediaType = item.mediaType,
                currentStatus = currentStatusNorm,
                proposedStatus = proposedStatus,
                currentTotalEpisodes = item.totalEpisodes,
                proposedTotalEpisodes = proposedTotal,
                currentAiredCount = item.airedCount,
                proposedAiredCount = proposedAired,
                currentAiringStatus = item.airingStatus,
                proposedAiringStatus = proposedAiringStatus,
                currentIsOngoing = item.isOngoing,
                proposedIsOngoing = proposedIsOngoing,
                currentNextAiringAt = item.nextAiringAt,
                proposedNextAiringAt = proposedNextAt,
                currentNextAiringEp = item.nextAiringEp,
                proposedNextAiringEp = proposedNextEp,
                currentReleaseDate = item.releaseDate,
                proposedReleaseDate = proposedReleaseDate,
                markVerifiedFinal = shouldMarkFinal,
                autoApplied = autoApplied,
                message = summaryMessage,
                diffs = diffs,
                checkedAtMs = nowMs
            ),
            shouldMarkFinal = shouldMarkFinal
        )
    }

    fun formatSectionLabel(status: String): String = when (status.trim().lowercase()) {
        "watching" -> "Watching"
        "watchlist" -> "Plan"
        "completed" -> "Completed"
        "onhold" -> "On Hold"
        "dropped" -> "Dropped"
        else -> status.replaceFirstChar { it.uppercase() }
    }

    fun formatAiringLabel(airingStatus: String, isOngoing: Boolean): String = when (airingStatus.trim().lowercase()) {
        "airing", "releasing", "ongoing" -> "Airing"
        "finished", "ended", "released" -> "Finished"
        "cancelled", "canceled" -> "Cancelled"
        "upcoming", "not_yet_released" -> "Upcoming"
        else -> if (isOngoing) "Airing" else "Unknown"
    }
}
