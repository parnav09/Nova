package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.MediaTerminology
import com.example.domain.TrackingEngine
import com.example.ui.PlusSheetState
import com.example.ui.design.HapticPickerWheel
import com.example.ui.design.MagneticStatusTrack
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.tactilePressScale
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimModal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import com.example.data.remote.UnifiedMediaDetails
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.NovaTextUtils
import com.example.domain.PlusCrossTabResolver
import com.example.domain.SeasonMetadataCodec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun PlusBottomSheet(
    state: PlusSheetState,
    existingItem: MediaItemEntity?,
    searchResults: List<UnifiedMediaSummary>,
    onSearchQuery: (String) -> Unit,
    onImportGallery: suspend (Uri) -> String?,
    onSaveDraft: (String, String, String, String?) -> Unit,
    onDiscardDraft: () -> Unit,
    onSave: (
        editingItemId: String?,
        source: String,
        providerId: String,
        mediaType: String,
        title: String,
        status: String,
        isOngoing: Boolean,
        season: Int,
        episode: Int,
        totalEpisodes: Int?,
        chapter: Int,
        volume: Int,
        totalChapters: Int?,
        watchCount: Int,
        runtimeOverrideMin: Int?,
        providerRuntimeMin: Int?,
        posterUrl: String?,
        backdropUrl: String?,
        accentHex: String?,
        publicRating: Float?,
        synopsis: String,
        studio: String,
        releaseDate: String,
        tagsRaw: String,
        providerFormat: String?,
        originCountry: String,
        genres: List<String>,
        watchedMinutes: Int,
        saveAndAddAnother: Boolean,
        airedCount: Int?,
        airingStatus: String,
        statusExplicitOverride: Boolean
    ) -> Unit,
    onDismiss: () -> Unit,
    sheetModifier: Modifier = Modifier,
    onShowToast: (String) -> Unit = {},
    onRequestExtremeJumpConfirm: (
        title: String,
        mediaType: String,
        currentValue: Int,
        proposedValue: Int,
        onConfirm: () -> Unit
    ) -> Unit = { _, _, _, _, cb -> cb() },
    remoteDetails: UnifiedMediaDetails? = null,
    activeItems: List<MediaItemEntity> = emptyList(),
    candidatePool: List<UnifiedMediaSummary> = emptyList(),
    isSearching: Boolean = false,
    completedSearchQuery: String = "",
    onClearSuggestions: () -> Unit = {},
    onHydrateCrossTabCandidates: (String) -> Unit = {}
) {
    val prefill = state.prefilledSummary
    val scope = rememberCoroutineScope()
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    val initialSource = existingItem?.source ?: prefill?.source ?: "custom"
    val initialFormat = prefill?.providerFormat
        ?: if (existingItem?.subtype == "anime_movie") "MOVIE" else null
    val initialProviderRuntime = prefill?.runtimeMin
        ?: existingItem?.runtimeMin?.takeIf { existingItem.runtimeSource == "provider" }
    val initialMediaType = remember(state, existingItem) {
        when {
            existingItem != null -> ContentClassifierAndRuntimeResolver.resolveMediaType(
                source = existingItem.source,
                rawType = existingItem.mediaType,
                rawFormat = initialFormat,
                durationMin = initialProviderRuntime?.takeIf { existingItem.subtype == "anime_movie" || existingItem.mediaType == "movie" },
                fallbackMediaType = existingItem.mediaType
            )
            prefill != null -> ContentClassifierAndRuntimeResolver.resolveMediaType(
                source = prefill.source,
                rawType = prefill.mediaType,
                rawFormat = prefill.providerFormat,
                durationMin = prefill.runtimeMin,
                fallbackMediaType = prefill.mediaType
            )
            else -> "anime"
        }
    }

    var source by remember(state, existingItem) { mutableStateOf(initialSource) }
    var providerId by remember(state, existingItem) { mutableStateOf(existingItem?.providerId ?: prefill?.providerId ?: "") }
    var providerFormat by remember(state, existingItem) { mutableStateOf(initialFormat) }
    var originCountry by remember(state, existingItem) { mutableStateOf(existingItem?.originCountry ?: prefill?.originCountry ?: "") }
    var genres by remember(state, existingItem) {
        mutableStateOf(
            prefill?.genres?.takeIf { it.isNotEmpty() } ?: existingItem?.genresJson?.let { json ->
                runCatching {
                    val arr = org.json.JSONArray(json)
                    List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
                }.getOrDefault(emptyList())
            } ?: emptyList()
        )
    }
    var mediaType by remember(state, existingItem) { mutableStateOf(initialMediaType) }
    var title by remember(state, existingItem) { mutableStateOf(existingItem?.title ?: prefill?.title ?: "") }
    var status by remember(state, existingItem) { mutableStateOf(existingItem?.status ?: "watchlist") }
    var statusExplicitOverride by remember(state, existingItem) {
        mutableStateOf(existingItem?.status?.lowercase() in setOf("completed", "onhold", "dropped"))
    }
    var isOngoing by remember(state, existingItem) { mutableStateOf(existingItem?.isOngoing ?: prefill?.isOngoing ?: false) }
    var airingStatus by remember(state, existingItem) {
        mutableStateOf(
            prefill?.airingStatus?.takeIf { it != "unknown" }
                ?: existingItem?.airingStatus
                ?: "unknown"
        )
    }
    var airedCount by remember(state, existingItem) {
        mutableStateOf(
            existingItem?.airedCount?.takeIf { it > 0 }
                ?: existingItem?.nextAiringEp?.takeIf { it > 1 }?.minus(1)
                ?: prefill?.nextAiringEp?.takeIf { it > 1 }?.minus(1)
        )
    }
    var season by remember(state, existingItem) { mutableIntStateOf(existingItem?.season ?: 1) }
    var episode by remember(state, existingItem) { mutableIntStateOf(existingItem?.episode ?: 0) }
    var totalEpisodes by remember(state, existingItem) { mutableStateOf(existingItem?.totalEpisodes ?: prefill?.totalEpisodes) }
    var chapter by remember(state, existingItem) { mutableIntStateOf(existingItem?.chapter ?: 0) }
    var volume by remember(state, existingItem) { mutableIntStateOf(existingItem?.volume ?: 0) }
    var totalChapters by remember(state, existingItem) { mutableStateOf(existingItem?.totalChapters ?: prefill?.totalChapters) }
    var watchCount by remember(state, existingItem) { mutableIntStateOf(existingItem?.watchCount ?: 0) }
    var watchedMinutes by remember(state, existingItem) { mutableIntStateOf(existingItem?.watchedMinutes ?: 0) }
    var runtimeOverride by remember(state, existingItem) { mutableStateOf(existingItem?.runtimeUserOverride) }
    var providerRuntime by remember(state, existingItem) { mutableStateOf(initialProviderRuntime) }
    var allowMovieRuntimeEdit by remember(state, existingItem) { mutableStateOf(false) }
    var posterUrl by remember(state, existingItem) { mutableStateOf(existingItem?.posterUrl ?: prefill?.posterUrl) }
    var backdropUrl by remember(state, existingItem) { mutableStateOf(existingItem?.backdropUrl ?: prefill?.backdropUrl) }
    var accentHex by remember(state, existingItem) { mutableStateOf(existingItem?.accentA ?: prefill?.accentHex) }
    var publicRating by remember(state, existingItem) { mutableStateOf(existingItem?.publicRating ?: prefill?.publicRating) }
    var synopsis by remember(state, existingItem) { mutableStateOf(existingItem?.synopsis ?: prefill?.synopsis ?: "") }
    var studio by remember(state, existingItem) { mutableStateOf(existingItem?.studio ?: prefill?.studio ?: "") }
    var releaseDate by remember(state, existingItem) { mutableStateOf(existingItem?.releaseDate ?: prefill?.releaseDate ?: "") }
    var tagsRaw by remember(state, existingItem) { mutableStateOf("") }
    var advancedExpanded by remember(state) { mutableStateOf(existingItem != null || prefill != null) }
    var saveAndAddAnother by remember { mutableStateOf(false) }
    var savedLock by remember { mutableStateOf(false) }
    var savedKeysInSession by remember(state) { mutableStateOf(emptySet<String>()) }
    var anchorTitle by remember(state, existingItem) { mutableStateOf(existingItem?.title ?: prefill?.title ?: "") }
    var anchorAltTitles by remember(state, existingItem) { mutableStateOf(prefill?.altTitles ?: emptyList()) }
    var anchorFranchiseKey by remember(state, existingItem) { mutableStateOf(prefill?.franchiseKey ?: existingItem?.franchiseId) }
    var tabCandidates by remember(state, existingItem) {
        mutableStateOf(
            if (existingItem == null && prefill != null) {
                PlusCrossTabResolver.buildCandidatesFromSeed(prefill, candidatePool)
            } else emptyMap()
        )
    }
    var totalInputText by remember(state, existingItem) {
        mutableStateOf((existingItem?.totalEpisodes ?: prefill?.totalEpisodes ?: existingItem?.totalChapters ?: prefill?.totalChapters)?.toString().orEmpty())
    }

    // Keep per-tab candidates enriched as multi-provider results arrive for the anchored title
    LaunchedEffect(candidatePool, anchorTitle, anchorAltTitles, anchorFranchiseKey, existingItem) {
        if (existingItem == null && anchorTitle.isNotBlank() && candidatePool.isNotEmpty()) {
            val resolved = PlusCrossTabResolver.resolveTabCandidates(
                pool = candidatePool,
                anchorTitle = anchorTitle,
                anchorAltTitles = anchorAltTitles,
                anchorFranchiseKey = anchorFranchiseKey
            )
            if (resolved.isNotEmpty()) {
                val merged = resolved.toMutableMap()
                // Never clobber an explicit user-picked candidate already pinned for a tab
                tabCandidates.forEach { (tab, pinned) ->
                    val candidate = merged[tab]
                    if (candidate == null ||
                        (pinned.source.equals(source, ignoreCase = true) &&
                            pinned.providerId == providerId &&
                            tab == mediaType)
                    ) {
                        merged[tab] = pinned
                    }
                }
                tabCandidates = merged
            }
        }
    }

    val applySummaryToForm: (UnifiedMediaSummary, String) -> Unit = { summary, resolvedType ->
        source = summary.source
        providerId = summary.providerId
        providerFormat = summary.providerFormat
        originCountry = summary.originCountry.orEmpty()
        genres = summary.genres
        mediaType = resolvedType
        title = summary.title
        val nextOngoing = if (resolvedType == "movie") false else summary.isOngoing
        isOngoing = nextOngoing
        airingStatus = summary.airingStatus
        val nextTotal = if (resolvedType == "manga") summary.totalChapters else summary.totalEpisodes
        val nextUnreleased = TrackingEngine.isUnreleased(
            airingStatus = summary.airingStatus,
            isOngoing = nextOngoing,
            airedCount = null,
            total = nextTotal,
            releaseDate = summary.releaseDate
        )
        airedCount = if (!nextUnreleased && resolvedType in setOf("anime", "series")) {
            TrackingEngine.effectiveAiredCount(null, summary.nextAiringEp, summary.isOngoing)
        } else null
        totalEpisodes = if (resolvedType == "movie") 1 else summary.totalEpisodes
        totalChapters = if (resolvedType == "manga") summary.totalChapters else null
        totalInputText = if (resolvedType == "movie") "" else (summary.totalEpisodes ?: summary.totalChapters)?.toString().orEmpty()
        providerRuntime = summary.runtimeMin
        runtimeOverride = null
        allowMovieRuntimeEdit = false
        watchedMinutes = 0
        episode = 0
        chapter = 0
        volume = 0
        watchCount = 0
        status = "watchlist"
        statusExplicitOverride = false
        posterUrl = summary.posterUrl
        backdropUrl = summary.backdropUrl?.takeIf { it.isNotBlank() && it != summary.posterUrl }
        accentHex = summary.accentHex
        publicRating = summary.publicRating
        synopsis = summary.synopsis
        studio = summary.studio
        releaseDate = summary.releaseDate
        savedLock = false
    }

    val clearFormForUnmatchedTab: (String) -> Unit = { targetTab ->
        mediaType = targetTab
        source = "custom"
        providerId = ""
        providerFormat = null
        originCountry = ""
        genres = emptyList()
        title = anchorTitle
        isOngoing = false
        airingStatus = "unknown"
        airedCount = null
        totalEpisodes = if (targetTab == "movie") 1 else null
        totalChapters = null
        totalInputText = ""
        providerRuntime = null
        runtimeOverride = null
        allowMovieRuntimeEdit = false
        watchedMinutes = 0
        episode = 0
        chapter = 0
        volume = 0
        watchCount = 0
        status = "watchlist"
        statusExplicitOverride = false
        posterUrl = null
        backdropUrl = null
        accentHex = null
        publicRating = null
        synopsis = ""
        studio = ""
        releaseDate = ""
        savedLock = false
    }

    val activeExactVaultMatch = remember(activeItems, mediaType, source, providerId, title, existingItem) {
        if (existingItem != null || title.isBlank()) null
        else CanonicalMediaMatcher.findExactTypeMatch(
            activeItems = activeItems,
            mediaType = mediaType,
            source = source,
            providerId = providerId,
            title = title
        )
    }
    val activeSessionKey = remember(mediaType, source, providerId, title) {
        "${mediaType.lowercase()}|${source.lowercase()}|${providerId.trim()}|${NovaTextUtils.normalizeTitle(title)}"
    }
    val isActiveTabSaved = existingItem == null &&
        title.isNotBlank() &&
        (activeExactVaultMatch != null || activeSessionKey in savedKeysInSession)

    // Zero-permission Android Photo Picker (Blueprint 4.8 & Play Policy!)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = onImportGallery(uri)
                if (path != null) {
                    posterUrl = path
                    source = if (providerId.isBlank()) "custom" else source
                }
            }
        }
    }

    val matchedRemoteSeasons = remember(remoteDetails, source, providerId) {
        if (remoteDetails != null &&
            remoteDetails.summary.source.equals(source, ignoreCase = true) &&
            remoteDetails.summary.providerId == providerId
        ) {
            remoteDetails.seasons
        } else emptyList()
    }
    val initialSeason = existingItem?.season ?: 1
    val initialEpisode = existingItem?.episode ?: 0
    val storedSeasonCountsJson = existingItem?.seasonCountsJson ?: "{}"
    val storedTotalSeasons = remoteDetails?.totalSeasons
        ?.takeIf { matchedRemoteSeasons.isNotEmpty() || (existingItem != null && remoteDetails.summary.providerId == existingItem.providerId) }
        ?: existingItem?.totalSeasons
        ?: prefill?.seasonCount

    val seasonBounds = remember(
        season,
        storedTotalSeasons,
        storedSeasonCountsJson,
        totalEpisodes,
        airingStatus,
        posterUrl,
        releaseDate,
        matchedRemoteSeasons,
        mediaType
    ) {
        if (mediaType in setOf("series", "anime")) {
            SeasonMetadataCodec.resolveBounds(
                requestedSeason = season,
                storedTotalSeasons = storedTotalSeasons,
                storedSeasonCountsJson = storedSeasonCountsJson,
                storedTotalEpisodes = totalEpisodes,
                storedAiringStatus = airingStatus,
                storedPosterUrl = posterUrl,
                storedYear = releaseDate.take(4),
                remoteSeasons = matchedRemoteSeasons
            )
        } else null
    }

    // Track manual season switching so switching to S2 immediately loads S2's own data
    val switchSeason: (Int) -> Unit = { targetSeason ->
        val boundedMax = seasonBounds?.seasonCount ?: 1
        val nextS = targetSeason.coerceIn(1, boundedMax)
        if (nextS != season) {
            season = nextS
            val nextBounds = SeasonMetadataCodec.resolveBounds(
                requestedSeason = nextS,
                storedTotalSeasons = storedTotalSeasons,
                storedSeasonCountsJson = storedSeasonCountsJson,
                storedTotalEpisodes = totalEpisodes,
                storedAiringStatus = airingStatus,
                storedPosterUrl = existingItem?.posterUrl ?: prefill?.posterUrl,
                storedYear = existingItem?.releaseDate?.take(4) ?: releaseDate.take(4),
                remoteSeasons = matchedRemoteSeasons
            )
            if (nextBounds.selectedSeasonEpisodes != null) {
                totalEpisodes = nextBounds.selectedSeasonEpisodes
                totalInputText = nextBounds.selectedSeasonEpisodes.toString()
            }
            if (nextBounds.selectedSeasonIsUpcoming) {
                airingStatus = "upcoming"
                isOngoing = false
                status = "watchlist"
                episode = 0
            } else {
                airingStatus = nextBounds.selectedSeasonAiringStatus.takeIf { it != "unknown" } ?: "finished"
                val restoredEp = if (nextS == initialSeason) initialEpisode else 0
                val maxForNext = nextBounds.selectedSeasonEpisodes
                episode = if (maxForNext != null) restoredEp.coerceIn(0, maxForNext) else restoredEp
                if (nextS != initialSeason && status == "completed" && maxForNext != null && episode < maxForNext) {
                    status = if (episode > 0) "watching" else "watchlist"
                }
            }
            if (existingItem?.posterKind != "custom" && !nextBounds.selectedSeasonPosterUrl.isNullOrBlank()) {
                posterUrl = nextBounds.selectedSeasonPosterUrl
            }
        }
    }

    val effectiveSeasonEpisodes = if (mediaType == "series" && seasonBounds != null) {
        seasonBounds.selectedSeasonEpisodes
    } else totalEpisodes

    val effectiveAiringStatus = if (mediaType == "series" && seasonBounds?.selectedSeasonIsUpcoming == true) {
        "upcoming"
    } else airingStatus

    val effectiveReleaseDate = existingItem?.releaseDate?.takeIf { it.isNotBlank() } ?: prefill?.releaseDate
    val isUnreleased = TrackingEngine.isUnreleased(
        airingStatus = effectiveAiringStatus,
        isOngoing = if (mediaType == "movie") false else isOngoing,
        airedCount = if (mediaType == "series" && seasonBounds?.selectedSeasonIsUpcoming == true) null else airedCount,
        total = if (mediaType == "manga") totalChapters else effectiveSeasonEpisodes,
        releaseDate = effectiveReleaseDate
    )
    val effectiveAiredCap = TrackingEngine.effectiveProgressCap(
        mediaType = mediaType,
        airedCount = if (mediaType == "series" && seasonBounds?.hasMultipleSeasons == true) null else airedCount,
        nextAiringEp = if (mediaType == "series" && seasonBounds?.hasMultipleSeasons == true) null else existingItem?.nextAiringEp,
        total = if (mediaType == "manga") totalChapters else effectiveSeasonEpisodes,
        isOngoing = if (mediaType == "series" && seasonBounds?.selectedSeasonIsUpcoming == false && seasonBounds.selectedSeasonAiringStatus == "finished") false else isOngoing,
        airingStatus = effectiveAiringStatus,
        releaseDate = effectiveReleaseDate
    )

    // Keep local season clamped strictly within real existing seasons
    LaunchedEffect(seasonBounds?.seasonCount) {
        val maxS = seasonBounds?.seasonCount ?: return@LaunchedEffect
        if (season > maxS) season = maxS
        if (season < 1) season = 1
    }

    var lastAutoFilledSeason by remember(state, existingItem) { mutableIntStateOf(initialSeason) }

    // Align totalEpisodes display with the active season's real episode count only when switching seasons or unset
    LaunchedEffect(seasonBounds?.selectedSeasonEpisodes, mediaType, season) {
        val sEp = seasonBounds?.selectedSeasonEpisodes
        if (mediaType == "series" && sEp != null && seasonBounds.hasMultipleSeasons) {
            if (season != lastAutoFilledSeason || totalEpisodes == null) {
                totalEpisodes = sEp
                totalInputText = sEp.toString()
                lastAutoFilledSeason = season
            }
        }
    }

    LaunchedEffect(effectiveAiredCap, mediaType, isUnreleased) {
        if (isUnreleased) {
            status = "watchlist"
            episode = 0
            chapter = 0
            watchedMinutes = 0
            watchCount = 0
        } else if (effectiveAiredCap != null) {
            if (mediaType == "manga" && chapter > effectiveAiredCap) {
                chapter = effectiveAiredCap
            } else if (mediaType in setOf("anime", "series") && episode > effectiveAiredCap) {
                episode = effectiveAiredCap
            }
        }
    }

    // Debounced draft autosave (Blueprint 3.5, C-23)
    LaunchedEffect(title, mediaType, status, posterUrl) {
        if (existingItem == null && title.isNotBlank()) {
            delay(400L)
            onSaveDraft(title, mediaType, status, posterUrl)
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = FrostCyan,
        unfocusedBorderColor = GlassBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = FrostCyan,
        focusedContainerColor = OnyxRaised,
        unfocusedContainerColor = OnyxRaised
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimModal)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("plus_sheet_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        SpatialGlassSurface(
            modifier = sheetModifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .imePadding()
                .navigationBarsPadding(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheetLayer = true
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Sheet Handle & Title
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0x44FFFFFF))
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (existingItem != null) "Edit Title" else "Add to Vault",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = PureWhite
                    )
                    IconButton(
                        onClick = {
                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("plus_close_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close), tint = TextSecondary)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Draft recovery pill (Blueprint 3.5)
                    state.restoredDraft?.let { draft ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = FrostCyan.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.draft_found_message),
                                    color = FrostCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            runCatching {
                                                val o = JSONObject(draft.fieldsJson)
                                                title = o.optString("title", title)
                                                mediaType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                                                    source = source,
                                                    rawType = o.optString("mediaType", mediaType),
                                                    rawFormat = providerFormat,
                                                    fallbackMediaType = mediaType
                                                )
                                                status = o.optString("status", status)
                                                posterUrl = draft.imagePath ?: posterUrl
                                            }
                                            onDiscardDraft()
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = FrostCyan,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                            Text(stringResource(R.string.action_continue_draft), color = VoidBlack, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                            onDiscardDraft()
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = GlassFillBright,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                            Text(stringResource(R.string.action_start_fresh), color = TextSecondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // QUICK ZONE: Preview + Title/Search field + Gallery Picker
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(72.dp)
                                .clickable {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                        ) {
                            NovaPosterImage(
                                title = title.ifBlank { "NOVA" },
                                posterUrlOrPath = posterUrl,
                                accentHexA = accentHex,
                                accentHexB = null,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Surface(
                                shape = CircleShape,
                                color = Color(0xCC0A0A10),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .size(26.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Image,
                                    contentDescription = "Choose poster from gallery",
                                    tint = FrostCyan,
                                    modifier = Modifier.padding(5.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                if (existingItem == null) {
                                    if (it.isBlank()) {
                                        anchorTitle = ""
                                        anchorAltTitles = emptyList()
                                        anchorFranchiseKey = null
                                        tabCandidates = emptyMap()
                                        source = "custom"
                                        providerId = ""
                                    }
                                    onSearchQuery(it)
                                }
                            },
                            label = { Text("Title or search…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary) },
                            singleLine = true,
                            colors = fieldColors,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("plus_title_input")
                        )
                    }

                    // Subtle dark-luxury sliding hairline bar directly beneath search input
                    AnimatedVisibility(
                        visible = existingItem == null && isSearching && title.trim().length >= 2,
                        enter = expandVertically(tween(180)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(160)) + fadeOut(tween(160))
                    ) {
                        PlusSearchHairlineBar(
                            isEcoMode = tier.activeTier == com.example.ui.theme.PerformanceTier.ECO_VAULT,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .testTag("plus_search_progress_bar")
                        )
                    }

                    // Smooth Idle -> Searching -> Results / Empty State transitions
                    val plusSearchPhase = remember(existingItem, isSearching, searchResults, title, completedSearchQuery) {
                        val trimmed = title.trim()
                        when {
                            existingItem != null || trimmed.length < 2 -> PlusSearchPhase.IDLE
                            isSearching -> PlusSearchPhase.SEARCHING
                            searchResults.isNotEmpty() -> PlusSearchPhase.RESULTS
                            completedSearchQuery.isNotBlank() && trimmed.equals(completedSearchQuery, ignoreCase = true) -> PlusSearchPhase.EMPTY
                            else -> PlusSearchPhase.IDLE
                        }
                    }

                    AnimatedContent(
                        targetState = plusSearchPhase,
                        transitionSpec = {
                            fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                        },
                        label = "plus_search_phase"
                    ) { phase ->
                        when (phase) {
                            PlusSearchPhase.IDLE -> Spacer(modifier = Modifier.fillMaxWidth().height(0.dp))
                            PlusSearchPhase.SEARCHING -> {
                                PlusSearchSkeletonList(
                                    isEcoMode = tier.activeTier == com.example.ui.theme.PerformanceTier.ECO_VAULT,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("plus_search_skeleton")
                                )
                            }
                            PlusSearchPhase.EMPTY -> {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = OnyxRaised,
                                    border = BorderStroke(1.dp, GlassBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("plus_search_empty")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SearchOff,
                                            contentDescription = null,
                                            tint = TextTertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "No titles found",
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "Try another spelling or add it manually below.",
                                                color = TextTertiary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }
                            PlusSearchPhase.RESULTS -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Suggestions", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    searchResults.take(4).forEach { result ->
                                val resolvedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                                    source = result.source,
                                    rawType = result.mediaType,
                                    rawFormat = result.providerFormat,
                                    durationMin = result.runtimeMin,
                                    fallbackMediaType = result.mediaType
                                )
                                val badgeLabel = buildString {
                                    append(
                                        ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
                                            mediaType = resolvedType,
                                            providerFormat = result.providerFormat,
                                            source = result.source,
                                            originCountry = result.originCountry,
                                            genres = result.genres
                                        )
                                    )
                                    if (resolvedType == "movie" && result.runtimeMin != null && result.runtimeMin > 0) {
                                        append(" · ${result.runtimeMin} min")
                                    }
                                }
                                Surface(
                                    onClick = {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        anchorTitle = result.title
                                        anchorAltTitles = result.altTitles
                                        anchorFranchiseKey = result.franchiseKey
                                        tabCandidates = PlusCrossTabResolver.buildCandidatesFromSeed(
                                            seed = result,
                                            pool = candidatePool + searchResults
                                        )
                                        applySummaryToForm(result, resolvedType)
                                        onClearSuggestions()
                                        onHydrateCrossTabCandidates(result.title)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = OnyxRaised,
                                    border = BorderStroke(1.dp, GlassBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            result.title,
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            badgeLabel,
                                            color = FrostCyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                                }
                            }
                        }
                    }

                    // Media Type Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("anime" to "Anime", "manga" to "Manga", "series" to "Series", "movie" to "Movie").forEach { (k, label) ->
                            val selected = mediaType == k
                            Surface(
                                onClick = {
                                    if (mediaType != k) {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        if (existingItem != null) {
                                            mediaType = k
                                            if (k == "movie") {
                                                isOngoing = false
                                                allowMovieRuntimeEdit = false
                                                if (status !in listOf("watchlist", "watching", "completed")) {
                                                    status = "watchlist"
                                                }
                                                val cap = runtimeOverride ?: providerRuntime ?: com.example.domain.TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN
                                                watchedMinutes = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(watchedMinutes, cap)
                                            }
                                        } else if (anchorTitle.isNotBlank()) {
                                            val tabMatch = tabCandidates[k]
                                            if (tabMatch != null) {
                                                applySummaryToForm(tabMatch, k)
                                            } else {
                                                clearFormForUnmatchedTab(k)
                                            }
                                        } else {
                                            mediaType = k
                                            if (k == "movie") {
                                                isOngoing = false
                                                allowMovieRuntimeEdit = false
                                                if (status !in listOf("watchlist", "watching", "completed")) {
                                                    status = "watchlist"
                                                }
                                            }
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) FrostCyan.copy(alpha = 0.2f) else OnyxRaised,
                                border = BorderStroke(1.dp, if (selected) FrostCyan else GlassBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("plus_type_$k")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        label,
                                        color = if (selected) FrostCyan else TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Advanced Options Expander (collapsed by default for quick add)
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            advancedExpanded = !advancedExpanded
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("plus_advanced_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Advanced Options", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Icon(
                                if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = advancedExpanded,
                        enter = expandVertically(animationSpec = tier.sheetSpringSpec()) + fadeIn(tween(tier.morphDurationMs)),
                        exit = shrinkVertically(animationSpec = tier.sheetSpringSpec()) + fadeOut(tween(130))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            // Magnetic Liquid-Morph Status Track (Blueprint 3.5)
                            val effectiveMovieRuntime = (runtimeOverride ?: providerRuntime ?: com.example.domain.TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN).coerceAtLeast(1)
                            val hasValidProviderMovieRuntime = providerRuntime != null && providerRuntime!! > 0
                            val statusOptions = if (mediaType == "movie") {
                                listOf("watchlist", "watching", "completed")
                            } else {
                                listOf("watching", "watchlist", "completed", "onhold", "dropped")
                            }
                            val isSeasonForm = remember(mediaType, season, providerFormat, title) {
                                mediaType != "movie" && !MediaTerminology.isReading(mediaType) &&
                                    (season > 1 || providerFormat.equals("TV", ignoreCase = true) ||
                                        Regex("""(?i)\b(season\s*\d+|part\s*\d+|cour\s*\d+|kouhen|k[oō]hen|2nd|3rd|4th|s\d+)\b|後編""").containsMatchIn(title))
                            }
                            MagneticStatusTrack(
                                options = statusOptions,
                                selectedStatus = if (isUnreleased) "watchlist" else if (status in statusOptions) status else statusOptions.first(),
                                isManga = mediaType == "manga",
                                disabledOptions = when {
                                    isUnreleased -> statusOptions.filterNot { it == "watchlist" }.toSet()
                                    isOngoing && mediaType != "movie" -> setOf("completed")
                                    else -> emptySet()
                                },
                                onDisabledSelect = {
                                    if (isUnreleased) {
                                        onShowToast(MediaTerminology.toastNotReleased(mediaType, isSeason = isSeasonForm))
                                    } else {
                                        onShowToast(MediaTerminology.toastOngoingCannotComplete(mediaType))
                                    }
                                },
                                onSelect = { nextStatus ->
                                    status = nextStatus
                                    statusExplicitOverride = nextStatus.lowercase() in setOf("completed", "onhold", "dropped")
                                    when {
                                        mediaType == "movie" -> when (nextStatus) {
                                            "completed" -> {
                                                watchedMinutes = effectiveMovieRuntime
                                                watchCount = watchCount.coerceAtLeast(1)
                                            }
                                            "watchlist" -> {
                                                watchedMinutes = 0
                                                watchCount = 0
                                            }
                                            "watching" -> {
                                                if (watchedMinutes >= effectiveMovieRuntime) {
                                                    watchedMinutes = (effectiveMovieRuntime - 1).coerceAtLeast(0)
                                                }
                                            }
                                        }
                                        nextStatus == "completed" && !isOngoing -> {
                                            if (mediaType == "manga") {
                                                chapter = TrackingEngine.completedProgressFor(chapter, totalChapters, effectiveAiredCap)
                                            } else {
                                                episode = TrackingEngine.completedProgressFor(episode, effectiveSeasonEpisodes, effectiveAiredCap)
                                            }
                                        }
                                    }
                                }
                            )

                            if (mediaType != "movie") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = MediaTerminology.ongoingToggleLabel(mediaType),
                                            color = TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Allows tracking past known total (+1 unlock)",
                                            color = TextTertiary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Switch(
                                        checked = isOngoing,
                                        onCheckedChange = { turnedOn ->
                                            if (isUnreleased) {
                                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                isOngoing = turnedOn
                                                status = "watchlist"
                                                onShowToast(MediaTerminology.toastNotReleased(mediaType, isSeason = isSeasonForm))
                                            } else if (turnedOn && status == "completed") {
                                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                isOngoing = true
                                                status = "watching"
                                                onShowToast(MediaTerminology.toastOngoingCannotComplete(mediaType))
                                            } else {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                isOngoing = turnedOn
                                                if (!turnedOn && status == "completed") {
                                                    if (mediaType == "manga") {
                                                        chapter = TrackingEngine.completedProgressFor(chapter, totalChapters, effectiveAiredCap)
                                                    } else {
                                                        episode = TrackingEngine.completedProgressFor(episode, totalEpisodes, effectiveAiredCap)
                                                    }
                                                }
                                            }
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = VoidBlack, checkedTrackColor = FrostCyan)
                                    )
                                }
                            }

                            // Type-morphing Progress Inputs (zero keyboard for numbers!)
                            when (mediaType) {
                                "movie" -> {
                                    val movieProgressFrac = (watchedMinutes.toFloat() / effectiveMovieRuntime.toFloat()).coerceIn(0f, 1f)
                                    val updateMovieWatched: (Int) -> Unit = { raw ->
                                        if (isUnreleased) {
                                            watchedMinutes = 0
                                            status = "watchlist"
                                            watchCount = 0
                                            onShowToast(MediaTerminology.toastNotReleased("movie"))
                                        } else {
                                            val clamped = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(raw, effectiveMovieRuntime)
                                            val justCompleted = clamped >= effectiveMovieRuntime && watchedMinutes < effectiveMovieRuntime
                                            watchedMinutes = clamped
                                            when {
                                                clamped >= effectiveMovieRuntime -> {
                                                    status = "completed"
                                                    watchCount = watchCount.coerceAtLeast(1)
                                                    if (justCompleted) {
                                                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                                    }
                                                }
                                                clamped > 0 -> {
                                                    if (status == "watchlist" || status == "completed") status = "watching"
                                                }
                                                else -> {
                                                    if (status == "watching" || status == "completed") status = "watchlist"
                                                    watchCount = 0
                                                }
                                            }
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (isUnreleased) {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = OnyxRaised,
                                                border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.4f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = WatchlistGold, modifier = Modifier.size(16.dp))
                                                    Text(
                                                        text = MediaTerminology.toastNotReleased("movie"),
                                                        color = WatchlistGold,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                        } else {
                                            HapticPickerWheel(
                                                label = "Time Watched (min)",
                                                value = watchedMinutes.coerceIn(0, effectiveMovieRuntime),
                                                minValue = 0,
                                                maxValue = effectiveMovieRuntime,
                                                onValueChange = updateMovieWatched
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "$watchedMinutes / $effectiveMovieRuntime min",
                                                color = if (watchedMinutes >= effectiveMovieRuntime) CompletedMint else TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Surface(
                                                    onClick = {
                                                        if (isUnreleased) haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                        else haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                        updateMovieWatched(watchedMinutes + 15)
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = OnyxRaised,
                                                    border = BorderStroke(1.dp, GlassBorder),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                                        Text("+15m", color = if (isUnreleased) TextTertiary else FrostCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }
                                                Surface(
                                                    onClick = {
                                                        updateMovieWatched(effectiveMovieRuntime)
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = if (!isUnreleased && watchedMinutes >= effectiveMovieRuntime) CompletedMint.copy(alpha = 0.2f) else GlassFillBright,
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (!isUnreleased && watchedMinutes >= effectiveMovieRuntime) CompletedMint else GlassBorder
                                                    ),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) {
                                                    Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                                        Text(
                                                            text = if (watchedMinutes >= effectiveMovieRuntime) "Completed" else "Mark Done",
                                                            color = if (watchedMinutes >= effectiveMovieRuntime) CompletedMint else TextPrimary,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        LinearProgressIndicator(
                                            progress = { movieProgressFrac },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(999.dp)),
                                            color = if (movieProgressFrac >= 1f) CompletedMint else FrostCyan,
                                            trackColor = Color(0x26FFFFFF)
                                        )
                                    }
                                    if (status == "completed" || watchCount > 0) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Times watched", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                            StepperPill(
                                                value = watchCount.coerceAtLeast(1),
                                                onDec = { watchCount = (watchCount - 1).coerceAtLeast(1) },
                                                onInc = { watchCount++; status = "completed"; watchedMinutes = effectiveMovieRuntime }
                                            )
                                        }
                                    }
                                }
                                "manga" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text("Chapter", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                            when {
                                                isUnreleased -> Text(
                                                    text = "Upcoming · Locked at 0",
                                                    color = WatchlistGold,
                                                    fontSize = 11.sp
                                                )
                                                effectiveAiredCap != null -> Text(
                                                    text = if (isOngoing) "$effectiveAiredCap released" else "$effectiveAiredCap total",
                                                    color = WatchlistGold,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                        StepperPill(
                                            value = if (isUnreleased) 0 else chapter,
                                            maxValue = if (isUnreleased) 0 else effectiveAiredCap,
                                            onDec = {
                                                val prev = chapter
                                                val next = (chapter - 1).coerceAtLeast(0)
                                                chapter = next
                                                status = SeasonMetadataCodec.statusAfterManualProgressChange(
                                                    currentStatus = status,
                                                    previousProgress = prev,
                                                    newProgress = next,
                                                    seasonOrEntryTotal = effectiveAiredCap ?: totalChapters,
                                                    isMovie = false,
                                                    isUnreleased = isUnreleased,
                                                    respectExplicitCompleted = statusExplicitOverride
                                                )
                                            },
                                            onInc = {
                                                val prev = chapter
                                                val next = chapter + 1
                                                chapter = next
                                                val nextStatus = SeasonMetadataCodec.statusAfterManualProgressChange(
                                                    currentStatus = status,
                                                    previousProgress = prev,
                                                    newProgress = next,
                                                    seasonOrEntryTotal = effectiveAiredCap ?: totalChapters,
                                                    isMovie = false,
                                                    isUnreleased = isUnreleased,
                                                    respectExplicitCompleted = statusExplicitOverride
                                                )
                                                if (nextStatus != status) {
                                                    status = nextStatus
                                                }
                                            },
                                            onBlockedInc = {
                                                if (isUnreleased) {
                                                    onShowToast(MediaTerminology.toastNotReleased("manga"))
                                                } else if (effectiveAiredCap != null) {
                                                    onShowToast(
                                                        TrackingEngine.toastCaughtUpFor("manga")
                                                    )
                                                }
                                            }
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Volume", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        StepperPill(
                                            value = volume,
                                            onDec = { volume = (volume - 1).coerceAtLeast(0) },
                                            onInc = { volume++ }
                                        )
                                    }
                                }
                                "series" -> {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (isUnreleased) {
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = OnyxRaised,
                                                border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.4f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                        onShowToast(MediaTerminology.toastNotReleased("series", isSeason = isSeasonForm))
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = WatchlistGold, modifier = Modifier.size(16.dp))
                                                    Text(
                                                        text = "${MediaTerminology.toastNotReleased("series", isSeason = isSeasonForm)} Progress locked at 0.",
                                                        color = WatchlistGold,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                }
                                            }
                                        } else {
                                            val maxSeasonAllowed = (seasonBounds?.seasonCount ?: 1).coerceAtLeast(1)
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceEvenly
                                            ) {
                                                HapticPickerWheel(
                                                    label = "Season",
                                                    value = season.coerceIn(1, maxSeasonAllowed),
                                                    minValue = 1,
                                                    maxValue = maxSeasonAllowed,
                                                    onValueChange = { nextS -> switchSeason(nextS) }
                                                )
                                                HapticPickerWheel(
                                                    label = "Episode",
                                                    value = if (effectiveAiredCap != null) episode.coerceIn(0, effectiveAiredCap) else episode,
                                                    minValue = 0,
                                                    maxValue = when {
                                                        effectiveAiredCap != null -> effectiveAiredCap
                                                        isOngoing -> (effectiveSeasonEpisodes ?: 9999) + 1
                                                        else -> effectiveSeasonEpisodes ?: 9999
                                                    },
                                                    isOngoingUnlockActive = effectiveAiredCap == null && isOngoing && effectiveSeasonEpisodes != null && episode > effectiveSeasonEpisodes,
                                                    onValueChange = { picked ->
                                                        val prevEp = episode
                                                        val safePicked = if (effectiveAiredCap != null && picked > effectiveAiredCap) {
                                                            onShowToast(TrackingEngine.toastAiredLimit(effectiveAiredCap))
                                                            effectiveAiredCap
                                                        } else picked
                                                        episode = safePicked
                                                        val nextStatus = SeasonMetadataCodec.statusAfterManualProgressChange(
                                                            currentStatus = status,
                                                            previousProgress = prevEp,
                                                            newProgress = safePicked,
                                                            seasonOrEntryTotal = effectiveAiredCap ?: effectiveSeasonEpisodes,
                                                            isMovie = false,
                                                            isUnreleased = isUnreleased,
                                                            respectExplicitCompleted = statusExplicitOverride
                                                        )
                                                        if (nextStatus != status) {
                                                            status = nextStatus
                                                        }
                                                    }
                                                )
                                            }
                                            val contextBadge = seasonBounds?.totalContextLabel
                                            if (contextBadge != null) {
                                                Text(
                                                    text = "Season $season: ${effectiveSeasonEpisodes ?: "TBA"} ep · $contextBadge",
                                                    color = FrostCyan,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            } else if (maxSeasonAllowed == 1) {
                                                Text(
                                                    text = "Only 1 season released so far",
                                                    color = TextTertiary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                            if (effectiveAiredCap != null) {
                                                Text(
                                                    text = if (seasonBounds?.hasMultipleSeasons == true && !isOngoing) {
                                                        "Season $season has $effectiveAiredCap episodes"
                                                    } else {
                                                        TrackingEngine.toastAiredLimit(effectiveAiredCap)
                                                    },
                                                    color = TextTertiary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    }
                                }
                                else -> {
                                    // Anime: Locked banner when upcoming, TBA pill when known total is 0, else Episode Wheel
                                    if (isUnreleased) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.4f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                                    onShowToast(MediaTerminology.toastNotReleased("anime", isSeason = isSeasonForm))
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = WatchlistGold, modifier = Modifier.size(16.dp))
                                                Text(
                                                    text = "${MediaTerminology.toastNotReleased("anime", isSeason = isSeasonForm)} Progress locked at 0.",
                                                    color = WatchlistGold,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    } else if (!isOngoing && totalEpisodes == 0) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, GlassBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                "TBA — Episode count not announced yet",
                                                color = TextSecondary,
                                                fontSize = 13.sp,
                                                modifier = Modifier.padding(16.dp)
                                            )
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            HapticPickerWheel(
                                                label = "Episode",
                                                value = if (effectiveAiredCap != null) episode.coerceIn(0, effectiveAiredCap) else episode,
                                                minValue = 0,
                                                maxValue = when {
                                                    effectiveAiredCap != null -> effectiveAiredCap
                                                    isOngoing -> (totalEpisodes ?: 9999) + 1
                                                    else -> totalEpisodes ?: 9999
                                                },
                                                isOngoingUnlockActive = effectiveAiredCap == null && isOngoing && totalEpisodes != null && episode > totalEpisodes!!,
                                                onValueChange = { picked ->
                                                    val prevEp = episode
                                                    val safePicked = if (effectiveAiredCap != null && picked > effectiveAiredCap) {
                                                        onShowToast(TrackingEngine.toastAiredLimit(effectiveAiredCap))
                                                        effectiveAiredCap
                                                    } else picked
                                                    episode = safePicked
                                                    val nextStatus = SeasonMetadataCodec.statusAfterManualProgressChange(
                                                        currentStatus = status,
                                                        previousProgress = prevEp,
                                                        newProgress = safePicked,
                                                        seasonOrEntryTotal = effectiveAiredCap ?: totalEpisodes,
                                                        isMovie = false,
                                                        isUnreleased = isUnreleased,
                                                        respectExplicitCompleted = statusExplicitOverride
                                                    )
                                                    if (nextStatus != status) {
                                                        status = nextStatus
                                                    }
                                                }
                                            )
                                            if (effectiveAiredCap != null) {
                                                Text(
                                                    text = TrackingEngine.toastAiredLimit(effectiveAiredCap),
                                                    color = TextTertiary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Total Runtime / Length override: locked read-only by default for Movies with a valid API runtime
                            if (mediaType == "movie" && hasValidProviderMovieRuntime && !allowMovieRuntimeEdit && runtimeOverride == null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Lock,
                                                contentDescription = "Locked runtime",
                                                tint = TextTertiary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text("Total runtime", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        }
                                        Text(
                                            text = "Fixed from provider metadata",
                                            color = TextTertiary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, GlassBorder)
                                        ) {
                                            Text(
                                                text = "$effectiveMovieRuntime min",
                                                color = PureWhite,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                allowMovieRuntimeEdit = true
                                            },
                                            modifier = Modifier.testTag("movie_runtime_edit_button")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Edit,
                                                contentDescription = "Override movie runtime",
                                                tint = TextTertiary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val shownLen = runtimeOverride ?: providerRuntime ?: when (mediaType) {
                                        "manga" -> com.example.domain.TodayWatchTimeEngine.DEFAULT_MANGA_RUNTIME_MIN
                                        "movie" -> com.example.domain.TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN
                                        "series" -> com.example.domain.TodayWatchTimeEngine.DEFAULT_SERIES_RUNTIME_MIN
                                        else -> com.example.domain.TodayWatchTimeEngine.DEFAULT_ANIME_RUNTIME_MIN
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = when (mediaType) {
                                                "movie" -> "Total runtime (min)"
                                                "manga" -> "Reading pace (min / ch)"
                                                else -> "Episode length (min / ep)"
                                            },
                                            color = TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = when {
                                                isUnreleased && runtimeOverride == null -> "Not yet announced — hidden until verified"
                                                mediaType == "movie" && runtimeOverride != null -> "Custom total runtime"
                                                mediaType == "movie" && !hasValidProviderMovieRuntime -> "Missing from API — hidden until verified"
                                                mediaType == "manga" && runtimeOverride != null -> "~$shownLen min per chapter · custom override"
                                                mediaType == "manga" -> "~$shownLen min per chapter · auto-resolved"
                                                runtimeOverride != null -> "~$shownLen min per episode · custom override"
                                                else -> "~$shownLen min per episode · auto-resolved"
                                            },
                                            color = TextTertiary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (mediaType == "movie" && hasValidProviderMovieRuntime) {
                                            IconButton(
                                                onClick = {
                                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                    runtimeOverride = null
                                                    allowMovieRuntimeEdit = false
                                                    val resetCap = providerRuntime ?: com.example.domain.TodayWatchTimeEngine.DEFAULT_MOVIE_RUNTIME_MIN
                                                    watchedMinutes = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(watchedMinutes, resetCap)
                                                },
                                                modifier = Modifier.testTag("movie_runtime_reset_button")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Restore,
                                                    contentDescription = "Restore fixed runtime",
                                                    tint = FrostCyan,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        StepperPill(
                                            value = shownLen,
                                            onDec = {
                                                val nextLen = (shownLen - 1).coerceAtLeast(1)
                                                runtimeOverride = nextLen
                                                if (mediaType == "movie") {
                                                    watchedMinutes = ContentClassifierAndRuntimeResolver.clampMovieWatchedMinutes(watchedMinutes, nextLen)
                                                }
                                            },
                                            onInc = {
                                                val nextLen = (shownLen + 1).coerceAtMost(360)
                                                runtimeOverride = nextLen
                                            }
                                        )
                                    }
                                }
                            }

                            if (!isOngoing && mediaType != "movie") {
                                OutlinedTextField(
                                    value = totalInputText,
                                    onValueChange = { txt ->
                                        val digits = txt.filter { it.isDigit() }.take(4)
                                        totalInputText = digits
                                        val parsed = digits.toIntOrNull()
                                        if (mediaType == "manga") totalChapters = parsed else totalEpisodes = parsed
                                    },
                                    label = { Text(if (mediaType == "manga") "Total chapters (optional)" else "Total episodes (optional)") },
                                    singleLine = true,
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            OutlinedTextField(
                                value = tagsRaw,
                                onValueChange = { tagsRaw = it },
                                label = { Text("Tags (comma separated, e.g. Marvel, Sci-Fi)") },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (existingItem == null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            saveAndAddAnother = !saveAndAddAnother
                                        }
                                ) {
                                    Checkbox(
                                        checked = saveAndAddAnother,
                                        onCheckedChange = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            saveAndAddAnother = it
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = FrostCyan, checkmarkColor = VoidBlack)
                                    )
                                    Text(stringResource(R.string.action_save_and_add_another), color = TextSecondary, fontSize = 13.sp)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }

                // Bottom Save CTA
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    val saveInteraction = remember { MutableInteractionSource() }
                    val savePressed by saveInteraction.collectIsPressedAsState()
                    val saveBg by animateColorAsState(
                        targetValue = if (savedLock || isActiveTabSaved) CompletedMint else FrostCyan,
                        animationSpec = tier.motionSpec(),
                        label = "plus_save_bg"
                    )
                    Button(
                        onClick = {
                            if (title.isBlank() || savedLock) return@Button
                            if (isActiveTabSaved) {
                                val tabLabel = mediaType.replaceFirstChar { it.uppercase() }
                                onShowToast("Already saved in your Vault as $tabLabel")
                                return@Button
                            }
                            val safeEp = when {
                                isUnreleased -> 0
                                mediaType in setOf("anime", "series") && effectiveAiredCap != null && episode > effectiveAiredCap -> {
                                    onShowToast(TrackingEngine.toastOverCapFor(mediaType, effectiveAiredCap, isOngoing))
                                    effectiveAiredCap
                                }
                                else -> episode
                            }
                            val safeCh = when {
                                isUnreleased -> 0
                                mediaType == "manga" && effectiveAiredCap != null && chapter > effectiveAiredCap -> {
                                    onShowToast(TrackingEngine.toastOverCapFor("manga", effectiveAiredCap, isOngoing))
                                    effectiveAiredCap
                                }
                                else -> chapter
                            }
                            val safeSaveStatus = if (isUnreleased) "watchlist" else status
                            val safeSaveWatchedMin = if (isUnreleased) 0 else watchedMinutes
                            val safeSaveWatchCount = if (isUnreleased) 0 else watchCount
                            val proposedPrimary = if (mediaType == "manga") safeCh else safeEp
                            val currentPrimary = if (mediaType == "manga") (existingItem?.chapter ?: 0) else (existingItem?.episode ?: 0)
                            val executeSave: () -> Unit = {
                                if (existingItem == null) {
                                    savedKeysInSession = savedKeysInSession + activeSessionKey
                                } else {
                                    savedLock = true
                                }
                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                onSave(
                                    existingItem?.id,
                                    source,
                                    providerId,
                                    mediaType,
                                    title,
                                    safeSaveStatus,
                                    isOngoing,
                                    season,
                                    safeEp,
                                    effectiveSeasonEpisodes,
                                    safeCh,
                                    volume,
                                    totalChapters,
                                    safeSaveWatchCount,
                                    runtimeOverride,
                                    providerRuntime,
                                    posterUrl,
                                    backdropUrl,
                                    accentHex,
                                    publicRating,
                                    synopsis,
                                    studio,
                                    releaseDate,
                                    tagsRaw,
                                    providerFormat,
                                    originCountry,
                                    genres,
                                    safeSaveWatchedMin,
                                    saveAndAddAnother,
                                    if (isUnreleased) null else airedCount,
                                    effectiveAiringStatus,
                                    statusExplicitOverride
                                )
                                if (saveAndAddAnother) {
                                    title = ""
                                    anchorTitle = ""
                                    anchorAltTitles = emptyList()
                                    anchorFranchiseKey = null
                                    tabCandidates = emptyMap()
                                    providerId = ""
                                    source = "custom"
                                    providerFormat = null
                                    originCountry = ""
                                    genres = emptyList()
                                    airedCount = null
                                    airingStatus = "unknown"
                                    episode = 0
                                    chapter = 0
                                    watchedMinutes = 0
                                    allowMovieRuntimeEdit = false
                                    runtimeOverride = null
                                    providerRuntime = null
                                    posterUrl = null
                                    backdropUrl = null
                                    totalInputText = ""
                                    tagsRaw = ""
                                    status = "watchlist"
                                    statusExplicitOverride = false
                                    savedLock = false
                                }
                            }
                            if (!isUnreleased && mediaType != "movie" && TrackingEngine.requiresExtremeJumpConfirm(proposedPrimary, currentPrimary, effectiveAiredCap)) {
                                onRequestExtremeJumpConfirm(title, mediaType, currentPrimary, proposedPrimary, executeSave)
                            } else {
                                executeSave()
                            }
                        },
                        enabled = title.isNotBlank(),
                        interactionSource = saveInteraction,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = saveBg,
                            contentColor = VoidBlack,
                            disabledContainerColor = GlassFillBright,
                            disabledContentColor = TextTertiary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .tactilePressScale(savePressed, pressedScale = 0.96f)
                            .testTag("plus_save_button")
                    ) {
                        if (savedLock || isActiveTabSaved) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_saved), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        } else {
                            Text(
                                text = if (existingItem != null) "Save Changes" else stringResource(R.string.action_add_to_vault),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepperPill(
    value: Int,
    onDec: () -> Unit,
    onInc: () -> Unit,
    maxValue: Int? = null,
    onBlockedInc: (() -> Unit)? = null
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val atMax = maxValue != null && value >= maxValue
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(OnyxRaised)
            .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
    ) {
        IconButton(onClick = {
            haptics.decrementTick(view, tier.hapticsEnabled, tier.activeTier)
            onDec()
        }) {
            Icon(Icons.Rounded.Remove, contentDescription = "Decrease", tint = TextPrimary, modifier = Modifier.size(18.dp))
        }
        Text(
            text = value.toString(),
            color = PureWhite,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        IconButton(onClick = {
            if (atMax) {
                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                onBlockedInc?.invoke()
            } else {
                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                onInc()
            }
        }) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = if (atMax) "At released limit" else "Increase",
                tint = if (atMax) TextTertiary else FrostCyan,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private enum class PlusSearchPhase {
    IDLE,
    SEARCHING,
    RESULTS,
    EMPTY
}

@Composable
private fun PlusSearchHairlineBar(
    isEcoMode: Boolean,
    modifier: Modifier = Modifier
) {
    val trackShape = RoundedCornerShape(999.dp)
    if (isEcoMode) {
        Box(
            modifier = modifier
                .height(2.dp)
                .clip(trackShape)
                .background(FrostCyan.copy(alpha = 0.38f))
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "plus_hairline_rail")
    val phase by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "plus_hairline_phase"
    )
    Box(
        modifier = modifier
            .height(2.dp)
            .clip(trackShape)
            .background(Color.White.copy(alpha = 0.06f))
    ) {
        val beamStart = ((phase - 0.24f) * 900f)
        val beamEnd = ((phase + 0.24f) * 900f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.42f to FrostCyan.copy(alpha = 0.28f),
                            0.5f to FrostCyan.copy(alpha = 0.85f),
                            0.58f to FrostCyan.copy(alpha = 0.28f),
                            1.0f to Color.Transparent
                        ),
                        start = Offset(beamStart, 0f),
                        end = Offset(beamEnd, 0f)
                    )
                )
        )
    }
}

@Composable
private fun PlusSearchSkeletonList(
    isEcoMode: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = if (!isEcoMode) rememberInfiniteTransition(label = "plus_skeleton_shimmer") else null
    val shimmerX = if (transition != null) {
        transition.animateFloat(
            initialValue = -260f,
            targetValue = 980f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1350, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "plus_skeleton_x"
        ).value
    } else 0f
    val dotAlpha = if (transition != null) {
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 720, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "plus_search_dot"
        ).value
    } else 0.7f

    val shimmerBrush = if (isEcoMode) {
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.06f))
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.04f),
                Color.White.copy(alpha = 0.11f),
                Color.White.copy(alpha = 0.04f)
            ),
            start = Offset(shimmerX, 0f),
            end = Offset(shimmerX + 260f, 64f)
        )
    }

    val titleWidths = listOf(0.58f, 0.44f, 0.52f)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(FrostCyan.copy(alpha = dotAlpha))
            )
            Text(
                text = "Searching",
                color = TextTertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        titleWidths.forEach { widthFrac ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = OnyxRaised,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(widthFrac)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(shimmerBrush)
                    )
                    Box(
                        modifier = Modifier
                            .width(46.dp)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(shimmerBrush)
                    )
                }
            }
        }
    }
}
