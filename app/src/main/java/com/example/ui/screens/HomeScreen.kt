package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.design.NovaTabEase
import com.example.ui.design.NovaTabEnterMs
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.example.R
import com.example.data.local.VaultWorkView
import com.example.domain.FuzzySearchEngine
import com.example.domain.HomeStackEngine
import com.example.domain.HomeStackEntry
import com.example.domain.NovaTextUtils
import com.example.domain.StatusAutomationEngine
import com.example.domain.TrackingEngine
import com.example.ui.HomeFilterState
import com.example.ui.VaultStats
import com.example.ui.design.ChameleonColor
import com.example.ui.design.CounterHoldButton
import com.example.ui.design.ExpandingStatusChipRow
import com.example.ui.design.MediaFilterChipRow
import com.example.ui.design.NovaHaptics
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.NovaWordmark
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.statusAccentColor
import com.example.ui.design.tactilePressScale
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnHoldAmber
import com.example.ui.theme.Onyx
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimDim
import com.example.ui.theme.TabularCounterStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import org.json.JSONArray

@Composable
fun HomeScreen(
    allItems: List<VaultWorkView>,
    filter: HomeFilterState,
    stats: VaultStats,
    remindersOn: Boolean,
    dismissedReminders: Map<String, Long>,
    onMediaTypeChange: (String) -> Unit,
    onStatusChange: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (String) -> Unit,
    onToggleReorder: () -> Unit,
    onMoveOrder: (String, Int) -> Unit,
    onOpenDetails: (String) -> Unit,
    onOpenPlus: () -> Unit,
    onEditItem: (String) -> Unit,
    onStepProgress: (VaultWorkView, Int) -> Unit,
    onOpenMiniPad: (VaultWorkView) -> Unit,
    onSetStatus: (String, String) -> Unit,
    onTogglePin: (String) -> Unit,
    onDeleteItem: (VaultWorkView) -> Unit,
    onDismissReminder: (String) -> Unit,
    onGoToTimelines: () -> Unit,
    onGoToProfile: () -> Unit,
    onOpenStack: (HomeStackEntry.Stacked) -> Unit,
    onResolveMissingArtwork: (VaultWorkView) -> Unit = {},
    blueprintCatalog: com.example.domain.StoryBlueprintCatalog? = null,
    franchiseItemIds: Set<String> = emptySet(),
    onScopeChange: (String) -> Unit = {},
    onOpenUpcomingReleases: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var searchExpanded by remember { mutableStateOf(false) }
    var contextMenuItem by remember { mutableStateOf<VaultWorkView?>(null) }
    var lastContextMenuItem by remember { mutableStateOf<VaultWorkView?>(null) }
    if (contextMenuItem != null) {
        lastContextMenuItem = contextMenuItem
    }

    val tier = LocalNovaTier.current
    val view = LocalView.current
    val context = LocalContext.current
    val haptics = remember(context) { NovaHaptics(context) }

    // Carry Profile scope ("all", "personal", "franchise") into Home so counts align 1:1
    val scopeFiltered = remember(allItems, filter.scope, franchiseItemIds) {
        when (filter.scope) {
            "personal" -> allItems.filter { it.id !in franchiseItemIds }
            "franchise" -> allItems.filter { it.id in franchiseItemIds }
            else -> allItems
        }
    }
    // Filter media type next so status counts update honestly
    val mediaFiltered = remember(scopeFiltered, filter.mediaType) {
        if (filter.mediaType == "all") scopeFiltered else scopeFiltered.filter { it.mediaType == filter.mediaType }
    }
    val statusOrder = listOf("watching", "watchlist", "completed", "onhold", "dropped")
    val statusCounts = remember(mediaFiltered) {
        statusOrder.associateWith { st -> mediaFiltered.count { it.status == st } }
    }

    val mediaOrder = remember { listOf("all", "anime", "manga", "series", "movie") }
    var prevFilterPair by remember { mutableStateOf(filter.status to filter.mediaType) }
    val gridAlpha = remember { Animatable(1f) }
    val gridOffsetX = remember { Animatable(0f) }
    LaunchedEffect(filter.status, filter.mediaType) {
        val (prevStatus, prevMedia) = prevFilterPair
        if (prevStatus == filter.status && prevMedia == filter.mediaType) return@LaunchedEffect
        val dir = if (prevStatus != filter.status) {
            if (statusOrder.indexOf(filter.status) >= statusOrder.indexOf(prevStatus)) 1f else -1f
        } else {
            if (mediaOrder.indexOf(filter.mediaType) >= mediaOrder.indexOf(prevMedia)) 1f else -1f
        }
        prevFilterPair = filter.status to filter.mediaType
        gridAlpha.snapTo(0.32f)
        gridOffsetX.snapTo(dir * 20f)
        launch { gridAlpha.animateTo(1f, tween(NovaTabEnterMs, easing = NovaTabEase)) }
        launch { gridOffsetX.animateTo(0f, tween(NovaTabEnterMs, easing = NovaTabEase)) }
    }

    val displayedItems = remember(mediaFiltered, allItems, filter.status, filter.searchQuery) {
        if (filter.searchQuery.isNotBlank()) {
            allItems.filter { item ->
                val alts = runCatching {
                    val arr = JSONArray(item.altTitlesJson)
                    List(arr.length()) { arr.optString(it) }
                }.getOrDefault(emptyList())
                FuzzySearchEngine.matches(filter.searchQuery, item.title, alts)
            }
        } else {
            mediaFiltered.filter { it.status == filter.status }
        }
    }

    // Pure UI-layer franchise stacking strictly isolated within each of the 5 status sections.
    // Reorder mode on Watchlist temporarily flattens cards so up/down arrows move single items cleanly.
    val isManualReorder = filter.reorderMode && filter.status == "watchlist" && filter.searchQuery.isBlank()
    val effectiveSortMode = when {
        isManualReorder -> "manual"
        filter.sortMode == "az" -> "az"
        filter.sortMode == "added" -> "added"
        filter.sortMode == "progress" -> "recent"
        else -> "smart" // Default: highest Episodes watched -> Minutes watched -> most recently updated
    }
    val stackedEntries = remember(displayedItems, effectiveSortMode, isManualReorder, filter.status, blueprintCatalog) {
        if (isManualReorder) {
            val ordered = displayedItems.sortedWith(
                compareBy<VaultWorkView> { !it.pinned }
                    .thenBy { it.sortOrder }
                    .thenByDescending { it.updatedAt }
            )
            HomeStackEngine.build(
                items = ordered,
                sortMode = "manual",
                stackingEnabled = false,
                blueprintCatalog = blueprintCatalog
            ).sortedWith(compareBy<HomeStackEntry> { !it.isPinned }.thenBy { it.coverItem.sortOrder })
        } else {
            // Keep Watching unstacked for instant single-tap +1 / +15m;
            // stack Watchlist, Completed, On Hold, and Dropped at 2+ items per franchise.
            val stackThisTab = !filter.status.equals("watching", ignoreCase = true)
            HomeStackEngine.build(
                items = displayedItems,
                sortMode = effectiveSortMode,
                stackingEnabled = stackThisTab,
                blueprintCatalog = blueprintCatalog
            )
        }
    }

    // Hero card ("The Crown"): most recently progressed Watching item, or top Watchlist item
    val heroItem = remember(allItems) {
        allItems.filter { it.status == "watching" }.maxByOrNull { it.lastProgressAt }
            ?: allItems.filter { it.status == "watchlist" }.minByOrNull { it.sortOrder }
    }

    // Single actionable 7-day inactivity reminder (Blueprint D-13)
    val dueReminder = remember(allItems, remindersOn, dismissedReminders) {
        val now = NovaTextUtils.utcNowMs()
        allItems.firstOrNull {
            StatusAutomationEngine.shouldShowInactivityReminder(
                status = it.status,
                lastProgressAtUtc = it.lastProgressAt,
                dismissedUntilUtc = dismissedReminders[it.id],
                remindersEnabled = remindersOn,
                nowUtcMs = now
            )
        }
    }

    // Next 7 days upcoming drops (strictly 0–168h, active Watching/Reading/Watchlist)
    val sevenDayDrops = remember(allItems) {
        com.example.domain.UpcomingReleasesEngine.resolveSevenDayDrops(
            items = allItems,
            nowUtcMs = NovaTextUtils.utcNowMs()
        )
    }
    val nextDropEntry = sevenDayDrops.firstOrNull()
    val nextDropItem = nextDropEntry?.item

    // Status-aware one-line section summary (never shows "0 left" on Completed/Dropped)
    val sectionSummary = remember(displayedItems, stackedEntries, filter.status) {
        HomeStackEngine.formatSectionSummary(
            status = filter.status,
            items = displayedItems,
            entries = stackedEntries
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Header: NOVA wordmark + Local Fuzzy Search icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                NovaWordmark(sizeSp = 19)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                            searchExpanded = !searchExpanded
                            if (!searchExpanded) onSearchChange("")
                        },
                        modifier = Modifier.testTag("home_search_toggle")
                    ) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.cd_search),
                            tint = if (searchExpanded) FrostCyan else TextPrimary
                        )
                    }
                }
            }

            AnimatedVisibility(visible = searchExpanded) {
                SpatialGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(999.dp),
                    bright = true
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = FrostCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (filter.searchQuery.isEmpty()) {
                                Text("Search your Vault (typo tolerant)…", color = TextTertiary, fontSize = 14.sp)
                            }
                            BasicTextField(
                                value = filter.searchQuery,
                                onValueChange = onSearchChange,
                                singleLine = true,
                                textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp, fontFamily = InterFontFamily),
                                cursorBrush = SolidColor(FrostCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_search_input")
                            )
                        }
                    }
                }
            }

            // Full Empty Vault State
            if (allItems.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = FrostCyan,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.home_empty_title),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = PureWhite,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Your personal Vault stays private on this device and works 100% offline.",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = onOpenPlus,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FrostCyan, contentColor = VoidBlack),
                        modifier = Modifier
                            .heightIn(min = 50.dp)
                            .testTag("home_empty_add_button")
                    ) {
                        Text(stringResource(R.string.home_empty_action), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columnCount = when {
                        maxWidth >= 840.dp -> 4
                        maxWidth >= 600.dp -> 3
                        else -> 2
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 126.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // 2. Hero Card ("The Crown")
                        if (heroItem != null && filter.searchQuery.isBlank()) {
                            item(contentType = "crown_hero") {
                                CrownHeroCard(
                                    item = heroItem,
                                    onResume = { onOpenDetails(heroItem.id) },
                                    onResolveMissingArtwork = { onResolveMissingArtwork(heroItem) },
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                        }

                        // 3. Inline 7-day Inactivity Reminder Slot (Blueprint D-13)
                        if (dueReminder != null && filter.searchQuery.isBlank()) {
                            item(contentType = "reminder_banner") {
                                SpatialGlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    auroraAccent = OnHoldAmber
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = OnHoldAmber, modifier = Modifier.size(22.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Continue ${dueReminder.title}?",
                                                color = TextPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Quiet for 7+ days in Watching",
                                                color = TextSecondary,
                                                fontSize = 12.sp
                                            )
                                        }
                                        Surface(
                                            onClick = {
                                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                onDismissReminder(dueReminder.id)
                                            },
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                                Text(stringResource(R.string.action_dismiss), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 4. Bento Row: Wide Timeline preview + Square Stats box
                        if (filter.searchQuery.isBlank()) {
                            item(contentType = "bento_stats_row") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    SpatialGlassSurface(
                                        modifier = Modifier
                                            .weight(1.45f)
                                            .heightIn(min = 82.dp)
                                            .clickable { onOpenUpcomingReleases() }
                                            .testTag("home_timeline_card"),
                                        shape = RoundedCornerShape(18.dp),
                                        auroraAccent = FrostCyan
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("TIMELINE", color = FrostCyan, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
                                                if (sevenDayDrops.size > 1) {
                                                    Box(
                                                        modifier = Modifier
                                                            .background(Color(0x18C9D1DC), RoundedCornerShape(999.dp))
                                                            .border(0.5.dp, Color(0x30C9D1DC), RoundedCornerShape(999.dp))
                                                            .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                                    ) {
                                                        Text(
                                                            text = "• ${sevenDayDrops.size}",
                                                            color = TextSecondary,
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            style = TabularCounterStyle
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = nextDropItem?.title ?: "No upcoming drops",
                                                color = TextPrimary,
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = nextDropEntry?.let {
                                                    NovaTextUtils.formatRelativeCountdown(it.releaseAtUtcMs)
                                                } ?: "No drops this week",
                                                color = TextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    SpatialGlassSurface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 82.dp)
                                            .clickable { onGoToProfile() },
                                        shape = RoundedCornerShape(18.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("TODAY", color = CompletedMint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = NovaTextUtils.formatMinutes(stats.todayWatchMinutes),
                                                color = PureWhite,
                                                fontFamily = OutfitFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = "${allItems.size} in Vault",
                                                color = TextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 5. Media Chips
                        item(contentType = "media_filter_chips") {
                            MediaFilterChipRow(
                                options = listOf(
                                    "all" to "All",
                                    "anime" to "Anime",
                                    "manga" to "Manga",
                                    "series" to "Series",
                                    "movie" to "Movies"
                                ),
                                selectedKey = filter.mediaType,
                                onSelect = onMediaTypeChange
                            )
                        }

                        // 6. Expanding Status Chips with active count
                        item(contentType = "status_filter_chips") {
                            ExpandingStatusChipRow(
                                statuses = statusOrder,
                                counts = statusCounts,
                                selectedStatus = filter.status,
                                isMangaOnly = filter.mediaType == "manga",
                                onSelect = onStatusChange
                            )
                        }

                        // Dismissible scope chip carrying exact Profile item count (prevents stacked-card confusion)
                        if (filter.scope != "all") {
                            item(contentType = "scope_filter_chip") {
                                val scopeLabel = if (filter.scope == "franchise") "Franchises" else "Personal"
                                val activeCount = statusCounts[filter.status] ?: displayedItems.size
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            onScopeChange("all")
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = com.example.ui.theme.ChampagneGold.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, com.example.ui.theme.ChampagneGold.copy(alpha = 0.48f)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("home_scope_dismiss_chip")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "$scopeLabel · $activeCount",
                                                color = com.example.ui.theme.ChampagneGold,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Icon(
                                                imageVector = androidx.compose.material.icons.Icons.Rounded.Close,
                                                contentDescription = "Clear $scopeLabel filter",
                                                tint = com.example.ui.theme.ChampagneGold,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // One-line section summary + Sort / Reorder toggle
                        item(contentType = "section_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = sectionSummary,
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (filter.status == "watchlist" && filter.searchQuery.isBlank()) {
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            onToggleReorder()
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (filter.reorderMode) FrostCyan.copy(alpha = 0.2f) else GlassFillBright,
                                        border = BorderStroke(1.dp, if (filter.reorderMode) FrostCyan else GlassBorder),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = if (filter.reorderMode) FrostCyan else TextSecondary, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = if (filter.reorderMode) "Done" else "Reorder",
                                                color = if (filter.reorderMode) FrostCyan else TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                } else {
                                    val nextSort = when (filter.sortMode) {
                                        "updated" -> "az"
                                        "az" -> "added"
                                        "added" -> "progress"
                                        else -> "updated"
                                    }
                                    val sortLabel = when (filter.sortMode) {
                                        "az" -> "A–Z"
                                        "added" -> "Added"
                                        "progress" -> "Recent"
                                        else -> "Smart"
                                    }
                                    Surface(
                                        onClick = {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            onSortChange(nextSort)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = GlassFillBright,
                                        border = BorderStroke(1.dp, GlassBorder),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                            Text(sortLabel, color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        // 7. Virtualized Responsive Bento Grid (2 cols compact, 3-4 expanded)
                        if (stackedEntries.isEmpty()) {
                            item(contentType = "empty_state") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = gridAlpha.value
                                            translationX = gridOffsetX.value
                                        }
                                        .padding(horizontal = 24.dp, vertical = 40.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (filter.searchQuery.isNotBlank()) {
                                            "No Vault match for \"${filter.searchQuery}\""
                                        } else {
                                            "Nothing in ${filter.status.replaceFirstChar { it.uppercase() }} yet"
                                        },
                                        color = TextSecondary,
                                        fontSize = 15.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            val rows = stackedEntries.chunked(columnCount)
                            items(
                                count = rows.size,
                                key = { idx -> rows[idx].firstOrNull()?.entryKey ?: "row_$idx" },
                                contentType = { idx -> if (rows[idx].any { it is HomeStackEntry.Stacked }) "grid_row_stacked" else "grid_row_single" }
                            ) { rowIdx ->
                                val row = rows[rowIdx]
                                val hasStackInRow = row.any { it is HomeStackEntry.Stacked }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = gridAlpha.value
                                            translationX = gridOffsetX.value
                                        }
                                        .padding(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = if (hasStackInRow) 6.dp else 0.dp
                                        ),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    row.forEach { entry ->
                                        when (entry) {
                                            is HomeStackEntry.Single -> {
                                                val item = entry.item
                                                VaultBentoCard(
                                                    item = item,
                                                    reorderMode = isManualReorder,
                                                    onOpen = { onOpenDetails(item.id) },
                                                    onLongPress = {
                                                        haptics.thud(view, tier.hapticsEnabled, tier.activeTier)
                                                        contextMenuItem = item
                                                    },
                                                    onIncrement = { onStepProgress(item, 1) },
                                                    onDecrement = {
                                                        haptics.decrementTick(view, tier.hapticsEnabled, tier.activeTier)
                                                        onStepProgress(item, -1)
                                                    },
                                                    onOpenMiniPad = {
                                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                        onOpenMiniPad(item)
                                                    },
                                                    onMoveUp = {
                                                        haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                        onMoveOrder(item.id, -1)
                                                    },
                                                    onMoveDown = {
                                                        haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                                        onMoveOrder(item.id, 1)
                                                    },
                                                    onResolveMissingArtwork = { onResolveMissingArtwork(item) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            is HomeStackEntry.Stacked -> {
                                                StackedVaultBentoCard(
                                                    entry = entry,
                                                    onOpenStack = {
                                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                        onOpenStack(entry)
                                                    },
                                                    onLongPressCover = {
                                                        haptics.thud(view, tier.hapticsEnabled, tier.activeTier)
                                                        contextMenuItem = entry.coverItem
                                                    },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                    repeat(columnCount - row.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Long-press glass context menu overlay (Blueprint 3.3, replaces swipe-to-delete!)
        AnimatedVisibility(
            visible = contextMenuItem != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(130))
        ) {
            lastContextMenuItem?.let { item ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ScrimDim)
                        .clickable { contextMenuItem = null }
                        .testTag("context_menu_scrim"),
                    contentAlignment = Alignment.Center
                ) {
                    SpatialGlassSurface(
                        modifier = Modifier
                            .animateEnterExit(
                                enter = scaleIn(initialScale = 0.90f, animationSpec = tier.sheetSpringSpec()) + fadeIn(tween(140)),
                                exit = scaleOut(targetScale = 0.94f, animationSpec = tween(120)) + fadeOut(tween(110))
                            )
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
                            .clickable(onClick = {}),
                        shape = RoundedCornerShape(24.dp),
                        isSheetLayer = true
                    ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = item.title,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = PureWhite,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Quick Actions",
                            color = TextTertiary,
                            fontSize = 12.sp
                        )
                        ContextActionRow(Icons.Rounded.Edit, "Edit / Update", FrostCyan) {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            contextMenuItem = null
                            onEditItem(item.id)
                        }
                        ContextActionRow(Icons.Rounded.PushPin, if (item.pinned) "Unpin" else "Pin to Top", WatchlistGold) {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            contextMenuItem = null
                            onTogglePin(item.id)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            val isItemUnreleased = TrackingEngine.isUnreleased(
                                airingStatus = item.airingStatus,
                                isOngoing = item.isOngoing,
                                airedCount = item.airedCount,
                                total = item.primaryTotal,
                                releaseDate = item.releaseDate
                            )
                            listOf("watching", "completed", "onhold").forEach { st ->
                                val isBlockedStatus = isItemUnreleased || (st == "completed" && item.isOngoing && !item.isMovie)
                                val pillAccent = statusAccentColor(st)
                                Surface(
                                    onClick = {
                                        if (isBlockedStatus) {
                                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                        } else {
                                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                            contextMenuItem = null
                                        }
                                        onSetStatus(item.id, st)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = pillAccent.copy(alpha = if (isBlockedStatus) 0.06f else 0.14f),
                                    border = BorderStroke(1.dp, pillAccent.copy(alpha = if (isBlockedStatus) 0.18f else 0.4f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("context_status_$st")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = when (st) {
                                                "watching" -> com.example.domain.MediaTerminology.activeStatusShort(item.mediaType)
                                                "completed" -> "Done"
                                                else -> "Hold"
                                            },
                                            color = pillAccent.copy(alpha = if (isBlockedStatus) 0.38f else 1f),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        ContextActionRow(Icons.Rounded.DeleteOutline, "Move to Trash (60 days)", DroppedSoftRed) {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            contextMenuItem = null
                            onDeleteItem(item)
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ContextActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.1f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Text(label, color = if (accent == DroppedSoftRed) DroppedSoftRed else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CrownHeroCard(
    item: VaultWorkView,
    onResume: () -> Unit,
    onResolveMissingArtwork: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accent = ChameleonColor.parseHexOrNull(item.accentA) ?: FrostCyan
    val total = item.primaryTotal
    val progressFraction = if (total != null && total > 0) {
        (item.primaryProgress.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else 0.35f
    val nextNum = if (item.isMovie) 1 else item.primaryProgress + 1
    val ctaLabel = when (item.mediaType) {
        "manga" -> "Resume Ch $nextNum"
        "movie" -> if (item.status == "watching" && item.runtimeMin > 0) {
            "Resume · ${(item.runtimeMin - item.watchedMinutes).coerceAtLeast(0)}m left"
        } else "Open Details"
        else -> "Resume Ep $nextNum"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 176.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Onyx)
            .border(1.dp, GlassBorder, RoundedCornerShape(24.dp))
            .clickable(onClick = onResume)
            .testTag("home_crown_hero")
    ) {
        NovaPosterImage(
            title = item.title,
            posterUrlOrPath = item.backdropUrl ?: item.posterUrl,
            accentHexA = item.accentA,
            accentHexB = item.accentB,
            aspectRatioValue = 16f / 9f,
            shape = RoundedCornerShape(24.dp),
            targetWidthPx = 1080,
            targetHeightPx = 608,
            isVaultPersistent = true,
            onPrimaryLoadFailed = onResolveMissingArtwork,
            modifier = Modifier.matchParentSize()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xF0050508), Color(0xCC07070C), Color(0x5508080D))
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 176.dp)
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (item.status == "watching") "CONTINUE" else "UP NEXT",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = item.title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    color = PureWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    onClick = onResume,
                    shape = RoundedCornerShape(999.dp),
                    color = FrostCyan.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.7f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(modifier = Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                        Text(ctaLabel, color = PureWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        LinearProgressIndicator(
            progress = { progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .align(Alignment.BottomCenter),
            color = FrostCyan,
            trackColor = Color(0x33FFFFFF)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultBentoCard(
    item: VaultWorkView,
    reorderMode: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onIncrement: () -> Unit,
    onDecrement: () -> Unit,
    onOpenMiniPad: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onResolveMissingArtwork: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accent = statusAccentColor(item.status)
    val isUnreleased = TrackingEngine.isUnreleased(
        airingStatus = item.airingStatus,
        isOngoing = item.isOngoing,
        airedCount = item.airedCount,
        total = item.primaryTotal,
        releaseDate = item.releaseDate
    )
    val safeDisplayEpisode = if (isUnreleased) 0 else item.episode
    val safeDisplayChapter = if (isUnreleased) 0 else item.chapter
    val safeDisplayWatchedMin = if (isUnreleased) 0 else item.watchedMinutes
    val safeDisplayWatchCount = if (isUnreleased) 0 else item.watchCount
    val safeDisplayPrimary = if (isUnreleased) 0 else item.primaryProgress
    val counterText = TrackingEngine.formatCardCounter(
        mediaType = item.mediaType,
        season = item.season,
        episode = safeDisplayEpisode,
        totalEpisodes = item.totalEpisodes,
        chapter = safeDisplayChapter,
        volume = item.volume,
        totalChapters = item.totalChapters,
        watchCount = safeDisplayWatchCount,
        status = if (isUnreleased) "watchlist" else item.status,
        watchedMinutes = safeDisplayWatchedMin,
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
            progress = safeDisplayPrimary,
            total = item.primaryTotal,
            airedCount = effectiveAiredCount ?: item.airedCount,
            isOngoing = item.isOngoing,
            runtimeMin = item.runtimeMin,
            runtimeSource = item.runtimeSource,
            status = item.status
        )
    }
    val newEps = if (isUnreleased || item.isMovie) 0 else TrackingEngine.newAiredEpisodes(safeDisplayPrimary, effectiveAiredCount ?: item.airedCount, item.isOngoing)
    val total = item.primaryTotal
    val progressFraction = if (!isUnreleased && total != null && total > 0) (safeDisplayPrimary.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
    val isCompletedOrCap = !isUnreleased && if (item.isMovie) {
        item.status.equals("completed", ignoreCase = true) ||
            (item.runtimeMin > 0 && safeDisplayWatchedMin >= item.runtimeMin)
    } else {
        TrackingEngine.isAtCompletionCap(item.status, safeDisplayPrimary, item.primaryTotal, item.isOngoing)
    }
    val atAiredLimit = isUnreleased || (!item.isMovie &&
        TrackingEngine.isAtProgressCap(
            mediaType = item.mediaType,
            progress = safeDisplayPrimary,
            airedCount = item.airedCount,
            nextAiringEp = item.nextAiringEp,
            total = item.primaryTotal,
            isOngoing = item.isOngoing,
            airingStatus = item.airingStatus,
            releaseDate = item.releaseDate
        ))
    val isFinalStep = if (isUnreleased) false else if (item.isMovie) {
        item.runtimeMin > 0 && !isCompletedOrCap && (safeDisplayWatchedMin + 15) >= item.runtimeMin
    } else {
        !item.isOngoing && total != null && total > 0 && !isCompletedOrCap && (safeDisplayPrimary + 1) >= total
    }

    SpatialGlassSurface(
        modifier = modifier.testTag("vault_card_${item.id}"),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column {
            // Poster + title area ONLY opens Details / context menu — strictly isolated from +/- controls!
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
                    .testTag("vault_card_open_${item.id}")
            ) {
                NovaPosterImage(
                    title = item.title,
                    posterUrlOrPath = item.posterUrl,
                    accentHexA = item.accentA,
                    accentHexB = item.accentB,
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    targetWidthPx = 520,
                    targetHeightPx = 780,
                    isVaultPersistent = true,
                    onPrimaryLoadFailed = onResolveMissingArtwork,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.pinned || newEps > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (item.pinned) {
                            Surface(shape = CircleShape, color = Color(0xBB0A0A10)) {
                                Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = WatchlistGold, modifier = Modifier.padding(5.dp).size(12.dp))
                            }
                        } else Spacer(Modifier.width(1.dp))
                        if (newEps > 0) {
                            Surface(shape = RoundedCornerShape(999.dp), color = FrostCyan) {
                                Text(
                                    "$newEps new",
                                    color = VoidBlack,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE806060A))))
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = item.title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        color = PureWhite,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (progressFraction != null) {
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = accent,
                    trackColor = Color(0x22FFFFFF)
                )
            }

            // Counter, time left, and isolated -1 / +1 controls
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenMiniPad)
                        .padding(vertical = 4.dp)
                        .testTag("counter_tap_${item.id}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = counterText,
                            style = TabularCounterStyle,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = timeLeftText,
                            color = TextTertiary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (reorderMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconButton(onClick = onMoveUp) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = FrostCyan, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onMoveDown) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = FrostCyan, modifier = Modifier.size(18.dp))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val decInteraction = remember { MutableInteractionSource() }
                        val decPressed by decInteraction.collectIsPressedAsState()
                        val canDecrement = !isUnreleased && if (item.isMovie) safeDisplayWatchedMin > 0 || item.status.equals("completed", ignoreCase = true) else safeDisplayPrimary > 0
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
                                .testTag("decrement_${item.id}"),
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
                        Spacer(Modifier.width(8.dp))
                        if (isCompletedOrCap) {
                            Surface(
                                onClick = onOpen,
                                shape = RoundedCornerShape(16.dp),
                                color = CompletedMint.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, CompletedMint.copy(alpha = 0.42f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .weight(1f)
                                    .testTag("completed_details_${item.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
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
                                testTag = "increment_${item.id}",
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
        }
    }
}
