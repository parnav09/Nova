package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaDetails
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.FranchiseTimelineResolver
import com.example.domain.FuzzySearchEngine
import com.example.domain.MediaTerminology
import com.example.domain.NovaTextUtils
import com.example.domain.PosterUrlUpgrader
import com.example.domain.TrackingEngine
import com.example.ui.VaultStats
import com.example.ui.design.BackChevronButton
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.PulsingLiveDot
import com.example.ui.design.SkeletonGloss
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.statusAccentColor
import com.example.ui.design.tactilePressScale
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SpoilerGlassRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray

@Composable
fun DetailsScreen(
    localItem: MediaItemEntity?,
    fallbackSummary: UnifiedMediaSummary?,
    remoteDetails: UnifiedMediaDetails?,
    isLoadingRemote: Boolean,
    stats: VaultStats,
    onBack: () -> Unit,
    onAddOrOpenPlus: (UnifiedMediaSummary) -> Unit,
    onEditItem: (String) -> Unit,
    onStepProgress: (MediaItemEntity, Int) -> Unit,
    onOpenNotes: (String, String, Int) -> Unit,
    onOpenRelation: (UnifiedMediaSummary) -> Unit,
    onAddSuggestedPath: (String?, List<UnifiedMediaSummary>) -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var spoilerShattered by remember(localItem?.id, fallbackSummary?.providerId) { mutableStateOf(false) }
    var extrasExpanded by remember(localItem?.id, fallbackSummary?.providerId, remoteDetails?.summary?.providerId) { mutableStateOf(false) }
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
    val backdropUrl = localItem?.backdropUrl ?: activeRemote?.summary?.backdropUrl ?: fallbackSummary?.backdropUrl ?: posterUrl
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
    val genres = activeRemote?.summary?.genres?.takeIf { it.isNotEmpty() }
        ?: localItem?.genresJson?.let { json ->
            runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        } ?: fallbackSummary?.genres ?: emptyList()
    val badgeSource = activeRemote?.summary?.source ?: localItem?.source ?: fallbackSummary?.source
    val badgeOrigin = activeRemote?.summary?.originCountry ?: localItem?.originCountry ?: fallbackSummary?.originCountry
    val resolvedBadge = ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
        mediaType = mediaType,
        providerFormat = activeRemote?.summary?.providerFormat ?: fallbackSummary?.providerFormat,
        subtype = localItem?.subtype?.takeUnless { badgeSource.equals("tmdb", ignoreCase = true) && it == "anime_movie" },
        source = badgeSource,
        originCountry = badgeOrigin,
        genres = genres
    )
    val airingStatus = activeRemote?.summary?.airingStatus ?: localItem?.airingStatus ?: fallbackSummary?.airingStatus ?: "unknown"
    val studio = activeRemote?.summary?.studio?.takeIf { it.isNotBlank() } ?: localItem?.studio.orEmpty()
    // Strictly bind INFO -> Count to the selected entry; when live remote matches, never leak stale local/other counts
    val totalEpisodes = if (activeRemote != null) {
        activeRemote.summary.totalEpisodes?.takeIf { it > 0 }
    } else {
        (localItem?.totalEpisodes ?: fallbackSummary?.totalEpisodes)?.takeIf { it > 0 }
    }
    val totalChapters = if (activeRemote != null) {
        activeRemote.summary.totalChapters?.takeIf { it > 0 }
    } else {
        (localItem?.totalChapters ?: fallbackSummary?.totalChapters)?.takeIf { it > 0 }
    }
    val totalVolumes = activeRemote?.summary?.totalVolumes ?: fallbackSummary?.totalVolumes
    val airedCount = if (activeRemote != null) activeRemote.airedCount else localItem?.airedCount
    val runtimeMin = localItem?.runtimeMin ?: activeRemote?.summary?.runtimeMin ?: 24
    val runtimeSource = localItem?.runtimeSource ?: if (activeRemote?.summary?.runtimeMin != null) "provider" else "estimated"

    val isUnreleased = TrackingEngine.isUnreleased(
        airingStatus = airingStatus,
        isOngoing = localItem?.isOngoing ?: false,
        airedCount = airedCount,
        total = totalEpisodes ?: totalChapters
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
            item {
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
                                color = FrostCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp
                            )
                            if (publicRating != null && publicRating > 0f) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0xAA0A0A10),
                                    border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Rounded.Star, contentDescription = null, tint = WatchlistGold, modifier = Modifier.size(12.dp))
                                        Text(String.format("%.1f", publicRating), color = PureWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Progress Card (if tracked) — uniform obsidian glass surface, zero poster bleed, Edit strictly inside border
                    if (localItem != null) {
                        val displayStatus = if (isUnreleased) "watchlist" else localItem.status
                        val displayProgress = if (isUnreleased) 0 else localItem.primaryProgress
                        val displayMovieWatched = if (isUnreleased) 0 else localItem.watchedMinutes
                        val accent = if (isUnreleased) WatchlistGold else statusAccentColor(displayStatus)
                        val remaining = if (isUnreleased) null else TrackingEngine.remainingCount(
                            displayProgress, localItem.primaryTotal, airedCount, localItem.isOngoing
                        )
                        val finishEstimate = if (isUnreleased || localItem.isMovie || isMovie) null else TrackingEngine.estimateFinishLabel(
                            remainingUnits = remaining,
                            recentEntriesLast14Days = stats.recentEntries14Days,
                            totalUnitsLast14Days = stats.recentUnits14Days
                        )
                        val frac = if (isUnreleased) null else localItem.primaryTotal?.takeIf { it > 0 }?.let {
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
                                            color = CompletedMint.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, CompletedMint.copy(alpha = 0.5f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = CompletedMint,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Text(
                                                    text = "In Vault",
                                                    color = CompletedMint,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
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
                                if (localItem.isMovie || isMovie) {
                                    val movieTotal = (localItem.runtimeMin).coerceAtLeast(1)
                                    val movieWatched = displayMovieWatched.coerceIn(0, movieTotal)
                                    val movieLeft = (movieTotal - movieWatched).coerceAtLeast(0)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        StatMini("Watched", "${movieWatched}m")
                                        StatMini("Total", if (isUnreleased) "TBA" else "${movieTotal}m")
                                        StatMini(
                                            if (isUnreleased) "Status" else "Time Left",
                                            if (isUnreleased) "Upcoming" else NovaTextUtils.formatMinutes(movieLeft, runtimeSource == "estimated")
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
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        StatMini(MediaTerminology.progressStatLabel(localItem.mediaType), displayProgress.toString())
                                        StatMini(MediaTerminology.releasedStatLabel(localItem.mediaType), if (isUnreleased) "—" else airedCount?.toString() ?: "—")
                                        StatMini("Total", localItem.primaryTotal?.toString() ?: if (isUnreleased) "TBA" else if (localItem.isOngoing) "Ongoing" else "TBA")
                                        StatMini(fourthLabel, fourthValue)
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
                                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = WatchlistGold, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = "${MediaTerminology.toastNotReleased(localItem.mediaType, isSeason = isSeasonContext)} Locked in Plan.",
                                            color = WatchlistGold,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                } else if (finishEstimate != null) {
                                    Text(finishEstimate, color = CompletedMint, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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

                    // Synopsis Card with Spoiler Glass Red Shield (Blueprint 3.6)
                    if (fullSynopsis.length > hook.length + 12) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (spoilerShattered) Onyx else SpoilerGlassRed)
                                .border(
                                    1.dp,
                                    if (spoilerShattered) GlassBorder else AlertDotRed.copy(alpha = 0.45f),
                                    RoundedCornerShape(20.dp)
                                )
                                .clickable {
                                    if (!spoilerShattered) {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    }
                                    spoilerShattered = true
                                }
                                .testTag("spoiler_shield_card")
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (!spoilerShattered) {
                                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                                    }
                                    Text(
                                        text = if (spoilerShattered) "FULL SYNOPSIS" else stringResource(R.string.spoiler_shield_title),
                                        color = if (spoilerShattered) TextTertiary else PureWhite,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = if (spoilerShattered) 1.2.sp else 0.2.sp
                                    )
                                }
                                AnimatedVisibility(visible = spoilerShattered) {
                                    Text(fullSynopsis, color = TextSecondary, fontSize = 14.sp, lineHeight = 21.sp)
                                }
                            }
                        }
                    }

                    // Micro-stats & Genre Pills
                    SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("INFO", color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                StatMini("Runtime", NovaTextUtils.formatMinutes(runtimeMin, runtimeSource == "estimated"))
                                if (!isMovie) {
                                    val countText = (totalEpisodes ?: totalChapters)?.takeIf { it > 0 }?.toString() ?: "TBA"
                                    StatMini("Count", if (isUnreleased && (totalEpisodes ?: totalChapters ?: 0) <= 0) "TBA" else countText)
                                }
                                StatMini("Studio", studio.ifBlank { "—" })
                            }
                            if (genres.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(genres) { genre ->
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
                    if (localItem != null) {
                        SpatialGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenNotes(localItem.id, localItem.title, localItem.notesPageLimit) }
                                .testTag("open_notes_card"),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Rounded.Book, contentDescription = null, tint = FrostCyan, modifier = Modifier.size(22.dp))
                                    Column {
                                        Text("Secret Notes Diary", color = PureWhite, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                        Text("${localItem.notesPageLimit} private plain-text pages", color = TextSecondary, fontSize = 12.sp)
                                    }
                                }
                                Text("Open", color = FrostCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Skeleton while remote Cast & Relations load (ZERO spinners!)
                    if (isLoadingRemote && activeRemote == null) {
                        SkeletonGloss(modifier = Modifier.fillMaxWidth().height(92.dp), shape = RoundedCornerShape(20.dp))
                    }

                    // Multi-Season Selector (shows full unified chain from S1 with unique split-cour labels)
                    if (activeRemote != null && activeRemote.seasons.size > 1) {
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
                                    Text("SEASONS", color = TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                                    Text(seasonCountLabel, color = FrostCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(activeRemote.seasons, key = { "${it.source}_${it.providerId}_${it.label}" }) { season ->
                                        val isActive = season.isCurrent
                                        val bg = when {
                                            isActive -> FrostCyan.copy(alpha = 0.2f)
                                            else -> GlassFillBright
                                        }
                                        val borderColor = when {
                                            isActive -> FrostCyan.copy(alpha = 0.7f)
                                            season.isUpcoming -> WatchlistGold.copy(alpha = 0.45f)
                                            else -> GlassBorder
                                        }
                                        val meta = when {
                                            season.isUpcoming -> "Upcoming"
                                            season.episodeCount != null && season.episodeCount > 0 -> "${season.episodeCount} ep"
                                            season.year.isNotBlank() -> season.year
                                            season.partNumber != null && season.partNumber >= 2 -> "Part ${season.partNumber}"
                                            else -> "Season ${season.seasonNumber}"
                                        }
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
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    text = season.label,
                                                    color = if (isActive) FrostCyan else PureWhite,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = meta,
                                                    color = if (season.isUpcoming) WatchlistGold else TextSecondary,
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

                    // Collapsible Extras Card (OVAs, mini-anime ONAs, Specials, Recaps, Movies)
                    if (activeRemote != null && activeRemote.extras.isNotEmpty()) {
                        val extrasList = activeRemote.extras
                        val summaryLabel = remember(extrasList) {
                            val grouped = extrasList
                                .groupingBy { FranchiseTimelineResolver.formatBadgeLabel(it.summary, it.relationType) }
                                .eachCount()
                            val order = listOf("Movie", "OVA", "ONA", "Special", "Recap", "Spin-off", "Source", "Parent", "Extra")
                            grouped.entries
                                .sortedBy { order.indexOf(it.key).let { idx -> if (idx >= 0) idx else 99 } }
                                .joinToString(" · ") { "${it.value} ${it.key}" }
                        }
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
                                                color = TextTertiary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.4.sp
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = GlassFillBright,
                                                border = BorderStroke(1.dp, GlassBorder)
                                            ) {
                                                Text(
                                                    "${extrasList.size}",
                                                    color = FrostCyan,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = summaryLabel,
                                            color = TextSecondary,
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
                                            tint = TextSecondary,
                                            modifier = Modifier.size(22.dp).rotate(chevronRotation)
                                        )
                                    }
                                }
                                AnimatedVisibility(
                                    visible = extrasExpanded,
                                    enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                                    exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                                ) {
                                    LazyRow(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 16.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        items(
                                            items = extrasList,
                                            key = { "extra_${it.relationType}_${CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId)}" }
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
                                                        color = Color(0xCC0A0C12),
                                                        border = BorderStroke(
                                                            1.dp,
                                                            when (formatBadge) {
                                                                "Recap" -> WatchlistGold.copy(alpha = 0.55f)
                                                                "Movie" -> FrostCyan.copy(alpha = 0.55f)
                                                                else -> GlassBorder
                                                            }
                                                        ),
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .padding(6.dp)
                                                    ) {
                                                        Text(
                                                            text = formatBadge.uppercase(),
                                                            color = when (formatBadge) {
                                                                "Recap" -> WatchlistGold
                                                                "Movie" -> FrostCyan
                                                                else -> PureWhite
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
                                                    color = TextPrimary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 2,
                                                    lineHeight = 14.sp,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = extraMeta,
                                                    color = if (extraIsUpcoming) WatchlistGold else TextSecondary,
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

                    // Cast Carousel
                    if (activeRemote != null && activeRemote.cast.isNotEmpty()) {
                        Text(
                            "Cast & Characters",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = TextPrimary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(activeRemote.cast) { member ->
                                Column(
                                    modifier = Modifier.width(78.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .background(GlassFillBright)
                                            .border(1.dp, GlassBorder, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!member.imageUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = PosterUrlUpgrader.upgradeForWidth(member.imageUrl, 780, isBackdrop = false),
                                                contentDescription = member.name,
                                                contentScale = ContentScale.Crop,
                                                filterQuality = FilterQuality.High,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(member.name.take(1), color = PureWhite, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Text(member.name, color = TextPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(member.role, color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    // Unified Franchise Timeline / Suggested Path (aligned strictly with mainline SEASONS & badged Extras)
                    if (activeRemote != null && activeRemote.relations.isNotEmpty()) {
                        val currentKey = (activeRemote.summary.takeIf { it.providerId.isNotBlank() } ?: fallbackSummary)
                            ?.let { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }
                        val seasonKeys = remember(activeRemote.seasons) {
                            activeRemote.seasons.map { CanonicalMediaMatcher.canonicalKey(it.source, it.providerId) }.toSet()
                        }
                        val mainTimelineItems = remember(activeRemote.relations, seasonKeys) {
                            if (seasonKeys.isNotEmpty()) {
                                activeRemote.relations.filter {
                                    CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) in seasonKeys
                                }
                            } else {
                                activeRemote.relations.filter {
                                    it.relationType.startsWith("SEASON", ignoreCase = true) ||
                                        it.relationType.equals("MAIN SERIES", ignoreCase = true)
                                }
                            }
                        }
                        val extraTimelineItems = remember(activeRemote.relations, mainTimelineItems) {
                            val mainSet = mainTimelineItems.map { CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) }.toSet()
                            activeRemote.relations.filter {
                                CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) !in mainSet
                            }
                        }
                        val hasSplitGroups = mainTimelineItems.isNotEmpty() && extraTimelineItems.isNotEmpty()

                        SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Rounded.Link, contentDescription = null, tint = FrostCyan, modifier = Modifier.size(18.dp))
                                        Column {
                                            Text("Franchise Timeline", color = PureWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                            Text(
                                                "${activeRemote.relations.size} entries in watch order",
                                                color = TextTertiary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                            onAddSuggestedPath(
                                                localItem?.id,
                                                activeRemote.relations.map { it.summary }
                                            )
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = FrostCyan.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.5f)),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                            Text("Add all in order", color = FrostCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                @Composable
                                fun TimelineCardRow(itemsList: List<com.example.data.remote.UnifiedRelation>) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(
                                            items = itemsList,
                                            key = { CanonicalMediaMatcher.canonicalKey(it.summary.source, it.summary.providerId) }
                                        ) { rel ->
                                            val relKey = CanonicalMediaMatcher.canonicalKey(rel.summary.source, rel.summary.providerId)
                                            val isCurrent = currentKey != null && relKey == currentKey
                                            val badgeLabel = FranchiseTimelineResolver.formatBadgeLabel(rel.summary, rel.relationType)
                                            Column(
                                                modifier = Modifier
                                                    .width(106.dp)
                                                    .clickable(enabled = !isCurrent) { onOpenRelation(rel.summary) },
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .then(
                                                            if (isCurrent) Modifier.border(2.dp, FrostCyan, RoundedCornerShape(12.dp))
                                                            else Modifier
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
                                                    if (isCurrent) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = FrostCyan,
                                                            modifier = Modifier
                                                                .align(Alignment.TopStart)
                                                                .padding(6.dp)
                                                        ) {
                                                            Text(
                                                                "NOW",
                                                                color = VoidBlack,
                                                                fontSize = 8.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    badgeLabel.uppercase(),
                                                    color = if (isCurrent) FrostCyan else if (badgeLabel == "Recap") WatchlistGold else TextSecondary,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    rel.summary.title,
                                                    color = if (isCurrent) PureWhite else TextPrimary,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                if (hasSplitGroups) {
                                    Text(
                                        "MAIN SEASONS (${mainTimelineItems.size})",
                                        color = TextTertiary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.2.sp
                                    )
                                    TimelineCardRow(mainTimelineItems)
                                    Text(
                                        "EXTRAS & SIDE ENTRIES (${extraTimelineItems.size})",
                                        color = TextTertiary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.2.sp,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                    TimelineCardRow(extraTimelineItems)
                                } else {
                                    TimelineCardRow(activeRemote.relations)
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
            if (localItem != null) {
                val pillInteraction = remember { MutableInteractionSource() }
                val pillPressed by pillInteraction.collectIsPressedAsState()
                val effectiveAiredCount = TrackingEngine.effectiveProgressCap(
                    mediaType = localItem.mediaType,
                    airedCount = airedCount ?: localItem.airedCount,
                    nextAiringEp = localItem.nextAiringEp,
                    total = localItem.primaryTotal,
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
                        localItem.primaryTotal,
                        localItem.isOngoing
                    )
                }
                val atAiredLimit = !isUnreleased && !localItem.isMovie &&
                    effectiveAiredCount != null &&
                    localItem.primaryProgress >= effectiveAiredCount
                val isFinalStep = if (isUnreleased) false else if (localItem.isMovie) {
                    localItem.runtimeMin > 0 && !isCompletedOrCap && (localItem.watchedMinutes + 15) >= localItem.runtimeMin
                } else {
                    val tot = localItem.primaryTotal
                    !localItem.isOngoing && tot != null && tot > 0 && !isCompletedOrCap && (localItem.primaryProgress + 1) >= tot
                }
                val pillColor by animateColorAsState(
                    targetValue = when {
                        isUnreleased -> OnyxRaised
                        atAiredLimit -> OnyxRaised
                        actionLocked || isCompletedOrCap -> CompletedMint
                        else -> FrostCyan
                    },
                    animationSpec = tier.motionSpec(),
                    label = "details_pill_bg"
                )
                val pillContentColor = when {
                    isUnreleased -> WatchlistGold
                    atAiredLimit -> CompletedMint
                    else -> VoidBlack
                }
                val pillBorder = when {
                    isUnreleased -> BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.5f))
                    atAiredLimit -> BorderStroke(1.dp, CompletedMint.copy(alpha = 0.45f))
                    else -> null
                }
                Surface(
                    onClick = {
                        if (isUnreleased) {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            onStepProgress(localItem.copy(airingStatus = airingStatus), 1)
                            return@Surface
                        }
                        if (isCompletedOrCap) {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onEditItem(localItem.id)
                            return@Surface
                        }
                        if (atAiredLimit) {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            onStepProgress(localItem.copy(airedCount = effectiveAiredCount), 1)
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
                                val totalText = localItem.primaryTotal?.let { " / $unit $it" }.orEmpty()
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
            } else {
                val targetSummary = activeRemote?.summary ?: fallbackSummary
                if (targetSummary != null) {
                    Button(
                        onClick = {
                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                            onAddOrOpenPlus(targetSummary)
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FrostCyan, contentColor = VoidBlack),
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

@Composable
private fun StatMini(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = TextTertiary, fontSize = 11.sp, maxLines = 1)
        Text(value, color = PureWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
