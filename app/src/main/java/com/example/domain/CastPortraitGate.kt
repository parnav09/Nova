package com.example.domain

import com.example.data.remote.UnifiedCastMember
import java.util.Locale

/**
 * Media-aware Cast & Characters verification, portrait ranking, and monogram initials gate.
 *
 * Strictly guarantees:
 * 1. Placeholder/default silhouettes (e.g. AniList default.jpg) are nulled so the bespoke
 *    Dark-Luxury Monogram Avatar renders cleanly instead of broken or generic imagery.
 * 2. Duplicate entries are merged keeping the highest-quality verified portrait and richer VA/role.
 * 3. Ordering respects canonical billing: MAIN protagonists -> SUPPORTING -> CAST -> provider order.
 * 4. Names are cleaned consistently for Anime, Manga/Manhwa, and K-Dramas.
 */
object CastPortraitGate {

    private val PLACEHOLDER_PATTERNS = listOf(
        "/default.jpg",
        "/default.png",
        "no_image",
        "noimage",
        "no-image",
        "placeholder",
        "avatar_default",
        "missing_person",
        "questionmark",
        "silhouette",
        "blank.png",
        "null"
    )
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val NON_LETTER_START_REGEX = Regex("^[^\\p{L}\\p{N}]+")

    fun cleanDisplayName(raw: String): String {
        val collapsed = raw.trim().replace(MULTI_SPACE_REGEX, " ")
        return collapsed.trim(',', ';', '|')
    }

    /** True only for real, verified, non-placeholder HTTP portrait URLs. */
    fun isValidPortraitUrl(rawUrl: String?): Boolean {
        val url = rawUrl?.trim()?.takeIf { it.isNotBlank() } ?: return false
        if (!(url.startsWith("https://") || url.startsWith("http://"))) return false
        val lower = url.lowercase(Locale.ROOT)
        if (lower.endsWith("/null") || lower.endsWith("=null")) return false
        if (PLACEHOLDER_PATTERNS.any { lower.contains(it) }) return false
        return true
    }

    /**
     * Scores a candidate portrait URL so clean, high-res official portraits win over low-res crops.
     * Returns 0 if invalid.
     */
    fun scorePortrait(rawUrl: String?, mediaType: String): Int {
        if (!isValidPortraitUrl(rawUrl)) return 0
        val lower = rawUrl!!.lowercase(Locale.ROOT)
        var score = 50
        val mt = mediaType.trim().lowercase(Locale.ROOT)

        when {
            lower.contains("image.tmdb.org/t/p/original") -> score += 35
            lower.contains("image.tmdb.org/t/p/w780") || lower.contains("image.tmdb.org/t/p/h632") -> score += 32
            lower.contains("image.tmdb.org/t/p/w500") -> score += 26
            lower.contains("image.tmdb.org/t/p/w342") -> score += 18
            lower.contains("image.tmdb.org/t/p/w185") -> score += 6
            lower.contains("s4.anilist.co/file/anilistcdn/character/large") -> score += 34
            lower.contains("s4.anilist.co/file/anilistcdn/character/medium") -> score += 16
            lower.contains("anilistcdn") -> score += 20
            lower.contains("uploads.mangadex.org/covers") -> score += 22
        }

        // Strongly prefer official TMDB profile portraits on live-action / K-Dramas
        if (mt in setOf("movie", "series", "tv", "kdrama") && lower.contains("image.tmdb.org")) {
            score += 12
        }
        // Strongly prefer AniList official character artwork on anime / manga
        if (mt in setOf("anime", "manga", "manhwa") && lower.contains("anilistcdn/character")) {
            score += 12
        }
        // Penalize tiny/cropped/gif/webp-thumb patterns
        if (lower.endsWith(".gif")) score -= 40
        if (lower.contains("thumb") || lower.contains("_small") || lower.contains("s50")) score -= 20
        return score.coerceAtLeast(1)
    }

    /** Generates crisp 1–2 uppercase initials for the bespoke Dark-Luxury Monogram Avatar. */
    fun monogramInitials(rawName: String): String {
        val cleaned = cleanDisplayName(rawName)
        if (cleaned.isBlank()) return "?"
        val words = cleaned.split(" ")
            .map { it.replace(NON_LETTER_START_REGEX, "").trim() }
            .filter { it.isNotEmpty() && it.first().isLetterOrDigit() }
        return when {
            words.isEmpty() -> cleaned.take(1).uppercase(Locale.ROOT)
            words.size == 1 -> words[0].take(2).uppercase(Locale.ROOT).take(if (words[0].length >= 2 && words[0][1].isUpperCase()) 2 else 1)
            else -> "${words.first().first()}${words.last().first()}".uppercase(Locale.ROOT)
        }
    }

    private fun roleRank(roleCategory: String): Int = when (roleCategory.trim().uppercase(Locale.ROOT)) {
        "MAIN" -> 0
        "SUPPORTING" -> 1
        "CAST" -> 2
        else -> 3
    }

    /**
     * Verifies, deduplicates, sanitizes portrait URLs, and canonically orders cast entries.
     * Any entry whose portrait fails validation has `imageUrl = null` so the Monogram Avatar renders cleanly.
     */
    fun verifyAndRankCast(
        raw: List<UnifiedCastMember>,
        mediaType: String
    ): List<UnifiedCastMember> {
        if (raw.isEmpty()) return emptyList()
        val byKey = LinkedHashMap<String, UnifiedCastMember>(raw.size)
        for (member in raw) {
            val cleanName = cleanDisplayName(member.name)
            if (cleanName.isBlank()) continue
            val cleanRole = cleanDisplayName(member.role)
            val cleanSecondary = cleanDisplayName(member.secondaryLabel)
            val verifiedUrl = member.imageUrl?.trim()?.takeIf { isValidPortraitUrl(it) }
            val normalized = member.copy(
                name = cleanName,
                role = cleanRole,
                secondaryLabel = cleanSecondary,
                imageUrl = verifiedUrl
            )
            val key = if (normalized.id.isNotBlank()) {
                normalized.id.trim().lowercase(Locale.ROOT)
            } else {
                "n:${cleanName.lowercase(Locale.ROOT)}"
            }
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = normalized
            } else {
                val existingScore = scorePortrait(existing.imageUrl, mediaType)
                val nextScore = scorePortrait(normalized.imageUrl, mediaType)
                val bestUrl = if (nextScore > existingScore) normalized.imageUrl else existing.imageUrl
                val bestRole = existing.role.ifBlank { normalized.role }
                val bestSecondary = existing.secondaryLabel.ifBlank { normalized.secondaryLabel }
                val bestCategory = if (roleRank(normalized.roleCategory) < roleRank(existing.roleCategory)) {
                    normalized.roleCategory
                } else {
                    existing.roleCategory
                }
                byKey[key] = existing.copy(
                    imageUrl = bestUrl,
                    role = bestRole,
                    secondaryLabel = bestSecondary,
                    roleCategory = bestCategory,
                    order = minOf(existing.order, normalized.order)
                )
            }
        }
        return byKey.values.sortedWith(
            compareBy<UnifiedCastMember>(
                { roleRank(it.roleCategory) },
                { it.order },
                { if (it.imageUrl != null) 0 else 1 },
                { it.name.lowercase(Locale.ROOT) }
            )
        )
    }
}
