package com.example.domain

import com.example.data.local.MediaItemEntity
import java.util.Locale

/**
 * Pure UI-layer entry representing either a standalone item or a status-isolated
 * franchise stack inside one of the 5 Home Page sections.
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
        val newAiredCount: Int
    ) : HomeStackEntry() {
        override val entryKey: String get() = "stack_${status}_${franchiseKey}"
    }
}

data class ActiveStackKey(
    val status: String,
    val franchiseKey: String
)

/**
 * Groups items strictly within the same status section (`watching`, `watchlist`,
 * `completed`, `onhold`, `dropped`) whenever 2 or more entries share a franchise/timeline.
 * Never pulls items across different statuses.
 *
 * Default smart sort within each section:
 * 1. Pinned items/stacks stay on top (user intent).
 * 2. Highest total Episodes watched (summed across stacked items in that section).
 * 3. Secondary tie-breaker: highest total Minutes watched (summed across stacked items).
 * 4. Fallback: most recently updated (`maxOf { it.updatedAt }`).
 */
object HomeStackEngine {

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
        return if (item.isMovie) {
            item.watchedMinutes.coerceAtLeast(0)
        } else {
            item.primaryProgress.coerceAtLeast(0) * item.runtimeMin.coerceAtLeast(0)
        }
    }

    fun build(
        items: List<MediaItemEntity>,
        sortMode: String = "smart",
        stackingEnabled: Boolean = true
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
            // Strict isolation: bucket key ALWAYS pairs (normalized status, franchiseKey)
            val grouped = LinkedHashMap<Pair<String, String>, MutableList<MediaItemEntity>>()
            val identityByKey = HashMap<Pair<String, String>, SmartIdentity>()

            items.forEach { item ->
                val statusKey = item.status.lowercase(Locale.ROOT)
                val identity = SmartIdentityEngine.resolveForItem(item)
                val bucketKey = statusKey to identity.franchiseKey
                grouped.getOrPut(bucketKey) { mutableListOf() }.add(item)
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
                    val identity = identityByKey[bucketKey] ?: SmartIdentityEngine.resolveForItem(bucketItems.first())
                    val orderedItems = orderItemsInsideStack(bucketItems, statusKey)
                    val cover = orderedItems.first()
                    val totalEps = orderedItems.sumOf { episodesWatched(it) }
                    val totalMins = orderedItems.sumOf { minutesWatched(it) }
                    val latestUpdated = orderedItems.maxOf { it.updatedAt }
                    val latestCreated = orderedItems.maxOf { it.createdAt }
                    val totalNewAired = orderedItems.sumOf { item ->
                        if (item.isMovie) 0
                        else TrackingEngine.newAiredEpisodes(item.primaryProgress, item.airedCount, item.isOngoing)
                    }
                    HomeStackEntry.Stacked(
                        franchiseKey = franchiseKey,
                        franchiseName = identity.franchiseName,
                        emblem = identity.emblem,
                        accentHex = identity.accentHex,
                        monogram = identity.monogram,
                        status = statusKey,
                        items = orderedItems,
                        coverItem = cover,
                        isPinned = orderedItems.any { it.pinned },
                        totalEpisodesWatched = totalEps,
                        totalMinutesWatched = totalMins,
                        latestUpdatedAt = latestUpdated,
                        latestCreatedAt = latestCreated,
                        newAiredCount = totalNewAired
                    )
                }
            }
        }

        return sortEntries(entries, sortMode)
    }

    /**
     * Resolves live items for an open Bento Stack drawer strictly inside one status section.
     */
    fun resolveStackItems(
        items: List<MediaItemEntity>,
        key: ActiveStackKey
    ): List<MediaItemEntity> {
        val statusLower = key.status.lowercase(Locale.ROOT)
        val matched = items.filter { item ->
            item.status.equals(statusLower, ignoreCase = true) &&
                SmartIdentityEngine.resolveForItem(item).franchiseKey == key.franchiseKey
        }
        return orderItemsInsideStack(matched, statusLower)
    }

    /**
     * Picks the most relevant item to sit on top of the stack (and orders the drawer rows):
     * - watching: pinned -> active (has remaining progress) -> most recently progressed/updated
     * - completed: pinned -> most recently finished (updatedAt desc)
     * - watchlist: pinned -> Up Next (lowest sortOrder, then earliest release/season)
     * - onhold / dropped: pinned -> most recently updated
     */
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
                            (item.runtimeMin - item.watchedMinutes).coerceAtLeast(0)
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
                    .thenByDescending { it.totalEpisodesWatched }
                    .thenByDescending { it.totalMinutesWatched }
                    .thenByDescending { it.latestUpdatedAt }
                    .thenBy { entryLabel(it).lowercase(Locale.ROOT) }
            )
        }
    }

    private fun entryLabel(entry: HomeStackEntry): String = when (entry) {
        is HomeStackEntry.Single -> entry.item.title
        is HomeStackEntry.Stacked -> entry.franchiseName
    }

    /**
     * Compact footer metric shown on stacked cards inside the Home grid.
     */
    fun formatStackMetric(entry: HomeStackEntry.Stacked): String {
        val parts = mutableListOf<String>()
        val hasOnlyMovies = entry.items.all { it.isMovie }
        val hasOnlyManga = entry.items.all { it.mediaType.equals("manga", ignoreCase = true) }
        when {
            hasOnlyMovies -> {
                if (entry.totalMinutesWatched > 0) {
                    parts.add(NovaTextUtils.formatMinutes(entry.totalMinutesWatched, true))
                } else {
                    parts.add("${entry.items.size} films")
                }
            }
            hasOnlyManga -> {
                parts.add("${entry.totalEpisodesWatched} ch")
            }
            else -> {
                parts.add("${entry.totalEpisodesWatched} ep")
                if (entry.totalMinutesWatched > 0) {
                    parts.add(NovaTextUtils.formatMinutes(entry.totalMinutesWatched, true))
                }
            }
        }
        return parts.joinToString(" · ")
    }
}
