package com.example.domain

import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import java.util.Locale

/**
 * Single source of truth for canonical media identity matching across
 * Search, Universal Discovery, Vault, and Details screens.
 */
object CanonicalMediaMatcher {
    /** Normalized canonical identity key, e.g. "anilist:113415" or "tmdb:603". */
    fun canonicalKey(source: String, providerId: String): String {
        val normSource = source.lowercase(Locale.ROOT).trim()
        val normId = providerId.trim()
        return "$normSource:$normId"
    }

    /** Groups interchangeable episodic formats so anime/series fallbacks match reliably. */
    fun mediaFamily(mediaType: String): String = when (mediaType.lowercase(Locale.ROOT).trim()) {
        "movie" -> "movie"
        "manga" -> "manga"
        else -> "episodic"
    }

    /** Strict accent-, space-, and punctuation-insensitive title key for fallback matching. */
    fun titleKey(title: String): String = FuzzySearchEngine.compactKey(title)

    /** Builds a canonical-key lookup map for fast O(1) Vault checks on Discovery rails. */
    fun buildVaultMap(activeItems: List<MediaItemEntity>): Map<String, MediaItemEntity> {
        val map = LinkedHashMap<String, MediaItemEntity>(activeItems.size)
        for (item in activeItems) {
            if (item.providerId.isNotBlank()) {
                val key = canonicalKey(item.source, item.providerId)
                map.putIfAbsent(key, item)
            }
        }
        return map
    }

    /** Finds a tracked Vault entry matching a summary by canonical ID first, then title + family fallback. */
    fun findMatch(
        activeItems: List<MediaItemEntity>,
        summary: UnifiedMediaSummary?
    ): MediaItemEntity? {
        if (summary == null) return null
        return findMatch(
            activeItems = activeItems,
            source = summary.source,
            providerId = summary.providerId,
            title = summary.title,
            mediaType = summary.mediaType,
            altTitles = summary.altTitles
        )
    }

    /**
     * Finds a tracked Vault entry matching the given provider identity or normalized title/family.
     * Prevents stale "Add to Vault" UI when an item was added from another entry point or alias.
     */
    fun findMatch(
        activeItems: List<MediaItemEntity>,
        source: String,
        providerId: String,
        title: String? = null,
        mediaType: String? = null,
        altTitles: List<String> = emptyList()
    ): MediaItemEntity? {
        if (activeItems.isEmpty()) return null

        val normSource = source.lowercase(Locale.ROOT).trim()
        val normId = providerId.trim()
        if (normSource.isNotBlank() && normId.isNotBlank()) {
            val targetKey = "$normSource:$normId"
            activeItems.firstOrNull { item ->
                item.providerId.isNotBlank() && canonicalKey(item.source, item.providerId) == targetKey
            }?.let { return it }
        }

        // Cross-provider / alias fallback only when title is specific enough (avoids matching generic 1-word titles)
        val candidateKeys = buildList {
            if (!title.isNullOrBlank()) add(titleKey(title))
            altTitles.forEach { if (it.isNotBlank()) add(titleKey(it)) }
        }.filter { it.length >= 4 }.toSet()

        if (candidateKeys.isEmpty()) return null
        val targetFamily = mediaType?.takeIf { it.isNotBlank() }?.let(::mediaFamily)

        return activeItems.firstOrNull { item ->
            // Distinct provider IDs from the same provider are NEVER the same entry (e.g., S1 vs S3 vs ONA short)
            val sameProviderBothHaveIds = normSource.isNotBlank() &&
                normId.isNotBlank() &&
                item.providerId.isNotBlank() &&
                item.source.equals(normSource, ignoreCase = true)
            if (sameProviderBothHaveIds) return@firstOrNull false

            val familyOk = targetFamily == null || mediaFamily(item.mediaType) == targetFamily
            if (!familyOk) return@firstOrNull false
            val itemTitleKey = titleKey(item.title)
            val itemNormKey = titleKey(item.titleNorm)
            (itemTitleKey.isNotEmpty() && itemTitleKey in candidateKeys) ||
                (itemNormKey.isNotEmpty() && itemNormKey in candidateKeys)
        }
    }

    /**
     * Strict per-media-type identity check used by Add to Vault (+ Sheet) so saving one format
     * (e.g., Anime) NEVER marks another tab (Manga, Series, or Movie) as Saved.
     */
    fun findExactTypeMatch(
        activeItems: List<MediaItemEntity>,
        mediaType: String,
        source: String,
        providerId: String,
        title: String? = null
    ): MediaItemEntity? {
        if (activeItems.isEmpty()) return null
        val normType = mediaType.lowercase(Locale.ROOT).trim()
        val normSource = source.lowercase(Locale.ROOT).trim()
        val normId = providerId.trim()

        if (normSource.isNotBlank() && normSource != "custom" && normId.isNotBlank()) {
            return activeItems.firstOrNull { item ->
                item.mediaType.equals(normType, ignoreCase = true) &&
                    item.source.equals(normSource, ignoreCase = true) &&
                    item.providerId.trim() == normId
            }
        }

        val targetKey = title?.takeIf { it.isNotBlank() }?.let(::titleKey).orEmpty()
        if (targetKey.isEmpty()) return null
        return activeItems.firstOrNull { item ->
            item.mediaType.equals(normType, ignoreCase = true) &&
                (titleKey(item.title) == targetKey || titleKey(item.titleNorm) == targetKey)
        }
    }

    fun isSavedForTab(
        activeItems: List<MediaItemEntity>,
        mediaType: String,
        source: String,
        providerId: String,
        title: String? = null
    ): Boolean = findExactTypeMatch(activeItems, mediaType, source, providerId, title) != null
}
