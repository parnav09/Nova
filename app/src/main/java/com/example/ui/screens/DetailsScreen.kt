package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.VaultRollupEngine
import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.CanonMode
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.FranchiseTimelineResolver
import com.example.domain.FuzzySearchEngine
import com.example.domain.MediaTerminology
import com.example.domain.NovaTextUtils
import com.example.domain.PosterUrlUpgrader
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.StoryTimelineEngine
import com.example.domain.StoryTimelineNode
import com.example.domain.TimelineOrderMode
import com.example.domain.TrackingEngine
import com.example.ui.VaultStats
import com.example.ui.components.StoryTimelineRail
import com.example.ui.design.SlidingSegmentedControl
import com.example.ui.design.BackChevronButton
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.PulsingLiveDot
import com.example.ui.design.SkeletonGloss
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.BulkObsidianTokens
import com.example.ui.design.rememberNovaMotionProfile
import com.example.ui.design.statusAccentColor
import com.example.ui.design.tactilePressScale
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(
    localItem: VaultWorkView?,
    fallbackSummary: UnifiedMediaSummary?,
    remoteDetails: UnifiedMediaDetails?,
    isLoadingRemote: Boolean,
    stats: VaultStats,
    allItems: List<VaultWorkView> = emptyList(),
    blueprintCatalog: StoryBlueprintCatalog = StoryBlueprintCatalog(),
    globalSkipFiller: Boolean = true,
    perFranchiseSkipFiller: Map<String, Boolean> = emptyMap(),
    perFranchiseContentFilters: Map<String, com.example.domain.TimelineContentFilter> = emptyMap(),
    effectiveNotesPageLimit: Int? = null,
    onSetContentFilter: (String, com.example.domain.TimelineContentCategory, Boolean) -> Unit = { _, _, _ -> },
    onResetContentFilter: (String) -> Unit = {},
    onLoadSpoilerTeaser: suspend (String) -> com.example.domain.SpoilerTeaserResult? = { null },
    onOpenTimelineNode: (StoryTimelineNode) -> Unit = {},
    onMarkTimelineNodeWatched: (StoryTimelineNode) -> Unit = {},
    onAddTimelineNodeToVault: (StoryTimelineNode) -> Unit = onMarkTimelineNodeWatched,
    onMarkTimelineNodeComplete: (StoryTimelineNode) -> Unit = onMarkTimelineNodeWatched,
    onJumpToTimelineEpisode: (String, Int) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onAddOrOpenPlus: (UnifiedMediaSummary) -> Unit,
    onEditItem: (String) -> Unit,
    onStepProgress: (VaultWorkView, Int) -> Unit,
    onOpenNotes: (String, String, Int) -> Unit,
    onOpenRelation: (UnifiedMediaSummary) -> Unit,
    onAddSuggestedPath: (String?, List<UnifiedMediaSummary>, String?, String?) -> Unit,
    castChangeKindByKey: Map<String, com.example.domain.CastChangeKind> = emptyMap(),
    remindedKeys: Set<String> = emptySet(),
    onToggleRemindMe: (String, String) -> Unit = { _, _ -> },
    resolvedTimelinePosters: Map<String, String> = emptyMap(),
    onRequestPosterHydration: ((List<StoryTimelineNode>) -> Unit)? = null,
    inFlightTimelineKeys: Set<String> = emptySet(),
    spoilerShatterSoundEnabled: Boolean = true,
    onSwitchSeasonUnit: (String, String) -> Unit = { _, _ -> },
    previewMode: Boolean = false
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var extrasExpanded by remember(localItem?.id, fallbackSummary?.providerId, remoteDetails?.summary?.providerId) { mutableStateOf(false) }
    var storyOrderMode by remember(localItem?.id, fallbackSummary?.providerId) { mutableStateOf(TimelineOrderMode.MY_ORDER) }
    var showFullStorySheet by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }
    var showDetailsAddPopover by remember { mutableStateOf(false) }
    var showSheetAddPopover by remember { mutableStateOf(false) }
    var actionLocked by remember { mutableStateOf(false) }

    val remoteMatchesCurrent = remember(localItem?.source, localItem?.providerId, fallbackSummary?.source, fallbackSummary?.providerId, remoteDetails?.summary?.source, remoteDetails?.summary?.providerId) {
        val remote = remoteDetails?.summary ?: return@remember false
        val remoteKey = CanonicalMediaMatcher.canonicalKey(remote.source, remote.providerId)
        val localKey = localItem?.takeIf { it.source != "custom" && it.providerId.isNotBlank() }
            ?.let { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
        val fallbackKey = fallbackSummary?.takeIf { it.providerId.isNotBlank() }
            ?.let { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
        when {
            localKey != null -> remoteKey == localKey
            fallbackKey != null -> remoteKey == fallbackKey
            else -> true
        }
    }
    val activeRemote = if (remoteMatchesCurrent) remoteDetails else null

    val posterUrl = localItem?.posterUrl ?: activeRemote?.summary?.posterUrl ?: fallbackSummary?.posterUrl
    val isLandscapeCandidate: (String?) -> Boolean = { url ->
        !url.isNullOrBlank() &&
            url != posterUrl &&
            !url.contains("/cover/", ignoreCase = true)
    }
    val preferredLandscapeBackdrop = listOf(
        activeRemote?.summary?.backdropUrl,
        localItem?.backdropUrl,
        fallbackSummary?.backdropUrl
    ).firstOrNull { isLandscapeCandidate(it) }
    val backdropUrl = preferredLandscapeBackdrop
        ?: activeRemote?.summary?.backdropUrl
        ?: localItem?.backdropUrl
        ?: fallbackSummary?.backdropUrl
        ?: posterUrl
    val heroIsKnownLandscape = preferredLandscapeBackdrop != null
    val accentA = localItem?.accentA ?: activeRemote?.summary?.accentHex ?: fallbackSummary?.accentHex
    val publicRating = localItem?.publicRating ?: activeRemote?.summary?.publicRating ?: fallbackSummary?.publicRating
    val authoritativeRemoteType = activeRemote?.summary?.let { s ->
        ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = s.source,
            rawType = s.mediaType,
            rawFormat = s.providerFormat,
            durationMin = s.runtimeMin,
            fallbackMediaType = s.mediaType
        )
    }
    val mediaType = when {
        localItem != null && localItem.source != "custom" && authoritativeRemoteType != null -> authoritativeRemoteType
        localItem != null -> ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = localItem.source,
            rawType = localItem.mediaType,
            rawFormat = if (localItem.subtype == "anime_movie") "MOVIE" else null,
            durationMin = localItem.runtimeMin.takeIf { localItem.subtype == "anime_movie" || localItem.mediaType == "movie" },
            fallbackMediaType = localItem.mediaType
        )
        authoritativeRemoteType != null -> authoritativeRemoteType
        fallbackSummary != null -> ContentClassifierAndRuntimeResolver.resolveMediaType(
            source = fallbackSummary.source,
            rawType = fallbackSummary.mediaType,
            rawFormat = fallbackSummary.providerFormat,
            durationMin = fallbackSummary.runtimeMin,
            fallbackMediaType = fallbackSummary.mediaType
        )
        else -> "anime"
    }
    val isMovie = mediaType == "movie"
    val title = when {
        mediaType == "anime" && activeRemote?.summary?.title?.isNotBlank() == true -> activeRemote.summary.title
        else -> localItem?.title ?: activeRemote?.summary?.title ?: fallbackSummary?.title ?: "Details"
    }
    val romajiSubtitle = remember(mediaType, title, activeRemote?.summary?.romajiTitle, fallbackSummary?.romajiTitle) {
        if (mediaType != "anime") return@remember null
        val candidate = (activeRemote?.summary?.romajiTitle ?: fallbackSummary?.romajiTitle)?.trim()
        if (candidate.isNullOrBlank()) return@remember null
        val titleKey = FuzzySearchEngine.compactKey(title)
        val romajiKey = FuzzySearchEngine.compactKey(candidate)
        if (romajiKey.isNotEmpty() && romajiKey != titleKey) candidate else null
    }
    val fullSynopsis = activeRemote?.fullSynopsis?.takeIf { it.isNotBlank() }
        ?: localItem?.synopsis?.takeIf { it.isNotBlank() }
        ?: fallbackSummary?.synopsis.orEmpty()
    val hook = activeRemote?.hook?.takeIf { it.isNotBlank() }
        ?: localItem?.hook?.takeIf { it.isNotBlank() }
        ?: NovaTextUtils.buildHook(fullSynopsis)
    val genres = remember(activeRemote?.summary?.genres, localItem?.genresJson, fallbackSummary?.genres) {
        activeRemote?.summary?.genres?.takeIf { it.isNotEmpty() }
            ?: localItem?.genresJson?.let { json ->
                runCatching {
                    val arr = JSONArray(json)
                    List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
                }.getOrDefault(emptyList())
            } ?: fallbackSummary?.genres ?: emptyList()
    }
    val badgeSource = activeRemote?.summary?.source ?: localItem?.source ?: fallbackSummary?.source
    val badgeOrigin = activeRemote?.summary?.originCountry ?: localItem?.originCountry ?: fallbackSummary?.originCountry
    val badgeFormat = activeRemote?.summary?.providerFormat ?: fallbackSummary?.providerFormat
    val badgeSubtype = localItem?.subtype?.takeUnless { badgeSource.equals("tmdb", ignoreCase = true) && it == "anime_movie" }
    val resolvedBadge = remember(mediaType, badgeFormat, badgeSubtype, badgeSource, badgeOrigin, genres) {
        ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
            mediaType = mediaType,
            providerFormat = badgeFormat,
            subtype = badgeSubtype,
            source = badgeSource,
            originCountry = badgeOrigin,
            genres = genres
        )
    }
    val airingStatus = activeRemote?.summary?.airingStatus ?: localItem?.airingStatus ?: fallbackSummary?.airingStatus ?: "unknown"
    val studio = activeRemote?.summary?.studio?.takeIf { it.isNotBlank() } ?: localItem?.studio.orEmpty()
    // Single unified total source preferring the tracked item's stored/edited count across Info, Progress, and Pill
    val totalEpisodes = localItem?.totalEpisodes?.takeIf { it > 0 }
        ?: activeRemote?.summary?.totalEpisodes?.takeIf { it > 0 }
        ?: fallbackSummary?.totalEpisodes?.takeIf { it > 0 }
    val totalChapters = localItem?.totalChapters?.takeIf { it > 0 }
        ?: activeRemote?.summary?.totalChapters?.takeIf { it > 0 }
        ?: fallbackSummary?.totalChapters?.takeIf { it > 0 }
    val resolvedPrimaryTotal = if (MediaTerminology.isReading(mediaType)) totalChapters else totalEpisodes
    val totalVolumes = activeRemote?.summary?.totalVolumes ?: fallbackSummary?.totalVolumes
    val airedCount = activeRemote?.airedCount ?: localItem?.airedCount
    val runtimeMin = localItem?.runtimeMin ?: activeRemote?.summary?.runtimeMin ?: 24
    val runtimeSource = localItem?.runtimeSource ?: if (activeRemote?.summary?.runtimeMin != null) "provider" else "estimated"

    val resolvedReleaseDate = activeRemote?.summary?.releaseDate?.takeIf { it.isNotBlank() }
        ?: localItem?.releaseDate?.takeIf { it.isNotBlank() }
        ?: fallbackSummary?.releaseDate
    val isUnreleased = TrackingEngine.isUnreleased(
        airingStatus = airingStatus,
        isOngoing = localItem?.isOngoing ?: false,
        airedCount = airedCount,
        total = totalEpisodes ?: totalChapters,
        releaseDate = resolvedReleaseDate
    )
    val isSeasonContext = !isMovie && !MediaTerminology.isReading(mediaType) && (
        (activeRemote?.seasons?.size ?: 0) > 1 ||
            (localItem?.season ?: 1) > 1
    )

    val parallaxOffset = if (tier.allowParallax && listState.firstVisibleItemIndex == 0) {
        listState.firstVisibleItemScrollOffset * 0.25f
    } else 0f

    Box(modifier = Modifier.fillMaxSize().background(VoidBlack)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 128.dp)
        ) {
            // 1. Immersive Cinematic Header with clipped parallax & smooth solid fade to VoidBlack
            item(contentType = "hero_banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .clipToBounds()
                ) {
                    NovaPosterImage(
                        title = title,
                        posterUrlOrPath = backdropUrl ?: posterUrl,
                        accentHexA = accentA,
                        accentHexB = localItem?.accentB,
                        aspectRatioValue = 16f / 14f,
                        shape = RoundedCornerShape(0.dp),
                        targetWidthPx = 1080,
                        targetHeightPx = 945,
                        contentAlignment = if (heroIsKnownLandscape) {
                            androidx.compose.ui.BiasAlignment(0f, -0.38f)
                        } else {
                            androidx.compose.ui.BiasAlignment(0f, -0.88f)
                        },
                        portraitHeroFallbackAlignment = androidx.compose.ui.BiasAlignment(0f, -0.88f),
                        isVaultPersistent = localItem != null,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationY = parallaxOffset }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0x55000000),
                                    0.46f to Color(0x24000000),
                                    0.78f to Color(0xDF050508),
                                    0.95f to VoidBlack,
                                    1.0f to VoidBlack
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (airingStatus == "airing") {
                                PulsingLiveDot(color = AlertDotRed, size = 8.dp, contentDescriptionText = "Currently airing")
                            }
                            val statusLabel = MediaTerminology.statusBadge(mediaType, airingStatus)
                            Text(
                                text = buildString {
                                    append(resolvedBadge.uppercase())
                                    if (statusLabel.isNotEmpty()) {
                                        append(" · ")
                                        append(statusLabel)
                                    }
                                },
                                color = BulkObsidianTokens.AccentIvory,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp
                            )
                            if (publicRating != null && publicRating > 0f) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = BulkObsidianTokens.SurfaceElevated.copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Rounded.Star, contentDescription = null, tint = BulkObsidianTokens.AccentIvory, modifier = Modifier.size(12.dp))
                                        Text(String.format("%.1f", publicRating), color = BulkObsidianTokens.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        Text(
                            text = title,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                            lineHeight = 35.sp,
                            color = PureWhite,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (romajiSubtitle != null) {
                            Text(
                                text = romajiSubtitle,
                                color = TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("details_romaji_subtitle")
                            )
                        }
                    }
                }
            }

            // 2. Bento Content Grid
            item(contentType = "details_body") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Calm obsidian Upcoming preview lock banner (active for both previewed & tracked unreleased entries)
                    if (isUnreleased) {
                        val releaseDateText = (activeRemote?.summary?.releaseDate?.ifBlank { fallbackSummary?.releaseDate.orEmpty() }
                            ?: fallbackSummary?.releaseDate.orEmpty())
                            .takeIf { it.isNotBlank() && !it.equals("null", true) }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = BulkObsidianTokens.StatusSlateSoft,
                            border = BorderStroke(1.dp, BulkObsidianTokens.StatusSlate.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("details_upcoming_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Upcoming locked preview",
                                    tint = BulkObsidianTokens.StatusSlate,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = if (releaseDateText != null) "Upcoming · $releaseDateText" else "Upcoming · Release Date TBA",
                                        color = BulkObsidianTokens.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Progress steppers, Watching/Completed, and recaps stay locked until release.",
                                        color = BulkObsidianTokens.TextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                        }
                    }

                    // Progress Card (if tracked) — uniform obsidian glass surface, zero poster bleed, Edit strictly inside border
                    if (localItem != null) {
                        val displayStatus = if (isUnreleased) "watchlist" else localItem.status
                        val displayProgress = if (isUnreleased) 0 else localItem.primaryProgress
                        val displayMovieWatched = if (isUnreleased) 0 else localItem.watchedMinutes
                        val accent = if (isUnreleased) BulkObsidianTokens.StatusSlate else BulkObsidianTokens.AccentIvory
                        val remaining = if (isUnreleased) null else TrackingEngine.remainingCount(
                            displayProgress, resolvedPrimaryTotal, airedCount, localItem.isOngoing
                        )
                        val finishEstimate = if (isUnreleased || localItem.isMovie || isMovie) null else TrackingEngine.estimateFinishLabel(
                            remainingUnits = remaining,
                            recentEntriesLast14Days = stats.recentEntries14Days,
                            totalUnitsLast14Days = stats.recentUnits14Days
                        )
                        val frac = if (isUnreleased) null else resolvedPrimaryTotal?.takeIf { it > 0 }?.let {
                            (displayProgress.toFloat() / it).coerceIn(0f, 1f)
                        }
                        val cardShape = RoundedCornerShape(20.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(cardShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Onyx.copy(alpha = 0.96f),
                                            Color(0xF5090A10)
                                        )
                                    ),
                                    cardShape
                                )
                                .background(
                                    Brush.verticalGradient(
                                        listOf(accent.copy(alpha = 0.08f), Color.Transparent)
                                    ),
                                    cardShape
                                )
                                .border(BorderStroke(1.dp, accent.copy(alpha = 0.28f)), cardShape)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "YOUR PROGRESS",
                                            color = accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.0.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = BulkObsidianTokens.StatusSageSoft,
                                            border = BorderStroke(1.dp, BulkObsidianTokens.StatusSage.copy(alpha = 0.45f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = BulkObsidianTokens.StatusSage,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Text(
                                                    text = "In Vault",
                                                    color = BulkObsidianTokens.StatusSage,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    if (!previewMode) {
                                        Surface(
                                            onClick = {
                                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                onEditItem(localItem.id)
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            border = BorderStroke(1.dp, GlassBorder),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Edit title", tint = TextPrimary, modifier = Modifier.size(14.dp))
                                                Text("Edit", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                                // Season / Split-Cour Switcher — Details screen only, never clutters list cards
                                val sortedUnits = remember(localItem.units) {
                                    localItem.units.sortedWith(
                                        compareBy({ it.seasonNumber }, { it.partNumber }, { it.sortOrder })
                                    )
                                }
                                if (!localItem.isMovie && sortedUnits.size > 1) {
                                    val activeUnitId = localItem.activeUnit?.unitId
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("details_season_unit_switcher"),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        items(
                                            items = sortedUnits,
                                            key = { it.unitId },
                                            contentType = { "season_unit_chip" }
                                        ) { unit ->
                                            val isSelected = unit.unitId == activeUnitId
                                            val chipBg by animateColorAsState(
                                                targetValue = if (isSelected) accent.copy(alpha = 0.22f) else OnyxRaised.copy(alpha = 0.72f),
                                                animationSpec = tween(180),
                                                label = "season_unit_bg"
                                            )
                                            val chipBorder by animateColorAsState(
                                                targetValue = if (isSelected) accent.copy(alpha = 0.78f) else GlassBorder.copy(alpha = 0.65f),
                                                animationSpec = tween(180),
                                                label = "season_unit_border"
                                            )
                                            val chipTextColor by animateColorAsState(
                                                targetValue = if (isSelected) PureWhite else TextSecondary,
                                                animationSpec = tween(180),
                                                label = "season_unit_text"
                                            )
                                            Surface(
                                                onClick = {
                                                    if (!isSelected) {
                                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                        onSwitchSeasonUnit(localItem.workId, unit.unitId)
                                                    }
                                                },
                                                shape = RoundedCornerShape(999.dp),
                                                color = chipBg,
                                                border = BorderStroke(1.dp, chipBorder),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("season_unit_chip_${unit.seasonNumber}_${unit.partNumber}")
                                            ) {
                                                val totalLbl = unit.totalEpisodes?.takeIf { it > 0 }?.let { (it + unit.episodeOffset).toString() } ?: "?"
                                                val dispWatched = unit.watchedCount + unit.episodeOffset
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = VaultRollupEngine.formatUnitChipLabel(unit),
                                                        color = chipTextColor,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                    Text(
                                                        text = "$dispWatched/$totalLbl",
                                                        color = if (isSelected) accent else TextTertiary,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (localItem.isMovie || isMovie) {
                                    val movieTotal = (localItem.runtimeMin).coerceAtLeast(1)
                                    val movieWatched = displayMovieWatched.coerceIn(0, movieTotal)
                                    val movieLeft = (movieTotal - movieWatched).coerceAtLeast(0)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatMini("Watched", if (isUnreleased) "0m" else "${movieWatched}m", modifier = Modifier.weight(1f))
                                        StatMini("Total", if (isUnreleased || runtimeSource == "estimated") "TBA" else "${movieTotal}m", modifier = Modifier.weight(1f))
                                        StatMini(
                                            if (isUnreleased) "Status" else "Time Left",
                                            when {
                                                isUnreleased -> "Upcoming"
                                                runtimeSource == "estimated" -> "—"
                                                else -> NovaTextUtils.formatMinutes(movieLeft, false)
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                } else {
                                    val isReading = MediaTerminology.isReading(localItem.mediaType)
                                    val volFallback = totalVolumes?.takeIf { it > 0 } ?: localItem.volume.takeIf { it > 0 }
                                    val fourthLabel = if (isUnreleased) {
                                        "Status"
                                    } else {
                                        MediaTerminology.fourthStatLabel(
                                            mediaType = localItem.mediaType,
                                            hasRemaining = remaining != null,
                                            hasVolumeFallback = volFallback != null
                                        )
                                    }
                                    val fourthValue = when {
                                        isUnreleased -> "Upcoming"
                                        isReading && remaining != null -> "$remaining ch"
                                        isReading && volFallback != null -> "Vol $volFallback"
                                        isReading -> "—"
                                        remaining != null -> NovaTextUtils.formatMinutes(remaining * runtimeMin, runtimeSource == "estimated")
                                        else -> "—"
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StatMini(MediaTerminology.progressStatLabel(localItem.mediaType), displayProgress.toString(), modifier = Modifier.weight(1f))
                                        StatMini(MediaTerminology.releasedStatLabel(localItem.mediaType), if (isUnreleased) "—" else airedCount?.toString() ?: "—", modifier = Modifier.weight(1f))
                                        StatMini("Total", resolvedPrimaryTotal?.toString() ?: if (isUnreleased) "TBA" else if (localItem.isOngoing) "Ongoing" else "TBA", modifier = Modifier.weight(1f))
                                        StatMini(fourthLabel, fourthValue, modifier = Modifier.weight(1f))
                                    }
                                }
                                if (frac != null) {
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp)),
                                        color = accent,
                                        trackColor = Color(0x26FFFFFF)
                                    )
                                }
                                if (isUnreleased) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = BulkObsidianTokens.StatusSlate, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = "${MediaTerminology.toastNotReleased(localItem.mediaType, isSeason = isSeasonContext)} Locked in Plan.",
                                            color = BulkObsidianTokens.StatusSlate,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                } else if (finishEstimate != null) {
                                    Text(finishEstimate, color = BulkObsidianTokens.StatusSage, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }

                    // Hook Card
                    if (hook.isNotBlank()) {
                        SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("HOOK", color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                                Text(hook, color = TextPrimary, fontSize = 15.sp, lineHeight = 22.sp)
                            }
                        }
                    }

                    // Synopsis Card with interactive 10-tap mysterious Spoilers Ahead shatter shield
                    val hasLongSynopsis = fullSynopsis.length > hook.length + 12
                    val canShowAtmosphericFallback = fullSynopsis.isNotBlank() || genres.isNotEmpty() || isUnreleased
                    if (hasLongSynopsis || canShowAtmosphericFallback) {
                        val teaserSource = localItem?.source ?: fallbackSummary?.source.orEmpty()
                        val teaserProviderId = localItem?.providerId ?: fallbackSummary?.providerId.orEmpty()
                        val teaserSeason = localItem?.season ?: fallbackSummary?.seasonNumber
                        val teaserCacheKey = remember(teaserSource, teaserProviderId, teaserSeason) {
                            if (teaserProviderId.isNotBlank()) {
                                com.example.domain.SpoilerTeaserEngine.cacheKeyFor(teaserSource, teaserProviderId, teaserSeason)
                            } else {
                                ""
                            }
                        }
                        val synopsisInput = if (hasLongSynopsis) fullSynopsis else ""
                        val fallbackTeaser = remember(
                            title,
                            mediaType,
                            synopsisInput,
                            teaserSource,
                            teaserProviderId,
                            teaserSeason,
                            genres
                        ) {
                            com.example.domain.SpoilerTeaserEngine.distill(
                                title = title,
                                mediaType = mediaType,
                                rawSynopsis = synopsisInput,
                                source = teaserSource,
                                providerId = teaserProviderId,
                                explicitSeason = teaserSeason,
                                genres = genres,
                                verified = hasLongSynopsis
                            )
                        }
                        val spoilerTeaser by produceState(
                            initialValue = fallbackTeaser,
                            key1 = teaserCacheKey,
                            key2 = fallbackTeaser
                        ) {
                            if (teaserCacheKey.isNotBlank()) {
                                val cached = runCatching { onLoadSpoilerTeaser(teaserCacheKey) }.getOrNull()
                                if (cached != null && cached.hookText.isNotBlank()) {
                                    value = cached
                                    return@produceState
                                }
                            }
                            value = fallbackTeaser
                        }
                        com.example.ui.components.SpoilerShatterShield(
                            teaser = spoilerTeaser,
                            itemKey = localItem?.id ?: "${fallbackSummary?.source}:${fallbackSummary?.providerId}",
                            soundEnabled = spoilerShatterSoundEnabled
                        )
                    }

                    // Micro-stats & Genre Pills
                    SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("INFO", color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                if (!isUnreleased && runtimeSource != "estimated") {
                                    StatMini("Runtime", NovaTextUtils.formatMinutes(runtimeMin, false))
                                } else {
                                    StatMini("Runtime", "TBA")
                                }
                                if (!isMovie) {
                                    val countText = (totalEpisodes ?: totalChapters)?.takeIf { it > 0 }?.toString() ?: "TBA"
                                    StatMini("Count", if (isUnreleased && (totalEpisodes ?: totalChapters ?: 0) <= 0) "TBA" else countText)
                                }
                                StatMini("Studio", studio.ifBlank { "—" })
                            }
                            if (genres.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(
                                        items = genres,
                                        key = { it },
                                        contentType = { "genre_chip" }
                                    ) { genre ->
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            border = BorderStroke(1.dp, GlassBorder)
                                        ) {
                                            Text(
                                                text = genre,
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Secret Notes Entry (when tracked)
                    if (localItem != null && !previewMode) {
                        val resolvedNotesLimit = effectiveNotesPageLimit ?: localItem.notesPageLimit
                        SpatialGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenNotes(localItem.id, localItem.title, resolvedNotesLimit) }
                                .testTag("open_notes_card"),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Rounded.Book, contentDescription = null, tint = BulkObsidianTokens.AccentIvory, modifier = Modifier.size(22.dp))
                                    Column {
                                        Text("Secret Notes Diary", color = BulkObsidianTokens.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                        Text("$resolvedNotesLimit private plain-text pages", color = BulkObsidianTokens.TextSecondary, fontSize = 12.sp)
                                    }
                                }
                                Text("Open", color = BulkObsidianTokens.AccentIvory, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Skeleton while remote Cast & Relations load
                    if (isLoadingRemote && activeRemote == null) {
                        SkeletonGloss(modifier = Modifier.fillMaxWidth().height(92.dp), shape = RoundedCornerShape(20.dp))
                    }

                    // Movies NEVER show SEASONS — show Franchise / Collection row instead
                    if (isMovie && activeRemote != null && activeRemote.relations.size > 1) {
                        val colHeading = activeRemote.summary.collectionName?.takeIf { it.isNotBlank() } ?: "Franchise / Collection"
                        val currentColKey = CanonicalMediaMatcher.canonicalKey(
                            activeRemote.summary.source,
                            activeRemote.summary.providerId
                        )
                        SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        colHeading.uppercase(),
                                        color = BulkObsidianTokens.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.4.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${activeRemote.relations.size} films",
                                        color = BulkObsidianTokens.AccentIvory,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(
                                        items = activeRemote.relations,
                                        key = { "col_${CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId)}" },
                                        contentType = { "collection_poster_card" }
                                    ) { rel ->
                                        val isCurrentFilm = CanonicalMediaMatcher.canonicalKey(rel.summary.source, rel.summary.providerId) == currentColKey
                                        Column(
                                            modifier = Modifier
                                                .width(104.dp)
                                                .clickable(enabled = !isCurrentFilm) {
                                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                    onOpenRelation(rel.summary)
                                                }
                                                .testTag("collection_item_${rel.summary.providerId}"),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .then(
                                                        if (isCurrentFilm) {
                                                            Modifier.border(1.5.dp, BulkObsidianTokens.BorderActive, RoundedCornerShape(12.dp))
                                                        } else {
                                                            Modifier.border(1.dp, BulkObsidianTokens.BorderHairline, RoundedCornerShape(12.dp))
                                                        }
                                                    )
                                            ) {
                                                NovaPosterImage(
                                                    title = rel.summary.title,
                                                    posterUrlOrPath = rel.summary.posterUrl,
                                                    accentHexA = rel.summary.accentHex,
                                                    accentHexB = null,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                            }
                                            Text(
                                                text = rel.summary.title,
                                                color = if (isCurrentFilm) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = if (isCurrentFilm) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 2,
                                                lineHeight = 14.sp,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val filmYear = rel.summary.releaseDate.take(4)
                                            if (filmYear.isNotBlank()) {
                                                Text(
                                                    text = if (isCurrentFilm) "$filmYear · Current" else filmYear,
                                                    color = BulkObsidianTokens.TextSecondary,
                                                    fontSize = 10.sp,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Multi-Season Selector (episodic ONLY — never shown on Movies)
                    if (!isMovie && activeRemote != null && activeRemote.seasons.size > 1) {
                        val distinctSeasonCount = remember(activeRemote.seasons) {
                            activeRemote.seasons.map { it.seasonNumber }.toSet().size
                        }
                        val totalParts = activeRemote.seasons.size
                        val seasonCountLabel = if (distinctSeasonCount < totalParts) {
                            "$distinctSeasonCount seasons · $totalParts parts"
                        } else {
                            "$totalParts seasons"
                        }
                        SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("SEASONS", color = BulkObsidianTokens.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                                    Text(seasonCountLabel, color = BulkObsidianTokens.AccentIvory, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(
                                        items = activeRemote.seasons,
                                        key = { "${it.source}_${it.providerId}_${it.label}" },
                                        contentType = { "remote_season_chip" }
                                    ) { season ->
                                        val isActive = season.isCurrent
                                        val bg = when {
                                            isActive -> BulkObsidianTokens.AccentIvorySoft
                                            else -> BulkObsidianTokens.SurfaceSubtle
                                        }
                                        val borderColor = when {
                                            isActive -> BulkObsidianTokens.BorderActive
                                            season.isUpcoming -> BulkObsidianTokens.StatusSlate.copy(alpha = 0.45f)
                                            else -> BulkObsidianTokens.BorderHairline
                                        }
                                        val meta = com.example.domain.SeasonPartConsolidator.formatSeasonChipMeta(season, activeRemote.seasons)
                                        Surface(
                                            onClick = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                val target = season.summary
                                                if (!isActive && target != null) {
                                                    onOpenRelation(target)
                                                }
                                            },
                                            enabled = !isActive && season.summary != null,
                                            shape = RoundedCornerShape(14.dp),
                                            color = bg,
                                            border = BorderStroke(1.dp, borderColor),
                                            modifier = Modifier
                                                .heightIn(min = 52.dp)
                                                .testTag("season_chip_${season.providerId}")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    text = season.label,
                                                    color = if (isActive) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = meta,
                                                    color = when {
                                                        season.isUpcoming -> BulkObsidianTokens.StatusSlate
                                                        season.airingStatus.equals("airing", true) -> BulkObsidianTokens.StatusLinen
                                                        else -> BulkObsidianTokens.TextSecondary
                                                    },
                                                    fontSize = 11.sp,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Collapsible Categorized Extras Card (7 honest buckets with interactive filter chips)
                    if (activeRemote != null && activeRemote.extras.isNotEmpty()) {
                        val extrasList = activeRemote.extras
                        val groupedExtras = remember(extrasList) {
                            extrasList.groupBy { FranchiseTimelineResolver.extraCategoryGroup(it.summary, it.relationType) }
                        }
                        val availableGroups = remember(groupedExtras) {
                            FranchiseTimelineResolver.EXTRA_GROUP_ORDER.filter { !groupedExtras[it].isNullOrEmpty() }
                        }
                        var selectedExtraGroup by remember(activeRemote.summary.providerId) { mutableStateOf("All") }
                        val visibleExtras = remember(extrasList, selectedExtraGroup, groupedExtras) {
                            if (selectedExtraGroup == "All") extrasList else groupedExtras[selectedExtraGroup].orEmpty()
                        }
                        val summaryLabel = remember(availableGroups, groupedExtras) {
                            availableGroups.joinToString(" · ") { grp -> "${groupedExtras[grp]?.size ?: 0} $grp" }
                        }
                        val motionProfile = rememberNovaMotionProfile()
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (extrasExpanded) 180f else 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "extras_chevron"
                        )
                        SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .clickable {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            extrasExpanded = !extrasExpanded
                                        }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                        .testTag("extras_toggle_row"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                "EXTRAS",
                                                color = BulkObsidianTokens.TextMuted,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.4.sp
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = BulkObsidianTokens.SurfaceSubtle,
                                                border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline)
                                            ) {
                                                Text(
                                                    "${extrasList.size}",
                                                    color = BulkObsidianTokens.AccentIvory,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = summaryLabel,
                                            color = BulkObsidianTokens.TextSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Box(
                                        modifier = Modifier.size(32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = if (extrasExpanded) "Collapse extras" else "Expand extras",
                                            tint = BulkObsidianTokens.TextSecondary,
                                            modifier = Modifier.size(22.dp).rotate(chevronRotation)
                                        )
                                    }
                                }
                                AnimatedVisibility(
                                    visible = extrasExpanded,
                                    enter = if (motionProfile.reducedMotion) fadeIn() else expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                                    exit = if (motionProfile.reducedMotion) fadeOut() else shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (availableGroups.size > 1) {
                                            LazyRow(
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                items(
                                                    items = listOf("All") + availableGroups,
                                                    key = { "extra_grp_$it" },
                                                    contentType = { "extra_group_chip" }
                                                ) { grp ->
                                                    val active = selectedExtraGroup == grp
                                                    val grpCount = if (grp == "All") extrasList.size else groupedExtras[grp]?.size ?: 0
                                                    Surface(
                                                        onClick = {
                                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                            selectedExtraGroup = grp
                                                        },
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = if (active) BulkObsidianTokens.AccentIvorySoft else BulkObsidianTokens.SurfaceSubtle,
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (active) BulkObsidianTokens.BorderActive else BulkObsidianTokens.BorderHairline
                                                        ),
                                                        modifier = Modifier.heightIn(min = 40.dp)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = "$grp · $grpCount",
                                                                color = if (active) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextSecondary,
                                                                fontSize = 11.sp,
                                                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                                                maxLines = 1
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        LazyRow(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 16.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(
                                                items = visibleExtras,
                                                key = { "extra_${it.relationType}_${CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId)}" },
                                                contentType = { "extra_poster_card" }
                                            ) { rel ->
                                                val formatBadge = FranchiseTimelineResolver.formatBadgeLabel(rel.summary, rel.relationType)
                                                val extraIsUpcoming = rel.summary.airingStatus.equals("upcoming", ignoreCase = true)
                                                val extraMeta = when {
                                                    extraIsUpcoming -> "Upcoming"
                                                    rel.summary.totalEpisodes != null && rel.summary.totalEpisodes > 0 && formatBadge != "Movie" ->
                                                        "${rel.summary.totalEpisodes} ep"
                                                    rel.summary.releaseDate.isNotBlank() -> rel.summary.releaseDate.take(4)
                                                    else -> formatBadge
                                                }
                                                Column(
                                                    modifier = Modifier
                                                        .width(110.dp)
                                                        .clickable {
                                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                            onOpenRelation(rel.summary)
                                                        }
                                                        .testTag("extra_item_${rel.summary.providerId}"),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(12.dp))
                                                    ) {
                                                        NovaPosterImage(
                                                            title = rel.summary.title,
                                                            posterUrlOrPath = rel.summary.posterUrl,
                                                            accentHexA = rel.summary.accentHex,
                                                            accentHexB = null,
                                                            shape = RoundedCornerShape(12.dp),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = BulkObsidianTokens.CanvasVoid.copy(alpha = 0.84f),
                                                            border = BorderStroke(
                                                                1.dp,
                                                                when (formatBadge) {
                                                                    "Recap" -> BulkObsidianTokens.StatusLinen.copy(alpha = 0.55f)
                                                                    "Movie" -> BulkObsidianTokens.BorderActive
                                                                    else -> BulkObsidianTokens.BorderHairline
                                                                }
                                                            ),
                                                            modifier = Modifier
                                                                .align(Alignment.TopStart)
                                                                .padding(6.dp)
                                                        ) {
                                                            Text(
                                                                text = formatBadge.uppercase(),
                                                                color = when (formatBadge) {
                                                                    "Recap" -> BulkObsidianTokens.StatusLinen
                                                                    "Movie" -> BulkObsidianTokens.AccentIvory
                                                                    else -> BulkObsidianTokens.TextPrimary
                                                                },
                                                                fontSize = 8.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                letterSpacing = 0.6.sp,
                                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = rel.summary.title,
                                                        color = BulkObsidianTokens.TextPrimary,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 2,
                                                        lineHeight = 14.sp,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = extraMeta,
                                                        color = if (extraIsUpcoming) BulkObsidianTokens.StatusSlate else BulkObsidianTokens.TextSecondary,
                                                        fontSize = 10.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Cast Carousel + Full Searchable Cast Modal Trigger
                    if (activeRemote != null && activeRemote.cast.isNotEmpty()) {
                        val previewCast = remember(activeRemote.cast) { activeRemote.cast.take(18) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Cast & Characters",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = TextPrimary
                            )
                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    showCastSheet = true
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = BulkObsidianTokens.AccentIvorySoft,
                                border = BorderStroke(0.75.dp, BulkObsidianTokens.BorderActiveSoft),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("details_cast_all_button")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "All · ${activeRemote.cast.size}",
                                        color = BulkObsidianTokens.AccentIvory,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(
                                items = previewCast,
                                key = { com.example.domain.CastSyncEngine.memberKey(it) },
                                contentType = { "cast_portrait_card" }
                            ) { member ->
                                Column(
                                    modifier = Modifier
                                        .width(78.dp)
                                        .clickable {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            showCastSheet = true
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    com.example.ui.components.CastPortraitAvatar(
                                        name = member.name,
                                        imageUrl = member.imageUrl,
                                        size = 66.dp,
                                        contentDescription = member.name
                                    )
                                    Text(
                                        text = member.name,
                                        color = TextPrimary,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (showCastSheet) {
                            com.example.ui.components.CastCharactersSheet(
                                title = title,
                                cast = activeRemote.cast,
                                changeKindByKey = castChangeKindByKey,
                                onDismiss = { showCastSheet = false }
                            )
                        }
                    }

                    // Unified Franchise Story Timeline (My Order default | Release Order + contextual Canon/Filler + Breakpoints)
                    val matchedBlueprint = remember(activeRemote?.summary?.providerId, activeRemote?.belongsToCollectionId, blueprintCatalog) {
                        val s = activeRemote?.summary ?: return@remember null
                        blueprintCatalog.findForProvider(
                            source = s.source,
                            providerId = s.providerId,
                            collectionId = activeRemote.belongsToCollectionId,
                            franchiseKey = s.franchiseKey,
                            title = s.title
                        )
                    }
                    val detailUniverseKey = matchedBlueprint?.key
                        ?: activeRemote?.summary?.franchiseKey
                        ?: activeRemote?.summary?.let { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
                    val skipFillerForDetail = detailUniverseKey?.let { key ->
                        perFranchiseSkipFiller[key] ?: globalSkipFiller
                    } ?: globalSkipFiller
                    val detailContentFilter = remember(detailUniverseKey, perFranchiseContentFilters, skipFillerForDetail) {
                        detailUniverseKey?.let { perFranchiseContentFilters[it] }
                            ?: com.example.domain.TimelineContentFilter(includeFillers = !skipFillerForDetail)
                    }
                    val resolvedTimeline = remember(activeRemote, allItems, blueprintCatalog, storyOrderMode, detailContentFilter, skipFillerForDetail) {
                        activeRemote?.let { rd ->
                            StoryTimelineEngine.resolveForDetails(
                                details = rd,
                                vaultItems = allItems,
                                catalog = blueprintCatalog,
                                orderMode = storyOrderMode,
                                canonMode = CanonMode.fromSkipFiller(skipFillerForDetail),
                                collectionId = rd.belongsToCollectionId,
                                contentFilter = detailContentFilter
                            )
                        }
                    }

                    if (activeRemote != null && resolvedTimeline != null && (resolvedTimeline.nodes.size > 1 || activeRemote.relations.isNotEmpty())) {
                        val timelineAccent = com.example.ui.design.ChameleonColor.parseHexOrNull(accentA) ?: BulkObsidianTokens.AccentIvory
                        SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.Link, contentDescription = null, tint = BulkObsidianTokens.AccentIvory, modifier = Modifier.size(18.dp))
                                        Column {
                                            Text(
                                                text = if (resolvedTimeline.isCuratedBlueprint) "Story Timeline" else "Franchise Timeline",
                                                color = BulkObsidianTokens.TextPrimary,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${resolvedTimeline.nodes.size} steps · ${resolvedTimeline.sourceLabel}",
                                                color = BulkObsidianTokens.TextMuted,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                            onAddSuggestedPath(
                                                localItem?.id,
                                                activeRemote.relations.map { it.summary },
                                                resolvedTimeline.universeKey,
                                                resolvedTimeline.universeName
                                            )
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = BulkObsidianTokens.AccentIvorySoft,
                                        border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                            Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                                Text("Add all", color = BulkObsidianTokens.AccentIvory, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                }

                                val (detailCoreCats, detailOptionalCats) = remember(
                                    resolvedTimeline.mediaProfile,
                                    resolvedTimeline.availableOptionalCategories,
                                    resolvedTimeline.hasSeriesEntries,
                                    resolvedTimeline.hasMovieEntries
                                ) {
                                    com.example.domain.TimelineContentClassifier.menuOptionsFor(
                                        profile = resolvedTimeline.mediaProfile,
                                        optionalOverride = resolvedTimeline.availableOptionalCategories.takeIf { it.isNotEmpty() },
                                        hasSeriesEntries = resolvedTimeline.hasSeriesEntries,
                                        hasMovieEntries = resolvedTimeline.hasMovieEntries
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SlidingSegmentedControl(
                                        options = listOf(
                                            TimelineOrderMode.MY_ORDER.key to TimelineOrderMode.MY_ORDER.label,
                                            TimelineOrderMode.RELEASE_ORDER.key to TimelineOrderMode.RELEASE_ORDER.label
                                        ),
                                        selected = storyOrderMode.key,
                                        onSelect = { key -> storyOrderMode = TimelineOrderMode.fromKey(key) },
                                        compact = true,
                                        tagPrefix = "details_timeline_order",
                                        modifier = Modifier.weight(1f)
                                    )
                                    TimelineAddContentButton(
                                        expanded = showDetailsAddPopover,
                                        onExpandedChange = { showDetailsAddPopover = it },
                                        franchiseKey = resolvedTimeline.universeKey,
                                        coreCategories = detailCoreCats,
                                        optionalCategories = detailOptionalCats,
                                        filter = detailContentFilter,
                                        testTag = "details_timeline_add_${resolvedTimeline.universeKey}",
                                        onToggle = { cat, enabled ->
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            onSetContentFilter(resolvedTimeline.universeKey, cat, enabled)
                                        },
                                        onReset = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            onResetContentFilter(resolvedTimeline.universeKey)
                                            showDetailsAddPopover = false
                                        }
                                    )
                                }

                                // Inline Next Breakpoint callout when in My Order
                                if (storyOrderMode == TimelineOrderMode.MY_ORDER && !resolvedTimeline.nextBreakpointCallout.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = BulkObsidianTokens.AccentIvorySoft,
                                        border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PauseCircleOutline,
                                                contentDescription = null,
                                                tint = BulkObsidianTokens.AccentIvory,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Next Breakpoint: ${resolvedTimeline.nextBreakpointCallout}",
                                                color = TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                // Compact horizontal watch-order strip preview
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(
                                        items = resolvedTimeline.nodes,
                                        key = { it.nodeId },
                                        contentType = { "timeline_strip_card" }
                                    ) { node ->
                                        Column(
                                            modifier = Modifier
                                                .width(108.dp)
                                                .clickable(enabled = !node.isCurrentDetail) { onOpenTimelineNode(node) },
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .then(
                                                        when {
                                                            node.isCurrentDetail -> Modifier.border(2.dp, BulkObsidianTokens.AccentIvory, RoundedCornerShape(12.dp))
                                                            node.isUpNext -> Modifier.border(1.5.dp, BulkObsidianTokens.BorderActive, RoundedCornerShape(12.dp))
                                                            node.segmentCompleted -> Modifier.border(1.dp, BulkObsidianTokens.StatusSage.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                                            else -> Modifier
                                                        }
                                                    )
                                            ) {
                                                NovaPosterImage(
                                                    title = node.title,
                                                    posterUrlOrPath = node.posterUrl?.takeIf { it.isNotBlank() }
                                                        ?: resolvedTimelinePosters[node.canonicalKey],
                                                    accentHexA = node.accentHex,
                                                    accentHexB = null,
                                                    shape = RoundedCornerShape(12.dp),
                                                    isVaultPersistent = true,
                                                    onPrimaryLoadFailed = {
                                                        if (node.posterUrl.isNullOrBlank()) {
                                                            onRequestPosterHydration?.invoke(listOf(node))
                                                        }
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                val overlayLabel = when {
                                                    node.isCurrentDetail -> "NOW"
                                                    node.segmentCompleted -> "DONE"
                                                    node.isUpNext -> "NEXT"
                                                    node.isUpcoming -> "SOON"
                                                    else -> null
                                                }
                                                if (overlayLabel != null) {
                                                    val chipColor = when (overlayLabel) {
                                                        "DONE" -> BulkObsidianTokens.StatusSage
                                                        "SOON" -> BulkObsidianTokens.StatusSlate
                                                        else -> BulkObsidianTokens.AccentIvory
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = chipColor,
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(6.dp)
                                                    ) {
                                                        Text(
                                                            overlayLabel,
                                                            color = BulkObsidianTokens.OnAccentInk,
                                                            fontSize = 8.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            val tagLabel = node.rangeLabel ?: node.formatBadge
                                            Text(
                                                tagLabel.uppercase(),
                                                color = if (node.isCurrentDetail) BulkObsidianTokens.AccentIvory else if (node.isUpcoming) BulkObsidianTokens.StatusSlate else BulkObsidianTokens.TextSecondary,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                            Text(
                                                node.title,
                                                color = if (node.isCurrentDetail) BulkObsidianTokens.TextPrimary else BulkObsidianTokens.TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = if (node.isCurrentDetail) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                // Full interactive Story Order vertical rail button
                                Surface(
                                    onClick = {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        showFullStorySheet = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = BulkObsidianTokens.SurfaceElevated,
                                    border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("details_view_full_story_order")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.UnfoldMore,
                                            contentDescription = null,
                                            tint = BulkObsidianTokens.AccentIvory,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "View Full Story Order (${resolvedTimeline.nodes.size})",
                                            color = BulkObsidianTokens.AccentIvory,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        if (showFullStorySheet) {
                            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                            ModalBottomSheet(
                                onDismissRequest = { showFullStorySheet = false },
                                sheetState = sheetState,
                                containerColor = Onyx,
                                contentColor = PureWhite
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = resolvedTimeline.universeName,
                                            color = PureWhite,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp
                                        )
                                        Text(
                                            text = "${resolvedTimeline.completedNodeCount}/${resolvedTimeline.nodes.size} complete · ${resolvedTimeline.sourceLabel}",
                                            color = TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    val (sheetCoreCats, sheetOptionalCats) = remember(
                                        resolvedTimeline.mediaProfile,
                                        resolvedTimeline.availableOptionalCategories,
                                        resolvedTimeline.hasSeriesEntries,
                                        resolvedTimeline.hasMovieEntries
                                    ) {
                                        com.example.domain.TimelineContentClassifier.menuOptionsFor(
                                            profile = resolvedTimeline.mediaProfile,
                                            optionalOverride = resolvedTimeline.availableOptionalCategories.takeIf { it.isNotEmpty() },
                                            hasSeriesEntries = resolvedTimeline.hasSeriesEntries,
                                            hasMovieEntries = resolvedTimeline.hasMovieEntries
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        SlidingSegmentedControl(
                                            options = listOf(
                                                TimelineOrderMode.MY_ORDER.key to TimelineOrderMode.MY_ORDER.label,
                                                TimelineOrderMode.RELEASE_ORDER.key to TimelineOrderMode.RELEASE_ORDER.label
                                            ),
                                            selected = storyOrderMode.key,
                                            onSelect = { key -> storyOrderMode = TimelineOrderMode.fromKey(key) },
                                            compact = true,
                                            tagPrefix = "details_sheet_timeline_order",
                                            modifier = Modifier.weight(1f)
                                        )
                                        TimelineAddContentButton(
                                            expanded = showSheetAddPopover,
                                            onExpandedChange = { showSheetAddPopover = it },
                                            franchiseKey = resolvedTimeline.universeKey,
                                            coreCategories = sheetCoreCats,
                                            optionalCategories = sheetOptionalCats,
                                            filter = detailContentFilter,
                                            testTag = "details_sheet_timeline_add_${resolvedTimeline.universeKey}",
                                            onToggle = { cat, enabled ->
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                onSetContentFilter(resolvedTimeline.universeKey, cat, enabled)
                                            },
                                            onReset = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                onResetContentFilter(resolvedTimeline.universeKey)
                                                showSheetAddPopover = false
                                            }
                                        )
                                    }
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 520.dp),
                                        contentPadding = PaddingValues(bottom = 32.dp)
                                    ) {
                                        item(key = "story_rail_full") {
                                            StoryTimelineRail(
                                                timeline = resolvedTimeline,
                                                accentColor = timelineAccent,
                                                onOpenNodeDetails = { node ->
                                                    showFullStorySheet = false
                                                    if (!node.isCurrentDetail) onOpenTimelineNode(node)
                                                },
                                                onMarkNodeWatched = if (previewMode) null else onMarkTimelineNodeWatched,
                                                onAddNodeToVault = if (previewMode) null else onAddTimelineNodeToVault,
                                                onMarkNodeComplete = if (previewMode) null else onMarkTimelineNodeComplete,
                                                onJumpToEpisode = if (previewMode) null else onJumpToTimelineEpisode,
                                                onShowFiller = { showSheetAddPopover = true },
                                                onResetFilters = { onResetContentFilter(resolvedTimeline.universeKey) },
                                                remindedKeys = remindedKeys,
                                                onToggleRemindMe = { node -> onToggleRemindMe(node.canonicalKey, node.title) },
                                                resolvedPosterUrls = resolvedTimelinePosters,
                                                onRequestPosterHydration = onRequestPosterHydration,
                                                inFlightKeys = inFlightTimelineKeys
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

        // Top Back Chevron (48dp touch target)
        BackChevronButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp)
        )

        // Floating Thumb-Zone Action Pill (2s spam lock, Blueprint 3.6)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp)
        ) {
            if (localItem != null && !previewMode) {
                val pillInteraction = remember { MutableInteractionSource() }
                val pillPressed by pillInteraction.collectIsPressedAsState()
                val effectiveAiredCount = TrackingEngine.effectiveProgressCap(
                    mediaType = localItem.mediaType,
                    airedCount = airedCount ?: localItem.airedCount,
                    nextAiringEp = localItem.nextAiringEp,
                    total = resolvedPrimaryTotal,
                    isOngoing = localItem.isOngoing,
                    airingStatus = airingStatus
                )
                val isCompletedOrCap = !isUnreleased && if (localItem.isMovie) {
                    localItem.status.equals("completed", ignoreCase = true) ||
                        (localItem.runtimeMin > 0 && localItem.watchedMinutes >= localItem.runtimeMin)
                } else {
                    com.example.domain.TrackingEngine.isAtCompletionCap(
                        localItem.status,
                        localItem.primaryProgress,
                        resolvedPrimaryTotal,
                        localItem.isOngoing
                    )
                }
                val atAiredLimit = !isUnreleased && !localItem.isMovie &&
                    effectiveAiredCount != null &&
                    localItem.primaryProgress >= effectiveAiredCount
                val isFinalStep = if (isUnreleased) false else if (localItem.isMovie) {
                    localItem.runtimeMin > 0 && !isCompletedOrCap && (localItem.watchedMinutes + 15) >= localItem.runtimeMin
                } else {
                    val tot = resolvedPrimaryTotal
                    !localItem.isOngoing && tot != null && tot > 0 && !isCompletedOrCap && (localItem.primaryProgress + 1) >= tot
                }
                val pillColor by animateColorAsState(
                    targetValue = when {
                        isUnreleased -> OnyxRaised
                        atAiredLimit -> OnyxRaised
                        actionLocked || isCompletedOrCap -> BulkObsidianTokens.StatusSage
                        else -> BulkObsidianTokens.AccentIvory
                    },
                    animationSpec = tier.motionSpec(),
                    label = "details_pill_bg"
                )
                val pillContentColor = when {
                    isUnreleased -> BulkObsidianTokens.StatusSlate
                    atAiredLimit -> BulkObsidianTokens.StatusSage
                    else -> BulkObsidianTokens.OnAccentInk
                }
                val pillBorder = when {
                    isUnreleased -> BorderStroke(1.dp, BulkObsidianTokens.StatusSlate.copy(alpha = 0.45f))
                    atAiredLimit -> BorderStroke(1.dp, BulkObsidianTokens.StatusSage.copy(alpha = 0.45f))
                    else -> null
                }
                Surface(
                    onClick = {
                        if (isUnreleased) {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            onStepProgress(localItem.withFields(airingStatus = airingStatus), 1)
                            return@Surface
                        }
                        if (isCompletedOrCap) {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onEditItem(localItem.id)
                            return@Surface
                        }
                        if (atAiredLimit) {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            onStepProgress(localItem.withFields(airedCount = effectiveAiredCount), 1)
                            return@Surface
                        }
                        if (actionLocked) return@Surface
                        actionLocked = true
                        if (isFinalStep) {
                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                        } else {
                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                        }
                        onStepProgress(localItem, 1)
                        scope.launch {
                            delay(2000L)
                            actionLocked = false
                        }
                    },
                    interactionSource = pillInteraction,
                    shape = RoundedCornerShape(999.dp),
                    color = pillColor,
                    border = pillBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .tactilePressScale(pillPressed && !atAiredLimit && !isUnreleased, pressedScale = 0.95f)
                        .testTag("details_action_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isUnreleased -> Icons.Rounded.Lock
                                actionLocked || isCompletedOrCap || atAiredLimit -> Icons.Rounded.Check
                                else -> Icons.Rounded.PlayArrow
                            },
                            contentDescription = null,
                            tint = pillContentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        val pillText = when {
                            isUnreleased -> "Upcoming · ${MediaTerminology.toastNotReleased(localItem.mediaType, isSeason = isSeasonContext)}"
                            localItem.isMovie -> when {
                                isCompletedOrCap -> "Completed · ${localItem.runtimeMin}m · Edit"
                                actionLocked -> "Added +15m!"
                                else -> "${localItem.watchedMinutes} / ${localItem.runtimeMin}m  ·  Tap for +15m"
                            }
                            else -> {
                                val unit = MediaTerminology.unitShort(localItem.mediaType)
                                val totalText = resolvedPrimaryTotal?.let { " / $unit $it" }.orEmpty()
                                when {
                                    isCompletedOrCap -> "Completed · $unit ${localItem.primaryProgress}$totalText · Edit"
                                    atAiredLimit -> MediaTerminology.caughtUpPill(localItem.mediaType, localItem.primaryProgress, effectiveAiredCount ?: localItem.primaryProgress)
                                    actionLocked -> "Added!"
                                    else -> "$unit ${localItem.primaryProgress}$totalText  ·  Tap for +1"
                                }
                            }
                        }
                        Text(
                            text = pillText,
                            color = pillContentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isUnreleased) 13.sp else 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else if (localItem == null) {
                val targetSummary = activeRemote?.summary ?: fallbackSummary
                if (targetSummary != null) {
                    val targetKey = CanonicalMediaMatcher.canonicalKey(targetSummary.source, targetSummary.providerId)
                    val isReminded = targetKey in remindedKeys
                    if (isUnreleased) {
                        val labelText = activeRemote?.releaseStatusLabel?.takeIf { it.isNotBlank() }
                            ?: targetSummary.releaseStatusLabel?.takeIf { it.isNotBlank() }
                            ?: "UPCOMING"
                        Surface(
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onToggleRemindMe(targetKey, targetSummary.title)
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = if (isReminded) BulkObsidianTokens.AccentIvorySoft else BulkObsidianTokens.SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (isReminded) BulkObsidianTokens.BorderActive else BulkObsidianTokens.StatusSlate.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .testTag("details_remind_me_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (isReminded) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                                    contentDescription = null,
                                    tint = if (isReminded) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.StatusSlate,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isReminded) "$labelText · Reminded" else "$labelText · Remind Me",
                                    color = if (isReminded) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.StatusSlate,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                onAddOrOpenPlus(targetSummary)
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BulkObsidianTokens.AccentIvory,
                                contentColor = BulkObsidianTokens.OnAccentInk
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .testTag("details_add_vault_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.action_add_to_vault), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMini(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = PureWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
