package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MediaItemEntity
import com.example.domain.HomeStackEngine
import com.example.domain.HomeStackEntry
import com.example.domain.NovaTextUtils
import com.example.domain.TrackingEngine
import com.example.ui.design.ChameleonColor
import com.example.ui.design.CounterHoldButton
import com.example.ui.design.NovaEmblemBadge
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.statusAccentColor
import com.example.ui.design.tactilePressScale
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimDim
import com.example.ui.theme.TabularCounterStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold

/**
 * Stacked Franchise Card rendered identically across all 5 Home status sections
 * (`watching`, `watchlist`, `completed`, `onhold`, `dropped`) whenever 2+ entries
 * in that same status belong to the same franchise / timeline.
 * Matches `VaultBentoCard` outer width, 2:3 poster aspect, and OLED color grading.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StackedVaultBentoCard(
    entry: HomeStackEntry.Stacked,
    onOpenStack: () -> Unit,
    onLongPressCover: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cover = entry.coverItem
    val statusAccent = statusAccentColor(entry.status)
    val emblemAccent = remember(entry.accentHex) {
        ChameleonColor.parseHexOrNull(entry.accentHex) ?: statusAccent
    }
    val metricLine = remember(entry) { HomeStackEngine.formatStackMetric(entry) }
    val statusLabel = statusSectionLabel(entry.status)

    val stackProgressFraction = remember(entry.items) {
        val withTotals = entry.items.mapNotNull { item ->
            val t = item.primaryTotal
            if (t != null && t > 0) item.primaryProgress.coerceAtMost(t) to t else null
        }
        if (withTotals.isEmpty()) null
        else {
            val done = withTotals.sumOf { it.first }
            val total = withTotals.sumOf { it.second }
            if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
        }
    }

    val coverHint = remember(entry.status, cover.title, entry.franchiseName) {
        val cleanPrefix = when (entry.status) {
            "watching" -> "Top"
            "completed" -> "Latest"
            "watchlist" -> "Up next"
            else -> "Recent"
        }
        "$cleanPrefix: ${cover.title}"
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val density = LocalDensity.current
    val lip1OffsetPx = with(density) { 5.dp.toPx() }
    val lip2OffsetPx = with(density) { 10.dp.toPx() }

    Box(
        modifier = modifier
            .padding(top = 8.dp)
            .tactilePressScale(pressed, pressedScale = 0.965f)
            .testTag("stacked_card_${entry.status}_${entry.franchiseKey}")
            .semantics {
                contentDescription = "${entry.franchiseName} stack, ${entry.items.size} items in $statusLabel"
            }
    ) {
        // Layered card edge #2 (deepest luxury gold/accent lip)
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = 0.87f
                    scaleY = 0.98f
                    translationY = -lip2OffsetPx
                    alpha = 0.68f
                }
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(emblemAccent.copy(alpha = 0.22f), Color(0xFF0A0C12))
                    )
                )
                .border(0.75.dp, emblemAccent.copy(alpha = 0.36f), RoundedCornerShape(16.dp))
        )
        // Layered card edge #1 (mid obsidian card lip)
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = 0.935f
                    scaleY = 0.99f
                    translationY = -lip1OffsetPx
                    alpha = 0.88f
                }
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF10131C))
                .border(0.85.dp, Color(0x30FFFFFF), RoundedCornerShape(16.dp))
        )

        // Primary front card matching VaultBentoCard dimensions & glass styling
        SpatialGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onOpenStack,
                    onLongClick = onLongPressCover
                ),
            shape = RoundedCornerShape(16.dp),
            auroraAccent = emblemAccent
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                ) {
                    NovaPosterImage(
                        title = cover.title,
                        posterUrlOrPath = cover.posterUrl,
                        accentHexA = cover.accentA ?: entry.accentHex,
                        accentHexB = cover.accentB,
                        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                        targetWidthPx = 520,
                        targetHeightPx = 780,
                        fallbackPosterUrl = entry.items.firstOrNull { !it.posterUrl.isNullOrBlank() && it.id != cover.id }?.posterUrl,
                        franchiseEmblem = entry.emblem,
                        franchiseMonogram = entry.monogram,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Top bar: vector emblem + optional pin | count badge + optional new pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NovaEmblemBadge(
                                emblem = entry.emblem,
                                monogram = entry.monogram,
                                accentColor = emblemAccent,
                                size = 24.dp,
                                circular = true
                            )
                            if (entry.isPinned) {
                                Surface(shape = CircleShape, color = Color(0xBB0A0A10)) {
                                    Icon(
                                        Icons.Rounded.PushPin,
                                        contentDescription = "Pinned",
                                        tint = WatchlistGold,
                                        modifier = Modifier.padding(4.dp).size(11.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (entry.newAiredCount > 0) {
                                Surface(shape = RoundedCornerShape(999.dp), color = FrostCyan) {
                                    Text(
                                        "${entry.newAiredCount} new",
                                        color = VoidBlack,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xD80A0C14),
                                border = BorderStroke(1.dp, emblemAccent.copy(alpha = 0.65f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Layers,
                                        contentDescription = null,
                                        tint = emblemAccent,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = "${entry.items.size}",
                                        color = PureWhite,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // Bottom gradient with Franchise title + top cover entry caption
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE05060B))))
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = entry.franchiseName,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                lineHeight = 17.sp,
                                color = PureWhite,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = coverHint,
                                color = PureWhite.copy(alpha = 0.72f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (stackProgressFraction != null) {
                    LinearProgressIndicator(
                        progress = { stackProgressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = statusAccent,
                        trackColor = Color(0x22FFFFFF)
                    )
                }

                // Tight, cohesive card footer matching dark gold/obsidian palette
                Column(
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = metricLine,
                            style = TabularCounterStyle.copy(fontSize = 14.sp),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(statusAccent)
                            )
                            Text(
                                text = "${entry.items.size} titles",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    Text(
                        text = "$statusLabel collection",
                        color = TextTertiary,
                        fontSize = 10.sp,
                        letterSpacing = 0.2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Sleek glassmorphic pill Open Stack action bar (48dp touch target, crisp 34dp visual pill)
                    val actionInteraction = remember { MutableInteractionSource() }
                    val actionPressed by actionInteraction.collectIsPressedAsState()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tactilePressScale(actionPressed, pressedScale = 0.96f)
                            .clickable(
                                interactionSource = actionInteraction,
                                indication = null,
                                onClick = onOpenStack
                            )
                            .testTag("open_stack_${entry.status}_${entry.franchiseKey}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            statusAccent.copy(alpha = 0.16f),
                                            Color(0x1EFFFFFF),
                                            statusAccent.copy(alpha = 0.10f)
                                        )
                                    )
                                )
                                .border(
                                    width = 0.85.dp,
                                    brush = Brush.horizontalGradient(
                                        listOf(
                                            statusAccent.copy(alpha = 0.48f),
                                            Color(0x33FFFFFF),
                                            statusAccent.copy(alpha = 0.28f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Layers,
                                        contentDescription = null,
                                        tint = statusAccent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Open Stack",
                                        color = PureWhite.copy(alpha = 0.94f),
                                        fontFamily = OutfitFontFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.2.sp,
                                        maxLines = 1
                                    )
                                }
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = statusAccent.copy(alpha = 0.90f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sleek Bento-style modal drawer listing ONLY the items belonging to the selected
 * franchise inside ONE specific status section, with live quick-tracking controls.
 */
@Composable
fun FranchiseStackDrawer(
    visible: Boolean,
    franchiseName: String,
    emblem: com.example.domain.EmblemKind,
    accentHex: String,
    monogram: String,
    status: String,
    items: List<MediaItemEntity>,
    onDismiss: () -> Unit,
    onOpenDetails: (String) -> Unit,
    onLongPressItem: (MediaItemEntity) -> Unit,
    onIncrement: (MediaItemEntity) -> Unit,
    onDecrement: (MediaItemEntity) -> Unit,
    onOpenMiniPad: (MediaItemEntity) -> Unit,
    onResolveMissingArtwork: (MediaItemEntity) -> Unit = {}
) {
    val tier = LocalNovaTier.current
    val statusAccent = statusAccentColor(status)
    val emblemAccent = remember(accentHex) {
        ChameleonColor.parseHexOrNull(accentHex) ?: statusAccent
    }
    val totalEpisodes = remember(items) { items.sumOf { HomeStackEngine.episodesWatched(it) } }
    val totalMinutes = remember(items) { items.sumOf { HomeStackEngine.minutesWatched(it) } }
    val allMovies = remember(items) { items.isNotEmpty() && items.all { it.isMovie } }
    val allManga = remember(items) { items.isNotEmpty() && items.all { it.mediaType.equals("manga", ignoreCase = true) } }
    val countStatLabel = when {
        allMovies -> "FILMS"
        allManga -> "CHAPTERS"
        else -> "EPISODES"
    }

    if (visible) {
        BackHandler(onBack = onDismiss)
    }

    val parentArtworkUrl = remember(items) {
        items.firstOrNull { !it.posterUrl.isNullOrBlank() }?.posterUrl
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(140))
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(ScrimDim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .testTag("stack_drawer_scrim"),
            contentAlignment = Alignment.BottomCenter
        ) {
            val maxSheetHeight = (maxHeight * 0.80f).coerceAtMost(640.dp)
            SpatialGlassSurface(
                modifier = Modifier
                    .animateEnterExit(
                        enter = slideInVertically(
                            animationSpec = tier.sheetSpringSpec(),
                            initialOffsetY = { (it * 0.45f).toInt() }
                        ) + fadeIn(tween(160)),
                        exit = slideOutVertically(
                            animationSpec = tween(160),
                            targetOffsetY = { (it * 0.35f).toInt() }
                        ) + fadeOut(tween(120))
                    )
                    .fillMaxWidth()
                    .heightIn(max = maxSheetHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("stack_drawer"),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                isSheetLayer = true,
                auroraAccent = emblemAccent
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    // Subtle drag-sheet handle bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(38.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(GlassBorder)
                        )
                    }

                    // Header row: emblem + franchise name + status badge + close
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NovaEmblemBadge(
                            emblem = emblem,
                            monogram = monogram,
                            accentColor = emblemAccent,
                            size = 42.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = franchiseName,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = PureWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = statusAccent.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        text = "${statusSectionLabel(status)} · ${items.size} ${if (items.size == 1) "item" else "items"}",
                                        color = statusAccent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("stack_drawer_close")
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close stack",
                                tint = TextSecondary
                            )
                        }
                    }

                    // Compact Bento Stats Strip inside the drawer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StackBentoMetricTile(
                            label = countStatLabel,
                            value = totalEpisodes.toString(),
                            accent = statusAccent,
                            modifier = Modifier.weight(1f)
                        )
                        StackBentoMetricTile(
                            label = "WATCH TIME",
                            value = NovaTextUtils.formatMinutes(totalMinutes, true),
                            accent = emblemAccent,
                            modifier = Modifier.weight(1f)
                        )
                        StackBentoMetricTile(
                            label = "IN SECTION",
                            value = items.size.toString(),
                            accent = PureWhite.copy(alpha = 0.85f),
                            modifier = Modifier.weight(0.85f)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Live list of items ONLY from this franchise + status section
                    // Generous bottom padding ensures the very last card sits cleanly above gesture bar
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(items, key = { it.id }) { item ->
                            val siblingFallback = parentArtworkUrl?.takeIf { it != item.posterUrl }
                            StackDrawerItemRow(
                                item = item,
                                fallbackPosterUrl = siblingFallback,
                                franchiseEmblem = emblem,
                                franchiseMonogram = monogram,
                                onPrimaryLoadFailed = { onResolveMissingArtwork(item) },
                                onOpenDetails = { onOpenDetails(item.id) },
                                onLongPress = { onLongPressItem(item) },
                                onIncrement = { onIncrement(item) },
                                onDecrement = { onDecrement(item) },
                                onOpenMiniPad = { onOpenMiniPad(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StackBentoMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color(0x66121520),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
                maxLines = 1
            )
            Text(
                text = value,
                color = PureWhite,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StackDrawerItemRow(
    item: MediaItemEntity,
    fallbackPosterUrl: String?,
    franchiseEmblem: com.example.domain.EmblemKind,
    franchiseMonogram: String,
    onPrimaryLoadFailed: () -> Unit,
    onOpenDetails: () -> Unit,
    onLongPress: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onOpenMiniPad: () -> Unit
) {
    val accent = statusAccentColor(item.status)
    val isUnreleased = TrackingEngine.isUnreleased(
        airingStatus = item.airingStatus,
        isOngoing = item.isOngoing,
        airedCount = item.airedCount,
        total = item.primaryTotal,
        releaseDate = item.releaseDate
    )
    val safeEpisode = if (isUnreleased) 0 else item.episode
    val safeChapter = if (isUnreleased) 0 else item.chapter
    val safeWatchedMin = if (isUnreleased) 0 else item.watchedMinutes
    val safeWatchCount = if (isUnreleased) 0 else item.watchCount
    val safePrimary = if (isUnreleased) 0 else item.primaryProgress
    val counterText = TrackingEngine.formatCardCounter(
        mediaType = item.mediaType,
        season = item.season,
        episode = safeEpisode,
        totalEpisodes = item.totalEpisodes,
        chapter = safeChapter,
        volume = item.volume,
        totalChapters = item.totalChapters,
        watchCount = safeWatchCount,
        status = if (isUnreleased) "watchlist" else item.status,
        watchedMinutes = safeWatchedMin,
        runtimeMin = item.runtimeMin
    )
    val effectiveAiredCount = TrackingEngine.effectiveProgressCap(
        mediaType = item.mediaType,
        airedCount = item.airedCount,
        nextAiringEp = item.nextAiringEp,
        total = item.primaryTotal,
        isOngoing = item.isOngoing,
        airingStatus = item.airingStatus,
        releaseDate = item.releaseDate
    )
    val timeLeftText = if (isUnreleased) {
        "Upcoming · Not released"
    } else {
        TrackingEngine.formatTimeLeftLine(
            mediaType = item.mediaType,
            progress = safePrimary,
            total = item.primaryTotal,
            airedCount = effectiveAiredCount ?: item.airedCount,
            isOngoing = item.isOngoing,
            runtimeMin = item.runtimeMin,
            runtimeSource = item.runtimeSource,
            status = item.status
        )
    }
    val typeLabel = when {
        item.isMovie && item.source.equals("anilist", ignoreCase = true) -> "Anime Movie"
        item.isMovie -> "Movie"
        item.mediaType.equals("manga", ignoreCase = true) -> "Manga"
        item.mediaType.equals("series", ignoreCase = true) -> "Series"
        else -> "Anime"
    }
    val total = item.primaryTotal
    val progressFraction = if (!isUnreleased && total != null && total > 0) {
        (safePrimary.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else null
    val isCompletedOrCap = !isUnreleased && if (item.isMovie) {
        item.status.equals("completed", ignoreCase = true) ||
            (item.runtimeMin > 0 && safeWatchedMin >= item.runtimeMin)
    } else {
        TrackingEngine.isAtCompletionCap(item.status, safePrimary, item.primaryTotal, item.isOngoing)
    }
    val atAiredLimit = isUnreleased || (!item.isMovie &&
        TrackingEngine.isAtProgressCap(
            mediaType = item.mediaType,
            progress = safePrimary,
            airedCount = item.airedCount,
            nextAiringEp = item.nextAiringEp,
            total = item.primaryTotal,
            isOngoing = item.isOngoing,
            airingStatus = item.airingStatus
        ))
    val isFinalStep = if (isUnreleased) false else if (item.isMovie) {
        item.runtimeMin > 0 && !isCompletedOrCap && (safeWatchedMin + 15) >= item.runtimeMin
    } else {
        !item.isOngoing && total != null && total > 0 && !isCompletedOrCap && (safePrimary + 1) >= total
    }
    val canDecrement = !isUnreleased && if (item.isMovie) safeWatchedMin > 0 || item.status.equals("completed", ignoreCase = true) else safePrimary > 0

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stack_drawer_item_${item.id}"),
        shape = RoundedCornerShape(16.dp),
        color = Color(0x8811131C),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NovaPosterImage(
                    title = item.title,
                    posterUrlOrPath = item.posterUrl,
                    accentHexA = item.accentA,
                    accentHexB = item.accentB,
                    shape = RoundedCornerShape(10.dp),
                    targetWidthPx = 180,
                    targetHeightPx = 270,
                    fallbackPosterUrl = fallbackPosterUrl,
                    franchiseEmblem = franchiseEmblem,
                    franchiseMonogram = franchiseMonogram,
                    onPrimaryLoadFailed = onPrimaryLoadFailed,
                    modifier = Modifier
                        .width(54.dp)
                        .aspectRatio(2f / 3f)
                        .combinedClickable(onClick = onOpenDetails, onLongClick = onLongPress)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    // Header region ONLY opens Details / context menu — strictly isolated from +/- buttons!
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(onClick = onOpenDetails, onLongClick = onLongPress)
                            .padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item.title,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            lineHeight = 17.sp,
                            color = PureWhite,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$typeLabel · $timeLeftText",
                            color = TextTertiary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Tappable counter for direct Mini-Pad entry
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x55000000))
                                .border(1.dp, GlassBorder, RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenMiniPad)
                                .padding(horizontal = 10.dp)
                                .testTag("stack_counter_tap_${item.id}"),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = counterText,
                                style = TabularCounterStyle,
                                color = TextPrimary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val decInteraction = remember { MutableInteractionSource() }
                        val decPressed by decInteraction.collectIsPressedAsState()
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .tactilePressScale(decPressed && canDecrement, pressedScale = 0.88f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(
                                    interactionSource = decInteraction,
                                    indication = null,
                                    enabled = canDecrement,
                                    onClick = onDecrement
                                )
                                .semantics { contentDescription = "Decrease ${item.title}" }
                                .testTag("stack_decrement_${item.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(GlassFillBright)
                                    .border(1.dp, GlassBorder, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.Remove,
                                    contentDescription = null,
                                    tint = if (canDecrement) TextSecondary else TextTertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        if (isCompletedOrCap) {
                            Surface(
                                onClick = onOpenDetails,
                                shape = RoundedCornerShape(14.dp),
                                color = CompletedMint.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, CompletedMint.copy(alpha = 0.42f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("stack_completed_details_${item.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(
                                        text = "Details",
                                        color = CompletedMint,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        } else {
                            CounterHoldButton(
                                onIncrement = onIncrement,
                                label = if (item.isMovie) "+15m" else "+1",
                                accent = accent,
                                testTag = "stack_increment_${item.id}",
                                contentDescriptionText = when {
                                    isUnreleased -> "${item.title} hasn't released yet"
                                    atAiredLimit -> "All caught up on ${item.title}"
                                    item.isMovie -> "Add 15 minutes to ${item.title}"
                                    else -> "Add one to ${item.title}"
                                },
                                enabled = !atAiredLimit,
                                isFinalStep = isFinalStep,
                                onBlockedClick = if (atAiredLimit) onIncrement else null
                            )
                        }
                    }
                }
            }

            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = accent,
                    trackColor = Color(0x1EFFFFFF)
                )
            }
        }
    }
}

private fun statusSectionLabel(status: String): String = when (status.lowercase()) {
    "watching" -> "Watching"
    "watchlist" -> "Watchlist"
    "completed" -> "Completed"
    "onhold" -> "On Hold"
    "dropped" -> "Dropped"
    else -> status.replaceFirstChar { it.uppercase() }
}
