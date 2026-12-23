package com.example.domain

import com.example.data.local.MediaItemEntity
import java.util.Locale

/**
 * Single source of truth for stack totals and status-aware header/footer copy.
 * Shared verbatim by BOTH outer Home Bento stack cards and the inner Stack Modal.
 */
data class StackMetrics(
    val status: String,
    val totalCount: Int,
    val movieCount: Int,
    val seriesCount: Int,
    val animeCount: Int,
    val mangaCount: Int,
    val episodesWatched: Int,
    val chaptersWatched: Int,
    val minutesWatched: Int,
    val episodesLeft: Int,
    val chaptersLeft: Int,
    val minutesLeft: Int,
    val progressFraction: Float?,
    val breakdownLabel: String,
    val primaryTimeLabel: String,
    val primaryTimeValue: String,
    val secondaryCountLabel: String,
    val secondaryCountValue: String,
    val contentsLabel: String,
    val outerFooterMetric: String
) {
    val isMovieOnly: Boolean get() = totalCount > 0 && movieCount == totalCount
    val isMangaOnly: Boolean get() = totalCount > 0 && mangaCount == totalCount
}

/**
 * Pure UI-layer entry representing either a standalone item or a status-isolated
 * franchise stack inside a Home section.
 * Zero database/backend schema changes required.
 */
sealed class HomeStackEntry {
    abstract val entryKey: String
    abstract val status: String
    abstract val items: List<MediaItemEntity>
    abstract val coverItem: MediaItemEntity
    abstract val isPinned: Boolean
    abstract val totalEpisodesWatched: Int
    abstract val totalMinutesWatched: Int
    abstract val latestUpdatedAt: Long
    abstract val latestCreatedAt: Long

    data class Single(
        val item: MediaItemEntity,
        override val totalEpisodesWatched: Int,
        override val totalMinutesWatched: Int
    ) : HomeStackEntry() {
        override val entryKey: String get() = "single_${item.status}_${item.id}"
        override val status: String get() = item.status
        override val items: List<MediaItemEntity> get() = listOf(item)
        override val coverItem: MediaItemEntity get() = item
        override val isPinned: Boolean get() = item.pinned
        override val latestUpdatedAt: Long get() = item.updatedAt
        override val latestCreatedAt: Long get() = item.createdAt
    }

    data class Stacked(
        val franchiseKey: String,
        val franchiseName: String,
        val emblem: EmblemKind,
        val accentHex: String,
        val monogram: String,
        override val status: String,
        override val items: List<MediaItemEntity>,
        override val coverItem: MediaItemEntity,
        override val isPinned: Boolean,
        override val totalEpisodesWatched: Int,
        override val totalMinutesWatched: Int,
        override val latestUpdatedAt: Long,
        override val latestCreatedAt: Long,
        val newAiredCount: Int,
        val metrics: StackMetrics = HomeStackEngine.computeMetrics(status, items)
    ) : HomeStackEntry() {
        override val entryKey: String get() = "stack_${status}_${franchiseKey}"
    }
}

data class ActiveStackKey(
    val status: String,
    val franchiseKey: String
)

/**
 * Unifies franchise grouping across Home stacks and the Stack Modal using the same
 * curated blueprint catalog + SmartIdentityEngine + union-find root normalization
 * as the Timelines tab.
 */
object HomeStackEngine {

    private fun normalizeFranchiseId(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return if (cleaned == "marvel") "mcu" else cleaned
    }

    private fun resolveUnifiedKeys(
        items: List<MediaItemEntity>,
        blueprintCatalog: StoryBlueprintCatalog?
    ): Pair<Map<String, String>, Map<String, SmartIdentity>> {
        val allKeys = mutableSetOf<String>()
        val edges = mutableListOf<Pair<String, String>>()
        val rawKeyByItemId = HashMap<String, String>(items.size)
        val identityByItemId = HashMap<String, SmartIdentity>(items.size)

        for (item in items) {
            val identity = SmartIdentityEngine.resolveForItem(item, blueprintCatalog)
            identityByItemId[item.id] = identity
            val bpKey = blueprintCatalog?.findForProvider(
                source = item.source,
                providerId = item.providerId,
                franchiseKey = identity.franchiseKey,
                title = item.title
            )?.key
            val rk = normalizeFranchiseId(bpKey ?: identity.franchiseKey).ifBlank { "other" }
            rawKeyByItemId[item.id] = rk
            allKeys.add(rk)

            val fid = normalizeFranchiseId(item.franchiseId)
            if (fid.isNotEmpty() && fid != rk) {
                val bpByFid = blueprintCatalog?.blueprints
                    ?.firstOrNull { it.key.equals(fid, ignoreCase = true) }?.key
                val target = normalizeFranchiseId(bpByFid ?: fid)
                if (target.isNotEmpty() && target != rk) {
                    allKeys.add(target)
                    edges.add(rk to target)
                }
            }
        }

        val unified = FranchiseCrossCheckGate.unifyKeys(allKeys, edges)
        val finalKeyByItemId = HashMap<String, String>(items.size)
        val bpKeys = blueprintCatalog?.blueprints?.map { it.key.lowercase(Locale.ROOT) }?.toSet().orEmpty()
        for (item in items) {
            val rk = rawKeyByItemId[item.id] ?: "other"
            val root = normalizeFranchiseId(unified[rk] ?: rk)
            val chosen = if (bpKeys.contains(root)) root else root.ifBlank { rk }
            finalKeyByItemId[item.id] = chosen
        }
        return finalKeyByItemId to identityByItemId
    }

    fun episodesWatched(item: MediaItemEntity): Int {
        return when {
            item.isMovie -> {
                if (item.status.equals("completed", ignoreCase = true) || item.watchCount >= 1) {
                    item.watchCount.coerceAtLeast(1)
                } else 0
            }
            item.mediaType.equals("manga", ignoreCase = true) -> item.chapter.coerceAtLeast(0)
            else -> item.episode.coerceAtLeast(0)
        }
    }

    fun minutesWatched(item: MediaItemEntity): Int {
        val safeRuntime = TodayWatchTimeEngine.safeRuntimeMinutes(item.mediaType, item.runtimeMin)
        return if (item.isMovie) {
            when {
                item.watchedMinutes > 0 -> item.watchedMinutes.coerceAtLeast(0)
                item.status.equals("completed", ignoreCase = true) || item.watchCount >= 1 -> safeRuntime
                else -> 0
            }
        } else {
            item.primaryProgress.coerceAtLeast(0) * safeRuntime
        }
    }

    private fun remainingForItem(item: MediaItemEntity): Triple<Int, Int, Int> {
        val isUnreleased = TrackingEngine.isUnreleased(
            airingStatus = item.airingStatus,
            isOngoing = item.isOngoing,
            airedCount = item.airedCount,
            total = item.primaryTotal,
            releaseDate = item.releaseDate
        )
        if (isUnreleased || item.status.equals("completed", ignoreCase = true)) {
            return Triple(0, 0, 0)
        }
        val safeRuntime = TodayWatchTimeEngine.safeRuntimeMinutes(item.mediaType, item.runtimeMin)
        if (item.isMovie) {
            val watched = if (item.watchCount >= 1 && item.watchedMinutes <= 0) safeRuntime else item.watchedMinutes.coerceAtLeast(0)
            val leftMin = (safeRuntime - watched).coerceAtLeast(0)
            return Triple(0, 0, leftMin)
        }
        val effectiveCap = TrackingEngine.effectiveProgressCap(
            mediaType = item.mediaType,
            airedCount = item.airedCount,
            nextAiringEp = item.nextAiringEp,
            total = item.primaryTotal,
            isOngoing = item.isOngoing,
            airingStatus = item.airingStatus,
            releaseDate = item.releaseDate
        )
        val leftUnits = TrackingEngine.remainingCount(
            progress = item.primaryProgress,
            total = item.primaryTotal,
            airedCount = effectiveCap ?: item.airedCount,
            isOngoing = item.isOngoing
        ) ?: 0
        val leftMins = leftUnits * safeRuntime
        return if (item.mediaType.equals("manga", ignoreCase = true)) {
            Triple(0, leftUnits, leftMins)
        } else {
            Triple(leftUnits, 0, leftMins)
        }
    }

    /**
     * Computes status-aware, mixed-media metrics for any stack (Watchlist / Completed / On Hold / Dropped).
     * Episodes (`ep`) and Manga chapters (`ch`) are tracked and shown separately when present.
     */
    fun computeMetrics(status: String, items: List<MediaItemEntity>): StackMetrics {
        val normStatus = status.lowercase(Locale.ROOT)
        var movieCount = 0
        var seriesCount = 0
        var animeCount = 0
        var mangaCount = 0

        var epWatched = 0
        var chWatched = 0
        var minsWatched = 0

        var epLeft = 0
        var chLeft = 0
        var minsLeft = 0

        var progressDone = 0
        var progressTotal = 0

        for (item in items) {
            when {
                item.isMovie -> movieCount++
                item.mediaType.equals("manga", ignoreCase = true) -> mangaCount++
                item.mediaType.equals("series", ignoreCase = true) -> seriesCount++
                else -> animeCount++
            }

            if (item.isMovie) {
                minsWatched += minutesWatched(item)
                val safeRt = TodayWatchTimeEngine.safeRuntimeMinutes("movie", item.runtimeMin)
                val doneMin = if (item.status.equals("completed", ignoreCase = true)) safeRt else item.watchedMinutes.coerceAtLeast(0).coerceAtMost(safeRt)
                progressDone += doneMin
                progressTotal += safeRt
            } else if (item.mediaType.equals("manga", ignoreCase = true)) {
                chWatched += item.chapter.coerceAtLeast(0)
                minsWatched += minutesWatched(item)
                item.primaryTotal?.takeIf { it > 0 }?.let { t ->
                    progressDone += item.primaryProgress.coerceAtMost(t)
                    progressTotal += t
                }
            } else {
                epWatched += item.episode.coerceAtLeast(0)
                minsWatched += minutesWatched(item)
                val refTotal = item.primaryTotal?.takeIf { it > 0 } ?: item.airedCount?.takeIf { it > 0 }
                if (refTotal != null) {
                    progressDone += item.primaryProgress.coerceAtMost(refTotal)
                    progressTotal += refTotal
                }
            }

            val (lEp, lCh, lMin) = remainingForItem(item)
            epLeft += lEp
            chLeft += lCh
            minsLeft += lMin
        }

        val breakdownParts = mutableListOf<String>()
        if (movieCount > 0) breakdownParts.add(pluralize(movieCount, "Movie", "Movies"))
        if (seriesCount > 0) breakdownParts.add("$seriesCount Series")
        if (animeCount > 0) breakdownParts.add("$animeCount Anime")
        if (mangaCount > 0) breakdownParts.add("$mangaCount Manga")
        val breakdownLabel = breakdownParts.joinToString(" · ").ifBlank { pluralize(items.size, "title", "titles") }

        val progressFraction = if (progressTotal > 0) {
            (progressDone.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
        } else null

        val isMovieOnly = items.isNotEmpty() && movieCount == items.size
        val isMangaOnly = items.isNotEmpty() && mangaCount == items.size

        fun formatUnits(eps: Int, chs: Int, suffix: String = ""): String {
            val parts = mutableListOf<String>()
            if (eps > 0) parts.add("$eps ep")
            if (chs > 0) parts.add("$chs ch")
            if (parts.isEmpty()) return ""
            return if (suffix.isBlank()) parts.joinToString(" · ") else "${parts.joinToString(" · ")} $suffix"
        }

        fun formatScaledDuration(mins: Int, suffix: String): String {
            if (mins <= 0) return if (suffix == "watched") "0m" else "—"
            val scaled = NovaTextUtils.formatMinutes(mins, isEstimated = true).replace("about ", "~")
            return if (suffix.isBlank()) scaled else "$scaled $suffix"
        }

        val contentsLabel: String
        val primaryTimeLabel: String
        val primaryTimeValue: String
        val secondaryCountLabel: String
        val secondaryCountValue: String
        val outerFooterMetric: String

        when (normStatus) {
            "completed" -> {
                contentsLabel = "COMPLETED"
                primaryTimeLabel = "TIME WATCHED"
                primaryTimeValue = formatScaledDuration(minsWatched, "watched")
                when {
                    isMovieOnly -> {
                        secondaryCountLabel = "FILMS"
                        secondaryCountValue = pluralize(movieCount, "film", "films")
                        outerFooterMetric = formatScaledDuration(minsWatched, "watched")
                    }
                    isMangaOnly -> {
                        secondaryCountLabel = "CH WATCHED"
                        secondaryCountValue = "$chWatched ch"
                        outerFooterMetric = "$chWatched ch read"
                    }
                    else -> {
                        val hasBoth = epWatched > 0 && chWatched > 0
                        secondaryCountLabel = when {
                            hasBoth -> "EP · CH DONE"
                            chWatched > 0 -> "CH READ"
                            else -> "EP WATCHED"
                        }
                        secondaryCountValue = formatUnits(epWatched, chWatched).ifBlank { "—" }
                        val unitStr = formatUnits(epWatched, chWatched)
                        outerFooterMetric = listOfNotNull(
                            unitStr.takeIf { it.isNotBlank() },
                            if (minsWatched > 0) formatScaledDuration(minsWatched, "watched") else null
                        ).joinToString(" · ").ifBlank { breakdownLabel }
                    }
                }
            }
            "onhold" -> {
                contentsLabel = "CONTENTS"
                primaryTimeLabel = "TIME LEFT"
                primaryTimeValue = if (minsLeft > 0) formatScaledDuration(minsLeft, "left") else "Paused"
                when {
                    isMovieOnly -> {
                        secondaryCountLabel = "FILMS"
                        secondaryCountValue = pluralize(movieCount, "film", "films")
                        outerFooterMetric = if (minsLeft > 0) formatScaledDuration(minsLeft, "left") else "Paused"
                    }
                    else -> {
                        val hasBoth = epLeft > 0 && chLeft > 0
                        secondaryCountLabel = when {
                            hasBoth -> "EP · CH LEFT"
                            chLeft > 0 -> "CH LEFT"
                            else -> "EP LEFT"
                        }
                        secondaryCountValue = formatUnits(epLeft, chLeft).ifBlank {
                            formatUnits(epWatched, chWatched, "done").ifBlank { "—" }
                        }
                        val unitStr = formatUnits(epLeft, chLeft, "left")
                        outerFooterMetric = listOfNotNull(
                            unitStr.takeIf { it.isNotBlank() },
                            if (minsLeft > 0) formatScaledDuration(minsLeft, "left") else null
                        ).joinToString(" · ").ifBlank { "Paused" }
                    }
                }
            }
            "dropped" -> {
                contentsLabel = "DROPPED"
                primaryTimeLabel = "TIME WATCHED"
                primaryTimeValue = if (minsWatched > 0) formatScaledDuration(minsWatched, "watched") else "0m"
                when {
                    isMovieOnly -> {
                        secondaryCountLabel = "FILMS"
                        secondaryCountValue = pluralize(movieCount, "film", "films")
                        outerFooterMetric = if (minsWatched > 0) formatScaledDuration(minsWatched, "watched") else breakdownLabel
                    }
                    else -> {
                        val hasBoth = epWatched > 0 && chWatched > 0
                        secondaryCountLabel = if (hasBoth) "EP · CH" else "PROGRESS"
                        secondaryCountValue = formatUnits(epWatched, chWatched).ifBlank { "—" }
                        val unitStr = formatUnits(epWatched, chWatched)
                        outerFooterMetric = listOfNotNull(
                            unitStr.takeIf { it.isNotBlank() },
                            if (minsWatched > 0) formatScaledDuration(minsWatched, "watched") else null
                        ).joinToString(" · ").ifBlank { breakdownLabel }
                    }
                }
            }
            else -> { // "watchlist" (and fallback)
                contentsLabel = "CONTENTS"
                primaryTimeLabel = "TIME LEFT"
                primaryTimeValue = formatScaledDuration(minsLeft, "left")
                when {
                    isMovieOnly -> {
                        secondaryCountLabel = "FILMS"
                        secondaryCountValue = pluralize(movieCount, "film", "films")
                        outerFooterMetric = if (minsLeft > 0) formatScaledDuration(minsLeft, "left") else breakdownLabel
                    }
                    else -> {
                        val hasBoth = epLeft > 0 && chLeft > 0
                        secondaryCountLabel = when {
                            hasBoth -> "EP · CH LEFT"
                            chLeft > 0 -> "CH LEFT"
                            else -> "EP LEFT"
                        }
                        secondaryCountValue = formatUnits(epLeft, chLeft).ifBlank { "—" }
                        val unitStr = formatUnits(epLeft, chLeft, "left")
                        outerFooterMetric = listOfNotNull(
                            if (minsLeft > 0) formatScaledDuration(minsLeft, "left") else null,
                            unitStr.takeIf { it.isNotBlank() }
                        ).joinToString(" · ").ifBlank { breakdownLabel }
                    }
                }
            }
        }

        return StackMetrics(
            status = normStatus,
            totalCount = items.size,
            movieCount = movieCount,
            seriesCount = seriesCount,
            animeCount = animeCount,
            mangaCount = mangaCount,
            episodesWatched = epWatched,
            chaptersWatched = chWatched,
            minutesWatched = minsWatched,
            episodesLeft = epLeft,
            chaptersLeft = chLeft,
            minutesLeft = minsLeft,
            progressFraction = progressFraction,
            breakdownLabel = breakdownLabel,
            primaryTimeLabel = primaryTimeLabel,
            primaryTimeValue = primaryTimeValue,
            secondaryCountLabel = secondaryCountLabel,
            secondaryCountValue = secondaryCountValue,
            contentsLabel = contentsLabel,
            outerFooterMetric = outerFooterMetric
        )
    }

    fun build(
        items: List<MediaItemEntity>,
        sortMode: String = "smart",
        stackingEnabled: Boolean = true,
        blueprintCatalog: StoryBlueprintCatalog? = null
    ): List<HomeStackEntry> {
        if (items.isEmpty()) return emptyList()

        val entries: List<HomeStackEntry> = if (!stackingEnabled) {
            items.map { item ->
                HomeStackEntry.Single(
                    item = item,
                    totalEpisodesWatched = episodesWatched(item),
                    totalMinutesWatched = minutesWatched(item)
                )
            }
        } else {
            val (unifiedKeyByItemId, identityByItemId) = resolveUnifiedKeys(items, blueprintCatalog)
            val grouped = LinkedHashMap<Pair<String, String>, MutableList<MediaItemEntity>>()
            val identityByKey = HashMap<Pair<String, String>, SmartIdentity>()

            items.forEach { item ->
                val statusKey = item.status.lowercase(Locale.ROOT)
                val fKey = unifiedKeyByItemId[item.id] ?: "other"
                val bucketKey = statusKey to fKey
                grouped.getOrPut(bucketKey) { mutableListOf() }.add(item)
                val identity = identityByItemId[item.id] ?: SmartIdentityEngine.resolveForItem(item, blueprintCatalog)
                val existingId = identityByKey[bucketKey]
                if (existingId == null || (!existingId.isCuratedFranchise && identity.isCuratedFranchise)) {
                    identityByKey[bucketKey] = identity
                }
            }

            grouped.map { (bucketKey, bucketItems) ->
                val (statusKey, franchiseKey) = bucketKey
                if (bucketItems.size < 2) {
                    val single = bucketItems.first()
                    HomeStackEntry.Single(
                        item = single,
                        totalEpisodesWatched = episodesWatched(single),
                        totalMinutesWatched = minutesWatched(single)
                    )
                } else {
                    val identity = identityByKey[bucketKey]
                        ?: SmartIdentityEngine.resolveForItem(bucketItems.first(), blueprintCatalog)
                    val bpName = blueprintCatalog?.blueprints
                        ?.firstOrNull { it.key.equals(franchiseKey, ignoreCase = true) }?.name
                    val orderedItems = orderItemsInsideStack(bucketItems, statusKey)
                    val cover = orderedItems.first()
                    val metrics = computeMetrics(statusKey, orderedItems)
                    val latestUpdated = orderedItems.maxOf { it.updatedAt }
                    val latestCreated = orderedItems.maxOf { it.createdAt }
                    val totalNewAired = orderedItems.sumOf { item ->
                        if (item.isMovie) 0
                        else TrackingEngine.newAiredEpisodes(item.primaryProgress, item.airedCount, item.isOngoing)
                    }
                    HomeStackEntry.Stacked(
                        franchiseKey = franchiseKey,
                        franchiseName = bpName ?: identity.franchiseName,
                        emblem = identity.emblem,
                        accentHex = identity.accentHex,
                        monogram = identity.monogram,
                        status = statusKey,
                        items = orderedItems,
                        coverItem = cover,
                        isPinned = orderedItems.any { it.pinned },
                        totalEpisodesWatched = metrics.episodesWatched + metrics.chaptersWatched,
                        totalMinutesWatched = metrics.minutesWatched,
                        latestUpdatedAt = latestUpdated,
                        latestCreatedAt = latestCreated,
                        newAiredCount = totalNewAired,
                        metrics = metrics
                    )
                }
            }
        }

        return sortEntries(entries, sortMode)
    }

    /**
     * Resolves live items for an open Stack Modal strictly inside one status section,
     * using the EXACT same unified key resolver as `build()`.
     */
    fun resolveStackItems(
        items: List<MediaItemEntity>,
        key: ActiveStackKey,
        blueprintCatalog: StoryBlueprintCatalog? = null,
        mediaTypeFilter: String = "all"
    ): List<MediaItemEntity> {
        val statusLower = key.status.lowercase(Locale.ROOT)
        val normKey = normalizeFranchiseId(key.franchiseKey)
        val scoped = if (mediaTypeFilter.equals("all", ignoreCase = true)) {
            items
        } else {
            items.filter { it.mediaType.equals(mediaTypeFilter, ignoreCase = true) }
        }
        val (unifiedKeyByItemId, _) = resolveUnifiedKeys(scoped, blueprintCatalog)
        val matched = scoped.filter { item ->
            item.status.equals(statusLower, ignoreCase = true) &&
                unifiedKeyByItemId[item.id] == normKey
        }
        return orderItemsInsideStack(matched, statusLower)
    }

    /**
     * Resolves both the ordered item list AND live `StackMetrics` in one call so the outer
     * card and inner modal share an identical single source of truth.
     */
    fun resolveStackEntry(
        items: List<MediaItemEntity>,
        key: ActiveStackKey,
        blueprintCatalog: StoryBlueprintCatalog? = null,
        mediaTypeFilter: String = "all"
    ): HomeStackEntry.Stacked? {
        val matched = resolveStackItems(items, key, blueprintCatalog, mediaTypeFilter)
        if (matched.isEmpty()) return null
        val normStatus = key.status.lowercase(Locale.ROOT)
        val normKey = normalizeFranchiseId(key.franchiseKey)
        val bp = blueprintCatalog?.blueprints?.firstOrNull { it.key.equals(normKey, ignoreCase = true) }
        val identity = matched
            .map { SmartIdentityEngine.resolveForItem(it, blueprintCatalog) }
            .firstOrNull { it.isCuratedFranchise }
            ?: SmartIdentityEngine.resolveForItem(matched.first(), blueprintCatalog)
        val metrics = computeMetrics(normStatus, matched)
        return HomeStackEntry.Stacked(
            franchiseKey = normKey,
            franchiseName = bp?.name ?: identity.franchiseName,
            emblem = identity.emblem,
            accentHex = identity.accentHex,
            monogram = identity.monogram,
            status = normStatus,
            items = matched,
            coverItem = matched.first(),
            isPinned = matched.any { it.pinned },
            totalEpisodesWatched = metrics.episodesWatched + metrics.chaptersWatched,
            totalMinutesWatched = metrics.minutesWatched,
            latestUpdatedAt = matched.maxOf { it.updatedAt },
            latestCreatedAt = matched.maxOf { it.createdAt },
            newAiredCount = matched.sumOf { item ->
                if (item.isMovie) 0
                else TrackingEngine.newAiredEpisodes(item.primaryProgress, item.airedCount, item.isOngoing)
            },
            metrics = metrics
        )
    }

    fun orderItemsInsideStack(
        items: List<MediaItemEntity>,
        status: String
    ): List<MediaItemEntity> {
        if (items.size <= 1) return items
        return when (status.lowercase(Locale.ROOT)) {
            "watching" -> items.sortedWith(
                compareBy<MediaItemEntity> { !it.pinned }
                    .thenBy { item ->
                        val left = if (item.isMovie) {
                            (TodayWatchTimeEngine.safeRuntimeMinutes("movie", item.runtimeMin) - item.watchedMinutes).coerceAtLeast(0)
                        } else {
                            TrackingEngine.remainingCount(
                                item.primaryProgress,
                                item.primaryTotal,
                                item.airedCount,
                                item.isOngoing
                            ) ?: Int.MAX_VALUE
                        }
                        if (left > 0) 0 else 1
                    }
                    .thenByDescending { it.lastProgressAt }
                    .thenByDescending { it.updatedAt }
                    .thenBy { it.season }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
            "completed" -> items.sortedWith(
                compareBy<MediaItemEntity> { !it.pinned }
                    .thenByDescending { it.updatedAt }
                    .thenByDescending { it.lastProgressAt }
                    .thenBy { it.releaseDate.ifBlank { "9999" } }
                    .thenBy { it.season }
            )
            "watchlist" -> items.sortedWith(
                compareBy<MediaItemEntity> { !it.pinned }
                    .thenBy { it.sortOrder }
                    .thenBy { it.releaseDate.ifBlank { "9999" } }
                    .thenBy { it.season }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
            else -> items.sortedWith(
                compareBy<MediaItemEntity> { !it.pinned }
                    .thenByDescending { it.updatedAt }
                    .thenByDescending { it.lastProgressAt }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
        }
    }

    private fun sortEntries(
        entries: List<HomeStackEntry>,
        sortMode: String
    ): List<HomeStackEntry> {
        return when (sortMode) {
            "az" -> entries.sortedWith(
                compareBy<HomeStackEntry> { !it.isPinned }
                    .thenBy { entryLabel(it).lowercase(Locale.ROOT) }
            )
            "added" -> entries.sortedWith(
                compareBy<HomeStackEntry> { !it.isPinned }
                    .thenByDescending { it.latestCreatedAt }
                    .thenByDescending { it.latestUpdatedAt }
            )
            "recent" -> entries.sortedWith(
                compareBy<HomeStackEntry> { !it.isPinned }
                    .thenByDescending { it.latestUpdatedAt }
            )
            else -> entries.sortedWith(
                compareBy<HomeStackEntry> { !it.isPinned }
                    .thenByDescending { entryPrimarySortWeight(it) }
                    .thenByDescending { entrySecondarySortWeight(it) }
                    .thenByDescending { it.latestUpdatedAt }
                    .thenBy { entryLabel(it).lowercase(Locale.ROOT) }
            )
        }
    }

    private fun entryPrimarySortWeight(entry: HomeStackEntry): Int = when (entry) {
        is HomeStackEntry.Single -> entry.totalEpisodesWatched
        is HomeStackEntry.Stacked -> when (entry.status) {
            "watchlist", "onhold" -> entry.metrics.episodesLeft + entry.metrics.chaptersLeft
            else -> entry.metrics.episodesWatched + entry.metrics.chaptersWatched
        }
    }

    private fun entrySecondarySortWeight(entry: HomeStackEntry): Int = when (entry) {
        is HomeStackEntry.Single -> entry.totalMinutesWatched
        is HomeStackEntry.Stacked -> when (entry.status) {
            "watchlist", "onhold" -> entry.metrics.minutesLeft
            else -> entry.metrics.minutesWatched
        }
    }

    private fun entryLabel(entry: HomeStackEntry): String = when (entry) {
        is HomeStackEntry.Single -> entry.item.title
        is HomeStackEntry.Stacked -> entry.franchiseName
    }

    /** Status-aware footer metric shown on stacked cards inside the Home grid. */
    fun formatStackMetric(entry: HomeStackEntry.Stacked): String = entry.metrics.outerFooterMetric

    /** Status-aware one-line summary for the Home section header. */
    fun formatSectionSummary(
        status: String,
        items: List<MediaItemEntity>,
        entries: List<HomeStackEntry>
    ): String {
        val stackCount = entries.count { it is HomeStackEntry.Stacked }
        val stackSuffix = when {
            stackCount == 1 -> " · 1 stack"
            stackCount > 1 -> " · $stackCount stacks"
            else -> ""
        }
        val m = computeMetrics(status, items)
        return when (status.lowercase(Locale.ROOT)) {
            "completed" -> "${items.size} ${if (items.size == 1) "title" else "titles"}$stackSuffix · ${m.primaryTimeValue}"
            "dropped" -> if (m.minutesWatched > 0) {
                "${items.size} ${if (items.size == 1) "title" else "titles"}$stackSuffix · ${m.primaryTimeValue}"
            } else {
                "${items.size} ${if (items.size == 1) "title" else "titles"}$stackSuffix"
            }
            else -> {
                val units = listOfNotNull(
                    if (m.episodesLeft > 0) "${m.episodesLeft} ep" else null,
                    if (m.chaptersLeft > 0) "${m.chaptersLeft} ch" else null
                ).joinToString(" · ")
                when {
                    units.isNotBlank() && m.minutesLeft > 0 ->
                        "${items.size} titles$stackSuffix · $units left · ${NovaTextUtils.formatMinutes(m.minutesLeft, true).replace("about ", "~")}"
                    m.minutesLeft > 0 ->
                        "${items.size} titles$stackSuffix · ${m.primaryTimeValue}"
                    else ->
                        "${items.size} ${if (items.size == 1) "title" else "titles"}$stackSuffix"
                }
            }
        }
    }

    private fun pluralize(count: Int, singular: String, plural: String): String =
        if (count == 1) "1 $singular" else "$count $plural"
}
