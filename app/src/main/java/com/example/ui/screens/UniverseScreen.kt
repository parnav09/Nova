package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import com.example.ui.design.NovaTabEase
import com.example.ui.design.NovaTabEnterMs
import com.example.ui.design.NovaTabExitMs
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import com.example.data.remote.UnifiedSection
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.TrendingLoopBuffer
import com.example.ui.UniverseState
import com.example.ui.design.ChameleonColor
import com.example.ui.design.MediaFilterChipRow
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.NovaWordmark
import com.example.ui.design.PulsingLiveDot
import com.example.ui.design.SkeletonGloss
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.statusAccentColor
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import kotlin.math.absoluteValue

@Composable
fun UniverseScreen(
    state: UniverseState,
    vaultItems: List<MediaItemEntity>,
    onSelectCategory: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenSummary: (UnifiedMediaSummary) -> Unit,
    onQuickAdd: (UnifiedMediaSummary) -> Unit,
    onCreateCustom: () -> Unit,
    onLoadMore: () -> Unit,
    onGoToVault: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val listState = rememberLazyListState()
    val vaultMap = vaultItems.associateBy { "${it.source}:${it.providerId}" }
    val categories = listOf(
        "all" to "All",
        "movies" to "Movies",
        "series" to "Series",
        "kdrama" to "K-Dramas",
        "anime" to "Anime",
        "manga" to "Manga"
    )

    // Scroll Fast, Load on Settle for vertical Explore More grid (~135ms debounce)
    var isVerticalSettled by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling) {
                    isVerticalSettled = false
                } else {
                    delay(135L)
                    isVerticalSettled = true
                }
            }
    }

    // Infinite scroll paging near bottom using derivedStateOf for 60-120fps smoothness
    val shouldLoadMore by remember(state.trending.size, state.isLoading, state.isLoadingMore, state.searchQuery) {
        derivedStateOf {
            val totalItems = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && !state.isLoading && !state.isLoadingMore &&
                state.searchQuery.isBlank() && lastVisible >= totalItems - 3
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .statusBarsPadding()
    ) {
        // Header + Sticky glass search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            NovaWordmark(sizeSp = 19)
            Text(
                text = "UNIVERSE",
                color = TextTertiary,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.6.sp
            )
        }

        // Glass Search Field
        SpatialGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(min = 50.dp),
            shape = RoundedCornerShape(999.dp),
            bright = state.searchQuery.isNotEmpty()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = "Search anime, manga, movies, series…",
                            color = TextTertiary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = TextPrimary,
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(FrostCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("universe_search_input")
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_clear),
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Category filter chips
        MediaFilterChipRow(
            options = categories,
            selectedKey = state.selectedCategory,
            onSelect = onSelectCategory
        )

        Spacer(Modifier.height(10.dp))

        val contentMode = when {
            state.searchQuery.trim().length >= 2 -> "search"
            state.isOffline -> "offline"
            state.isLoading -> "loading"
            else -> "discover"
        }
        val categoryOrder = remember { categories.map { it.first } }
        LaunchedEffect(state.selectedCategory) {
            if (contentMode == "discover" && listState.firstVisibleItemIndex > 0) {
                listState.scrollToItem(0)
            }
        }

        AnimatedContent(
            targetState = contentMode to state.selectedCategory,
            transitionSpec = {
                val (fromMode, fromCat) = initialState
                val (toMode, toCat) = targetState
                if (fromMode == toMode && toMode == "discover") {
                    val dir = if (categoryOrder.indexOf(toCat) >= categoryOrder.indexOf(fromCat)) 1 else -1
                    (fadeIn(tween(NovaTabEnterMs, easing = NovaTabEase)) +
                        slideInHorizontally(tween(NovaTabEnterMs, easing = NovaTabEase)) { full -> (dir * (full / 36)).coerceIn(-34, 34) }) togetherWith
                        (fadeOut(tween(NovaTabExitMs, easing = NovaTabEase)) +
                            slideOutHorizontally(tween(NovaTabExitMs, easing = NovaTabEase)) { full -> (-dir * (full / 48)).coerceIn(-24, 24) })
                } else {
                    (fadeIn(tween(NovaTabEnterMs, easing = NovaTabEase)) +
                        slideInVertically(tween(NovaTabEnterMs, easing = NovaTabEase)) { 18 }) togetherWith
                        fadeOut(tween(NovaTabExitMs, easing = NovaTabEase))
                }
            },
            modifier = Modifier.weight(1f),
            label = "universe_tab_content"
        ) { (mode, _) ->
            when (mode) {
            // Live text-only search results (Blueprint 3.4: zero image lag while typing!)
            "search" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.isSearching) {
                        items(5) {
                            SkeletonGloss(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp),
                                shape = RoundedCornerShape(16.dp)
                            )
                        }
                    } else if (state.searchResults.isEmpty()) {
                        item {
                            EmptyUniverseState(
                                title = stringResource(R.string.search_empty_title),
                                actionText = stringResource(R.string.search_empty_action),
                                onAction = onCreateCustom
                            )
                        }
                    } else {
                        items(state.searchResults, key = { "${it.source}:${it.providerId}" }) { item ->
                            val inVault = vaultMap["${item.source}:${item.providerId}"]
                            SpatialGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSummary(item) }
                                    .testTag("universe_search_result_${item.providerId}"),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            color = TextPrimary,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            val resolvedType = ContentClassifierAndRuntimeResolver.resolveMediaType(
                                                source = item.source,
                                                rawType = item.mediaType,
                                                rawFormat = item.providerFormat,
                                                durationMin = item.runtimeMin,
                                                fallbackMediaType = item.mediaType
                                            )
                                            val typeBadge = buildString {
                                                append(ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(resolvedType, item.providerFormat))
                                                if (resolvedType == "movie" && item.runtimeMin != null && item.runtimeMin > 0) {
                                                    append(" · ${item.runtimeMin} min")
                                                }
                                            }
                                            Text(
                                                text = typeBadge,
                                                color = FrostCyan,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            if ((item.seasonCount ?: 1) > 1 || item.seasonNumber != null) {
                                                val sLabel = when {
                                                    (item.seasonCount ?: 1) > 1 -> "${item.seasonCount} Seasons"
                                                    else -> "S${item.seasonNumber}"
                                                }
                                                Text(
                                                    text = sLabel,
                                                    color = TextSecondary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                            if (item.publicRating != null && item.publicRating > 0f) {
                                                Text(
                                                    text = "★ ${String.format("%.1f", item.publicRating)}",
                                                    color = WatchlistGold,
                                                    fontSize = 11.sp
                                                )
                                            }
                                            if (inVault != null) {
                                                Text(
                                                    text = "In Vault",
                                                    color = CompletedMint,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                    IconButton(onClick = {
                                        if (inVault == null && item.mediaType == "movie") {
                                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                        } else {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        }
                                        onQuickAdd(item)
                                    }) {
                                        Icon(
                                            imageVector = if (inVault != null) Icons.Rounded.Check else Icons.Rounded.Add,
                                            contentDescription = if (inVault != null) "In Vault" else "Quick add ${item.title}",
                                            tint = if (inVault != null) CompletedMint else FrostCyan
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Surface(
                                onClick = onCreateCustom,
                                shape = RoundedCornerShape(16.dp),
                                color = GlassFillBright,
                                border = BorderStroke(1.dp, GlassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 50.dp)
                                    .padding(top = 6.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = stringResource(R.string.search_empty_action),
                                        color = FrostCyan,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Offline state (Blueprint 2.8, 3.4: "The Universe is Sleeping." + pulsing red dot)
            "offline" -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PulsingLiveDot(color = AlertDotRed, size = 12.dp, contentDescriptionText = "Offline indicator")
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.universe_offline_title),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        color = PureWhite,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Your personal Vault is always ready offline. We'll reconnect quietly once signal stabilizes.",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onGoToVault,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = FrostCyan, contentColor = VoidBlack),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("offline_vault_button")
                        ) {
                            Text(
                                text = stringResource(R.string.universe_offline_action),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Surface(
                            onClick = onRetry,
                            shape = RoundedCornerShape(999.dp),
                            color = GlassFillBright,
                            border = BorderStroke(1.dp, GlassBorder),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                                Text("Retry", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }

            // Never block Series tab with a dead-end empty screen! Multi-season anime loads seamlessly alongside TMDB.

            // Loading Skeleton Gloss (NO spinners anywhere!)
            "loading" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 42.dp)
                        ) {
                            SkeletonGloss(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f),
                                shape = RoundedCornerShape(24.dp)
                            )
                        }
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(3) {
                                SkeletonGloss(
                                    modifier = Modifier
                                        .width(136.dp)
                                        .aspectRatio(2f / 3f),
                                    shape = RoundedCornerShape(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Live 3D Cover-Flow Carousel + Bento Discovery Rails
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 124.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    val featured = state.trending.take(7)
                    if (featured.isNotEmpty()) {
                        item {
                            val pagerState = rememberPagerState(initialPage = 0, pageCount = { featured.size })

                            LaunchedEffect(pagerState.currentPage) {
                                if (pagerState.currentPage > 0) {
                                    haptics.snap(view, tier.hapticsEnabled, tier.activeTier)
                                }
                            }

                            HorizontalPager(
                                state = pagerState,
                                contentPadding = PaddingValues(horizontal = 56.dp),
                                pageSpacing = 12.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("universe_carousel")
                            ) { page ->
                                val item = featured[page]
                                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
                                val scale = lerp(0.84f, 1.0f, (1f - pageOffset.coerceIn(0f, 1f)))
                                val alpha = lerp(0.58f, 1.0f, (1f - pageOffset.coerceIn(0f, 1f)))
                                val inVault = vaultMap["${item.source}:${item.providerId}"]

                                UniversePosterCard(
                                    summary = item,
                                    inVaultItem = inVault,
                                    onOpen = { onOpenSummary(item) },
                                    onQuickAdd = {
                                        if (inVault == null && item.mediaType == "movie") {
                                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                        } else {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        }
                                        onQuickAdd(item)
                                    },
                                    isHero = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                            this.alpha = alpha
                                        }
                                )
                            }
                        }
                    }

                    // Subtle non-blocking notice if TMDB is missing or returned an error on any TMDB-mixed tab
                    if (state.tmdbAuthNotice != null && state.selectedCategory in setOf("all", "movies", "series", "kdrama")) {
                        item(key = "tmdb_notice") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = GlassFillBright,
                                border = BorderStroke(1.dp, GlassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = state.tmdbAuthNotice ?: "TMDB unavailable. Check TMDB_API_KEY in Secrets for live Movies, Series, and K-Dramas.",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    // Curated Virtualized Infinite-Loop Horizontal Rails (top Trending rail prominently placed first!)
                    val rails = state.sections
                    if (rails.isNotEmpty()) {
                        items(
                            items = rails,
                            key = { "sec_${it.id}" },
                            contentType = { "universe_rail" }
                        ) { section ->
                            InfiniteLoopPosterRail(
                                section = section,
                                vaultMap = vaultMap,
                                isParentSettled = isVerticalSettled,
                                showLoopProgress = section.id == rails.firstOrNull()?.id,
                                onOpen = onOpenSummary,
                                onQuickAdd = { item ->
                                    val existing = vaultMap["${item.source}:${item.providerId}"]
                                    if (existing == null && item.mediaType == "movie") {
                                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                    } else {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    }
                                    onQuickAdd(item)
                                }
                            )
                        }
                    } else if (state.trending.size > 1) {
                        item(key = "fallback_trending_rail") {
                            InfiniteLoopPosterRail(
                                section = UnifiedSection("trending_now", "Trending Now", "${state.trending.size} looping", state.trending.take(TrendingLoopBuffer.MAX_TRENDING_POOL)),
                                vaultMap = vaultMap,
                                isParentSettled = isVerticalSettled,
                                showLoopProgress = true,
                                onOpen = onOpenSummary,
                                onQuickAdd = { item ->
                                    val existing = vaultMap["${item.source}:${item.providerId}"]
                                    if (existing == null && item.mediaType == "movie") {
                                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                    } else {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    }
                                    onQuickAdd(item)
                                }
                            )
                        }
                    }

                    // Bento Discovery Grid (remaining paginated items, load-on-settle for off-screen rows)
                    val gridItems = state.trending.drop(6)
                    if (gridItems.isNotEmpty()) {
                        item(key = "explore_header") {
                            SectionHeader("Explore More", "${state.trending.size} titles")
                        }
                        val chunked = gridItems.chunked(2)
                        items(
                            count = chunked.size,
                            key = { idx -> "grid_${state.selectedCategory}_$idx" },
                            contentType = { "universe_grid_row" }
                        ) { rowIdx ->
                            val row = chunked[rowIdx]
                            val allowRowLoad = isVerticalSettled || rowIdx < 5
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                row.forEach { item ->
                                    UniversePosterCard(
                                        summary = item,
                                        inVaultItem = vaultMap["${item.source}:${item.providerId}"],
                                        onOpen = { onOpenSummary(item) },
                                        onQuickAdd = {
                                            val existing = vaultMap["${item.source}:${item.providerId}"]
                                            if (existing == null && item.mediaType == "movie") {
                                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                            } else {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            }
                                            onQuickAdd(item)
                                        },
                                        allowNetworkLoad = allowRowLoad,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (state.isLoadingMore) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SkeletonGloss(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(2f / 3f)
                                )
                                SkeletonGloss(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(2f / 3f)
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
private fun SectionHeader(title: String, meta: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 19.sp,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = meta,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = TextTertiary,
            maxLines = 1
        )
    }
}

/**
 * Virtualized infinite-loop horizontal Bento poster rail:
 * - Centered modulo ring buffer (zero jump on wrap from item N -> #1)
 * - "Scroll Fast, Load on Settle" (~135ms debounce) with warm initial buffer (~14 items)
 * - Subtle loop-wrap indicator (hairline seam dot + header hairline progress reset + throttled selection detent)
 * - Strictly locked 142×213.dp dimensions to eliminate layout shift (CLS = 0)
 */
@Composable
private fun InfiniteLoopPosterRail(
    section: UnifiedSection,
    vaultMap: Map<String, MediaItemEntity>,
    isParentSettled: Boolean,
    showLoopProgress: Boolean,
    onOpen: (UnifiedMediaSummary) -> Unit,
    onQuickAdd: (UnifiedMediaSummary) -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val items = section.items
    if (items.isEmpty()) return

    val loopEnabled = TrendingLoopBuffer.isLoopEnabled(items.size)
    val virtualCount = TrendingLoopBuffer.virtualCount(items.size)
    val startIndex = remember(section.id, items.size) {
        TrendingLoopBuffer.startIndex(items.size)
    }
    val rowState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val snapFling = rememberSnapFlingBehavior(lazyListState = rowState)

    // Scroll Fast, Load on Settle: defer off-screen network/decode until flick settles (~135ms idle)
    var isRowSettled by remember(section.id) { mutableStateOf(true) }
    LaunchedEffect(rowState) {
        snapshotFlow { rowState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling) {
                    isRowSettled = false
                } else {
                    delay(135L)
                    isRowSettled = true
                }
            }
    }

    // Track discrete item index (NEVER per-pixel offset) for loop wrap detent + subtle hairline progress
    val currentRealIndex by remember(items.size) {
        derivedStateOf { TrendingLoopBuffer.realIndex(rowState.firstVisibleItemIndex, items.size) }
    }
    var lastObservedVirtualIdx by remember(section.id) { mutableIntStateOf(startIndex) }
    var wrapPulseActive by remember(section.id) { mutableStateOf(false) }

    LaunchedEffect(rowState, items.size) {
        snapshotFlow { rowState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { idx ->
                val prev = lastObservedVirtualIdx
                lastObservedVirtualIdx = idx
                if (TrendingLoopBuffer.didWrapBoundary(prev, idx, items.size)) {
                    wrapPulseActive = true
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    delay(650L)
                    wrapPulseActive = false
                } else if (tier.activeTier == com.example.ui.theme.PerformanceTier.APEX && !rowState.isScrollInProgress) {
                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier, isFlicking = false)
                }
            }
    }

    Column {
        SectionHeader(section.title, section.meta)
        if (showLoopProgress && loopEnabled) {
            Spacer(Modifier.height(6.dp))
            val frac = TrendingLoopBuffer.progressFraction(currentRealIndex, items.size)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x18FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(frac)
                        .height(2.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (wrapPulseActive) FrostCyan else FrostCyan.copy(alpha = 0.5f))
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(
            state = rowState,
            flingBehavior = if (tier.activeTier == com.example.ui.theme.PerformanceTier.APEX) {
                snapFling
            } else {
                androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()
            },
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                count = virtualCount,
                key = { idx ->
                    val real = items[TrendingLoopBuffer.realIndex(idx, items.size)]
                    TrendingLoopBuffer.compositeKey(section.id, idx, real.source, real.providerId)
                },
                contentType = { "universe_poster" }
            ) { idx ->
                val realIdx = TrendingLoopBuffer.realIndex(idx, items.size)
                val item = items[realIdx]
                val isWrapEnd = loopEnabled && realIdx == items.lastIndex
                val allowLoad = TrendingLoopBuffer.isInWarmBuffer(realIdx) || (isRowSettled && isParentSettled)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    UniversePosterCard(
                        summary = item,
                        inVaultItem = vaultMap["${item.source}:${item.providerId}"],
                        onOpen = { onOpen(item) },
                        onQuickAdd = { onQuickAdd(item) },
                        allowNetworkLoad = allowLoad,
                        modifier = Modifier
                            .width(142.dp)
                            .height(213.dp) // Locked dimensions: zero CLS
                    )
                    if (isWrapEnd) {
                        // Delicate hairline + pulsing dot seam signaling loop back to #1
                        Column(
                            modifier = Modifier
                                .padding(start = 10.dp)
                                .height(160.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(56.dp)
                                    .background(FrostCyan.copy(alpha = if (wrapPulseActive) 0.7f else 0.25f))
                            )
                            Spacer(Modifier.height(6.dp))
                            PulsingLiveDot(
                                color = FrostCyan.copy(alpha = if (wrapPulseActive) 1f else 0.65f),
                                size = 5.dp,
                                contentDescriptionText = "Loops back to start"
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(56.dp)
                                    .background(FrostCyan.copy(alpha = if (wrapPulseActive) 0.7f else 0.25f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UniversePosterCard(
    summary: UnifiedMediaSummary,
    inVaultItem: MediaItemEntity?,
    onOpen: () -> Unit,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier,
    isHero: Boolean = false,
    allowNetworkLoad: Boolean = true
) {
    val shape = RoundedCornerShape(if (isHero) 24.dp else 16.dp)
    val accentColor = ChameleonColor.parseHexOrNull(summary.accentHex) ?: FrostCyan
    val readableTitleColor = ChameleonColor.ensureReadableText(accentColor, Onyx)

    Box(
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(shape)
            .clickable(onClick = onOpen)
            .testTag("universe_poster_${summary.providerId}")
    ) {
        NovaPosterImage(
            title = summary.title,
            posterUrlOrPath = summary.posterUrl,
            accentHexA = summary.accentHex,
            accentHexB = null,
            shape = shape,
            allowNetworkLoad = allowNetworkLoad,
            targetWidthPx = if (isHero) 780 else 520,
            targetHeightPx = if (isHero) 1170 else 780,
            modifier = Modifier.fillMaxSize()
        )

        // Top badges: Rating (public ratings live ONLY on Universe & Details, D-18) + Quick Add
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            if (summary.publicRating != null && summary.publicRating > 0f) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xA608080D),
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = null,
                            tint = WatchlistGold,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = String.format("%.1f", summary.publicRating),
                            color = PureWhite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }

            // Quick Add button with >= 48dp minimum interactive area
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (inVaultItem != null) CompletedMint.copy(alpha = 0.88f) else Color(0xB80A0A10))
                    .border(
                        1.dp,
                        if (inVaultItem != null) CompletedMint else FrostCyan.copy(alpha = 0.7f),
                        CircleShape
                    )
                    .clickable(onClick = onQuickAdd)
                    .semantics {
                        contentDescription = if (inVaultItem != null) "${summary.title} already in Vault" else "Add ${summary.title} to Vault"
                    }
                    .testTag("quick_add_${summary.providerId}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (inVaultItem != null) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (inVaultItem != null) VoidBlack else FrostCyan,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Bottom glass gradient overlay with Chameleon title + Vault badge (never on white box!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xCC060609), Color(0xF5040407))
                    )
                )
                .padding(horizontal = 12.dp, vertical = if (isHero) 14.dp else 10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                AnimatedVisibility(visible = inVaultItem != null) {
                    if (inVaultItem != null) {
                        val badgeColor = statusAccentColor(inVaultItem.status)
                        val label = when {
                            inVaultItem.mediaType == "manga" -> "In Vault · Ch ${inVaultItem.chapter}"
                            inVaultItem.mediaType == "movie" -> "In Vault"
                            else -> "In Vault · Ep ${inVaultItem.episode}"
                        }
                        Text(
                            text = label,
                            color = badgeColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = summary.title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isHero) 20.sp else 14.sp,
                    lineHeight = if (isHero) 24.sp else 18.sp,
                    color = if (isHero) PureWhite else readableTitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isHero) {
                    val heroBadge = ContentClassifierAndRuntimeResolver.formatMediaTypeBadge(
                        mediaType = summary.mediaType,
                        providerFormat = summary.providerFormat
                    )
                    Text(
                        text = buildString {
                            append(heroBadge)
                            if ((summary.seasonCount ?: 1) > 1) {
                                append(" · ${summary.seasonCount} Seasons")
                            } else if (summary.seasonNumber != null) {
                                append(" · S${summary.seasonNumber}")
                            }
                            summary.genres.take(2).takeIf { it.isNotEmpty() }?.let {
                                append(" · ")
                                append(it.joinToString(" / "))
                            }
                        },
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if ((summary.seasonCount ?: 1) > 1 || summary.seasonNumber != null) {
                    Text(
                        text = if ((summary.seasonCount ?: 1) > 1) "${summary.seasonCount} Seasons" else "Season ${summary.seasonNumber}",
                        color = FrostCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyUniverseState(
    title: String,
    subtitle: String? = null,
    actionText: String,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.Explore,
            contentDescription = null,
            tint = FrostCyan.copy(alpha = 0.7f),
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = PureWhite,
            textAlign = TextAlign.Center
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = subtitle,
                color = TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onAction,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = FrostCyan, contentColor = VoidBlack),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(text = actionText, fontWeight = FontWeight.SemiBold)
        }
    }
}
