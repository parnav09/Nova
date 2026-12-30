package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.data.local.VaultWorkView
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.SeasonTrackingBounds
import com.example.domain.TrackingEngine
import com.example.ui.components.SmartDraftMediaKind
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.components.releaseChipTone
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnHoldAmber
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextMeta
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold

@Composable
internal fun SingleAddDraftRecoveryCard(
    onContinue: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ChampagneGoldSoft,
        border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.draft_found_message),
                color = ChampagneGold,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = onContinue,
                shape = RoundedCornerShape(999.dp),
                color = ChampagneGold,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.action_continue_draft),
                        color = VoidBlack,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Surface(
                onClick = onDiscard,
                shape = RoundedCornerShape(999.dp),
                color = OnyxRaised,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(R.string.action_start_fresh),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
internal fun SingleAddMediaKindStrip(
    selectedKind: SmartDraftMediaKind,
    onSelectKind: (SmartDraftMediaKind) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SmartDraftMediaKind.entries.forEach { kind ->
            val selected = kind == selectedKind
            Surface(
                onClick = {
                    if (!selected) {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onSelectKind(kind)
                    }
                },
                shape = RoundedCornerShape(999.dp),
                color = if (selected) ChampagneGoldSoft else OnyxRaised,
                border = BorderStroke(
                    1.dp,
                    if (selected) ChampagneGold.copy(alpha = 0.65f) else GlassBorder
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("plus_type_${kind.name.lowercase()}")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = kind.label,
                        color = if (selected) ChampagneGold else TextSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun SingleAddSearchResultRow(
    result: UnifiedMediaSummary,
    inVault: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resolvedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
        source = result.source,
        rawType = result.mediaType,
        rawFormat = result.providerFormat,
        durationMin = result.runtimeMin,
        fallbackMediaType = result.mediaType
    )
    val typeBadge = ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
        mediaType = resolvedType,
        providerFormat = result.providerFormat,
        source = result.source,
        originCountry = result.originCountry,
        genres = result.genres
    )
    val year = result.releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
    val countLabel = when {
        resolvedType == "movie" && result.runtimeMin != null && result.runtimeMin > 0 -> "${result.runtimeMin}m"
        resolvedType == "manga" && result.totalChapters != null && result.totalChapters > 0 -> "${result.totalChapters} ch"
        resolvedType != "movie" && result.totalEpisodes != null && result.totalEpisodes > 0 -> "${result.totalEpisodes} ep"
        else -> null
    }
    val metaLine = listOfNotNull(typeBadge, year, countLabel).joinToString(" · ")
    val isUpcoming = TrackingEngine.isUnreleased(
        airingStatus = result.airingStatus,
        isOngoing = if (resolvedType == "movie") false else result.isOngoing,
        airedCount = null,
        total = if (resolvedType == "manga") result.totalChapters else result.totalEpisodes,
        releaseDate = result.releaseDate
    )
    val (chipLabel, chipTone) = releaseChipTone(
        airingStatus = result.airingStatus,
        isOngoing = if (resolvedType == "movie") false else result.isOngoing,
        isUnreleased = isUpcoming
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = OnyxRaised,
        border = BorderStroke(
            1.dp,
            if (inVault) CompletedMint.copy(alpha = 0.28f) else GlassBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("plus_search_result_${result.providerId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(modifier = Modifier.width(38.dp)) {
                NovaPosterImage(
                    title = result.title,
                    posterUrlOrPath = result.posterUrl,
                    accentHexA = result.accentHex,
                    accentHexB = null,
                    shape = RoundedCornerShape(8.dp),
                    targetWidthPx = 120,
                    targetHeightPx = 180,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = result.title,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metaLine,
                    color = TextMeta,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (inVault) {
                    SmartDraftStatusChip(label = "In Vault", tone = CompletedMint)
                } else if (chipLabel.isNotBlank()) {
                    SmartDraftStatusChip(label = chipLabel, tone = chipTone)
                }
            }
        }
    }
}

@Composable
internal fun SingleAddPreviewCard(
    title: String,
    posterUrl: String?,
    accentHex: String?,
    mediaKind: SmartDraftMediaKind,
    year: String?,
    metaSummary: String,
    airingStatus: String,
    isOngoing: Boolean,
    isUnreleased: Boolean,
    existingMatch: VaultWorkView?,
    showChangeButton: Boolean,
    onPickPoster: () -> Unit,
    onChangeTitle: () -> Unit,
    onEditExisting: ((String) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val (chipLabel, chipTone) = releaseChipTone(
        airingStatus = airingStatus,
        isOngoing = isOngoing,
        isUnreleased = isUnreleased
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = OnyxRaised,
        border = BorderStroke(
            1.dp,
            if (existingMatch != null) ChampagneGold.copy(alpha = 0.36f) else GlassBorder
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onPickPoster)
                        .testTag("plus_poster_picker")
                ) {
                    NovaPosterImage(
                        title = title.ifBlank { "NOVA" },
                        posterUrlOrPath = posterUrl,
                        accentHexA = accentHex,
                        accentHexB = null,
                        shape = RoundedCornerShape(12.dp),
                        targetWidthPx = 220,
                        targetHeightPx = 330,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        shape = CircleShape,
                        color = Color(0xCC0A0A0E),
                        border = BorderStroke(0.75.dp, GlassBorder),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = "Choose poster from gallery",
                            tint = ChampagneGold,
                            modifier = Modifier.padding(4.5.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = title.ifBlank { "Untitled Entry" },
                        color = PureWhite,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 20.sp
                    )
                    val metaLine = listOfNotNull(
                        mediaKind.label,
                        year?.takeIf { it.isNotBlank() },
                        metaSummary.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    Text(
                        text = metaLine,
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (chipLabel.isNotBlank()) {
                            SmartDraftStatusChip(label = chipLabel, tone = chipTone)
                        }
                        if (showChangeButton) {
                            Surface(
                                onClick = onChangeTitle,
                                shape = RoundedCornerShape(999.dp),
                                color = Onyx,
                                border = BorderStroke(1.dp, GlassBorder),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("plus_change_match_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = "Change title",
                                        tint = ChampagneGold,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Change",
                                        color = TextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (existingMatch != null) {
                val existingSummary = when {
                    existingMatch.mediaType == "movie" && existingMatch.status == "completed" -> "Completed"
                    existingMatch.mediaType == "movie" && existingMatch.watchedMinutes > 0 -> "Watching · ${existingMatch.watchedMinutes}m"
                    existingMatch.mediaType == "manga" && existingMatch.chapter > 0 -> "${existingMatch.status.replaceFirstChar { it.uppercase() }} · Ch ${existingMatch.chapter}"
                    existingMatch.episode > 0 -> "${existingMatch.status.replaceFirstChar { it.uppercase() }} · Ep ${existingMatch.episode}"
                    else -> existingMatch.status.replaceFirstChar { it.uppercase() }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ChampagneGoldSoft,
                    border = BorderStroke(0.8.dp, ChampagneGold.copy(alpha = 0.42f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkAdded,
                            contentDescription = null,
                            tint = ChampagneGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Already in Library",
                                color = ChampagneGold,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = existingSummary,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        if (onEditExisting != null) {
                            Surface(
                                onClick = { onEditExisting(existingMatch.id) },
                                shape = RoundedCornerShape(999.dp),
                                color = ChampagneGold,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("plus_edit_existing_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        tint = VoidBlack,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Edit Existing",
                                        color = VoidBlack,
                                        fontSize = 11.5.sp,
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
internal fun SingleAddSeasonPillRow(
    seasonBounds: SeasonTrackingBounds,
    selectedSeason: Int,
    onSelectSeason: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Season",
                color = TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            seasonBounds.totalContextLabel?.let { label ->
                Text(
                    text = label,
                    color = TextTertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            (1..seasonBounds.seasonCount).forEach { sNum ->
                val selected = sNum == selectedSeason
                val snap = seasonBounds.seasonMap[sNum]
                val count = snap?.episodeCount
                val isSeasonUpcoming = snap?.isUpcoming == true
                Surface(
                    onClick = {
                        if (!selected) {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onSelectSeason(sNum)
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) ChampagneGoldSoft else OnyxRaised,
                    border = BorderStroke(
                        1.dp,
                        when {
                            selected -> ChampagneGold.copy(alpha = 0.65f)
                            isSeasonUpcoming -> WatchlistGold.copy(alpha = 0.35f)
                            else -> GlassBorder
                        }
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("plus_season_pill_$sNum")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isSeasonUpcoming) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Upcoming season",
                                tint = WatchlistGold,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Text(
                            text = "S$sNum",
                            color = when {
                                selected -> ChampagneGold
                                isSeasonUpcoming -> WatchlistGold
                                else -> TextPrimary
                            },
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (count != null && count > 0) {
                            Text(
                                text = "$count ep",
                                color = if (selected) ChampagneGold.copy(alpha = 0.85f) else TextTertiary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SingleAddSecondaryStatusRow(
    selectedStatus: String,
    isUnreleased: Boolean,
    onSelectStatus: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Pause / Drop",
            color = TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        listOf(
            Triple("onhold", "On Hold", OnHoldAmber),
            Triple("dropped", "Dropped", DroppedSoftRed)
        ).forEach { (key, label, accent) ->
            val selected = selectedStatus.equals(key, ignoreCase = true)
            Surface(
                onClick = {
                    if (isUnreleased) {
                        haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                    } else {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    }
                    onSelectStatus(key)
                },
                shape = RoundedCornerShape(999.dp),
                color = if (selected) accent.copy(alpha = 0.16f) else OnyxRaised,
                border = BorderStroke(
                    1.dp,
                    if (selected) accent.copy(alpha = 0.6f) else GlassBorder
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("plus_secondary_status_$key")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isUnreleased) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Locked",
                            tint = TextTertiary,
                            modifier = Modifier.size(12.dp)
                        )
                    } else if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = label,
                        color = when {
                            isUnreleased -> TextTertiary
                            selected -> accent
                            else -> TextSecondary
                        },
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
internal fun SingleAddFranchiseDefaultsRow(
    mediaKind: SmartDraftMediaKind,
    modifier: Modifier = Modifier
) {
    val summary = when {
        mediaKind.isReading -> "Main Story ON · One-Shots, Side Stories, Spin-offs OFF"
        mediaKind == SmartDraftMediaKind.MOVIE -> "Feature films ON · Shorts & Specials OFF"
        else -> "Series & Movies ON · Fillers, OVA, ONA, Specials OFF"
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Onyx,
        border = BorderStroke(1.dp, GlassBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(15.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Timeline defaults",
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = summary,
                    color = TextTertiary,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun SingleAddSearchHairlineBar(
    isEcoMode: Boolean,
    modifier: Modifier = Modifier
) {
    val trackShape = RoundedCornerShape(999.dp)
    if (isEcoMode) {
        Box(
            modifier = modifier
                .height(2.dp)
                .clip(trackShape)
                .background(ChampagneGold.copy(alpha = 0.35f))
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
                            0.42f to ChampagneGold.copy(alpha = 0.24f),
                            0.5f to ChampagneGold.copy(alpha = 0.78f),
                            0.58f to ChampagneGold.copy(alpha = 0.24f),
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
internal fun SingleAddSearchSkeletonList(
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
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 720, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "plus_search_dot"
        ).value
    } else 0.7f

    val shimmerBrush = if (isEcoMode) {
        Brush.linearGradient(listOf(GlassFillBright, GlassFillBright))
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.04f),
                ChampagneGold.copy(alpha = 0.12f),
                Color.White.copy(alpha = 0.04f)
            ),
            start = Offset(shimmerX, 0f),
            end = Offset(shimmerX + 260f, 64f)
        )
    }

    val titleWidths = listOf(0.62f, 0.48f, 0.56f)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(ChampagneGold.copy(alpha = dotAlpha))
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
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(54.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(shimmerBrush)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                .fillMaxWidth(0.36f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(shimmerBrush)
                        )
                    }
                }
            }
        }
    }
}
