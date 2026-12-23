package com.example.domain

import com.example.data.local.MediaItemEntity

/**
 * Pure diff engine detecting newly added phases, sagas, movies, or anime arcs inside
 * curated franchise blueprints compared against a user's existing saved Timelines.
 * Respects user-deleted trash items so nothing intentionally removed is ever re-added.
 */
data class TimelineAppendPlan(
    val blueprintKey: String,
    val franchiseName: String,
    val newNodes: List<BlueprintNode>,
    val notificationTitle: String,
    val notificationBody: String
)

object TimelineSyncEngine {

    /**
     * Returns all franchise blueprints that the user is already tracking (at least 1 active item matches),
     * paired with the new canon nodes not yet present in active items OR trash.
     */
    fun computeAutoAppendPlans(
        catalog: StoryBlueprintCatalog,
        activeItems: List<MediaItemEntity>,
        trashedItems: List<MediaItemEntity> = emptyList(),
        todayIsoDate: String = MediaTerminology.todayIsoDate()
    ): List<TimelineAppendPlan> {
        if (activeItems.isEmpty() || catalog.blueprints.isEmpty()) return emptyList()

        val activeKeys = activeItems
            .filter { it.providerId.isNotBlank() }
            .map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
            .toSet()

        val trashedKeys = trashedItems
            .filter { it.providerId.isNotBlank() }
            .map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
            .toSet()

        val plans = mutableListOf<TimelineAppendPlan>()
        for (bp in catalog.blueprints) {
            val isTrackedFranchise = activeItems.any { item ->
                bp.matchesProviderKey(item.source, item.providerId) ||
                    bp.matchesFranchiseKeyOrTitle(item.franchiseId, item.title)
            }
            if (!isTrackedFranchise) continue

            val missingCanon = bp.nodes.filter { node ->
                !node.canonClass.isPureFiller &&
                    !SeasonPartConsolidator.isSymbolicPlaceholderId(node.providerId) &&
                    node.canonicalKey !in activeKeys &&
                    node.canonicalKey !in trashedKeys
            }
            if (missingCanon.isEmpty()) continue

            val lead = missingCanon.first().title
            val body = when {
                missingCanon.size == 1 -> "$lead was added to your ${bp.name} Timeline as Plan."
                else -> "$lead & ${missingCanon.size - 1} more new entries were added to Plan."
            }
            val headline = if (missingCanon.any { it.releaseDate.isBlank() || it.releaseDate > todayIsoDate }) {
                "${bp.name} Timeline Updated"
            } else {
                "New entries in ${bp.name} Timeline"
            }
            plans.add(
                TimelineAppendPlan(
                    blueprintKey = bp.key,
                    franchiseName = bp.name,
                    newNodes = missingCanon,
                    notificationTitle = headline,
                    notificationBody = body
                )
            )
        }
        return plans
    }

    /** Formats a human-readable upcoming/TBA badge label for Story Timeline cards. */
    fun formatReleaseBadge(releaseDate: String, isUpcoming: Boolean): String? {
        val clean = releaseDate.trim()
        return when {
            clean.isBlank() && isUpcoming -> "Upcoming · TBA"
            clean.isBlank() -> null
            isUpcoming -> "Upcoming · ${MediaTerminology.formatShortDate(clean) ?: clean.take(10)}"
            else -> clean.take(4)
        }
    }
}
