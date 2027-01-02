package com.example.domain

/**
 * Pure domain overlay for 0ms optimistic 2-step Timeline actions (Step 1: Add to Vault as Plan,
 * Step 2: Mark Watched / Read as Completed) and persistent hydrated poster URLs.
 *
 * Ensures progress bars, header stats, `Up Next`, `Completed` / `Unwatched` counts, and posters
 * update instantaneously before the Room transaction commits and remain consistent if an async
 * background enrichment returns after the user already tapped Step 2.
 */
object TimelineOptimisticOverlay {

    enum class ActionKind {
        IN_VAULT_UNWATCHED,
        COMPLETED
    }

    data class OptimisticTimelineState(
        val kind: ActionKind,
        val targetProgress: Int = 0,
        val targetRuntimeMin: Int? = null,
        val localItemId: String? = null,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    /**
     * Resolves the authoritative completed progress unit across all 6 media types:
     * - `movie`: full runtime minutes (fallback 120 if missing)
     * - `manga` / `manhwa` / `light_novel`: full chapter total (or episodeEnd/1)
     * - `anime` / `series`: segment episodeEnd (if partial breakpoint), else totalEpisodes (or 1)
     */
    fun resolveCompletedTargetProgress(
        mediaType: String,
        totalEpisodes: Int?,
        totalChapters: Int?,
        runtimeMin: Int?,
        episodeEnd: Int? = null
    ): Int {
        val norm = mediaType.trim().lowercase()
        val isChapterMedia = ReleaseEligibilityResolver.isPrintMedia(norm) ||
            norm == "light_novel" || norm == "novel"
        return when {
            norm == "movie" -> (runtimeMin?.takeIf { it > 0 } ?: 120)
            isChapterMedia -> (totalChapters?.takeIf { it > 0 } ?: episodeEnd?.takeIf { it > 0 } ?: 1)
            episodeEnd != null && (totalEpisodes == null || episodeEnd < totalEpisodes) -> episodeEnd.coerceAtLeast(1)
            else -> (totalEpisodes?.takeIf { it > 0 } ?: 1)
        }
    }

    /**
     * Pure helper verifying whether a real Room-backed hub already reflects the optimistic action
     * (so stale optimistic entries can be retired cleanly without visual flicker).
     */
    fun isSatisfiedByRealNode(node: StoryTimelineNode, state: OptimisticTimelineState): Boolean = when (state.kind) {
        ActionKind.IN_VAULT_UNWATCHED -> node.isInVault
        ActionKind.COMPLETED -> node.segmentCompleted
    }

    /**
     * Projects optimistic states and persistent poster URLs onto a list of [EnrichedTimelineHub]s.
     */
    fun apply(
        hubs: List<EnrichedTimelineHub>,
        optimistic: Map<String, OptimisticTimelineState>,
        resolvedPosters: Map<String, String>
    ): List<EnrichedTimelineHub> {
        if (optimistic.isEmpty() && resolvedPosters.isEmpty()) return hubs
        return hubs.map { hub -> applyToHub(hub, optimistic, resolvedPosters) }
    }

    fun applyToHub(
        hub: EnrichedTimelineHub,
        optimistic: Map<String, OptimisticTimelineState>,
        resolvedPosters: Map<String, String>
    ): EnrichedTimelineHub {
        val nodes = hub.timeline.nodes
        var anyChange = false
        val updatedNodes = nodes.map { node ->
            val opt = optimistic[node.canonicalKey]
            val hydratedPoster = resolvedPosters[node.canonicalKey]?.takeIf { it.isNotBlank() }
            val nextPoster = node.posterUrl?.takeIf { it.isNotBlank() } ?: hydratedPoster
            val posterChanged = nextPoster != node.posterUrl

            if (opt == null) {
                if (posterChanged) {
                    anyChange = true
                    node.copy(posterUrl = nextPoster)
                } else node
            } else {
                anyChange = true
                when (opt.kind) {
                    ActionKind.IN_VAULT_UNWATCHED -> node.copy(
                        posterUrl = nextPoster,
                        isInVault = true,
                        localItemId = opt.localItemId ?: node.localItemId,
                        localStatus = if (node.segmentCompleted) node.localStatus else "watchlist"
                    )
                    ActionKind.COMPLETED -> node.copy(
                        posterUrl = nextPoster,
                        isInVault = true,
                        localItemId = opt.localItemId ?: node.localItemId,
                        localStatus = "completed",
                        currentProgress = maxOf(node.currentProgress, opt.targetProgress),
                        segmentCompleted = true,
                        isUpNext = false
                    )
                }
            }
        }
        if (!anyChange) return hub

        // Recompute Up Next pointer and released completion counters consistently
        val firstIncompleteReleasedIdx = updatedNodes.indexOfFirst { !it.isUpcoming && !it.segmentCompleted }
            .takeIf { it >= 0 }
        val finalizedNodes = updatedNodes.mapIndexed { idx, node ->
            val shouldBeUpNext = firstIncompleteReleasedIdx == idx
            if (node.isUpNext != shouldBeUpNext) node.copy(isUpNext = shouldBeUpNext) else node
        }

        val releasedCount = finalizedNodes.count { !it.isUpcoming }
        val completedReleasedCount = finalizedNodes.count { !it.isUpcoming && it.segmentCompleted }
        val completedAllCount = finalizedNodes.count { it.segmentCompleted }
        val progressFraction = if (finalizedNodes.isNotEmpty()) {
            completedAllCount.toFloat() / finalizedNodes.size.toFloat()
        } else 0f
        val releasedFraction = if (releasedCount > 0) {
            completedReleasedCount.toFloat() / releasedCount.toFloat()
        } else 0f

        val nextTimeline = hub.timeline.copy(
            nodes = finalizedNodes,
            completedNodeCount = completedAllCount,
            upNextNodeIndex = firstIncompleteReleasedIdx,
            progressFraction = progressFraction
        )
        return hub.copy(
            timeline = nextTimeline,
            completedCount = completedReleasedCount,
            releasedNodeCount = releasedCount,
            completedReleasedCount = completedReleasedCount,
            releasedProgressFraction = releasedFraction,
            isCompletedTimeline = releasedCount > 0 && completedReleasedCount >= releasedCount
        )
    }
}
