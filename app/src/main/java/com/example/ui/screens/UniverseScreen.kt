package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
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
import com.example.ui.UniverseState
import com.example.ui.design.ChameleonColor
import com.example.ui.design.MediaFilterChipRow
import com.example.ui.design.NovaHaptics
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.NovaWordmark
import com.example.ui.design.PulsingLiveDot
import com.example.ui.design.SkeletonGloss
import com.example.ui.design.SpatialGlassSurface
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
    val listState = rememberLazyListState()
    val vaultMap = vaultItems.associateBy { "${it.source}:${it.providerId}" }
    val categories = listOf(
        "all" to "All",
        "movies" to "Movies",
        "anime" to "Anime",
        "series" to "Series",
        "manga" to "Manga"
    )

    // Infinite scroll paging near bottom (Blueprint 10.6: pages of 20)
    LaunchedEffect(listState.firstVisibleItemIndex, state.trending.size) {
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (!state.isLoading && !state.isLoadingMore && state.trending.isNotEmpty() &&
            lastVisible >= (state.trending.size / 2) + 2 && state.searchQuery.isBlank()
        ) {
            onLoadMore()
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

        when {
            // Live text-only search results (Blueprint 3.4: zero image lag while typing!)
            state.searchQuery.trim().length >= 2 -> {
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
                                            Text(
                                                text = item.mediaType.replaceFirstChar { it.uppercase() },
                                                color = FrostCyan,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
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
                                    IconButton(onClick = { onQuickAdd(item) }) {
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
            state.isOffline -> {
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

            // Honest notice when Series category is picked without TMDB key configured
            state.selectedCategory == "series" && !state.tmdbConfigured && !state.isLoading -> {
                EmptyUniverseState(
                    title = "Live-action series need an optional TMDB key.",
                    subtitle = "Add TMDB_API_KEY in the AI Studio Secrets panel, or create any series right now as a Custom Card.",
                    actionText = "Create Custom Series",
                    onAction = onCreateCustom
                )
            }

            // Loading Skeleton Gloss (NO spinners anywhere!)
            state.isLoading -> {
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
                            val view = LocalView.current
                            val context = LocalContext.current
                            val haptics = androidx.compose.runtime.remember(context) { NovaHaptics(context) }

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
                                    onQuickAdd = { onQuickAdd(item) },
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

                    // Bento Rail: Trending Now
                    if (state.trending.size > 1) {
                        item {
                            SectionHeader("Trending Now", "Live feed")
                            Spacer(Modifier.height(10.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(state.trending.drop(1).take(12), key = { "tr_${it.source}:${it.providerId}" }) { item ->
                                    UniversePosterCard(
                                        summary = item,
                                        inVaultItem = vaultMap["${item.source}:${item.providerId}"],
                                        onOpen = { onOpenSummary(item) },
                                        onQuickAdd = { onQuickAdd(item) },
                                        modifier = Modifier.width(142.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bento Rail: Upcoming / Airing
                    if (state.upcoming.isNotEmpty()) {
                        item {
                            SectionHeader(
                                if (state.selectedCategory == "manga") "Publishing Now" else "Upcoming Releases",
                                "Next drops"
                            )
                            Spacer(Modifier.height(10.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(state.upcoming, key = { "up_${it.source}:${it.providerId}" }) { item ->
                                    UniversePosterCard(
                                        summary = item,
                                        inVaultItem = vaultMap["${item.source}:${item.providerId}"],
                                        onOpen = { onOpenSummary(item) },
                                        onQuickAdd = { onQuickAdd(item) },
                                        modifier = Modifier.width(142.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bento Discovery Grid (remaining paginated items)
                    val gridItems = state.trending.drop(6)
                    if (gridItems.isNotEmpty()) {
                        item {
                            SectionHeader("Explore More", "${state.trending.size} titles")
                        }
                        val chunked = gridItems.chunked(2)
                        items(chunked.size) { rowIdx ->
                            val row = chunked[rowIdx]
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
                                        onQuickAdd = { onQuickAdd(item) },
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

@Composable
fun UniversePosterCard(
    summary: UnifiedMediaSummary,
    inVaultItem: MediaItemEntity?,
    onOpen: () -> Unit,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier,
    isHero: Boolean = false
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
                    Text(
                        text = buildString {
                            append(summary.mediaType.replaceFirstChar { it.uppercase() })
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
