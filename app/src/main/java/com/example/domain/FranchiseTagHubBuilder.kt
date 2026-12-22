package com.example.domain

import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.TagEntity
import java.util.Locale

data class FranchiseTagHub(
    val franchiseKey: String,
    val franchiseName: String,
    val blueprint: StoryOrderBlueprint?,
    val emblem: EmblemKind,
    val accentHex: String,
    val monogram: String,
    val items: List<MediaItemEntity>,
    val itemIds: Set<String>,
    val totalCount: Int,
    val completedCount: Int,
    val watchingCount: Int,
    val formatCounts: Map<String, Int>,
    val subTags: List<Pair<TagEntity, TagVisualMeta>>,
    val subTagCounts: Map<String, Int> = emptyMap()
)

data class TagsScreenModel(
    val franchiseHubs: List<FranchiseTagHub>,
    val franchiseItemIds: Set<String>,
    val personalItems: List<MediaItemEntity>,
    val studioGenreCustomTags: List<Pair<TagEntity, TagVisualMeta>>
)

/**
 * Pure, single-pass O(N) builder powering the redesigned Tags screen:
 * - Franchise Hubs use the exact same blueprint-first membership rules as the Timeline tab
 *   so counts and official names stay 100% consistent across tabs.
 * - Single standalone Vault titles stay cleanly in Personal Vault unless part of a curated
 *   franchise blueprint or a multi-entry universe (>= 2 items).
 * - Excludes format tags (Cinema, Series, Anime, Manga) and legacy auto-nicknames from the
 *   genres/studios/custom cloud.
 */
object FranchiseTagHubBuilder {

    fun build(
        allItems: List<MediaItemEntity>,
        allTags: List<TagEntity>,
        itemTags: List<ItemTagEntity>,
        blueprintCatalog: StoryBlueprintCatalog,
        userCreatedTagNamesLower: Set<String> = emptySet()
    ): TagsScreenModel {
        val eligibleItems = allItems.filter { it.status != "dropped" }
        val visualByTagId = allTags.associate { it.id to SmartIdentityEngine.resolveTagVisual(it.name) }

        // Clean reusable tag pool (no format labels, no legacy auto-nicknames unless user-created, no franchise hub duplicates)
        val cleanTags = allTags.filter { tag ->
            val visual = visualByTagId[tag.id]
            val isUserTag = tag.name.trim().lowercase(Locale.ROOT) in userCreatedTagNamesLower
            !CanonicalGenreNormalizer.isFormatTagName(tag.name) &&
                (!CanonicalGenreNormalizer.isLegacyNicknameTag(tag.name) || isUserTag) &&
                (visual?.isFranchiseTag != true || isUserTag) &&
                blueprintCatalog.blueprints.none { bp ->
                    bp.name.equals(tag.name, ignoreCase = true) || bp.key.equals(tag.name, ignoreCase = true)
                }
        }
        val cleanTagById = cleanTags.associateBy { it.id }

        val cleanTagsByItem: Map<String, Set<String>> = itemTags
            .asSequence()
            .filter { it.tagId in cleanTagById }
            .groupBy({ it.itemId }, { it.tagId })
            .mapValues { it.value.toSet() }

        // Resolve exact membership key using the same logic as StoryTimelineEngine
        data class ResolvedGroup(
            val groupKey: String,
            val blueprint: StoryOrderBlueprint?,
            val identity: SmartIdentity
        )

        val resolvedByItemId = HashMap<String, ResolvedGroup>(eligibleItems.size)
        val grouped = LinkedHashMap<String, MutableList<MediaItemEntity>>()
        for (item in eligibleItems) {
            val baseIdentity = SmartIdentityEngine.resolveForItem(item, blueprintCatalog)
            val bp = blueprintCatalog.findForProvider(
                source = item.source,
                providerId = item.providerId,
                franchiseKey = baseIdentity.franchiseKey,
                title = item.title
            )
            val key = bp?.key ?: baseIdentity.franchiseKey
            resolvedByItemId[item.id] = ResolvedGroup(key, bp, baseIdentity)
            grouped.getOrPut(key) { mutableListOf() }.add(item)
        }

        val hubs = mutableListOf<FranchiseTagHub>()
        val franchiseItemIds = HashSet<String>()

        for ((groupKey, items) in grouped) {
            val firstResolved = resolvedByItemId[items.first().id] ?: continue
            val blueprint = firstResolved.blueprint
            // Promote to Franchise Hub when matched to a curated blueprint OR when >= 2 titles belong together
            val isFranchiseHub = blueprint != null || items.size >= 2
            if (!isFranchiseHub) continue

            val itemIdSet = items.map { it.id }.toSet()
            franchiseItemIds.addAll(itemIdSet)

            val officialName = blueprint?.name ?: firstResolved.identity.franchiseName
            val visual = SmartIdentityEngine.resolveTagVisual(officialName)
            val accentHex = if (visual.isFranchiseTag) visual.accentHex else firstResolved.identity.accentHex
            val emblem = if (visual.isFranchiseTag) visual.emblem else firstResolved.identity.emblem
            val monogram = SmartIdentityEngine.buildMonogram(officialName)

            val rawFormatCounts = items.groupingBy { it.mediaType.lowercase(Locale.ROOT) }.eachCount()
            val orderedFormats = LinkedHashMap<String, Int>()
            CanonicalGenreNormalizer.formatOrder.forEach { fmt ->
                rawFormatCounts[fmt]?.takeIf { it > 0 }?.let { orderedFormats[fmt] = it }
            }
            rawFormatCounts.forEach { (fmt, count) ->
                if (fmt !in orderedFormats && count > 0) orderedFormats[fmt] = count
            }

            // Collect canonical sub-tags strictly present on items inside this franchise
            val subTagCounts = HashMap<String, Int>()
            for (item in items) {
                cleanTagsByItem[item.id]?.forEach { tid ->
                    subTagCounts[tid] = (subTagCounts[tid] ?: 0) + 1
                }
            }
            val subTags = subTagCounts.entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, Int>> { it.value }
                        .thenBy { cleanTagById[it.key]?.name?.lowercase(Locale.ROOT).orEmpty() }
                )
                .mapNotNull { (tid, _) ->
                    val tag = cleanTagById[tid] ?: return@mapNotNull null
                    val meta = visualByTagId[tid] ?: SmartIdentityEngine.resolveTagVisual(tag.name)
                    tag to meta
                }

            hubs.add(
                FranchiseTagHub(
                    franchiseKey = groupKey,
                    franchiseName = officialName,
                    blueprint = blueprint,
                    emblem = emblem,
                    accentHex = accentHex,
                    monogram = monogram,
                    items = items.sortedWith(compareBy<MediaItemEntity> { it.releaseDate.ifBlank { "9999" } }.thenBy { it.title.lowercase(Locale.ROOT) }),
                    itemIds = itemIdSet,
                    totalCount = items.size,
                    completedCount = items.count { it.status == "completed" },
                    watchingCount = items.count { it.status == "watching" },
                    formatCounts = orderedFormats,
                    subTags = subTags,
                    subTagCounts = subTagCounts
                )
            )
        }

        val sortedHubs = hubs.sortedWith(
            compareByDescending<FranchiseTagHub> { it.totalCount }
                .thenByDescending { it.watchingCount }
                .thenBy { it.franchiseName.lowercase(Locale.ROOT) }
        )

        // Prevent dropped franchise items from leaking back into Personal Vault
        val activeHubKeys = sortedHubs.map { it.franchiseKey }.toSet()
        val allFranchiseItemIds = HashSet<String>(franchiseItemIds)
        for (item in allItems) {
            if (item.id in allFranchiseItemIds) continue
            val baseIdentity = SmartIdentityEngine.resolveForItem(item, blueprintCatalog)
            val bp = blueprintCatalog.findForProvider(
                source = item.source,
                providerId = item.providerId,
                franchiseKey = baseIdentity.franchiseKey,
                title = item.title
            )
            val key = bp?.key ?: baseIdentity.franchiseKey
            if (bp != null || key in activeHubKeys) {
                allFranchiseItemIds.add(item.id)
            }
        }

        val personalItems = allItems.filter { it.id !in allFranchiseItemIds }
        val cleanTagPairs = cleanTags
            .map { it to (visualByTagId[it.id] ?: SmartIdentityEngine.resolveTagVisual(it.name)) }
            .sortedBy { it.first.name.lowercase(Locale.ROOT) }

        return TagsScreenModel(
            franchiseHubs = sortedHubs,
            franchiseItemIds = allFranchiseItemIds,
            personalItems = personalItems,
            studioGenreCustomTags = cleanTagPairs
        )
    }

    /** Counts titles per canonical format inside an arbitrary item scope. */
    fun formatCountsForScope(items: List<MediaItemEntity>): Map<String, Int> {
        val raw = items.groupingBy { it.mediaType.lowercase(Locale.ROOT) }.eachCount()
        val ordered = LinkedHashMap<String, Int>()
        CanonicalGenreNormalizer.formatOrder.forEach { fmt ->
            raw[fmt]?.takeIf { it > 0 }?.let { ordered[fmt] = it }
        }
        raw.forEach { (fmt, c) -> if (fmt !in ordered && c > 0) ordered[fmt] = c }
        return ordered
    }
}
