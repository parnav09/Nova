package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.LocalJournalAiHelper
import com.example.ai.RecapBullet
import com.example.ai.RecapEntityCache
import com.example.ai.RecapEntityChip
import com.example.ai.RecapPromptConfig
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
import com.example.data.local.EpisodeMemoryEntity
import com.example.data.local.EpisodeRecapPageEntity
import com.example.data.local.FinalePersonalLog
import com.example.data.local.InternalJournalNotes
import com.example.data.local.NovaDatabase
import com.example.data.local.SeasonUnitEntity
import com.example.data.local.VaultRollupEngine
import com.example.data.media.AdaptiveArtworkTint
import com.example.data.media.AdaptiveImagePolicy
import com.example.data.media.AssetSlotKind
import com.example.data.media.EffectiveImageTier
import com.example.data.remote.UnifiedCastMember
import com.example.domain.CastPortraitGate
import com.example.domain.NovaTextUtils
import com.example.domain.ReleaseEligibilityResolver
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private val FINALE_MOOD_TAGS = listOf("Peak", "Bittersweet", "Emotional", "Hype", "Cozy", "Rewatch")

private data class SeenCastAggregate(
    val entity: RecapEntityChip,
    val appearances: Int,
    val debutUnitNumber: Int,
    val latestUnitNumber: Int,
    val latestPageLabel: String
)

private data class RatingPoint(
    val pageIndexInSorted: Int,
    val unitNumber: Int,
    val displayNum: Int,
    val rating: Int
)

/**
 * Computes whether the Last Page Finale spread should appear at the end of the pager.
 * Rolling back progress immediately hides the spread while preserving saved local records.
 */
fun shouldShowJournalLastPage(
    mediaType: String,
    unit: SeasonUnitEntity?,
    pages: List<EpisodeRecapPageEntity>,
    currentProgress: Int
): Boolean {
    if (pages.isEmpty()) return false
    val norm = mediaType.trim().lowercase()
    val isMovie = norm == "movie"
    val isPrint = ReleaseEligibilityResolver.isPrintMedia(norm)
    val isCompleted = unit?.unitStatus.equals("completed", true)
    return when {
        isMovie -> isCompleted || currentProgress >= 1
        isPrint -> currentProgress > 0
        else -> {
            val total = unit?.totalEpisodes ?: 0
            isCompleted || (total > 0 && currentProgress >= total)
        }
    }
}

private fun finaleHeaderLabel(
    mediaType: String,
    unit: SeasonUnitEntity?,
    currentProgress: Int
): String {
    val norm = mediaType.trim().lowercase()
    val seasonNum = (unit?.seasonNumber ?: 1).coerceAtLeast(1)
    val partNum = unit?.partNumber ?: 0
    val airing = unit?.airingStatus?.lowercase().orEmpty()
    val isCompleted = unit?.unitStatus.equals("completed", true)
    val isHiatus = airing.contains("hiatus") || airing.contains("pause")
    val isOngoing = unit?.isOngoing == true || airing.contains("airing") || airing.contains("releasing")

    return when (norm) {
        "movie" -> "POST-WATCH FINALE"
        "kdrama" -> if (isCompleted) "DRAMA COMPLETE" else "SEASON $seasonNum FINALE"
        "series", "tv" -> "SEASON $seasonNum FINALE"
        "manga" -> when {
            isCompleted && !isOngoing -> "SERIES COMPLETE"
            (unit?.volumesRead ?: 0) > 0 && !isOngoing -> "VOLUME ${unit?.volumesRead} WRAP"
            else -> "CAUGHT UP · CH $currentProgress"
        }
        "manhwa", "manhua" -> when {
            isHiatus -> "ON HIATUS · CH $currentProgress"
            isCompleted && !isOngoing -> "SEASON $seasonNum COMPLETE"
            else -> "CAUGHT UP · CH $currentProgress"
        }
        else -> when {
            partNum > 0 -> "COUR $partNum WRAP"
            else -> "SEASON $seasonNum FINALE"
        }
    }
}

/**
 * Tailored obsidian Finale spread covering all 6 media types:
 * Anime, Series, K-Drama, Movies, Manga, and Manhwa.
 *
 * Scope lock:
 * - Adaptive muted artwork tint (`ambientWash` + `accentHighlight`) is applied ONLY here
 *   and on "In Play Now" character sheet.
 * - Zero personal logs, ratings, reviews, or local AI summaries are ever uploaded.
 * - Safe mode (`en_sf` / `hing_sf`) mutes/hides twist-episode counts completely.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JournalLastPageSpread(
    workId: String,
    workTitle: String,
    mediaType: String,
    unit: SeasonUnitEntity?,
    sortedPages: List<EpisodeRecapPageEntity>,
    memoryByPage: Map<Int, EpisodeMemoryEntity>,
    castRoster: List<UnifiedCastMember>,
    currentProgress: Int,
    language: RecapLanguage,
    spoilerMode: SpoilerMode,
    imageTier: EffectiveImageTier,
    artworkTint: AdaptiveArtworkTint,
    sequelUnit: SeasonUnitEntity?,
    movieActBeats: List<RecapBullet>,
    onJumpToEpisodePage: (epIdxInSorted: Int) -> Unit,
    onOpenSeenCharacter: (RecapEntityChip, Int, String) -> Unit,
    onSelectSequelUnit: ((String) -> Unit)?,
    onShareFinale: (isSpoilerMasked: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current

    val normType = mediaType.trim().lowercase()
    val isMovie = normType == "movie"
    val isPrint = ReleaseEligibilityResolver.isPrintMedia(normType)
    val isSafe = spoilerMode == SpoilerMode.SPOILER_FREE
    val unitId = unit?.unitId.orEmpty()
    val activeStorageKey = remember(language, spoilerMode) {
        RecapPromptConfig.storageKeyFor(language, spoilerMode)
    }
    val progressCap = if (isMovie) Int.MAX_VALUE else currentProgress.coerceAtLeast(1)
    val visiblePages = remember(sortedPages, progressCap) {
        sortedPages.filter { it.pageUnitNumber <= progressCap }
    }
    val offset = unit?.episodeOffset ?: 0

    // Header title tailored across all 6 media types
    val headerBadge = remember(mediaType, unit, currentProgress) {
        finaleHeaderLabel(mediaType, unit, currentProgress)
    }

    // Aggregate rating curve strictly from local My Ep Memory entries
    val ratingPoints = remember(visiblePages, memoryByPage, isMovie, offset) {
        visiblePages.mapIndexedNotNull { idx, pg ->
            val memKey = if (isMovie) 0 else pg.pageUnitNumber
            val score = memoryByPage[memKey]?.rating10?.takeIf { it in 1..10 } ?: return@mapIndexedNotNull null
            RatingPoint(
                pageIndexInSorted = sortedPages.indexOfFirst { it.pageUnitNumber == pg.pageUnitNumber }.coerceAtLeast(idx),
                unitNumber = pg.pageUnitNumber,
                displayNum = offset + pg.pageUnitNumber,
                rating = score
            )
        }
    }
    val avgRating = remember(ratingPoints, memoryByPage) {
        if (ratingPoints.isNotEmpty()) {
            ratingPoints.map { it.rating }.average().toFloat()
        } else {
            memoryByPage[0]?.rating10?.takeIf { it in 1..10 }?.toFloat()
        }
    }
    val topMood = remember(memoryByPage) {
        memoryByPage.values
            .mapNotNull { it.reactionTag?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
    }

    // Safe mode guardrail: hide/mute twist-episode counts completely
    val twistCount = remember(visiblePages, isSafe) {
        if (isSafe) 0 else visiblePages.count { it.isMajorTwist }
    }

    // Aggregate Seen Cast strictly from visiblePages <= currentProgress
    val seenCast = remember(visiblePages, mediaType, offset) {
        val map = LinkedHashMap<String, SeenCastAggregate>()
        val prefix = if (isPrint) "CH" else "EP"
        visiblePages.forEach { pg ->
            val cacheKey = "${pg.storageKey}|${pg.workId}|${pg.unitId}|${pg.pageUnitNumber}|${pg.updatedAt}"
            val chips = RecapEntityCache.getOrDecode(cacheKey, pg.entitiesJson)
            val label = if (isMovie) "MOVIE" else "$prefix ${(offset + pg.pageUnitNumber).toString().padStart(2, '0')}"
            chips.forEach { chip ->
                val norm = NovaTextUtils.normalizeTitle(chip.name)
                if (norm.isEmpty()) return@forEach
                val prev = map[norm]
                if (prev == null) {
                    map[norm] = SeenCastAggregate(
                        entity = chip,
                        appearances = 1,
                        debutUnitNumber = pg.pageUnitNumber,
                        latestUnitNumber = pg.pageUnitNumber,
                        latestPageLabel = label
                    )
                } else {
                    map[norm] = prev.copy(
                        entity = chip.copy(isNew = prev.entity.isNew || chip.isNew),
                        appearances = prev.appearances + 1,
                        debutUnitNumber = minOf(prev.debutUnitNumber, pg.pageUnitNumber),
                        latestUnitNumber = maxOf(prev.latestUnitNumber, pg.pageUnitNumber),
                        latestPageLabel = if (pg.pageUnitNumber >= prev.latestUnitNumber) label else prev.latestPageLabel
                    )
                }
            }
        }
        map.values.sortedWith(
            compareByDescending<SeenCastAggregate> { it.appearances }
                .thenBy { it.debutUnitNumber }
        )
    }
    var castFilter by remember { mutableStateOf("ALL") }
    val filteredSeenCast = remember(seenCast, castFilter) {
        when (castFilter) {
            "MAIN" -> seenCast.filter { it.entity.importance.equals("MAIN", true) }
            "KEY" -> seenCast.filter { it.entity.importance.equals("KEY", true) }
            "NEW" -> seenCast.filter { it.entity.isNew }
            else -> seenCast
        }
    }

    // Load & persist private FinalePersonalLog inside InternalJournalNotes
    var personalLog by remember(workId, unitId) { mutableStateOf(FinalePersonalLog()) }
    var draftRating by remember(workId, unitId) { mutableStateOf<Int?>(null) }
    var draftMood by remember(workId, unitId) { mutableStateOf<String?>(null) }
    var draftFavorite by remember(workId, unitId) { mutableStateOf("") }
    var draftReview by remember(workId, unitId) { mutableStateOf("") }
    var justSaved by remember(workId, unitId) { mutableStateOf(false) }

    // Optional on-demand local Finale AI Summary
    var aiSummaryText by remember(workId, unitId, activeStorageKey) { mutableStateOf<String?>(null) }
    var aiSummaryLoading by remember(workId, unitId, activeStorageKey) { mutableStateOf(false) }
    var aiSummaryError by remember(workId, unitId, activeStorageKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(workId, unitId, activeStorageKey) {
        if (workId.isBlank() || unitId.isBlank()) return@LaunchedEffect
        val dao = NovaDatabase.getInstance(context).novaDao()
        val (loadedLog, loadedAi) = withContext(Dispatchers.IO) {
            val logNote = runCatching {
                dao.getNoteById(InternalJournalNotes.finaleLogId(workId, unitId))
            }.getOrNull()
            val aiNote = runCatching {
                dao.getNoteById(InternalJournalNotes.finaleAiSummaryId(workId, unitId, activeStorageKey))
            }.getOrNull()
            InternalJournalNotes.parseFinaleLog(logNote) to aiNote?.text?.takeIf { it.isNotBlank() }
        }
        personalLog = loadedLog
        draftRating = loadedLog.overallRating10
        draftMood = loadedLog.moodTag
        draftFavorite = loadedLog.favoriteMoment
        draftReview = loadedLog.finalReview
        aiSummaryText = loadedAi
    }

    val isDirty = draftRating != personalLog.overallRating10 ||
        draftMood != personalLog.moodTag ||
        draftFavorite.trim() != personalLog.favoriteMoment ||
        draftReview.trim() != personalLog.finalReview

    // Instant local-derived summary (0 API calls, Safe mode mutes twists)
    val localSummary = remember(visiblePages, avgRating, topMood, twistCount, isSafe, isMovie, isPrint, mediaType) {
        val unitWord = if (isPrint) "chapter" else "episode"
        val unitPlural = if (isPrint) "chapters" else "episodes"
        buildString {
            if (isMovie) {
                append("Post-watch wrap logged for $workTitle")
            } else {
                append("${visiblePages.size} ${if (visiblePages.size == 1) unitWord else unitPlural} archived")
            }
            if (avgRating != null) append(" · Avg ${"%.1f".format(avgRating)} / 10")
            if (!topMood.isNullOrBlank()) append(" · Dominant mood: $topMood")
            if (!isSafe && twistCount > 0) {
                append(" · $twistCount major ${if (twistCount == 1) "twist" else "twists"}")
            }
            append(".")
        }
    }

    SpatialGlassSurface(
        modifier = modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to artworkTint.ambientWash,
                            0.42f to VoidBlack.copy(alpha = 0.96f),
                            1f to VoidBlack
                        )
                    )
                )
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("journal_last_page_spread"),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Header Banner
                item(key = "finale_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = artworkTint.accentHighlight.copy(alpha = 0.14f),
                                border = BorderStroke(0.75.dp, artworkTint.accentHighlight.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = headerBadge,
                                    color = artworkTint.accentHighlight,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            if (isSafe) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = FrostCyan.copy(alpha = 0.10f),
                                    border = BorderStroke(0.75.dp, FrostCyan.copy(alpha = 0.40f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shield,
                                            contentDescription = null,
                                            tint = FrostCyan,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = "Safe",
                                            color = FrostCyan,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = workTitle,
                            color = PureWhite,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 23.sp,
                            lineHeight = 28.sp
                        )
                        val subLine = remember(mediaType, unit, visiblePages.size, isPrint, isMovie) {
                            when {
                                isMovie -> "Film Archive · Personal Wrap"
                                isPrint -> buildString {
                                    append("${visiblePages.size} Chapters Logged")
                                    unit?.volumesRead?.takeIf { it > 0 }?.let { append(" · Vol. $it") }
                                }
                                else -> buildString {
                                    append("${visiblePages.size} Episodes")
                                    unit?.runtimeMin?.takeIf { it > 0 }?.let { append(" · ~${it * visiblePages.size} min") }
                                }
                            }
                        }
                        Text(
                            text = subLine,
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                // 2. Compact Stats Strip (twists muted/hidden in Safe mode)
                item(key = "finale_stats") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FinaleStatCard(
                            label = if (isMovie) "SCORE" else if (isPrint) "CHAPTERS" else "EPISODES",
                            value = if (isMovie) (avgRating?.let { "${"%.0f".format(it)}/10" } ?: "—") else "${visiblePages.size}",
                            accent = artworkTint.accentHighlight,
                            modifier = Modifier.weight(1f)
                        )
                        FinaleStatCard(
                            label = "AVG RATING",
                            value = avgRating?.let { "%.1f".format(it) } ?: "—",
                            accent = ChampagneGold,
                            modifier = Modifier.weight(1f)
                        )
                        FinaleStatCard(
                            label = if (!isSafe && !isMovie) "TWISTS" else "MOOD",
                            value = if (!isSafe && !isMovie) "$twistCount" else (topMood ?: "—"),
                            accent = if (!isSafe && twistCount > 0 && !isMovie) DroppedSoftRed else FrostCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 3. Movie Act mini timeline (Movies only)
                if (isMovie && movieActBeats.isNotEmpty()) {
                    item(key = "finale_movie_acts") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = OnyxRaised,
                            border = BorderStroke(0.75.dp, GlassBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "ACT TIMELINE",
                                    color = artworkTint.accentHighlight,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                                movieActBeats.take(3).forEachIndexed { idx, act ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = "0${idx + 1}",
                                            color = artworkTint.accentHighlight,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            style = TextStyle(fontFeatureSettings = "tnum")
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = act.title.ifBlank { act.epRef.ifBlank { "Act ${idx + 1}" } },
                                                color = TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if (act.content.isNotBlank()) {
                                                Text(
                                                    text = act.content,
                                                    color = TextSecondary,
                                                    fontSize = 11.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                if (isSafe) {
                                    Text(
                                        text = "Post-credit scene details stay hidden in Safe mode.",
                                        color = FrostCyan.copy(alpha = 0.8f),
                                        fontSize = 10.5.sp,
                                        fontStyle = FontStyle.Italic
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Interactive Episode Rating Curve (non-Movies)
                if (!isMovie) {
                    item(key = "finale_rating_curve") {
                        FinaleRatingCurveCard(
                            points = ratingPoints,
                            accent = artworkTint.accentHighlight,
                            isPrint = isPrint,
                            onJumpToPoint = { pt ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onJumpToEpisodePage(pt.pageIndexInSorted)
                            }
                        )
                    }
                }

                // 5. Local-Derived Summary + Optional On-Demand AI Summary Button
                item(key = "finale_summary_block") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = OnyxRaised,
                        border = BorderStroke(0.75.dp, GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "RETROSPECTIVE",
                                color = artworkTint.accentHighlight,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                            Text(
                                text = localSummary,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.5.sp
                            )
                            AnimatedVisibility(
                                visible = !aiSummaryText.isNullOrBlank(),
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Onyx,
                                    border = BorderStroke(0.75.dp, artworkTint.accentHighlight.copy(alpha = 0.28f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = aiSummaryText.orEmpty(),
                                        color = TextPrimary,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.5.sp,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                            if (!aiSummaryError.isNullOrBlank()) {
                                Text(
                                    text = aiSummaryError.orEmpty(),
                                    color = DroppedSoftRed,
                                    fontSize = 11.sp
                                )
                            }
                            if (aiSummaryText.isNullOrBlank()) {
                                Surface(
                                    onClick = {
                                        if (aiSummaryLoading) return@Surface
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        aiSummaryLoading = true
                                        aiSummaryError = null
                                        scope.launch {
                                            val hooks = visiblePages.map { pg ->
                                                "${if (isPrint) "Ch" else "Ep"} ${pg.pageUnitNumber}: ${pg.hookTitle}"
                                            }
                                            val res = LocalJournalAiHelper.generateFinaleSummary(
                                                workTitle = workTitle,
                                                mediaLabel = mediaType,
                                                scopeTitle = headerBadge,
                                                episodeHooks = hooks,
                                                averageRating = avgRating,
                                                topMood = topMood,
                                                language = language,
                                                spoilerMode = spoilerMode
                                            )
                                            res.onSuccess { text ->
                                                aiSummaryText = text
                                                if (workId.isNotBlank() && unitId.isNotBlank()) {
                                                    withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            val entity = InternalJournalNotes.buildFinaleAiSummaryEntity(
                                                                workId = workId,
                                                                unitId = unitId,
                                                                storageKey = activeStorageKey,
                                                                summaryText = text
                                                            )
                                                            NovaDatabase.getInstance(context).novaDao().upsertNotePage(entity)
                                                        }
                                                    }
                                                }
                                            }.onFailure { err ->
                                                aiSummaryError = err.message
                                                    ?.take(90)
                                                    ?.ifBlank { "Unable to generate summary right now." }
                                                    ?: "Unable to generate summary right now."
                                            }
                                            aiSummaryLoading = false
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = Onyx,
                                    border = BorderStroke(1.dp, artworkTint.accentHighlight.copy(alpha = 0.36f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("finale_generate_summary_button")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (aiSummaryLoading) {
                                            CircularProgressIndicator(
                                                color = artworkTint.accentHighlight,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "Writing summary…",
                                                color = TextSecondary,
                                                fontSize = 12.sp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = artworkTint.accentHighlight,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(Modifier.width(7.dp))
                                            Text(
                                                text = "Generate ${if (isMovie) "Film" else "Season"} Summary",
                                                color = artworkTint.accentHighlight,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 6. Seen Cast Directory (strictly from pages <= currentProgress)
                if (seenCast.isNotEmpty()) {
                    item(key = "finale_seen_cast") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isMovie) "FEATURED CAST" else "SEEN CAST · ${if (isPrint) "CH 1–$currentProgress" else "EP 1–${visiblePages.size}"}",
                                    color = TextTertiary,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                                Text(
                                    text = "${seenCast.size} seen",
                                    color = TextTertiary,
                                    fontSize = 10.sp
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf("ALL" to "All Seen", "MAIN" to "Main", "KEY" to "Key", "NEW" to "New").forEach { (key, label) ->
                                    val active = castFilter == key
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                castFilter = key
                                            }
                                            .testTag("finale_cast_filter_$key"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (active) artworkTint.accentHighlight.copy(alpha = 0.16f) else OnyxRaised,
                                            border = BorderStroke(
                                                0.75.dp,
                                                if (active) artworkTint.accentHighlight.copy(alpha = 0.50f) else GlassBorder
                                            ),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 10.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = if (active) PureWhite else TextSecondary,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(end = 12.dp)
                            ) {
                                items(
                                    items = filteredSeenCast.take(24),
                                    key = { "seen_${it.entity.name}" }
                                ) { agg ->
                                    val member = remember(agg.entity, castRoster) {
                                        resolveSafeCastMemberForEntity(agg.entity, castRoster)
                                    }
                                    val portraitUrl = remember(member?.imageUrl, imageTier) {
                                        val raw = member?.imageUrl?.takeIf { CastPortraitGate.isValidPortraitUrl(it) }
                                            ?: return@remember null
                                        if (raw.contains("tmdb.org") || raw.startsWith("/")) {
                                            AdaptiveImagePolicy.buildTmdbImageUrlForSlot(raw, imageTier, AssetSlotKind.CAST_PROFILE)
                                        } else {
                                            AdaptiveImagePolicy.upgradeAniListUrl(raw, imageTier)
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            onOpenSeenCharacter(agg.entity, agg.latestUnitNumber, agg.latestPageLabel)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = OnyxRaised,
                                        border = BorderStroke(0.75.dp, GlassBorder),
                                        modifier = Modifier
                                            .width(126.dp)
                                            .testTag("finale_seen_cast_${NovaTextUtils.normalizeTitle(agg.entity.name)}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (portraitUrl != null) {
                                                    CastPortraitAvatar(
                                                        name = agg.entity.name,
                                                        imageUrl = portraitUrl,
                                                        size = 30.dp,
                                                        requestWidthPx = 128,
                                                        contentDescription = agg.entity.name
                                                    )
                                                } else {
                                                    MonogramAvatar(name = agg.entity.name, size = 30.dp)
                                                }
                                                Text(
                                                    text = if (isMovie) agg.entity.importance else "${agg.appearances}×",
                                                    color = artworkTint.accentHighlight,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Text(
                                                text = agg.entity.name,
                                                color = TextPrimary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val subtitle = if (isPrint) {
                                                "Debut Ch. ${agg.debutUnitNumber}"
                                            } else {
                                                member?.secondaryLabel?.takeIf { it.isNotBlank() }
                                                    ?: member?.name?.takeIf {
                                                        (normType == "series" || normType == "kdrama" || isMovie) &&
                                                            !it.equals(agg.entity.name, true)
                                                    }
                                                    ?: agg.entity.roleBadge
                                            }
                                            Text(
                                                text = subtitle,
                                                color = TextTertiary,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 7. Personal Finale Log (strictly private local-only inside InternalJournalNotes)
                item(key = "finale_personal_log") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = OnyxRaised,
                        border = BorderStroke(0.75.dp, GlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "PERSONAL FINALE LOG · PRIVATE",
                                    color = ChampagneGold,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                                Text(
                                    text = draftRating?.let { "$it / 10" } ?: "Unrated",
                                    color = if (draftRating != null) ChampagneGold else TextTertiary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }

                            // 2x5 Rating Grid (matching My Ep Memory)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1..5, 6..10).forEach { range ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        range.forEach { score ->
                                            val selected = draftRating == score
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 42.dp)
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (selected) ChampagneGoldSoft else Onyx)
                                                    .border(
                                                        1.dp,
                                                        if (selected) ChampagneGold else GlassBorder,
                                                        RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        draftRating = if (selected) null else score
                                                        justSaved = false
                                                    }
                                                    .testTag("finale_rating_$score"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "$score",
                                                    color = if (selected) ChampagneGold else TextSecondary,
                                                    fontSize = 13.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Balanced 3x2 Mood Chips
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FINALE_MOOD_TAGS.chunked(3).forEach { rowTags ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        rowTags.forEach { tag ->
                                            val selected = draftMood == tag
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 40.dp)
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (selected) artworkTint.accentHighlight.copy(alpha = 0.16f) else Onyx)
                                                    .border(
                                                        0.75.dp,
                                                        if (selected) artworkTint.accentHighlight.copy(alpha = 0.55f) else GlassBorder,
                                                        RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        draftMood = if (selected) null else tag
                                                        justSaved = false
                                                    }
                                                    .testTag("finale_mood_$tag"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = tag,
                                                    color = if (selected) PureWhite else TextSecondary,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Favorite Episode / Scene / Quote input
                            ObsidianNoteInput(
                                value = draftFavorite,
                                onValueChange = { draftFavorite = it; justSaved = false },
                                placeholder = if (isMovie) "Favorite scene or quote…" else if (normType == "kdrama") "Favorite OST or scene…" else "Favorite episode / moment…",
                                singleLine = true,
                                modifier = Modifier.testTag("finale_favorite_input")
                            )

                            // Final Review input
                            ObsidianNoteInput(
                                value = draftReview,
                                onValueChange = { draftReview = it; justSaved = false },
                                placeholder = "Final thoughts (kept strictly on this device)…",
                                singleLine = false,
                                modifier = Modifier.heightIn(min = 76.dp).testTag("finale_review_input")
                            )

                            Surface(
                                onClick = {
                                    if (workId.isBlank() || unitId.isBlank()) return@Surface
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val updated = FinalePersonalLog(
                                        overallRating10 = draftRating,
                                        moodTag = draftMood,
                                        favoriteMoment = draftFavorite.trim(),
                                        finalReview = draftReview.trim(),
                                        updatedAtMs = System.currentTimeMillis()
                                    )
                                    personalLog = updated
                                    justSaved = true
                                    scope.launch(Dispatchers.IO) {
                                        runCatching {
                                            NovaDatabase.getInstance(context).novaDao().upsertNotePage(
                                                InternalJournalNotes.buildFinaleLogEntity(workId, unitId, updated)
                                            )
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isDirty) ChampagneGoldSoft else Onyx,
                                border = BorderStroke(1.dp, if (isDirty) ChampagneGold else GlassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("finale_save_log_button")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (justSaved && !isDirty) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = CompletedMint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Saved privately",
                                            color = CompletedMint,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    } else {
                                        Text(
                                            text = "Save Finale Log",
                                            color = if (isDirty) ChampagneGold else TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 8. Sequel CTA + Share Finale Card
                item(key = "finale_footer_actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (sequelUnit != null && onSelectSequelUnit != null) {
                            Surface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectSequelUnit(sequelUnit.unitId)
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = artworkTint.accentHighlight.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, artworkTint.accentHighlight.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("finale_sequel_cta")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Continue to ${VaultRollupEngine.formatUnitChipLabel(sequelUnit)}",
                                        color = artworkTint.accentHighlight,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "Open next season",
                                        tint = artworkTint.accentHighlight,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onShareFinale(isSafe)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = OnyxRaised,
                            border = BorderStroke(1.dp, GlassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("finale_share_button")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.IosShare,
                                    contentDescription = "Share finale card",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Share Finale Card",
                                    color = TextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FinaleStatCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = OnyxRaised,
        border = BorderStroke(0.75.dp, GlassBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = value,
                color = accent,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Text(
                text = label,
                color = TextTertiary,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FinaleRatingCurveCard(
    points: List<RatingPoint>,
    accent: Color,
    isPrint: Boolean,
    onJumpToPoint: (RatingPoint) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OnyxRaised,
        border = BorderStroke(0.75.dp, GlassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPrint) "CHAPTER RATING CURVE" else "EPISODE RATING CURVE",
                    color = accent,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "${points.size} rated",
                    color = TextTertiary,
                    fontSize = 10.sp
                )
            }

            if (points.size < 2) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isPrint) {
                            "Rate at least 2 chapters in My Ep Memory to trace your arc."
                        } else {
                            "Rate at least 2 episodes in My Ep Memory to trace your season curve."
                        },
                        color = TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            } else {
                var plottedXs by remember { mutableStateOf<List<Pair<Float, RatingPoint>>>(emptyList()) }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(116.dp)
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                val nearest = plottedXs.minByOrNull { abs(it.first - offset.x) }
                                if (nearest != null && abs(nearest.first - offset.x) <= 44f) {
                                    onJumpToPoint(nearest.second)
                                }
                            }
                        }
                        .testTag("finale_rating_curve_canvas")
                ) {
                    val padH = 16.dp.toPx()
                    val padV = 12.dp.toPx()
                    val usableW = (size.width - padH * 2f).coerceAtLeast(1f)
                    val usableH = (size.height - padV * 2f).coerceAtLeast(1f)

                    // Hairline guide lines at 10, 5, 1
                    listOf(0f, 0.5f, 1f).forEach { frac ->
                        val gy = padV + frac * usableH
                        drawLine(
                            color = GlassBorder.copy(alpha = 0.45f),
                            start = Offset(padH, gy),
                            end = Offset(size.width - padH, gy),
                            strokeWidth = 1f
                        )
                    }

                    val coords = points.mapIndexed { idx, pt ->
                        val x = if (points.size == 1) size.width / 2f else padH + (idx.toFloat() / points.lastIndex) * usableW
                        val y = padV + ((10f - pt.rating) / 9f) * usableH
                        Offset(x, y) to pt
                    }
                    plottedXs = coords.map { it.first.x to it.second }

                    val linePath = Path().apply {
                        val first = coords.first().first
                        moveTo(first.x, first.y)
                        for (i in 1 until coords.size) {
                            val prev = coords[i - 1].first
                            val curr = coords[i].first
                            val midX = (prev.x + curr.x) / 2f
                            cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                        }
                    }
                    val fillPath = Path().apply {
                        addPath(linePath)
                        val last = coords.last().first
                        val first = coords.first().first
                        lineTo(last.x, size.height - padV)
                        lineTo(first.x, size.height - padV)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(accent.copy(alpha = 0.24f), Color.Transparent),
                            startY = padV,
                            endY = size.height - padV
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = accent,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                    coords.forEach { (ptOffset, _) ->
                        drawCircle(color = VoidBlack, radius = 5.dp.toPx(), center = ptOffset)
                        drawCircle(color = accent, radius = 3.5.dp.toPx(), center = ptOffset)
                    }
                }

                // Tappable episode jump row matching peak & latest points
                val labelPrefix = if (isPrint) "Ch" else "Ep"
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(points, key = { "curve_pt_${it.unitNumber}" }) { pt ->
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onJumpToPoint(pt) },
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Onyx,
                                border = BorderStroke(0.75.dp, GlassBorder),
                                modifier = Modifier.height(26.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "$labelPrefix ${pt.displayNum}",
                                        color = TextSecondary,
                                        fontSize = 10.sp
                                    )
                                    Text(
                                        text = "${pt.rating}",
                                        color = accent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ObsidianNoteInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Onyx)
            .border(0.75.dp, GlassBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = TextTertiary,
                fontSize = 12.sp
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = TextStyle(
                color = TextPrimary,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            ),
            cursorBrush = SolidColor(ChampagneGold),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
