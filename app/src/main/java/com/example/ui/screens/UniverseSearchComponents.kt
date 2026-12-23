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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.UniversalSearchEngine
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFill
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnHoldAmber
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextMeta
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import java.util.Locale

/**
 * Sleek obsidian-champagne hairline shimmer displayed underneath the search pill while refreshing
 * in the background so existing results never flash blank.
 */
@Composable
fun SearchHairlineShimmer(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val infinite = rememberInfiniteTransition(label = "search_hairline")
    val shift by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "search_hairline_shift"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(GlassFill)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        (shift - 0.18f).coerceIn(0f, 1f) to Color.Transparent,
                        shift.coerceIn(0f, 1f) to ChampagneGold,
                        (shift + 0.12f).coerceIn(0f, 1f) to FrostCyan,
                        (shift + 0.28f).coerceIn(0f, 1f) to Color.Transparent,
                        1f to Color.Transparent
                    )
                )
        )
    }
}

/**
 * Zero-State panel shown when the user taps the search bar before typing.
 * Displays Recent Searches (remove/clear), Quick Discovery Tags, Genre/Year quick chips,
 * and Trending Searches drawn from already-loaded Discover rails (zero extra API cost).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchZeroStatePanel(
    recentSearches: List<String>,
    trendingTitles: List<UnifiedMediaSummary>,
    selectedGenre: String?,
    selectedYear: String?,
    activeDiscoveryTag: String?,
    onSelectQuery: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    onSelectGenre: (String?) -> Unit,
    onSelectYear: (String?) -> Unit,
    onSelectDiscoveryTag: (String?) -> Unit,
    onOpenSummary: (UnifiedMediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Recent Searches (compact, refined obsidian chips with history icon & small x)
        if (recentSearches.isNotEmpty()) {
            item(key = "recent_header") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = null,
                                tint = ChampagneGold.copy(alpha = 0.85f),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "RECENT",
                                color = TextTertiary,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                letterSpacing = 1.6.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onClearRecents()
                                }
                                .padding(horizontal = 8.dp)
                                .testTag("search_clear_recents"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Clear",
                                color = ChampagneGold.copy(alpha = 0.88f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy((-8).dp)
                    ) {
                        recentSearches.forEach { term ->
                            CompactRecentSearchChip(
                                term = term,
                                onSelect = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onSelectQuery(term)
                                },
                                onRemove = {
                                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                    onRemoveRecent(term)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 2. Quick Discover (distinct luxury icon tiles, not generic oval pills)
        item(key = "discovery_tags") {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = ChampagneGold.copy(alpha = 0.88f),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "QUICK DISCOVER",
                        color = TextTertiary,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 1.6.sp
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UniversalSearchEngine.DISCOVERY_TAGS.forEach { (key, label) ->
                        val active = activeDiscoveryTag == key
                        val icon = when (key) {
                            "top_rated" -> Icons.Rounded.Star
                            "airing_now" -> Icons.Rounded.Bolt
                            else -> Icons.Rounded.Schedule
                        }
                        val accent = when (key) {
                            "top_rated" -> ChampagneGold
                            "airing_now" -> FrostCyan
                            else -> WatchlistGold
                        }
                        Surface(
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onSelectDiscoveryTag(key)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) accent.copy(alpha = 0.14f) else Color(0xFF101118),
                            border = BorderStroke(
                                width = if (active) 1.dp else 0.75.dp,
                                color = if (active) accent.copy(alpha = 0.52f) else Color(0x18FFFFFF)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("discovery_tag_$key")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (active) accent else accent.copy(alpha = 0.72f),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = label,
                                    color = if (active) PureWhite else TextSecondary,
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Genre & Year Quick Filters (full-width edge-to-edge scrolling with fade edge — fixes clipping!)
        item(key = "genre_year_chips") {
            SearchFacetChipBar(
                selectedGenre = selectedGenre,
                selectedYear = selectedYear,
                activeDiscoveryTag = activeDiscoveryTag,
                onSelectGenre = onSelectGenre,
                onSelectYear = onSelectYear,
                onSelectDiscoveryTag = onSelectDiscoveryTag,
                onClearFilters = {
                    onSelectGenre(null)
                    onSelectYear(null)
                    onSelectDiscoveryTag(null)
                },
                showSectionLabels = true,
                horizontalPadding = 16.dp
            )
        }

        // 4. Trending Searches (instant from loaded Discover rails)
        if (trendingTitles.isNotEmpty()) {
            item(key = "trending_searches_header") {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.TrendingUp,
                        contentDescription = null,
                        tint = FrostCyan.copy(alpha = 0.85f),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "TRENDING NOW",
                        color = TextTertiary,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 1.6.sp
                    )
                }
            }
            items(trendingTitles.take(6), key = { "trend_s_${it.source}_${it.providerId}" }) { item ->
                val resolved = UniversalSearchEngine.resolveMediaType(item)
                val year = UniversalSearchEngine.extractYear(item.releaseDate)
                SpatialGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clickable {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onOpenSummary(item)
                        },
                    shape = RoundedCornerShape(13.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        NovaPosterImage(
                            title = item.title,
                            posterUrlOrPath = item.posterUrl,
                            accentHexA = item.accentHex,
                            accentHexB = null,
                            shape = RoundedCornerShape(7.dp),
                            targetWidthPx = 140,
                            targetHeightPx = 210,
                            modifier = Modifier
                                .width(32.dp)
                                .aspectRatio(2f / 3f)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.title,
                                color = TextPrimary,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(
                                        if (UniversalSearchEngine.isKDrama(item)) "K-Drama"
                                        else ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
                                            mediaType = resolved,
                                            providerFormat = item.providerFormat,
                                            source = item.source,
                                            originCountry = item.originCountry,
                                            genres = item.genres
                                        )
                                    )
                                    if (year != null) append(" · $year")
                                    if (item.publicRating != null && item.publicRating > 0f) {
                                        append(" · ★ ${String.format(Locale.US, "%.1f", item.publicRating)}")
                                    }
                                },
                                color = TextMeta,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact dark-luxury recent search chip: visually 30dp tall with rounded-9dp hairline border,
 * neat history icon, and small × button while preserving accessible 48dp touch targets.
 */
@Composable
private fun CompactRecentSearchChip(
    term: String,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .drawBehind {
                val pillH = 30.dp.toPx().coerceAtMost(size.height)
                val pillTop = (size.height - pillH) / 2f
                val corner = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                val stroke = 0.75.dp.toPx()
                drawRoundRect(
                    color = Color(0xFF12131A),
                    topLeft = Offset(0f, pillTop),
                    size = Size(size.width, pillH),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = Color(0x1CFFFFFF),
                    topLeft = Offset(stroke / 2f, pillTop + stroke / 2f),
                    size = Size((size.width - stroke).coerceAtLeast(0f), (pillH - stroke).coerceAtLeast(0f)),
                    cornerRadius = corner,
                    style = Stroke(width = stroke)
                )
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(topStart = 9.dp, bottomStart = 9.dp))
                .clickable(onClick = onSelect)
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = term,
                color = TextPrimary.copy(alpha = 0.92f),
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp)
            )
        }
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 48.dp)
                .widthIn(min = 32.dp)
                .clip(RoundedCornerShape(topEnd = 9.dp, bottomEnd = 9.dp))
                .clickable(onClick = onRemove)
                .padding(end = 6.dp)
                .testTag("remove_recent_$term")
                .semantics { contentDescription = "Remove $term from recent searches" },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = TextTertiary.copy(alpha = 0.85f),
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

/**
 * Compact obsidian facet chip with crisp 30dp visual height centered inside a 48dp touch target.
 */
@Composable
private fun CompactFacetChip(
    label: String,
    active: Boolean,
    accent: Color,
    cornerRadiusDp: androidx.compose.ui.unit.Dp,
    testTagValue: String,
    onClick: () -> Unit,
    leadingDot: Boolean = false
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .drawBehind {
                val pillH = 30.dp.toPx().coerceAtMost(size.height)
                val pillTop = (size.height - pillH) / 2f
                val corner = CornerRadius(cornerRadiusDp.toPx(), cornerRadiusDp.toPx())
                val stroke = (if (active) 1.dp else 0.75.dp).toPx()
                drawRoundRect(
                    color = if (active) accent.copy(alpha = 0.14f) else Color(0xFF0F1016),
                    topLeft = Offset(0f, pillTop),
                    size = Size(size.width, pillH),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = if (active) accent.copy(alpha = 0.48f) else Color(0x16FFFFFF),
                    topLeft = Offset(stroke / 2f, pillTop + stroke / 2f),
                    size = Size((size.width - stroke).coerceAtLeast(0f), (pillH - stroke).coerceAtLeast(0f)),
                    cornerRadius = corner,
                    style = Stroke(width = stroke)
                )
            }
            .clip(RoundedCornerShape(cornerRadiusDp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTagValue),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingDot && active) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }
            Text(
                text = label,
                color = if (active) PureWhite else TextSecondary,
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Compact, horizontally scrollable Genre & Year chip bar with edge-to-edge scrolling,
 * generous end padding, and a subtle VoidBlack right-edge fade overlay (prevents edge clipping).
 */
@Composable
fun SearchFacetChipBar(
    selectedGenre: String?,
    selectedYear: String?,
    activeDiscoveryTag: String?,
    onSelectGenre: (String?) -> Unit,
    onSelectYear: (String?) -> Unit,
    onSelectDiscoveryTag: (String?) -> Unit,
    onClearFilters: () -> Unit,
    showSectionLabels: Boolean = false,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val hasActive = selectedGenre != null || selectedYear != null || activeDiscoveryTag != null
    val fadeBrush = remember {
        Brush.horizontalGradient(listOf(Color.Transparent, VoidBlack.copy(alpha = 0.86f), VoidBlack))
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (showSectionLabels) {
            Text(
                text = "GENRE",
                color = TextTertiary,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding + 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!showSectionLabels && hasActive) {
                    item(key = "facet_clear_all") {
                        CompactFacetChip(
                            label = "Reset",
                            active = true,
                            accent = ChampagneGold,
                            cornerRadiusDp = 9.dp,
                            testTagValue = "search_clear_filters",
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onClearFilters()
                            }
                        )
                    }
                }
                items(UniversalSearchEngine.GENRE_CHIPS, key = { "genre_$it" }) { genre ->
                    val active = selectedGenre.equals(genre, ignoreCase = true)
                    CompactFacetChip(
                        label = genre,
                        active = active,
                        accent = ChampagneGold,
                        cornerRadiusDp = 9.dp,
                        testTagValue = "genre_chip_${genre.lowercase(Locale.ROOT)}",
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onSelectGenre(genre)
                        }
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(26.dp)
                    .height(48.dp)
                    .background(fadeBrush)
            )
        }
        if (showSectionLabels) {
            Text(
                text = "YEAR",
                color = TextTertiary,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                modifier = Modifier.padding(start = horizontalPadding, end = horizontalPadding, top = 4.dp)
            )
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding + 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(UniversalSearchEngine.YEAR_CHIPS, key = { "year_${it.first}" }) { (key, label) ->
                    val active = selectedYear == key
                    CompactFacetChip(
                        label = label,
                        active = active,
                        accent = FrostCyan,
                        cornerRadiusDp = 7.dp,
                        testTagValue = "year_chip_$key",
                        leadingDot = true,
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onSelectYear(key)
                        }
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(26.dp)
                    .height(48.dp)
                    .background(fadeBrush)
            )
        }
    }
}

/**
 * Rich frosted-glass search result row with 2:3 poster thumbnail, champagne-gold inline match
 * highlights, strictly collision-free FlowRow metadata, and an isolated 48dp+ Vault action hitbox.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchRichPosterRow(
    item: UnifiedMediaSummary,
    query: String,
    matchedAltTitle: String?,
    inVault: MediaItemEntity?,
    onOpen: () -> Unit,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val resolvedType = remember(item.source, item.mediaType, item.providerFormat, item.runtimeMin) {
        UniversalSearchEngine.resolveMediaType(item)
    }
    val isKDrama = remember(resolvedType, item.originCountry, item.genres) { UniversalSearchEngine.isKDrama(item) }
    val year = remember(item.releaseDate) { UniversalSearchEngine.extractYear(item.releaseDate) }
    val highlightedTitle = remember(item.title, query) {
        buildHighlightedTitle(item.title, query)
    }
    val badgeText = remember(resolvedType, item.providerFormat, item.runtimeMin, isKDrama, item.source, item.originCountry, item.genres) {
        val baseBadge = ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
            mediaType = resolvedType,
            providerFormat = item.providerFormat,
            source = item.source,
            originCountry = item.originCountry,
            genres = item.genres
        )
        when {
            isKDrama -> "K-Drama"
            resolvedType == "movie" && item.runtimeMin != null && item.runtimeMin > 0 ->
                "$baseBadge · ${item.runtimeMin}m"
            else -> baseBadge
        }
    }

    SpatialGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("universe_search_result_${item.providerId}"),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.ui.design.NovaCompactPosterThumb(
                title = item.title,
                posterUrlOrPath = item.posterUrl,
                accentHex = item.accentHex,
                shape = RoundedCornerShape(10.dp),
                targetWidthPx = 180,
                targetHeightPx = 270,
                modifier = Modifier
                    .width(52.dp)
                    .aspectRatio(2f / 3f)
            )

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = highlightedTitle,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Media Type pill
                    val badgeTint = if (isKDrama) ChampagneGold else FrostCyan
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeTint.copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, badgeTint.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = badgeText,
                            color = badgeTint,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }

                    if (year != null) {
                        Text(
                            text = year.toString(),
                            color = TextMeta,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }

                    if (item.publicRating != null && item.publicRating > 0f) {
                        Text(
                            text = "★ ${String.format(Locale.US, "%.1f", item.publicRating)}",
                            color = WatchlistGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    if ((item.seasonCount ?: 1) > 1 || item.seasonNumber != null) {
                        val sLabel = if ((item.seasonCount ?: 1) > 1) "${item.seasonCount} Seasons" else "S${item.seasonNumber}"
                        Text(
                            text = sLabel,
                            color = TextMeta,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }

                    if (inVault != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CompletedMint.copy(alpha = 0.14f),
                            border = BorderStroke(0.5.dp, CompletedMint.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "In Vault ✓",
                                color = CompletedMint,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (!matchedAltTitle.isNullOrBlank()) {
                    Text(
                        text = "Also: $matchedAltTitle",
                        color = TextTertiary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            // Isolated 48dp+ Quick Add / Vault Action button
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable {
                        if (inVault == null && resolvedType == "movie") {
                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                        } else {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        }
                        onQuickAdd()
                    }
                    .semantics {
                        contentDescription = if (inVault != null) "Open ${item.title} in Vault" else "Quick add ${item.title}"
                    }
                    .testTag("search_quick_add_${item.providerId}"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (inVault != null) CompletedMint.copy(alpha = 0.16f) else FrostCyan.copy(alpha = 0.16f))
                        .border(
                            1.dp,
                            if (inVault != null) CompletedMint.copy(alpha = 0.55f) else FrostCyan.copy(alpha = 0.55f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (inVault != null) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = null,
                        tint = if (inVault != null) CompletedMint else FrostCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun buildHighlightedTitle(title: String, query: String): AnnotatedString {
    val ranges = UniversalSearchEngine.findMatchRanges(title, query)
    return buildAnnotatedString {
        append(title)
        addStyle(SpanStyle(color = TextPrimary), start = 0, end = title.length)
        ranges.forEach { range ->
            val start = range.first.coerceIn(0, title.length)
            val end = (range.last + 1).coerceIn(start, title.length)
            if (end > start) {
                addStyle(
                    SpanStyle(color = ChampagneGold, fontWeight = FontWeight.Bold),
                    start = start,
                    end = end
                )
            }
        }
    }
}

/**
 * Non-blocking status pill for partial provider outages, rate-limit cooldowns, or offline cache.
 */
@Composable
fun SearchStatusStrip(
    warnings: List<String>,
    isCached: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val message = warnings.firstOrNull() ?: if (isCached) "Showing cached results" else return
    val isWarning = warnings.isNotEmpty()
    val accent = if (isWarning) OnHoldAmber else ChampagneGold
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isWarning) Icons.Rounded.WifiOff else Icons.Rounded.History,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = message,
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = onRetry,
                shape = RoundedCornerShape(999.dp),
                color = Color.Transparent,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("search_status_retry")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 10.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Retry search", tint = accent, modifier = Modifier.size(14.dp))
                    Text("Retry", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Smart Empty & Error state with strict filter-reset rescue banner, "Did you mean...?" pills,
 * one-tap retry on provider failure, and Create Custom Entry CTA.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchSmartEmptyState(
    query: String,
    selectedCategory: String,
    hasActiveFacets: Boolean,
    hiddenCategoryCounts: Map<String, Int>,
    didYouMeanSuggestions: List<String>,
    errorMessage: String?,
    onSwitchCategory: (String) -> Unit,
    onClearFacets: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onRetry: () -> Unit,
    onCreateCustom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val bestHidden = hiddenCategoryCounts.maxByOrNull { it.value }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = when {
                errorMessage != null -> "Signal interrupted"
                bestHidden != null -> "No ${UniversalSearchEngine.categoryDisplayLabel(selectedCategory)} matches"
                else -> "Nothing matched \"$query\""
            },
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 19.sp,
            color = PureWhite,
            textAlign = TextAlign.Center
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage,
                color = TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Surface(
                onClick = {
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    onRetry()
                },
                shape = RoundedCornerShape(999.dp),
                color = FrostCyan,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("search_error_retry")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 20.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = VoidBlack, modifier = Modifier.size(16.dp))
                    Text("Retry", color = VoidBlack, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        } else if (bestHidden != null) {
            val hiddenLabel = UniversalSearchEngine.categoryDisplayLabel(bestHidden.key)
            Text(
                text = "Found ${bestHidden.value} match${if (bestHidden.value == 1) "" else "es"} in $hiddenLabel.",
                color = ChampagneGold,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onSwitchCategory(bestHidden.key)
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = ChampagneGoldSoft,
                    border = BorderStroke(1.dp, ChampagneGold),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("search_rescue_category")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                        Text("Show $hiddenLabel", color = ChampagneGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                Surface(
                    onClick = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onSwitchCategory("all")
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = GlassFillBright,
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                        Text("Search All", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        } else {
            if (hasActiveFacets) {
                Surface(
                    onClick = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onClearFacets()
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = ChampagneGoldSoft,
                    border = BorderStroke(1.dp, ChampagneGold),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("search_empty_reset_filters")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                        Text("Reset genre / year filters", color = ChampagneGold, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }

            if (didYouMeanSuggestions.isNotEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Did you mean…?", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        didYouMeanSuggestions.forEach { suggestion ->
                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onSelectSuggestion(suggestion)
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = OnyxRaised,
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                    Text(
                                        text = suggestion,
                                        color = ChampagneGold,
                                        fontSize = 13.sp,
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

        Surface(
            onClick = {
                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                onCreateCustom()
            },
            shape = RoundedCornerShape(999.dp),
            color = GlassFillBright,
            border = BorderStroke(1.dp, GlassBorder),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(top = 4.dp)
                .testTag("search_create_custom")
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                Text("Create Custom Entry", color = FrostCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
