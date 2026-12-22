package com.example.domain

import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.TagEntity

enum class TagFilterMode(val label: String) {
    AND("All (AND)"),
    OR("Any (OR)")
}

enum class TagSortOption(val label: String) {
    RECENT("Recent"),
    PROGRESS("Progress"),
    TITLE("A–Z");

    fun next(): TagSortOption = when (this) {
        RECENT -> PROGRESS
        PROGRESS -> TITLE
        TITLE -> RECENT
    }
}

data class TagFilterResult(
    val matchingItems: List<MediaItemEntity>,
    val dynamicCountsByTagId: Map<String, Int>,
    val countByMediaType: Map<String, Int>
)

/**
 * Pure multi-tag AND/OR filtering, dynamic intersection counting, and sorting engine.
 */
object SmartTagFilterEngine {

    fun filterAndSort(
        allItems: List<MediaItemEntity>,
        allTags: List<TagEntity>,
        itemTags: List<ItemTagEntity>,
        selectedTagIds: Set<String>,
        mode: TagFilterMode,
        sort: TagSortOption,
        mediaTypeFilter: String? = null
    ): TagFilterResult {
        val scopedItems = if (mediaTypeFilter.isNullOrBlank()) {
            allItems
        } else {
            allItems.filter { it.mediaType.equals(mediaTypeFilter, ignoreCase = true) }
        }

        val tagsByItem: Map<String, Set<String>> = itemTags
            .groupBy { it.itemId }
            .mapValues { (_, list) -> list.map { it.tagId }.toSet() }

        val filtered = when {
            selectedTagIds.isEmpty() && !mediaTypeFilter.isNullOrBlank() -> scopedItems
            selectedTagIds.isEmpty() -> emptyList()
            else -> scopedItems.filter { item ->
                val itemTagSet = tagsByItem[item.id].orEmpty()
                if (mode == TagFilterMode.AND) {
                    selectedTagIds.all { it in itemTagSet }
                } else {
                    selectedTagIds.any { it in itemTagSet }
                }
            }
        }

        val sorted = when (sort) {
            TagSortOption.RECENT -> filtered.sortedByDescending { it.updatedAt }
            TagSortOption.PROGRESS -> filtered.sortedByDescending { item ->
                val total = item.primaryTotal?.takeIf { it > 0 } ?: return@sortedByDescending 0f
                (item.primaryProgress.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
            TagSortOption.TITLE -> filtered.sortedBy { it.title.lowercase() }
        }

        val dynamicCounts = allTags.associate { tag ->
            val count = when {
                selectedTagIds.isEmpty() -> scopedItems.count { tag.id in tagsByItem[it.id].orEmpty() }
                mode == TagFilterMode.AND -> {
                    val required = selectedTagIds + tag.id
                    scopedItems.count { item -> required.all { it in tagsByItem[item.id].orEmpty() } }
                }
                else -> scopedItems.count { tag.id in tagsByItem[it.id].orEmpty() }
            }
            tag.id to count
        }

        val byType = sorted.groupingBy { it.mediaType.lowercase() }.eachCount()

        return TagFilterResult(
            matchingItems = sorted,
            dynamicCountsByTagId = dynamicCounts,
            countByMediaType = byType
        )
    }
}
