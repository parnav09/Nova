package com.example.domain

import com.example.data.remote.UnifiedCastMember
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class CastChangeKind {
    ADDED,
    UPDATED
}

data class CastDiffResult(
    val mergedCast: List<UnifiedCastMember>,
    val added: List<UnifiedCastMember> = emptyList(),
    val updated: List<UnifiedCastMember> = emptyList(),
    val removed: List<UnifiedCastMember> = emptyList(),
    val changeKindByKey: Map<String, CastChangeKind> = emptyMap(),
    val signature: String = "",
    val skippedDueToIncompleteResponse: Boolean = false
) {
    val hasChanges: Boolean get() = added.isNotEmpty() || updated.isNotEmpty() || removed.isNotEmpty()
    val summaryMessage: String
        get() = buildList {
            if (added.isNotEmpty()) add("+${added.size} added")
            if (updated.isNotEmpty()) add("${updated.size} updated")
            if (removed.isNotEmpty()) add("-${removed.size} removed")
        }.joinToString(" · ")
}

/**
 * Pure, deterministic Cast & Characters synchronization & offline cache engine.
 * - Deduplicates by stable provider ID when present, falling back to normalized name + role.
 * - Detects newly announced actors/characters, recast/portrait/VA updates, and removals.
 * - Safety guard: NEVER wipes cached cast on empty, offline, or partial error payloads.
 */
object CastSyncEngine {

    const val CACHE_KEY_PREFIX = "cast_cache:"
    const val CAST_TTL_MS = 48L * 3_600_000L // 48h fresh window; stale cache stays readable offline

    fun cacheKeyFor(source: String, providerId: String): String =
        "$CACHE_KEY_PREFIX${CanonicalMediaMatcher.canonicalKey(source, providerId)}"

    /** Stable identity key for matching the same actor/character across rechecks. */
    fun memberKey(member: UnifiedCastMember): String {
        val cleanId = member.id.trim().lowercase(Locale.ROOT)
        if (cleanId.isNotEmpty()) return "id:$cleanId"
        val cleanName = member.name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        return "nm:$cleanName"
    }

    /** Deduplicates and sorts cast members deterministically without dropping valid entries. */
    fun deduplicate(raw: List<UnifiedCastMember>): List<UnifiedCastMember> {
        val byKey = LinkedHashMap<String, UnifiedCastMember>()
        raw.forEachIndexed { idx, member ->
            val cleanName = member.name.trim()
            if (cleanName.isBlank()) return@forEachIndexed
            val normalized = member.copy(
                name = cleanName,
                role = member.role.trim(),
                secondaryLabel = member.secondaryLabel.trim(),
                roleCategory = normalizeRoleCategory(member.roleCategory, member.role),
                imageUrl = member.imageUrl?.takeIf { it.isNotBlank() && !it.equals("null", true) },
                order = if (member.order == Int.MAX_VALUE) idx else member.order
            )
            val key = memberKey(normalized)
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = normalized
            } else {
                // Keep richer fields if a duplicate appears (e.g. from aggregate + regular credits)
                byKey[key] = existing.copy(
                    role = existing.role.ifBlank { normalized.role },
                    imageUrl = existing.imageUrl ?: normalized.imageUrl,
                    secondaryLabel = existing.secondaryLabel.ifBlank { normalized.secondaryLabel },
                    roleCategory = if (existing.roleCategory == "MAIN" || normalized.roleCategory == "MAIN") "MAIN" else existing.roleCategory,
                    order = minOf(existing.order, normalized.order)
                )
            }
        }
        return byKey.values.sortedWith(
            compareBy<UnifiedCastMember>(
                { roleRank(it.roleCategory) },
                { it.order },
                { it.name.lowercase(Locale.ROOT) }
            )
        )
    }

    fun normalizeRoleCategory(rawCategory: String, roleText: String): String {
        val upper = rawCategory.trim().uppercase(Locale.ROOT)
        if (upper in setOf("MAIN", "SUPPORTING", "BACKGROUND")) {
            return if (upper == "BACKGROUND") "SUPPORTING" else upper
        }
        val rl = roleText.trim().lowercase(Locale.ROOT)
        return when {
            rl == "main" -> "MAIN"
            rl == "supporting" || rl == "background" -> "SUPPORTING"
            else -> "CAST"
        }
    }

    private fun roleRank(category: String): Int = when (category.uppercase(Locale.ROOT)) {
        "MAIN" -> 0
        "CAST" -> 1
        "SUPPORTING" -> 2
        else -> 3
    }

    /** Stable compact hash over cast IDs, names, roles, portraits, and secondary labels. */
    fun computeSignature(cast: List<UnifiedCastMember>): String {
        if (cast.isEmpty()) return ""
        return deduplicate(cast)
            .sortedBy { memberKey(it) }
            .joinToString("|") { "${memberKey(it)}:${it.name}:${it.role}:${it.secondaryLabel}:${it.imageUrl.orEmpty()}:${it.roleCategory}" }
            .hashCode()
            .toUInt()
            .toString(16)
    }

    /**
     * Diffs `cached` cast against `fresh` provider cast.
     * - When `fresh` is empty or `isComplete == false`, preserves `cached` verbatim (no accidental wipes).
     * - Adds newly announced members, updates changed role/name/portrait/VA, and removes dropped members.
     */
    fun diffAndMerge(
        cached: List<UnifiedCastMember>,
        fresh: List<UnifiedCastMember>,
        isComplete: Boolean = true
    ): CastDiffResult {
        val cleanCached = deduplicate(cached)
        val cleanFresh = deduplicate(fresh)

        if (cleanFresh.isEmpty() || !isComplete) {
            // Preserve offline cache safely; if cache was empty and partial data arrived, adopt partial data
            val kept = if (cleanCached.isNotEmpty()) cleanCached else cleanFresh
            return CastDiffResult(
                mergedCast = kept,
                signature = computeSignature(kept),
                skippedDueToIncompleteResponse = true
            )
        }

        val cachedByKey = cleanCached.associateBy { memberKey(it) }
        val freshByKey = cleanFresh.associateBy { memberKey(it) }

        val added = mutableListOf<UnifiedCastMember>()
        val updated = mutableListOf<UnifiedCastMember>()
        val removed = mutableListOf<UnifiedCastMember>()
        val changeKinds = LinkedHashMap<String, CastChangeKind>()

        for (member in cleanFresh) {
            val k = memberKey(member)
            val prev = cachedByKey[k]
            when {
                prev == null -> {
                    if (cleanCached.isNotEmpty()) {
                        added.add(member)
                        changeKinds[k] = CastChangeKind.ADDED
                    }
                }
                hasMeaningfulChange(prev, member) -> {
                    updated.add(member)
                    changeKinds[k] = CastChangeKind.UPDATED
                }
            }
        }

        if (cleanCached.isNotEmpty()) {
            for (prev in cleanCached) {
                val k = memberKey(prev)
                if (k !in freshByKey) {
                    removed.add(prev)
                }
            }
        }

        return CastDiffResult(
            mergedCast = cleanFresh,
            added = added,
            updated = updated,
            removed = removed,
            changeKindByKey = changeKinds,
            signature = computeSignature(cleanFresh),
            skippedDueToIncompleteResponse = false
        )
    }

    private fun hasMeaningfulChange(prev: UnifiedCastMember, next: UnifiedCastMember): Boolean {
        return !prev.name.equals(next.name, ignoreCase = false) ||
            !prev.role.equals(next.role, ignoreCase = false) ||
            !prev.secondaryLabel.equals(next.secondaryLabel, ignoreCase = false) ||
            (prev.imageUrl.orEmpty() != next.imageUrl.orEmpty()) ||
            (prev.roleCategory != next.roleCategory)
    }

    fun encodeToJson(cast: List<UnifiedCastMember>): String {
        val arr = JSONArray()
        deduplicate(cast).forEach { m ->
            arr.put(
                JSONObject().apply {
                    put("name", m.name)
                    put("role", m.role)
                    if (!m.imageUrl.isNullOrBlank()) put("img", m.imageUrl)
                    if (m.id.isNotBlank()) put("id", m.id)
                    if (m.secondaryLabel.isNotBlank()) put("sec", m.secondaryLabel)
                    put("cat", m.roleCategory)
                    put("ord", m.order)
                }
            )
        }
        return arr.toString()
    }

    fun decodeFromJson(raw: String?): List<UnifiedCastMember> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("name", "").trim()
                    if (name.isBlank()) continue
                    add(
                        UnifiedCastMember(
                            name = name,
                            role = o.optString("role", ""),
                            imageUrl = o.optString("img", "").takeIf { it.isNotBlank() && it != "null" },
                            id = o.optString("id", ""),
                            secondaryLabel = o.optString("sec", ""),
                            roleCategory = o.optString("cat", "CAST"),
                            order = o.optInt("ord", i)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
