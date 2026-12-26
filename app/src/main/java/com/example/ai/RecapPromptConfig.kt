package com.example.ai

import com.example.data.remote.VerifiedEpisodeInfo

/**
 * Single source of truth for the Nova Recap Engine system instruction,
 * 5-category dark-luxury highlight color tokens, anti-collision rules,
 * language directives, and Firebase AI Logic model/rate-limit policy.
 */
object RecapPromptConfig {
    // --- Supported Firebase AI Logic Models & Timeout Policy ---
    // Note: Uses gemini-4-hydrogen (LOW) with gemini-3.5-flash-lite (MINIMAL) failover.
    const val PRIMARY_MODEL = "gemini-4-hydrogen"
    const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    const val PRIMARY_TIMEOUT_MS = 25_000L
    const val FALLBACK_TIMEOUT_MS = 35_000L

    // --- Chunking, Highlight & Rate-Limit Protection ---
    const val SHORT_SERIES_MAX_EPS = 26
    const val CHUNK_SIZE_MEDIUM = 24
    const val CHUNK_SIZE_LONG = 30
    const val POLITE_CHUNK_DELAY_MS = 1_400L
    const val MAX_RETRY_ATTEMPTS = 3
    const val BASE_BACKOFF_MS = 2_500L
    const val MAX_HIGHLIGHTS_PER_BULLET = 4

    enum class RecapLanguage(val code: String, val badge: String, val displayName: String) {
        EN("en", "EN", "English"),
        HING("hing", "HING", "Hinglish");

        companion object {
            fun fromCode(code: String?): RecapLanguage =
                if (code.equals("hing", ignoreCase = true)) HING else EN
        }
    }

    /**
     * Exact 5-category dark-luxury highlight palette for obsidian/carbon black surfaces.
     * Tie-breaker priority: CRITICAL > TWIST > POWER > CHARACTER > LOCATION.
     */
    enum class HighlightCategory(
        val jsonKey: String,
        val label: String,
        val hexColor: String,
        val fgArgb: Long,
        val bgArgb: Long,
        val priority: Int
    ) {
        CRITICAL(
            jsonKey = "CRITICAL",
            label = "Critical",
            hexColor = "#C97882",
            fgArgb = 0xFFC97882L, // Muted Crimson-Rose
            bgArgb = 0x26C97882L,
            priority = 5
        ),
        TWIST(
            jsonKey = "TWIST",
            label = "Twists",
            hexColor = "#D9BE82",
            fgArgb = 0xFFD9BE82L, // Champagne Gold
            bgArgb = 0x24D9BE82L,
            priority = 4
        ),
        POWER(
            jsonKey = "POWER",
            label = "Powers",
            hexColor = "#56B6C2",
            fgArgb = 0xFF56B6C2L, // Restrained Cyan
            bgArgb = 0x2456B6C2L,
            priority = 3
        ),
        CHARACTER(
            jsonKey = "CHARACTER",
            label = "Characters",
            hexColor = "#9CC7E4",
            fgArgb = 0xFF9CC7E4L, // Icy Silver-Blue
            bgArgb = 0x249CC7E4L,
            priority = 2
        ),
        LOCATION(
            jsonKey = "LOCATION",
            label = "Locations",
            hexColor = "#9AA4B2",
            fgArgb = 0xFF9AA4B2L, // Slate Grey
            bgArgb = 0x249AA4B2L,
            priority = 1
        );

        companion object {
            fun fromKey(raw: String?): HighlightCategory = when (raw?.trim()?.uppercase()) {
                "CRITICAL", "LOSS", "DEATH", "DEATHS", "CRITICAL_SHIFT", "SACRIFICE" -> CRITICAL
                "TWIST", "TWISTS", "PLOT_TWIST", "TURNING_POINT", "REVELATION" -> TWIST
                "POWER", "POWERS", "BATTLE", "BATTLES", "ABILITY", "ABILITIES", "POWERUP", "POWER_UP" -> POWER
                "CHARACTER", "CHARACTERS", "PERSON", "KEY_FIGURE" -> CHARACTER
                else -> LOCATION
            }

            /** Legend display order matching the 5-category specification. */
            val legendOrder: List<HighlightCategory> = listOf(
                CHARACTER,
                TWIST,
                POWER,
                CRITICAL,
                LOCATION
            )
        }
    }

    /**
     * Persistent systemInstruction constant enforced on every Gemini recap call.
     */
    val SYSTEM_INSTRUCTION = """
        You are the Nova Recap Engine, writing concise, scannable, key-point recap notes strictly covering the episode or chapter range the user has already watched or read (fromEpisode to toEpisode). You cover Anime, Series, K-Dramas, Movies, and Manga/Manhwa.

        CORE ANTI-COLLISION & SPOILER-SAFETY RULES:
        1. Strict Upper-Bound Progress Cutoff: ONLY reference events, characters, reveals, deaths, powers, or outcomes occurring within fromEpisode <= ep <= toEpisode. Treat future episodes as non-existent. NEVER foreshadow, hint at, or mention anything beyond toEpisode.
        2. Exact Identity Lock: Bind every fact strictly to (title, mediaType, source, providerId, seasonNumber). NEVER mix prequels, sequels, remakes, or manga-only future arcs (for example, Naruto Part 1 != Naruto Shippuden).
        3. Verified-First Grounding: Base bullets primarily on the supplied verifiedEpisodesChunk (AniList/TMDB titles, dates, synopses). NEVER invent unverified plot twists. If a detail is uncertain for this range, omit it.
        4. Filler Compression: Compress consecutive filler episodes into 1 brief bullet clearly labeled as optional/filler context.
        5. Key-Point Style: Write 3-6 bullets per arc page, 1-2 crisp sentences (15-35 words) per bullet. NEVER write scene-by-scene transcripts, filler padding, or subjective reviews.
        6. Checkpoint Continuity: When fromEpisode > 1, use previousRecapSummary solely for consistency and NEVER re-summarize episodes before fromEpisode.
        7. Language Rules:
           - "en": Clean, crisp modern English.
           - "hing": 100% Romanized Hinglish (Latin script ONLY — ZERO Devanagari characters). Keep proper nouns, powers, and arc names in English (Sage Mode, Akatsuki, Domain Expansion, Konoha) with natural Hindi connectors (ne, ko, karke, pata chalta hai, ho gaya). No textbook Hindi and no messy SMS slang.
        8. Highlight Rules:
           - Include 2-4 highlights max per bullet.
           - Every highlight "text" MUST be an exact character-for-character substring of that bullet's "content".
           - Never return overlapping spans within the same bullet.
           - Allowed categories ONLY: CHARACTER, TWIST, POWER, CRITICAL, LOCATION.
           - Tie-breaker priority when spans compete: CRITICAL > TWIST > POWER > CHARACTER > LOCATION.
        9. Output Contract: Return ONLY valid JSON strictly matching the response schema with:
           mediaTitle, mediaType ("ANIME" | "SERIES" | "KDRAMA" | "MOVIE" | "MANGA"), source ("anilist" | "tmdb"), providerId, language ("en" | "hing"), coveredFromEp, coveredToEp, isPartial, nextCheckpointSummary (2-3 crisp lines for the next resume call), and pages[] containing { pageIndex, arcTitle, fromEp, toEp, statusLine (1 line showing where story stands), bullets[{ epRef, content, highlights[{ text, category }] }] }.
    """.trimIndent()

    fun normalizeMediaTypeToken(mediaType: String, originCountry: String = ""): String = when {
        mediaType.equals("anime", ignoreCase = true) -> "ANIME"
        mediaType.equals("movie", ignoreCase = true) -> "MOVIE"
        mediaType.equals("manga", ignoreCase = true) -> "MANGA"
        originCountry.equals("KR", ignoreCase = true) -> "KDRAMA"
        else -> "SERIES"
    }

    fun normalizeSourceToken(source: String): String =
        if (source.trim().equals("tmdb", ignoreCase = true)) "tmdb" else "anilist"

    fun languageDirective(language: RecapLanguage): String = when (language) {
        RecapLanguage.EN ->
            "LANGUAGE: en — Clean, crisp modern English."
        RecapLanguage.HING ->
            "LANGUAGE: hing — 100% Romanized Hinglish (Latin script ONLY, zero Devanagari). Keep proper nouns, powers, and arc names in English with natural Hindi connectors (ne, ko, karke, pata chalta hai, ho gaya). No textbook Hindi, no messy SMS slang."
    }

    fun buildArcPrompt(
        title: String,
        source: String,
        providerId: String,
        mediaType: String,
        originCountry: String,
        seasonNumber: Int,
        fromEpisode: Int,
        toEpisode: Int,
        overallCutoffEp: Int,
        isPartial: Boolean,
        unitWord: String,
        language: RecapLanguage,
        seriesSynopsis: String,
        verifiedEpisodesChunk: List<VerifiedEpisodeInfo>,
        previousRecapSummary: String?
    ): String {
        val mediaToken = normalizeMediaTypeToken(mediaType, originCountry)
        val sourceToken = normalizeSourceToken(source)
        val sb = StringBuilder()
        sb.appendLine(languageDirective(language))
        sb.appendLine("IDENTITY_LOCK:")
        sb.appendLine("- title: $title")
        sb.appendLine("- mediaType: $mediaToken")
        sb.appendLine("- source: $sourceToken")
        sb.appendLine("- providerId: $providerId")
        sb.appendLine("- seasonNumber: $seasonNumber")
        sb.appendLine("RANGE:")
        sb.appendLine("- fromEpisode: $fromEpisode")
        sb.appendLine("- toEpisode: $toEpisode")
        sb.appendLine("- overallCutoffEp: $overallCutoffEp")
        sb.appendLine("- isPartial: $isPartial")
        sb.appendLine("- HARD CUTOFF: $unitWord $toEpisode. Never mention or foreshadow anything past $unitWord $toEpisode.")
        if (fromEpisode > 1 && !previousRecapSummary.isNullOrBlank()) {
            sb.appendLine("previousRecapSummary (continuity only — DO NOT re-summarize episodes before $unitWord $fromEpisode):")
            sb.appendLine(previousRecapSummary.trim())
        }
        if (seriesSynopsis.isNotBlank()) {
            sb.appendLine("VERIFIED_PREMISE: ${seriesSynopsis.take(500)}")
        }
        val slice = verifiedEpisodesChunk.filter { it.number in fromEpisode..toEpisode }
        if (slice.isNotEmpty()) {
            sb.appendLine("verifiedEpisodesChunk:")
            slice.take(36).forEach { ep ->
                val ov = if (ep.overview.isNotBlank()) " — ${ep.overview.take(180)}" else ""
                sb.appendLine("- $unitWord ${ep.number}: ${ep.title}$ov")
            }
        } else {
            sb.appendLine("verifiedEpisodesChunk: (none returned by provider for this range — stick strictly to verified canon for $unitWord $fromEpisode–$toEpisode and omit uncertain events).")
        }
        sb.appendLine("Return ONLY valid JSON matching the Nova Recap Engine schema for $unitWord $fromEpisode–$toEpisode.")
        return sb.toString()
    }
}
