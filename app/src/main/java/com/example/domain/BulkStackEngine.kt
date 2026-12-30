package com.example.domain

import com.example.ui.components.SmartDraftMediaKind
import java.util.Locale

/**
 * Isolated UI-layer entry representing either a standalone Bulk Import item
 * or a collapsed franchise stack mirroring Home Watchlist's architecture
 * without touching Home Watchlist files.
 */
sealed class BulkStackEntry {
    abstract val entryKey: String
    abstract val items: List<BulkScannedItem>
    abstract val coverItem: BulkScannedItem

    data class Single(
        val item: BulkScannedItem
    ) : BulkStackEntry() {
        override val entryKey: String get() = "bulk_single_${item.id}"
        override val items: List<BulkScannedItem> get() = listOf(item)
        override val coverItem: BulkScannedItem get() = item
    }

    data class Stacked(
        val franchiseKey: String,
        val franchiseTitle: String,
        override val items: List<BulkScannedItem>,
        override val coverItem: BulkScannedItem,
        val seasonCount: Int,
        val movieCount: Int,
        val readingCount: Int,
        val extraCount: Int,
        val eligibleIds: Set<String>,
        val selectedEligibleCount: Int,
        val upcomingCount: Int,
        val alreadyAddedCount: Int
    ) : BulkStackEntry() {
        override val entryKey: String get() = "bulk_stack_$franchiseKey"
        val isAllEligibleSelected: Boolean get() = eligibleIds.isNotEmpty() && selectedEligibleCount == eligibleIds.size
        val isPartialEligibleSelected: Boolean get() = selectedEligibleCount in 1 until eligibleIds.size

        val breakdownLabel: String
            get() {
                val parts = mutableListOf<String>()
                if (seasonCount > 0) parts.add(if (seasonCount == 1) "1 season" else "$seasonCount seasons")
                if (movieCount > 0) parts.add(if (movieCount == 1) "1 movie" else "$movieCount movies")
                if (readingCount > 0) parts.add(if (readingCount == 1) "1 read" else "$readingCount reads")
                if (extraCount > 0) parts.add(if (extraCount == 1) "1 extra" else "$extraCount extras")
                return parts.joinToString(" · ").ifBlank { "${items.size} entries" }
            }
    }
}

/**
 * Isolated franchise grouper for Bulk Import (union-find over Stage 1 `relationHints`,
 * TMDB `collectionName`, curated blueprint keys, and normalized core franchise heads).
 * Zero mutations to Home Watchlist or Room schema.
 */
object BulkStackEngine {

    private val STACKABLE_RELATION_TYPES = setOf(
        "SEQUEL", "PREQUEL", "PARENT", "SIDE_STORY", "ALTERNATIVE", "SPIN_OFF", "ADAPTATION", "SUMMARY", "COMPILATION"
    )

    /**
     * Strictly returns IDs eligible for outer stack checkbox toggling:
     * - Must have a real matched candidate
     * - Must NOT already be in Vault
     * - Must NOT be Upcoming (Upcoming stays unselected / locked to Plan)
     */
    fun eligibleIdsForStack(items: List<BulkScannedItem>): Set<String> =
        items.asSequence()
            .filter { it.isSelectable && !it.toSmartDraftState().effectiveIsUnreleased }
            .map { it.id }
            .toSet()

    fun orderMembers(items: List<BulkScannedItem>): List<BulkScannedItem> {
        if (items.size <= 1) return items
        return items.sortedWith(
            compareBy<BulkScannedItem> { item ->
                val cat = BulkContentRules.classify(item)
                when {
                    item.bucket == BulkMatchBucket.ALREADY_ADDED -> 5
                    cat == BulkContentCategory.MAIN_SERIES && !item.mediaKind.isReading -> 0
                    cat == BulkContentCategory.MAIN_MOVIES -> 1
                    item.mediaKind.isReading && cat == BulkContentCategory.MAIN_SERIES -> 2
                    item.toSmartDraftState().effectiveIsUnreleased -> 3
                    else -> 4
                }
            }
                .thenBy { it.selectedSeasons.firstOrNull() ?: 99 }
                .thenBy { it.selectedCandidate?.year?.ifBlank { "9999" } ?: "9999" }
                .thenBy { (it.selectedCandidate?.summary?.title ?: it.cleanTitle).lowercase(Locale.ROOT) }
        )
    }

    fun groupItems(
        items: List<BulkScannedItem>,
        blueprintCatalog: StoryBlueprintCatalog? = null
    ): List<BulkStackEntry> {
        if (items.size <= 1) return items.map { BulkStackEntry.Single(it) }

        val parent = HashMap<String, String>(items.size)
        fun find(x: String): String {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]] ?: cur
                cur = parent[cur] ?: cur
            }
            return cur
        }
        fun union(a: String, b: String) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        val itemIdByProviderKey = HashMap<String, String>()
        val itemIdByHead = HashMap<String, String>()
        val itemIdByCollection = HashMap<String, String>()
        val itemIdByBlueprint = HashMap<String, String>()

        for (item in items) {
            parent[item.id] = item.id
            val summary = item.selectedCandidate?.summary
            if (summary != null) {
                val pKey = "${summary.source.lowercase(Locale.ROOT)}:${summary.providerId}"
                itemIdByProviderKey.putIfAbsent(pKey, item.id)

                val colKey = summary.collectionName?.let { BulkTitleParser.compactSpacingKey(it) }.orEmpty()
                if (colKey.length >= 4) {
                    val existing = itemIdByCollection[colKey]
                    if (existing != null) union(existing, item.id) else itemIdByCollection[colKey] = item.id
                }

                val bpKey = blueprintCatalog?.findForProvider(
                    source = summary.source,
                    providerId = summary.providerId,
                    franchiseKey = summary.franchiseKey,
                    title = summary.title
                )?.key?.lowercase(Locale.ROOT).orEmpty()
                if (bpKey.isNotEmpty()) {
                    val existing = itemIdByBlueprint[bpKey]
                    if (existing != null) union(existing, item.id) else itemIdByBlueprint[bpKey] = item.id
                }
            }

            val rawHead = BulkTitleParser.extractCoreFranchiseHead(summary?.title ?: item.cleanTitle)
            val headKey = BulkTitleParser.compactSpacingKey(rawHead)
            if (headKey.length >= 3) {
                val existing = itemIdByHead[headKey]
                if (existing != null) union(existing, item.id) else itemIdByHead[headKey] = item.id
            }
        }

        // Second pass: connect AniList/Stage-1 relationHints edges cleanly
        for (item in items) {
            val hints = item.selectedCandidate?.summary?.relationHints.orEmpty()
            for (hint in hints) {
                if (hint.relationType.uppercase(Locale.ROOT) !in STACKABLE_RELATION_TYPES) continue
                val targetKey = "${hint.targetSource.lowercase(Locale.ROOT)}:${hint.targetProviderId}"
                val targetItemId = itemIdByProviderKey[targetKey]
                if (targetItemId != null) {
                    union(item.id, targetItemId)
                }
            }
        }

        val grouped = LinkedHashMap<String, MutableList<BulkScannedItem>>()
        for (item in items) {
            val root = find(item.id)
            grouped.getOrPut(root) { mutableListOf() }.add(item)
        }

        return grouped.entries.map { (root, members) ->
            if (members.size < 2) {
                BulkStackEntry.Single(members.first())
            } else {
                val ordered = orderMembers(members)
                val cover = ordered.firstOrNull { !it.selectedCandidate?.summary?.posterUrl.isNullOrBlank() }
                    ?: ordered.first()
                val title = resolveFranchiseTitle(ordered, blueprintCatalog)
                val eligible = eligibleIdsForStack(ordered)
                val selectedEligible = ordered.count { it.id in eligible && it.selected }
                var seasonCount = 0
                var movieCount = 0
                var readingCount = 0
                var extraCount = 0
                var upcomingCount = 0
                var alreadyCount = 0

                for (m in ordered) {
                    if (m.bucket == BulkMatchBucket.ALREADY_ADDED) alreadyCount++
                    if (m.toSmartDraftState().effectiveIsUnreleased) upcomingCount++
                    val cat = BulkContentRules.classify(m)
                    when {
                        cat == BulkContentCategory.MAIN_MOVIES -> movieCount++
                        cat == BulkContentCategory.MAIN_SERIES && m.mediaKind.isReading -> readingCount++
                        cat == BulkContentCategory.MAIN_SERIES -> seasonCount++
                        else -> extraCount++
                    }
                }
                val fKey = BulkTitleParser.compactSpacingKey(title).ifBlank { root }
                BulkStackEntry.Stacked(
                    franchiseKey = fKey,
                    franchiseTitle = title,
                    items = ordered,
                    coverItem = cover,
                    seasonCount = seasonCount,
                    movieCount = movieCount,
                    readingCount = readingCount,
                    extraCount = extraCount,
                    eligibleIds = eligible,
                    selectedEligibleCount = selectedEligible,
                    upcomingCount = upcomingCount,
                    alreadyAddedCount = alreadyCount
                )
            }
        }
    }

    private fun resolveFranchiseTitle(
        members: List<BulkScannedItem>,
        blueprintCatalog: StoryBlueprintCatalog?
    ): String {
        val firstSummary = members.firstOrNull { it.selectedCandidate != null }?.selectedCandidate?.summary
        if (firstSummary != null) {
            val bpName = blueprintCatalog?.findForProvider(
                source = firstSummary.source,
                providerId = firstSummary.providerId,
                franchiseKey = firstSummary.franchiseKey,
                title = firstSummary.title
            )?.name
            if (!bpName.isNullOrBlank()) return bpName
            if (!firstSummary.collectionName.isNullOrBlank()) {
                return firstSummary.collectionName
                    .removeSuffix(" Collection")
                    .trim()
                    .ifBlank { firstSummary.collectionName }
            }
        }
        val mainMember = members.firstOrNull {
            BulkContentRules.classify(it) == BulkContentCategory.MAIN_SERIES &&
                (it.selectedSeasons.firstOrNull() ?: 1) == 1
        } ?: members.first()
        val rawTitle = mainMember.selectedCandidate?.summary?.title ?: mainMember.cleanTitle
        return BulkTitleParser.extractCoreFranchiseHead(rawTitle).ifBlank { rawTitle }
    }
}
