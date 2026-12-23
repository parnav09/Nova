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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import com.example.data.remote.UnifiedSection
import com.example.domain.CanonicalMediaMatcher
import com.example.domain.ContentClassifierAndRuntimeResolver
import com.example.domain.FranchisePlaylistPreview
import com.example.domain.PosterUrlUpgrader
import com.example.domain.TrendingLoopBuffer
import com.example.domain.UniversalSearchEngine
import com.example.ui.UniverseState
import com.example.ui.design.ChameleonColor
import com.example.ui.design.NovaEmblemBadge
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
import com.example.ui.theme.PerformanceTier
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.WatchlistGold
import kotlin.math.absoluteValue

@Composable
fun UniverseScreen(
    state: UniverseState,
    vaultItems: List<MediaItemEntity>,
    onSelectCategory: (String) -> Unit,
    onSelectSubFilter: (String?) -> Unit = {},
    onSearchChange: (String) -> Unit,
    onSearchFocusChange: (Boolean) -> Unit = {},
    onSubmitSearch: (String) -> Unit = {},
    onExitSearch: () -> Unit = { onSearchChange("") },
    onRemoveRecentSearch: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    onSelectGenre: (String?) -> Unit = {},
    onSelectYear: (String?) -> Unit = {},
    onSelectDiscoveryTag: (String?) -> Unit = {},
    onClearSearchFilters: () -> Unit = {},
    onRetrySearch: () -> Unit = {},
    onOpenSummary: (UnifiedMediaSummary) -> Unit,
    onAddFranchiseToTimeline: (FranchisePlaylistPreview) -> Unit = {},
    onQuickAdd: (UnifiedMediaSummary) -> Unit,
    onCreateCustom: () -> Unit,
    onLoadMore: () -> Unit,
    onLoadMoreSections: () -> Unit = {},
    onLoadMoreSearch: () -> Unit = {},
    onLoadMoreBento: () -> Unit = {},
    onGoToVault: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val vaultMap = remember(vaultItems) { CanonicalMediaMatcher.buildVaultMap(vaultItems) }
    val vaultTitleMap = remember(vaultItems) {
        val map = HashMap<String, MediaItemEntity>(vaultItems.size * 2)
        for (v in vaultItems) {
            val fam = if (v.mediaType == "movie") "movie" else if (v.mediaType == "manga") "manga" else "show"
            val tk = CanonicalMediaMatcher.titleKey(v.title)
            if (tk.isNotEmpty()) map.putIfAbsent("$fam:$tk", v)
        }
        map
    }
    val categories = UniversalSearchEngine.CATEGORY_CHIPS
    val hasActiveFacets = state.selectedGenre != null || state.selectedYearFilter != null || state.activeDiscoveryTag != null

    // Scroll Fast, Load on Settle for vertical carousel rows (~135ms debounce)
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
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            NovaWordmark(sizeSp = 18)
            Text(
                text = "UNIVERSE",
                color = TextTertiary,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 2.0.sp
            )
        }

        // Sleek Obsidian Glass Search Bar + Cancel affordance + hairline refresh shimmer
        val searchActive = state.searchQuery.isNotEmpty() || state.isSearchFocused
        val focusGlowAlpha by animateFloatAsState(
            targetValue = if (searchActive) 1f else 0f,
            animationSpec = tween(220, easing = NovaTabEase),
            label = "search_focus_glow"
        )
        val searchBarShape = RoundedCornerShape(14.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("universe_search_bar_container"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(searchBarShape)
                        .background(if (searchActive) Color(0xFF13141C) else Color(0xFF0E0F15))
                        .border(
                            width = if (searchActive) 1.dp else 0.75.dp,
                            brush = if (searchActive) {
                                Brush.linearGradient(
                                    listOf(
                                        ChampagneGold.copy(alpha = 0.42f * focusGlowAlpha + 0.12f),
                                        Color(0x28FFFFFF),
                                        FrostCyan.copy(alpha = 0.22f * focusGlowAlpha)
                                    )
                                )
                            } else {
                                Brush.linearGradient(
                                    listOf(Color(0x22FFFFFF), Color(0x14FFFFFF))
                                )
                            },
                            shape = searchBarShape
                        )
                        .padding(start = 13.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = if (searchActive) ChampagneGold else TextTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(9.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 36.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = TextPrimary,
                                fontFamily = InterFontFamily,
                                fontSize = 13.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(ChampagneGold),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    onSubmitSearch(state.searchQuery)
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                }
                            ),
                            decorationBox = { innerTextField ->
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (state.searchQuery.isEmpty()) {
                                        Text(
                                            text = "Search anime, series, movies…",
                                            color = TextTertiary,
                                            fontFamily = InterFontFamily,
                                            fontSize = 13.5.sp,
                                            lineHeight = 18.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focus ->
                                    if (focus.isFocused) onSearchFocusChange(true)
                                }
                                .testTag("universe_search_input")
                        )
                    }
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                onSearchChange("")
                            },
                            modifier = Modifier.testTag("universe_search_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_clear),
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            if (state.isSearchFocused || state.searchQuery.isNotEmpty() || hasActiveFacets) {
                Surface(
                    onClick = {
                        haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onExitSearch()
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("universe_search_cancel")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                        Text(
                            text = "Cancel",
                            color = ChampagneGold.copy(alpha = 0.92f),
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Hairline shimmer bar directly beneath the search field (keeps existing results visible!)
        SearchHairlineShimmer(
            visible = state.isRefreshingSearch,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp)
        )

        Spacer(Modifier.height(if (state.isRefreshingSearch) 1.dp else 4.dp))

        // Sleek compact category tabs (All, Anime, Manga, Movies, Series, K-Drama)
        MediaFilterChipRow(
            options = categories,
            selectedKey = state.selectedCategory,
            onSelect = onSelectCategory,
            compact = true
        )

        Spacer(Modifier.height(4.dp))

        val contentMode = when {
            state.searchQuery.trim().isNotEmpty() || hasActiveFacets -> "search"
            state.isSearchFocused -> "zero_state"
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
            // Zero-State Discovery Panel (on tap before typing)
            "zero_state" -> {
                SearchZeroStatePanel(
                    recentSearches = state.recentSearches,
                    trendingTitles = state.trending,
                    selectedGenre = state.selectedGenre,
                    selectedYear = state.selectedYearFilter,
                    activeDiscoveryTag = state.activeDiscoveryTag,
                    onSelectQuery = { chosen ->
                        onSubmitSearch(chosen)
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    },
                    onRemoveRecent = onRemoveRecentSearch,
                    onClearRecents = onClearRecentSearches,
                    onSelectGenre = onSelectGenre,
                    onSelectYear = onSelectYear,
                    onSelectDiscoveryTag = onSelectDiscoveryTag,
                    onOpenSummary = onOpenSummary
                )
            }

            // Flagship rich glass poster search results (stale-while-revalidate: never flashes blank!)
            "search" -> {
                val resultsAlpha by animateFloatAsState(
                    targetValue = if (state.isRefreshingSearch && state.searchResults.isNotEmpty()) 0.78f else 1f,
                    animationSpec = tween(180),
                    label = "search_results_alpha"
                )
                Column(modifier = Modifier.fillMaxSize()) {
                    // Quick Genre & Year facet chips stay accessible during search for instant 0ms refinement
                    SearchFacetChipBar(
                        selectedGenre = state.selectedGenre,
                        selectedYear = state.selectedYearFilter,
                        activeDiscoveryTag = state.activeDiscoveryTag,
                        onSelectGenre = onSelectGenre,
                        onSelectYear = onSelectYear,
                        onSelectDiscoveryTag = onSelectDiscoveryTag,
                        onClearFilters = onClearSearchFilters,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    val grouped = state.groupedSearch
                    val hasAnyHits = grouped.hasAnyResults || state.searchResults.isNotEmpty()
                    val allMainline = if (grouped.hasAnyResults) grouped.mainline else state.searchResults
                    val visibleMainline = remember(allMainline, state.visibleSearchLimit) {
                        allMainline.take(state.visibleSearchLimit)
                    }
                    val hasMoreSearch = visibleMainline.size < allMainline.size
                    val queryResetKey = remember(state.searchQuery) {
                        UniversalSearchEngine.cacheKeyFor(state.searchQuery)
                    }
                    var lastResetKey by remember { mutableStateOf(queryResetKey) }
                    LaunchedEffect(queryResetKey) {
                        if (queryResetKey != lastResetKey) {
                            lastResetKey = queryResetKey
                            searchListState.scrollToItem(0)
                        }
                    }
                    LaunchedEffect(searchListState, visibleMainline.size, hasMoreSearch) {
                        if (!hasMoreSearch) return@LaunchedEffect
                        snapshotFlow {
                            val lastVisible = searchListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            val total = searchListState.layoutInfo.totalItemsCount
                            total > 0 && lastVisible >= total - 4
                        }
                            .distinctUntilChanged()
                            .collect { nearEnd ->
                                if (nearEnd) onLoadMoreSearch()
                            }
                    }
                    var extrasExpanded by remember(state.searchQuery, state.selectedCategory) { mutableStateOf(false) }

                    LazyColumn(
                        state = searchListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .graphicsLayer { alpha = resultsAlpha },
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 124.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.searchProviderWarnings.isNotEmpty() || state.isShowingCachedSearch) {
                            item(key = "search_status_strip") {
                                SearchStatusStrip(
                                    warnings = state.searchProviderWarnings,
                                    isCached = state.isShowingCachedSearch,
                                    onRetry = onRetrySearch
                                )
                            }
                        }

                        if (state.isSearching && !hasAnyHits) {
                            items(5, key = { "search_skel_$it" }) {
                                SkeletonGloss(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(98.dp),
                                    shape = RoundedCornerShape(16.dp)
                                )
                            }
                        } else if (!hasAnyHits && !state.isRefreshingSearch) {
                            item(key = "search_smart_empty") {
                                SearchSmartEmptyState(
                                    query = state.searchQuery.trim(),
                                    selectedCategory = state.selectedCategory,
                                    hasActiveFacets = hasActiveFacets,
                                    hiddenCategoryCounts = state.hiddenCategoryCounts,
                                    didYouMeanSuggestions = state.didYouMeanSuggestions,
                                    errorMessage = state.searchError,
                                    onSwitchCategory = onSelectCategory,
                                    onClearFacets = onClearSearchFilters,
                                    onSelectSuggestion = { sug -> onSubmitSearch(sug) },
                                    onRetry = onRetrySearch,
                                    onCreateCustom = onCreateCustom
                                )
                            }
                        } else {
                            // Tier 1: Pinned Franchise / Universe Playlist Card(s)
                            if (grouped.playlistCards.isNotEmpty()) {
                                items(
                                    items = grouped.playlistCards,
                                    key = { "playlist_${it.universeKey}" }
                                ) { card ->
                                    FranchisePlaylistCard(
                                        preview = card,
                                        onAddToTimeline = {
                                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                            onAddFranchiseToTimeline(card)
                                        }
                                    )
                                }
                            }

                            val mainlineItems = visibleMainline
                            val showSectionHeaders = grouped.playlistCards.isNotEmpty() || grouped.keyMovies.isNotEmpty() || grouped.extras.isNotEmpty()

                            // Flat globally ranked results (pages of 20)
                            if (mainlineItems.isNotEmpty()) {
                                if (showSectionHeaders) {
                                    item(key = "tier_header_mainline") {
                                        SearchTierSectionLabel(
                                            text = "TOP RESULTS · ${allMainline.size}",
                                            accent = FrostCyan
                                        )
                                    }
                                }
                                items(
                                    items = mainlineItems,
                                    key = { "main_${CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)}" }
                                ) { item ->
                                    val cKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
                                    val fam = if (item.mediaType == "movie") "movie" else if (item.mediaType == "manga") "manga" else "show"
                                    val inVault = vaultMap[cKey] ?: vaultTitleMap["$fam:${CanonicalMediaMatcher.titleKey(item.title)}"]
                                    SearchRichPosterRow(
                                        item = item,
                                        query = state.searchQuery,
                                        matchedAltTitle = state.matchedAltTitles[cKey],
                                        inVault = inVault,
                                        onOpen = {
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                            onOpenSummary(item)
                                        },
                                        onQuickAdd = {
                                            if (state.searchQuery.trim().length >= 2) {
                                                onSubmitSearch(state.searchQuery.trim())
                                            }
                                            onQuickAdd(item)
                                        }
                                    )
                                }
                                if (hasMoreSearch) {
                                    item(key = "search_load_more_footer") {
                                        Surface(
                                            onClick = onLoadMoreSearch,
                                            shape = RoundedCornerShape(999.dp),
                                            color = Onyx,
                                            border = BorderStroke(1.dp, GlassBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("search_load_more")
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                                                Text(
                                                    text = "Load more (${allMainline.size - visibleMainline.size} remaining)",
                                                    color = FrostCyan,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Tier 3: Key Movies
                            if (grouped.keyMovies.isNotEmpty()) {
                                if (showSectionHeaders) {
                                    item(key = "tier_header_movies") {
                                        SearchTierSectionLabel(
                                            text = "KEY MOVIES · ${grouped.keyMovies.size}",
                                            accent = ChampagneGold
                                        )
                                    }
                                }
                                items(
                                    items = grouped.keyMovies,
                                    key = { "movie_${CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)}" }
                                ) { item ->
                                    val cKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
                                    val fam = if (item.mediaType == "movie") "movie" else if (item.mediaType == "manga") "manga" else "show"
                                    val inVault = vaultMap[cKey] ?: vaultTitleMap["$fam:${CanonicalMediaMatcher.titleKey(item.title)}"]
                                    SearchRichPosterRow(
                                        item = item,
                                        query = state.searchQuery,
                                        matchedAltTitle = state.matchedAltTitles[cKey],
                                        inVault = inVault,
                                        onOpen = {
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                            onOpenSummary(item)
                                        },
                                        onQuickAdd = {
                                            if (state.searchQuery.trim().length >= 2) {
                                                onSubmitSearch(state.searchQuery.trim())
                                            }
                                            onQuickAdd(item)
                                        }
                                    )
                                }
                            }

                            // Tier 4: Collapsed Extras ("More · N extras")
                            if (grouped.extras.isNotEmpty()) {
                                item(key = "tier_toggle_extras") {
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            extrasExpanded = !extrasExpanded
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = Onyx,
                                        border = BorderStroke(1.dp, GlassBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp)
                                            .heightIn(min = 48.dp)
                                            .testTag("search_extras_toggle")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                                            Text(
                                                text = if (extrasExpanded) {
                                                    "Hide extras (${grouped.extras.size})"
                                                } else {
                                                    "More · ${grouped.extras.size} ${if (grouped.extras.size == 1) "extra" else "extras"} (OVA, Special, Recap)"
                                                },
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (extrasExpanded) {
                                    items(
                                        items = grouped.extras,
                                        key = { "extra_${CanonicalMediaMatcher.canonicalKey(it.source, it.providerId)}" }
                                    ) { item ->
                                        val cKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
                                        val fam = if (item.mediaType == "movie") "movie" else if (item.mediaType == "manga") "manga" else "show"
                                        val inVault = vaultMap[cKey] ?: vaultTitleMap["$fam:${CanonicalMediaMatcher.titleKey(item.title)}"]
                                        SearchRichPosterRow(
                                            item = item,
                                            query = state.searchQuery,
                                            matchedAltTitle = state.matchedAltTitles[cKey],
                                            inVault = inVault,
                                            onOpen = {
                                                keyboardController?.hide()
                                                focusManager.clearFocus()
                                                onOpenSummary(item)
                                            },
                                            onQuickAdd = {
                                                if (state.searchQuery.trim().length >= 2) {
                                                    onSubmitSearch(state.searchQuery.trim())
                                                }
                                                onQuickAdd(item)
                                            }
                                        )
                                    }
                                }
                            }

                            item(key = "search_create_custom_footer") {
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
                        text = if (state.offlineClearedNotice) {
                            "Discovery cache cleared automatically to stay fresh. Your Vault, Timelines, Tags, and Backups stay safe offline."
                        } else {
                            "Your personal Vault is always ready offline. We'll reconnect quietly once signal stabilizes."
                        },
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

            // Loading Skeleton Gloss matching flagship hero + horizontal carousels (NO spinners anywhere!)
            "loading" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 56.dp)
                        ) {
                            SkeletonGloss(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2f / 3f),
                                shape = RoundedCornerShape(24.dp)
                            )
                        }
                    }
                    items(2) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SkeletonGloss(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp)
                                    .width(156.dp)
                                    .height(18.dp),
                                shape = RoundedCornerShape(8.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(4) {
                                    SkeletonGloss(
                                        modifier = Modifier
                                            .width(142.dp)
                                            .height(213.dp),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live 3D Cover-Flow Carousel + Category-Scoped Sub-Filters + Infinite Discovery Rails
            else -> {
                val subFilters = remember(state.selectedCategory) {
                    com.example.domain.UniverseDiscoveryFeedEngine.subFiltersFor(state.selectedCategory)
                }
                val filteredTrending = remember(state.selectedCategory, state.selectedSubFilter, state.trending) {
                    com.example.domain.UniverseDiscoveryFeedEngine.applySubFilter(
                        state.selectedCategory,
                        state.selectedSubFilter,
                        state.trending
                    )
                }
                val filteredSections = remember(state.selectedCategory, state.selectedSubFilter, state.sections) {
                    if (state.selectedSubFilter.isNullOrBlank()) state.sections
                    else state.sections.mapNotNull { sec ->
                        val matching = com.example.domain.UniverseDiscoveryFeedEngine.applySubFilter(
                            state.selectedCategory,
                            state.selectedSubFilter,
                            sec.items
                        )
                        if (matching.isNotEmpty()) sec.copy(items = matching) else null
                    }
                }
                val heroItems = remember(
                    state.selectedCategory,
                    state.selectedSubFilter,
                    filteredTrending,
                    filteredSections,
                    state.bentoItems
                ) {
                    val sectionOverflow = filteredSections.flatMap { it.items }
                    val bentoOverflow = if (state.selectedSubFilter.isNullOrBlank()) state.bentoItems else emptyList()
                    com.example.domain.UniverseDiscoveryFeedEngine.buildHeroPool(
                        primary = filteredTrending,
                        overflow = sectionOverflow + bentoOverflow,
                        maxCount = TrendingLoopBuffer.MAX_TRENDING_POOL
                    )
                }

                // Infinite vertical scroll trigger: paginate Bento grid & discovery waves smoothly near bottom
                LaunchedEffect(
                    listState,
                    state.selectedCategory,
                    state.bentoItems.size,
                    state.hasMoreBento,
                    state.isLoadingMoreBento,
                    state.hasMoreSections,
                    state.isLoadingMoreSections,
                    state.selectedSubFilter
                ) {
                    if (!state.selectedSubFilter.isNullOrBlank()) return@LaunchedEffect
                    snapshotFlow {
                        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val total = listState.layoutInfo.totalItemsCount
                        total > 0 && lastVisible >= total - 3
                    }
                        .distinctUntilChanged()
                        .collect { nearEnd ->
                            if (nearEnd) {
                                if (state.hasMoreBento && !state.isLoadingMoreBento) {
                                    onLoadMoreBento()
                                } else if (state.hasMoreSections && !state.isLoadingMoreSections) {
                                    onLoadMoreSections()
                                }
                            }
                        }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 124.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    if (subFilters.isNotEmpty()) {
                        item(key = "universe_subfilters_${state.selectedCategory}") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(subFilters, key = { "sub_${state.selectedCategory}_${it.key}" }) { chip ->
                                    val selected = state.selectedSubFilter == chip.key
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            onSelectSubFilter(chip.key)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) ChampagneGold.copy(alpha = 0.2f) else Onyx,
                                        border = BorderStroke(1.dp, if (selected) ChampagneGold else GlassBorder),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("universe_subfilter_${chip.key}")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = chip.label,
                                                color = if (selected) ChampagneGold else TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (heroItems.isNotEmpty()) {
                        item(
                            key = "hero_carousel_${state.selectedCategory}_${state.selectedSubFilter.orEmpty()}",
                            contentType = "universe_hero_carousel"
                        ) {
                            HeroInfiniteCarousel(
                                poolKey = "${state.selectedCategory}_${state.selectedSubFilter.orEmpty()}",
                                items = heroItems,
                                vaultMap = vaultMap,
                                vaultTitleMap = vaultTitleMap,
                                onOpenSummary = onOpenSummary,
                                onQuickAdd = { item, inVault ->
                                    if (inVault == null && item.mediaType == "movie") {
                                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                    } else {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    }
                                    onQuickAdd(item)
                                }
                            )
                        }
                    } else if (!state.isLoading && filteredSections.isEmpty() && state.bentoItems.isEmpty() && state.selectedSubFilter.isNullOrBlank()) {
                        item(key = "universe_empty_retry") {
                            EmptyUniverseState(
                                title = "Couldn't load Universe right now",
                                subtitle = state.tmdbAuthNotice ?: "Check your connection and try refreshing today's trending feed.",
                                actionText = "Retry",
                                onAction = onRetry
                            )
                        }
                    }

                    // Subtle non-blocking notice if TMDB is missing or returned an error on any TMDB-backed tab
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

                    // Curated Virtualized Infinite-Loop Horizontal Rails
                    val rails = filteredSections
                    if (rails.isNotEmpty()) {
                        items(
                            items = rails,
                            key = { "sec_${it.id}" },
                            contentType = { "universe_rail" }
                        ) { section ->
                            InfiniteLoopPosterRail(
                                section = section,
                                vaultMap = vaultMap,
                                vaultItems = vaultItems,
                                isParentSettled = isVerticalSettled,
                                showLoopProgress = section.id == rails.firstOrNull()?.id,
                                onOpen = onOpenSummary,
                                onQuickAdd = { item ->
                                    val existing = vaultMap[CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)]
                                        ?: CanonicalMediaMatcher.findMatch(vaultItems, item)
                                    if (existing == null && item.mediaType == "movie") {
                                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                    } else {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    }
                                    onQuickAdd(item)
                                }
                            )
                        }
                    } else if (!state.selectedSubFilter.isNullOrBlank()) {
                        item(key = "subfilter_empty") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No loaded titles match this filter yet",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Surface(
                                    onClick = { onSelectSubFilter(null) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = GlassFillBright,
                                    border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.5f)),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                                        Text("Reset Filter", color = FrostCyan, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    } else if (filteredTrending.size > 1) {
                        item(key = "fallback_trending_rail") {
                            InfiniteLoopPosterRail(
                                section = UnifiedSection("trending_now", "Trending Now", "${filteredTrending.size} looping", filteredTrending.take(TrendingLoopBuffer.MAX_TRENDING_POOL)),
                                vaultMap = vaultMap,
                                vaultItems = vaultItems,
                                isParentSettled = isVerticalSettled,
                                showLoopProgress = true,
                                onOpen = onOpenSummary,
                                onQuickAdd = { item ->
                                    val existing = vaultMap[CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)]
                                        ?: CanonicalMediaMatcher.findMatch(vaultItems, item)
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

                    // Infinite-Scrolling Responsive Bento Grid directly below featured carousel
                    val bentoRaw = if (state.bentoItems.isNotEmpty()) state.bentoItems else state.trending
                    val bentoPool = com.example.domain.UniverseDiscoveryFeedEngine.applySubFilter(
                        state.selectedCategory,
                        state.selectedSubFilter,
                        bentoRaw
                    )
                    if (bentoPool.isNotEmpty()) {
                        item(key = "bento_grid_header_${state.selectedCategory}") {
                            SectionHeader(
                                title = "Explore More",
                                meta = if (state.dailyCacheDayKey.isNotBlank()) "Daily Trending · ${state.bentoItems.size}" else "${bentoPool.size} titles"
                            )
                        }
                        val bentoRows = bentoPool.chunked(2)
                        items(
                            items = bentoRows.indices.toList(),
                            key = { rowIdx ->
                                val pair = bentoRows[rowIdx]
                                "bento_${state.selectedCategory}_${rowIdx}_${pair.firstOrNull()?.providerId.orEmpty()}"
                            },
                            contentType = { "universe_bento_row" }
                        ) { rowIdx ->
                            val rowItems = bentoRows[rowIdx]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rowItems.forEach { cardItem ->
                                    val cKey = CanonicalMediaMatcher.canonicalKey(cardItem.source, cardItem.providerId)
                                    val inVault = vaultMap[cKey] ?: CanonicalMediaMatcher.findMatch(vaultItems, cardItem)
                                    UniversePosterCard(
                                        summary = cardItem,
                                        inVaultItem = inVault,
                                        onOpen = { onOpenSummary(cardItem) },
                                        onQuickAdd = {
                                            if (inVault == null && cardItem.mediaType == "movie") {
                                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                            } else {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            }
                                            onQuickAdd(cardItem)
                                        },
                                        allowNetworkLoad = isVerticalSettled || rowIdx < 4,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // Smooth shimmer skeleton tail while loading infinite Bento pages or discovery waves
                    if (state.isLoadingMoreBento || state.isLoadingMoreSections) {
                        item(key = "universe_wave_shimmer") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                repeat(2) {
                                    SkeletonGloss(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(2f / 3f),
                                        shape = RoundedCornerShape(16.dp)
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
}

@Composable
private fun HeroInfiniteCarousel(
    poolKey: String,
    items: List<UnifiedMediaSummary>,
    vaultMap: Map<String, MediaItemEntity>,
    vaultTitleMap: Map<String, MediaItemEntity>,
    onOpenSummary: (UnifiedMediaSummary) -> Unit,
    onQuickAdd: (UnifiedMediaSummary, MediaItemEntity?) -> Unit
) {
    if (items.isEmpty()) return
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = rememberNovaHaptics()

    val itemCount = items.size
    val virtualCount = remember(itemCount) { TrendingLoopBuffer.virtualCount(itemCount) }
    val startIndex = remember(poolKey, itemCount) { TrendingLoopBuffer.startIndex(itemCount) }
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { virtualCount })
    val gapHalfPx = remember(density) { with(density) { 6.dp.toPx() } }

    var wrapPulseActive by remember(poolKey) { mutableStateOf(false) }

    // Wrap-only haptic pulse strictly when crossing the loop seam divider (respects haptics + Eco-Vault)
    LaunchedEffect(pagerState, itemCount, tier.hapticsEnabled, tier.activeTier) {
        var prev = pagerState.currentPage
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { idx ->
                val didWrap = TrendingLoopBuffer.shouldTriggerWrapHaptic(
                    previousVirtualIdx = prev,
                    currentVirtualIdx = idx,
                    itemCount = itemCount,
                    hapticsEnabled = tier.hapticsEnabled,
                    isEcoVault = tier.activeTier == PerformanceTier.ECO_VAULT
                )
                prev = idx
                if (didWrap) {
                    wrapPulseActive = true
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    delay(600L)
                    wrapPulseActive = false
                }
            }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val maxTierDecodeW = when (tier.activeTier) {
            PerformanceTier.APEX -> 1280
            PerformanceTier.ADAPTIVE -> 840
            PerformanceTier.ECO_VAULT -> 520
        }
        val cardWidthPx = with(density) { (maxWidth - 112.dp).coerceAtLeast(120.dp).toPx().toInt() }
        val decodeW = maxOf(cardWidthPx, (780 * 0.9f).toInt()).coerceIn(96, maxTierDecodeW)
        val decodeH = (decodeW / (2f / 3f)).toInt().coerceIn(96, (maxTierDecodeW * 1.6f).toInt())

        // Lightweight adjacent-card Coil prefetch using exact NovaPosterImage cache keys
        LaunchedEffect(pagerState, items, decodeW, decodeH, tier.activeTier, tier.isMeteredOrSlow) {
            if (tier.activeTier == PerformanceTier.ECO_VAULT || tier.isMeteredOrSlow || itemCount <= 1) return@LaunchedEffect
            val sizeBucket = PosterUrlUpgrader.cacheSizeBucket(decodeW)
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collect { virtualIdx ->
                    val offsets = intArrayOf(1, 2, 3, -1)
                    for (delta in offsets) {
                        val realIdx = TrendingLoopBuffer.realIndex(virtualIdx + delta, itemCount)
                        val rawUrl = items[realIdx].posterUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: continue
                        val upgraded = PosterUrlUpgrader.upgradeForWidth(rawUrl, decodeW, isBackdrop = false) ?: continue
                        val req = ImageRequest.Builder(context)
                            .data(upgraded)
                            .memoryCacheKey("${upgraded}@$sizeBucket")
                            .diskCacheKey(upgraded)
                            .size(decodeW, decodeH)
                            .scale(Scale.FILL)
                            .precision(if (decodeW >= 620) Precision.EXACT else Precision.INEXACT)
                            .build()
                        context.imageLoader.enqueue(req)
                    }
                }
        }

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 56.dp),
            pageSpacing = 12.dp,
            beyondViewportPageCount = if (tier.activeTier == PerformanceTier.ECO_VAULT) 1 else 2,
            key = { idx ->
                val real = items[TrendingLoopBuffer.realIndex(idx, itemCount)]
                TrendingLoopBuffer.compositeKey("hero_$poolKey", idx, real.source, real.providerId)
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("universe_carousel")
        ) { virtualIdx ->
            val realIdx = TrendingLoopBuffer.realIndex(virtualIdx, itemCount)
            val item = items[realIdx]
            val isLoopSeam = TrendingLoopBuffer.isLoopSeamAfter(realIdx, itemCount)
            val inVault = remember(vaultMap, vaultTitleMap, item.source, item.providerId, item.title, item.mediaType) {
                val cKey = CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)
                val fam = if (item.mediaType == "movie") "movie" else if (item.mediaType == "manga") "manga" else "show"
                vaultMap[cKey] ?: vaultTitleMap["$fam:${CanonicalMediaMatcher.titleKey(item.title)}"]
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                UniversePosterCard(
                    summary = item,
                    inVaultItem = inVault,
                    onOpen = { onOpenSummary(item) },
                    onQuickAdd = { onQuickAdd(item, inVault) },
                    isHero = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val pageOffset = ((pagerState.currentPage - virtualIdx) + pagerState.currentPageOffsetFraction).absoluteValue
                            val progress = 1f - pageOffset.coerceIn(0f, 1f)
                            val scale = lerp(0.84f, 1.0f, progress)
                            scaleX = scale
                            scaleY = scale
                            alpha = lerp(0.58f, 1.0f, progress)
                        }
                )
                if (isLoopSeam) {
                    // Subtle vertical hairline centered in the 12.dp gap strictly at the last -> first loop seam
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .graphicsLayer { translationX = gapHalfPx }
                            .width(1.dp)
                            .height(148.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        FrostCyan.copy(alpha = if (wrapPulseActive) 0.72f else 0.28f),
                                        FrostCyan.copy(alpha = if (wrapPulseActive) 0.85f else 0.36f),
                                        FrostCyan.copy(alpha = if (wrapPulseActive) 0.72f else 0.28f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .testTag("hero_carousel_loop_divider")
                    )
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
    vaultItems: List<MediaItemEntity>,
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
                        inVaultItem = vaultMap[CanonicalMediaMatcher.canonicalKey(item.source, item.providerId)]
                            ?: CanonicalMediaMatcher.findMatch(vaultItems, item),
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
                        providerFormat = summary.providerFormat,
                        source = summary.source,
                        originCountry = summary.originCountry,
                        genres = summary.genres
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

@Composable
private fun SearchTierSectionLabel(text: String, accent: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp, start = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = text,
            color = accent,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.4.sp,
            maxLines = 1
        )
    }
}

/**
 * Tier 1 obsidian glass hero card for connected franchises & cinematic universes (Naruto, MCU, DC, Star Wars, etc.).
 * Clicking "Add to Timeline" adds missing mainline canon + key movies and jumps directly to the auto-expanded hub.
 */
@Composable
private fun FranchisePlaylistCard(
    preview: FranchisePlaylistPreview,
    onAddToTimeline: () -> Unit
) {
    val accent = ChameleonColor.parseHexOrNull(preview.accentHex) ?: FrostCyan
    SpatialGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .testTag("search_playlist_${preview.universeKey}"),
        shape = RoundedCornerShape(20.dp),
        auroraAccent = accent,
        bright = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NovaEmblemBadge(
                    emblem = preview.emblem,
                    monogram = preview.monogram,
                    accentColor = accent,
                    size = 44.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accent.copy(alpha = 0.16f),
                            border = BorderStroke(0.5.dp, accent.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "UNIVERSE TIMELINE",
                                color = accent,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (preview.inVaultCount > 0) {
                            Text(
                                text = "${preview.inVaultCount}/${preview.totalCanonCount} in Vault",
                                color = CompletedMint,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        text = preview.universeName,
                        color = PureWhite,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val countsText = buildList {
                        if (preview.mainlineCount > 0) add("${preview.mainlineCount} mainline")
                        if (preview.movieCount > 0) add("${preview.movieCount} ${if (preview.movieCount == 1) "movie" else "movies"}")
                        add("Canon watch order")
                    }.joinToString(" · ")
                    Text(
                        text = countsText,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (preview.previewPosterUrls.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                        preview.previewPosterUrls.forEach { posterUrl ->
                            NovaPosterImage(
                                title = preview.universeName,
                                posterUrlOrPath = posterUrl,
                                accentHexA = preview.accentHex,
                                accentHexB = null,
                                shape = RoundedCornerShape(8.dp),
                                targetWidthPx = 160,
                                targetHeightPx = 240,
                                modifier = Modifier
                                    .width(34.dp)
                                    .border(1.dp, VoidBlack, RoundedCornerShape(8.dp))
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Ready to roadmap",
                        color = TextTertiary,
                        fontSize = 11.sp
                    )
                }

                Surface(
                    onClick = onAddToTimeline,
                    shape = RoundedCornerShape(999.dp),
                    color = if (preview.allTracked) CompletedMint.copy(alpha = 0.18f) else FrostCyan,
                    border = if (preview.allTracked) BorderStroke(1.dp, CompletedMint.copy(alpha = 0.6f)) else null,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("search_add_timeline_${preview.universeKey}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (preview.allTracked) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = null,
                            tint = if (preview.allTracked) CompletedMint else VoidBlack,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (preview.allTracked) "Open Timeline" else "Add to Timeline",
                            color = if (preview.allTracked) CompletedMint else VoidBlack,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
