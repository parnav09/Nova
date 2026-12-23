package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.TagEntity
import com.example.domain.CanonicalGenreNormalizer
import com.example.domain.FranchiseTagHub
import com.example.domain.FranchiseTagHubBuilder
import com.example.domain.SmartTagFilterEngine
import com.example.domain.StoryBlueprintCatalog
import com.example.domain.TagFilterMode
import com.example.domain.TagSortOption
import com.example.domain.TagVisualMeta
import com.example.domain.TagsScreenModel
import com.example.ui.design.ChameleonColor
import com.example.ui.design.FranchiseLogoBadge
import com.example.ui.design.NovaEmblemBadge
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack

private val TagsCardSurface = Color(0xFF0F1016)
private val TagsCardBorder = Color(0x18FFFFFF)
private val TagsChipSurface = Color(0xFF13151E)
private val TagsChipBorder = Color(0x1CFFFFFF)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagsHubSection(
    allItems: List<MediaItemEntity>,
    tags: List<TagEntity>,
    itemTags: List<ItemTagEntity>,
    blueprintCatalog: StoryBlueprintCatalog,
    franchiseLogos: Map<String, String>,
    onOpenDetails: (String) -> Unit,
    onOpenSuperTag: (String) -> Unit,
    onOpenTimelineByKey: (String) -> Unit,
    precomputedModel: TagsScreenModel? = null,
    userCreatedTagNamesLower: Set<String> = emptySet(),
    onRenameTag: (String, String) -> Unit = { _, _ -> },
    onMergeTag: (String, String, String) -> Unit = { _, _, _ -> },
    onDeleteTag: (String, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    // Inline Franchise Hub expansion & scoped controls
    var expandedFranchiseKey by remember { mutableStateOf<String?>(null) }
    var hubSelectedFormat by remember { mutableStateOf<String?>(null) }
    var hubSelectedTagIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var hubFilterMode by remember { mutableStateOf(TagFilterMode.AND) }
    var hubSortOption by remember { mutableStateOf(TagSortOption.RECENT) }
    var hubShowAllMatches by remember { mutableStateOf(false) }

    // Personal Vault (default) vs Show All toggle + independent Format/Tag controls
    var globalScopeAll by remember { mutableStateOf(false) }
    var globalSelectedFormat by remember { mutableStateOf<String?>(null) }
    var globalSelectedTagIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var globalFilterMode by remember { mutableStateOf(TagFilterMode.AND) }
    var globalSortOption by remember { mutableStateOf(TagSortOption.RECENT) }

    // Obsidian Glass Tag Manager modal state
    var managingTagId by remember { mutableStateOf<String?>(null) }
    var showTagManagerPicker by remember { mutableStateOf(false) }

    LaunchedEffect(tags) {
        val valid = tags.map { it.id }.toSet()
        if (globalSelectedTagIds.any { it !in valid }) {
            globalSelectedTagIds = globalSelectedTagIds.intersect(valid)
        }
        if (hubSelectedTagIds.any { it !in valid }) {
            hubSelectedTagIds = hubSelectedTagIds.intersect(valid)
        }
    }

    val model = precomputedModel ?: remember(allItems, tags, itemTags, blueprintCatalog, userCreatedTagNamesLower) {
        FranchiseTagHubBuilder.build(
            allItems = allItems,
            allTags = tags,
            itemTags = itemTags,
            blueprintCatalog = blueprintCatalog,
            userCreatedTagNamesLower = userCreatedTagNamesLower
        )
    }

    val globalScopeItems = remember(allItems, model.personalItems, globalScopeAll) {
        if (globalScopeAll) allItems.filter { it.status != "dropped" } else model.personalItems.filter { it.status != "dropped" }
    }
    val globalFormatCounts = remember(globalScopeItems) {
        FranchiseTagHubBuilder.formatCountsForScope(globalScopeItems)
    }
    val globalTagEntities = remember(model.studioGenreCustomTags) {
        model.studioGenreCustomTags.map { it.first }
    }
    val globalFilterResult = remember(
        globalScopeItems,
        globalTagEntities,
        itemTags,
        globalSelectedTagIds,
        globalFilterMode,
        globalSortOption,
        globalSelectedFormat
    ) {
        SmartTagFilterEngine.filterAndSort(
            allItems = globalScopeItems,
            allTags = globalTagEntities,
            itemTags = itemTags,
            selectedTagIds = globalSelectedTagIds,
            mode = globalFilterMode,
            sort = globalSortOption,
            mediaTypeFilter = globalSelectedFormat
        )
    }

    // Only show tags that exist inside the current scope (or are currently selected)
    val visibleGlobalTags = remember(model.studioGenreCustomTags, globalFilterResult.dynamicCountsByTagId, globalSelectedTagIds) {
        model.studioGenreCustomTags
            .filter { (tag, _) -> (globalFilterResult.dynamicCountsByTagId[tag.id] ?: 0) > 0 || tag.id in globalSelectedTagIds }
            .sortedWith(
                compareByDescending<Pair<TagEntity, TagVisualMeta>> { globalFilterResult.dynamicCountsByTagId[it.first.id] ?: 0 }
                    .thenBy { it.first.name.lowercase() }
            )
    }

    if (allItems.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Rounded.LocalOffer,
                contentDescription = null,
                tint = FrostCyan.copy(alpha = 0.6f),
                modifier = Modifier.size(44.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "No tags yet",
                fontFamily = OutfitFontFamily,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = PureWhite,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Add any franchise timeline, anime, movie, or series to unlock smart Franchise Hubs and clean genre filtering.",
                color = TextSecondary,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. FRANCHISES & EMBLEMS — Dynamic Blueprint-Matched Hubs with Inline Expansion
        if (model.franchiseHubs.isNotEmpty()) {
            item(key = "section_franchises_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "FRANCHISES & EMBLEMS",
                        color = TextTertiary,
                        fontFamily = InterFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    )
                    Text(
                        text = "${model.franchiseHubs.size} ${if (model.franchiseHubs.size == 1) "hub" else "hubs"}",
                        color = TextTertiary,
                        fontFamily = InterFontFamily,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            items(model.franchiseHubs, key = { "hub_${it.franchiseKey}" }) { hub ->
                val isExpanded = expandedFranchiseKey == hub.franchiseKey
                val hubAccent = ChameleonColor.parseHexOrNull(hub.accentHex) ?: FrostCyan
                val resolvedLogo = hub.blueprint?.logoUrl?.takeIf { it.isNotBlank() }
                    ?: franchiseLogos[hub.franchiseKey.lowercase()]
                    ?: franchiseLogos[hub.franchiseName.lowercase()]
                    ?: hub.blueprint?.let { franchiseLogos[it.name.lowercase()] ?: franchiseLogos[it.key.lowercase()] }

                FranchiseHubInlineCard(
                    hub = hub,
                    logoUrl = resolvedLogo,
                    accentColor = hubAccent,
                    isExpanded = isExpanded,
                    itemTags = itemTags,
                    selectedFormat = if (isExpanded) hubSelectedFormat else null,
                    selectedTagIds = if (isExpanded) hubSelectedTagIds else emptySet(),
                    filterMode = hubFilterMode,
                    sortOption = hubSortOption,
                    showAllMatches = hubShowAllMatches,
                    onToggleExpand = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        if (isExpanded) {
                            expandedFranchiseKey = null
                        } else {
                            expandedFranchiseKey = hub.franchiseKey
                            hubSelectedFormat = null
                            hubSelectedTagIds = emptySet()
                            hubShowAllMatches = false
                        }
                    },
                    onSelectFormat = { fmt ->
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        hubSelectedFormat = if (hubSelectedFormat == fmt) null else fmt
                    },
                    onToggleTag = { tid ->
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        hubSelectedTagIds = if (tid in hubSelectedTagIds) hubSelectedTagIds - tid else hubSelectedTagIds + tid
                    },
                    onModeChange = { m ->
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        hubFilterMode = m
                    },
                    onCycleSort = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        hubSortOption = hubSortOption.next()
                    },
                    onClearFilters = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        hubSelectedFormat = null
                        hubSelectedTagIds = emptySet()
                    },
                    onToggleShowAllMatches = {
                        hubShowAllMatches = !hubShowAllMatches
                    },
                    onOpenTimeline = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onOpenTimelineByKey(hub.franchiseKey)
                    },
                    onOpenOverview = {
                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                        onOpenSuperTag("franchise:${hub.franchiseKey}")
                    },
                    onOpenDetails = onOpenDetails,
                    onLongPressTag = { tid ->
                        haptics.thud(view, tier.hapticsEnabled, tier.activeTier)
                        managingTagId = tid
                    }
                )
            }
        }

        // 2. PERSONAL VAULT / ALL VAULT TITLES — Separated cleanly with toggle
        item(key = "section_personal_header") {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (globalScopeAll) "ALL VAULT TITLES" else "PERSONAL VAULT",
                        color = TextTertiary,
                        fontFamily = InterFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    )
                    Text(
                        text = "${globalScopeItems.size} ${if (globalScopeItems.size == 1) "title" else "titles"}",
                        color = TextTertiary.copy(alpha = 0.8f),
                        fontFamily = InterFontFamily,
                        fontSize = 10.5.sp
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .drawBehind {
                            val visH = 30.dp.toPx()
                            val top = (size.height - visH) / 2f
                            val cr = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                            drawRoundRect(
                                color = TagsChipSurface,
                                topLeft = Offset(0f, top),
                                size = Size(size.width, visH),
                                cornerRadius = cr
                            )
                            drawRoundRect(
                                color = TagsChipBorder,
                                topLeft = Offset(0f, top),
                                size = Size(size.width, visH),
                                cornerRadius = cr,
                                style = Stroke(width = 0.75.dp.toPx())
                            )
                        }
                        .padding(horizontal = 3.dp)
                        .testTag("tags_scope_toggle")
                ) {
                    listOf(false to "Personal", true to "Show All").forEach { (isAll, label) ->
                        val active = globalScopeAll == isAll
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    globalScopeAll = isAll
                                    if (!isAll) {
                                        globalSelectedFormat = globalSelectedFormat?.takeIf { it in globalFormatCounts }
                                    }
                                }
                                .drawBehind {
                                    if (active) {
                                        val visH = 24.dp.toPx()
                                        val top = (size.height - visH) / 2f
                                        val cr = CornerRadius(6.5.dp.toPx(), 6.5.dp.toPx())
                                        drawRoundRect(
                                            color = Color(0xFF1A2230),
                                            topLeft = Offset(0f, top),
                                            size = Size(size.width, visH),
                                            cornerRadius = cr
                                        )
                                        drawRoundRect(
                                            color = FrostCyan.copy(alpha = 0.36f),
                                            topLeft = Offset(0f, top),
                                            size = Size(size.width, visH),
                                            cornerRadius = cr,
                                            style = Stroke(width = 0.6.dp.toPx())
                                        )
                                    }
                                }
                                .padding(horizontal = 10.dp)
                                .testTag(if (isAll) "tags_scope_all" else "tags_scope_personal"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (active) PureWhite else TextTertiary,
                                fontFamily = InterFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Dedicated FORMATS row above genres (Cinema, Series, Anime, Manga)
        if (globalFormatCounts.isNotEmpty()) {
            item(key = "personal_formats_row") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "FORMATS",
                        color = TextTertiary,
                        fontFamily = InterFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    )
                    FormatFilterRow(
                        formatCounts = globalFormatCounts,
                        totalCount = globalScopeItems.size,
                        selectedFormat = globalSelectedFormat,
                        accentColor = FrostCyan,
                        tagPrefix = "global_format",
                        onSelectFormat = { fmt ->
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            globalSelectedFormat = fmt
                        }
                    )
                }
            }
        }

        // Filter Bar for AND / OR / Sort / Clear
        item(key = "personal_filter_bar") {
            TagFilterControlBar(
                matchCount = globalFilterResult.matchingItems.size,
                selectedCount = globalSelectedTagIds.size + if (globalSelectedFormat != null) 1 else 0,
                hasSelection = globalSelectedTagIds.isNotEmpty() || globalSelectedFormat != null,
                filterMode = globalFilterMode,
                sortOption = globalSortOption,
                accentColor = FrostCyan,
                tagPrefix = "tags",
                onModeChange = { m ->
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    globalFilterMode = m
                },
                onCycleSort = {
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    globalSortOption = globalSortOption.next()
                },
                onClear = {
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    globalSelectedFormat = null
                    globalSelectedTagIds = emptySet()
                }
            )
        }

        // STUDIOS, GENRES & CUSTOM cloud (deduplicated canonical genres + studios + user tags)
        item(key = "section_genres_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "STUDIOS, GENRES & CUSTOM",
                    color = TextTertiary,
                    fontFamily = InterFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp
                )
                if (model.studioGenreCustomTags.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .clickable {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                showTagManagerPicker = true
                            }
                            .drawBehind {
                                val visH = 28.dp.toPx()
                                val top = (size.height - visH) / 2f
                                val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                drawRoundRect(
                                    color = TagsChipSurface,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, visH),
                                    cornerRadius = cr
                                )
                                drawRoundRect(
                                    color = TagsChipBorder,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, visH),
                                    cornerRadius = cr,
                                    style = Stroke(width = 0.75.dp.toPx())
                                )
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("tags_manage_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Manage tags",
                                tint = FrostCyan.copy(alpha = 0.85f),
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Manage",
                                color = TextSecondary,
                                fontFamily = InterFontFamily,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (visibleGlobalTags.isEmpty()) {
            item(key = "personal_tags_empty") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TagsCardSurface,
                    border = BorderStroke(0.75.dp, TagsCardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (globalScopeAll) "No genre or custom tags yet" else "No standalone Vault tags yet",
                            color = PureWhite,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (globalScopeAll) {
                                "Add titles from Search to populate canonical genres."
                            } else {
                                "Your titles belong to Franchise Hubs above. Toggle Show All to browse every tag together."
                            },
                            color = TextSecondary,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            item(key = "personal_tags_cloud") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    visibleGlobalTags.forEach { (tag, visual) ->
                        val tagColor = ChameleonColor.parseHexOrNull(tag.colorHex)
                            ?: ChameleonColor.parseHexOrNull(visual.accentHex)
                            ?: FrostCyan
                        val selected = tag.id in globalSelectedTagIds
                        val count = globalFilterResult.dynamicCountsByTagId[tag.id] ?: 0
                        val dimmed = globalSelectedTagIds.isNotEmpty() && !selected && count == 0 && globalFilterMode == TagFilterMode.AND
                        TagChipPill(
                            label = tag.name,
                            count = count,
                            accentColor = tagColor,
                            selected = selected,
                            dimmed = dimmed,
                            visual = visual,
                            testTagId = "tag_chip_${tag.id}",
                            onClick = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                globalSelectedTagIds = if (selected) globalSelectedTagIds - tag.id else globalSelectedTagIds + tag.id
                            },
                            onLongClick = {
                                haptics.thud(view, tier.hapticsEnabled, tier.activeTier)
                                managingTagId = tag.id
                            }
                        )
                    }
                }
            }
        }

        // Filtered results for Personal Vault / Show All
        if (globalSelectedTagIds.isNotEmpty() || globalSelectedFormat != null) {
            val matching = globalFilterResult.matchingItems
            val singleSelectedTag = if (globalSelectedTagIds.size == 1 && globalSelectedFormat == null) {
                globalTagEntities.firstOrNull { it.id == globalSelectedTagIds.first() }
            } else null

            item(key = "personal_results_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = singleSelectedTag?.name
                                ?: globalSelectedFormat?.let { CanonicalGenreNormalizer.formatLabelFor(it) }
                                ?: "Combined Filter (${globalFilterMode.label})",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = PureWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val typeBreakdown = globalFilterResult.countByMediaType.entries.joinToString(" · ") { (t, c) ->
                            "${CanonicalGenreNormalizer.formatLabelFor(t)} $c"
                        }
                        if (typeBreakdown.isNotBlank()) {
                            Text(typeBreakdown, color = TextSecondary, fontSize = 11.sp)
                        }
                    }
                    if (singleSelectedTag != null) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .clickable { onOpenSuperTag(singleSelectedTag.id) }
                                .drawBehind {
                                    val visH = 28.dp.toPx()
                                    val top = (size.height - visH) / 2f
                                    val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                    drawRoundRect(
                                        color = FrostCyan.copy(alpha = 0.12f),
                                        topLeft = Offset(0f, top),
                                        size = Size(size.width, visH),
                                        cornerRadius = cr
                                    )
                                    drawRoundRect(
                                        color = FrostCyan.copy(alpha = 0.36f),
                                        topLeft = Offset(0f, top),
                                        size = Size(size.width, visH),
                                        cornerRadius = cr,
                                        style = Stroke(width = 0.75.dp.toPx())
                                    )
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("open_super_tag_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Open Super Tag",
                                color = FrostCyan,
                                fontFamily = InterFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (matching.isEmpty()) {
                item(key = "personal_results_empty") {
                    EmptyFilterRecoveryCard(
                        onSwitchToOr = { globalFilterMode = TagFilterMode.OR },
                        onClear = {
                            globalSelectedFormat = null
                            globalSelectedTagIds = emptySet()
                        }
                    )
                }
            } else {
                items(matching, key = { "personal_match_${it.id}" }) { item ->
                    CompactTagResultCard(item = item, onOpenDetails = onOpenDetails)
                }
            }
        }
    }

    // Tag picker dialog triggered by "Manage" pill
    if (showTagManagerPicker) {
        AlertDialog(
            onDismissRequest = { showTagManagerPicker = false },
            containerColor = Color(0xF511121A),
            titleContentColor = PureWhite,
            textContentColor = TextSecondary,
            title = {
                Text(
                    "Manage Tags",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = PureWhite
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Tap any tag to rename, merge into another tag, or delete. Tip: long-press any tag pill for quick editing.",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        model.studioGenreCustomTags.forEach { (tag, visual) ->
                            val c = ChameleonColor.parseHexOrNull(tag.colorHex)
                                ?: ChameleonColor.parseHexOrNull(visual.accentHex)
                                ?: FrostCyan
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        showTagManagerPicker = false
                                        managingTagId = tag.id
                                    }
                                    .drawBehind {
                                        val visH = 30.dp.toPx()
                                        val top = (size.height - visH) / 2f
                                        val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                        drawRoundRect(
                                            color = TagsChipSurface,
                                            topLeft = Offset(0f, top),
                                            size = Size(size.width, visH),
                                            cornerRadius = cr
                                        )
                                        drawRoundRect(
                                            color = c.copy(alpha = 0.35f),
                                            topLeft = Offset(0f, top),
                                            size = Size(size.width, visH),
                                            cornerRadius = cr,
                                            style = Stroke(width = 0.75.dp.toPx())
                                        )
                                    }
                                    .padding(horizontal = 12.dp)
                                    .testTag("manage_pick_tag_${tag.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tag.name,
                                    color = PureWhite,
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showTagManagerPicker = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close", color = FrostCyan, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Tag Editor Dialog (Rename / Merge / Delete)
    val managedTag = managingTagId?.let { tid -> tags.firstOrNull { it.id == tid } }
    if (managedTag != null) {
        val otherTags = remember(model.studioGenreCustomTags, managedTag.id) {
            model.studioGenreCustomTags.map { it.first }.filter { it.id != managedTag.id }
        }
        TagManagerDialog(
            tag = managedTag,
            otherTags = otherTags,
            onDismiss = { managingTagId = null },
            onRename = { newName ->
                onRenameTag(managedTag.id, newName)
                managingTagId = null
            },
            onMergeInto = { dest ->
                onMergeTag(managedTag.id, dest.id, dest.name)
                globalSelectedTagIds = globalSelectedTagIds - managedTag.id
                hubSelectedTagIds = hubSelectedTagIds - managedTag.id
                managingTagId = null
            },
            onDelete = {
                onDeleteTag(managedTag.id, managedTag.name)
                globalSelectedTagIds = globalSelectedTagIds - managedTag.id
                hubSelectedTagIds = hubSelectedTagIds - managedTag.id
                managingTagId = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FranchiseHubInlineCard(
    hub: FranchiseTagHub,
    logoUrl: String?,
    accentColor: Color,
    isExpanded: Boolean,
    itemTags: List<ItemTagEntity>,
    selectedFormat: String?,
    selectedTagIds: Set<String>,
    filterMode: TagFilterMode,
    sortOption: TagSortOption,
    showAllMatches: Boolean,
    onToggleExpand: () -> Unit,
    onSelectFormat: (String?) -> Unit,
    onToggleTag: (String) -> Unit,
    onModeChange: (TagFilterMode) -> Unit,
    onCycleSort: () -> Unit,
    onClearFilters: () -> Unit,
    onToggleShowAllMatches: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenOverview: () -> Unit,
    onOpenDetails: (String) -> Unit,
    onLongPressTag: (String) -> Unit = {}
) {
    val tier = LocalNovaTier.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = if (tier.allowTabSlide) tier.motionSpec() else tween(120),
        label = "hub_chevron_${hub.franchiseKey}"
    )
    val formatSummary = remember(hub.formatCounts) {
        hub.formatCounts.entries.joinToString(" · ") { (fmt, count) ->
            "${count} ${CanonicalGenreNormalizer.formatLabelFor(fmt)}"
        }
    }
    val progressFraction = if (hub.totalCount > 0) hub.completedCount.toFloat() / hub.totalCount.toFloat() else 0f

    val hubTagEntities = remember(hub.subTags) { hub.subTags.map { it.first } }
    val hubResult = remember(
        hub.items,
        hubTagEntities,
        itemTags,
        selectedTagIds,
        filterMode,
        sortOption,
        selectedFormat,
        isExpanded
    ) {
        if (!isExpanded) null
        else SmartTagFilterEngine.filterAndSort(
            allItems = hub.items,
            allTags = hubTagEntities,
            itemTags = itemTags,
            selectedTagIds = selectedTagIds,
            mode = filterMode,
            sort = sortOption,
            mediaTypeFilter = selectedFormat
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = TagsCardSurface,
        border = BorderStroke(0.75.dp, if (isExpanded) accentColor.copy(alpha = 0.28f) else TagsCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("franchise_hub_${hub.franchiseKey}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Hub header row (48.dp+ touch target)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!logoUrl.isNullOrBlank()) {
                    FranchiseLogoBadge(
                        franchiseName = hub.franchiseName,
                        logoUrl = logoUrl,
                        emblem = hub.emblem,
                        monogram = hub.monogram,
                        accentColor = accentColor,
                        height = 32.dp
                    )
                } else {
                    NovaEmblemBadge(
                        emblem = hub.emblem,
                        monogram = hub.monogram,
                        accentColor = accentColor,
                        size = 36.dp,
                        circular = true
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = hub.franchiseName,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            if (formatSummary.isNotBlank()) append(formatSummary)
                            append(" · ${hub.completedCount}/${hub.totalCount} done")
                        },
                        color = TextSecondary,
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = accentColor.copy(alpha = 0.10f),
                    border = BorderStroke(0.5.dp, accentColor.copy(alpha = 0.28f))
                ) {
                    Text(
                        text = "${hub.totalCount}",
                        color = accentColor,
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse ${hub.franchiseName}" else "Expand ${hub.franchiseName}",
                    tint = if (isExpanded) accentColor else TextTertiary,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation)
                )
            }

            // Slim 2.dp franchise completion bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x14FFFFFF))
            ) {
                if (progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                            .height(2.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(accentColor)
                    )
                }
            }

            Spacer(Modifier.height(if (isExpanded) 6.dp else 10.dp))

            // Inline Expanded Obsidian Hub Panel
            AnimatedVisibility(
                visible = isExpanded,
                enter = if (tier.allowTabSlide) fadeIn(tier.motionSpec()) + expandVertically(tier.motionSpec()) else fadeIn(tween(140)),
                exit = if (tier.allowTabSlide) fadeOut(tween(120)) + shrinkVertically(tween(160)) else fadeOut(tween(100))
            ) {
                val res = hubResult
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Compact hub shortcut chips (32.dp visual inside 48.dp touch target)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenTimeline)
                                .drawBehind {
                                    val visH = 32.dp.toPx()
                                    val top = (size.height - visH) / 2f
                                    val cr = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                                    drawRoundRect(
                                        color = accentColor.copy(alpha = 0.12f),
                                        topLeft = Offset(0f, top),
                                        size = Size(size.width, visH),
                                        cornerRadius = cr
                                    )
                                    drawRoundRect(
                                        color = accentColor.copy(alpha = 0.34f),
                                        topLeft = Offset(0f, top),
                                        size = Size(size.width, visH),
                                        cornerRadius = cr,
                                        style = Stroke(width = 0.75.dp.toPx())
                                    )
                                }
                                .padding(horizontal = 10.dp)
                                .testTag("hub_open_timeline_${hub.franchiseKey}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Timeline, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Open Timeline", color = PureWhite, fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onOpenOverview)
                                .drawBehind {
                                    val visH = 32.dp.toPx()
                                    val top = (size.height - visH) / 2f
                                    val cr = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                                    drawRoundRect(
                                        color = TagsChipSurface,
                                        topLeft = Offset(0f, top),
                                        size = Size(size.width, visH),
                                        cornerRadius = cr
                                    )
                                    drawRoundRect(
                                        color = TagsChipBorder,
                                        topLeft = Offset(0f, top),
                                        size = Size(size.width, visH),
                                        cornerRadius = cr,
                                        style = Stroke(width = 0.75.dp.toPx())
                                    )
                                }
                                .padding(horizontal = 10.dp)
                                .testTag("hub_open_overview_${hub.franchiseKey}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Full Overview", color = TextPrimaryOrWhite, fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            }
                        }
                    }

                    // Scoped Format Row
                    if (hub.formatCounts.size >= 1) {
                        FormatFilterRow(
                            formatCounts = hub.formatCounts,
                            totalCount = hub.totalCount,
                            selectedFormat = selectedFormat,
                            accentColor = accentColor,
                            tagPrefix = "hub_${hub.franchiseKey}_format",
                            fadeColor = TagsCardSurface,
                            onSelectFormat = onSelectFormat
                        )
                    }

                    // Scoped Sub-Tags cloud
                    if (hub.subTags.isNotEmpty() && res != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "SUB-TAGS IN ${hub.franchiseName.uppercase()}",
                                color = TextTertiary,
                                fontFamily = InterFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.6.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                hub.subTags.forEach { (tag, visual) ->
                                    val count = res.dynamicCountsByTagId[tag.id] ?: 0
                                    val selected = tag.id in selectedTagIds
                                    val dimmed = selectedTagIds.isNotEmpty() && !selected && count == 0 && filterMode == TagFilterMode.AND
                                    val tagColor = ChameleonColor.parseHexOrNull(tag.colorHex) ?: accentColor
                                    TagChipPill(
                                        label = tag.name,
                                        count = count,
                                        accentColor = tagColor,
                                        selected = selected,
                                        dimmed = dimmed,
                                        visual = visual,
                                        testTagId = "hub_tag_${hub.franchiseKey}_${tag.id}",
                                        onClick = { onToggleTag(tag.id) },
                                        onLongClick = { onLongPressTag(tag.id) }
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "No genre tags synced for this franchise yet.",
                            color = TextTertiary,
                            fontSize = 12.sp
                        )
                    }

                    // Scoped AND / OR / Sort / Clear bar
                    val displayList = if (selectedTagIds.isNotEmpty() || selectedFormat != null) {
                        res?.matchingItems.orEmpty()
                    } else {
                        hub.items
                    }
                    TagFilterControlBar(
                        matchCount = displayList.size,
                        selectedCount = selectedTagIds.size + if (selectedFormat != null) 1 else 0,
                        hasSelection = selectedTagIds.isNotEmpty() || selectedFormat != null,
                        filterMode = filterMode,
                        sortOption = sortOption,
                        accentColor = accentColor,
                        tagPrefix = "hub_${hub.franchiseKey}",
                        onModeChange = onModeChange,
                        onCycleSort = onCycleSort,
                        onClear = onClearFilters
                    )

                    if (displayList.isEmpty()) {
                        EmptyFilterRecoveryCard(
                            onSwitchToOr = { onModeChange(TagFilterMode.OR) },
                            onClear = onClearFilters
                        )
                    } else {
                        val previewLimit = 8
                        val shown = if (showAllMatches || displayList.size <= previewLimit) displayList else displayList.take(previewLimit)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            shown.forEach { item ->
                                CompactTagResultCard(item = item, onOpenDetails = onOpenDetails)
                            }
                            if (displayList.size > previewLimit) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable(onClick = onToggleShowAllMatches)
                                        .drawBehind {
                                            val visH = 32.dp.toPx()
                                            val top = (size.height - visH) / 2f
                                            val cr = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                                            drawRoundRect(
                                                color = TagsChipSurface,
                                                topLeft = Offset(0f, top),
                                                size = Size(size.width, visH),
                                                cornerRadius = cr
                                            )
                                            drawRoundRect(
                                                color = accentColor.copy(alpha = 0.30f),
                                                topLeft = Offset(0f, top),
                                                size = Size(size.width, visH),
                                                cornerRadius = cr,
                                                style = Stroke(width = 0.75.dp.toPx())
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (showAllMatches) "Show fewer" else "Show all ${displayList.size} titles",
                                        color = accentColor,
                                        fontFamily = InterFontFamily,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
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

private val TextPrimaryOrWhite = Color(0xFFEAEFF7)

@Composable
private fun FormatFilterRow(
    formatCounts: Map<String, Int>,
    totalCount: Int,
    selectedFormat: String?,
    accentColor: Color,
    tagPrefix: String,
    fadeColor: Color = VoidBlack,
    onSelectFormat: (String?) -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(end = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val allActive = selectedFormat == null
            CompactFormatChip(
                label = "All",
                count = totalCount,
                active = allActive,
                accentColor = accentColor,
                testTagId = "${tagPrefix}_all",
                onClick = { onSelectFormat(null) }
            )
            formatCounts.forEach { (fmt, count) ->
                val active = selectedFormat.equals(fmt, ignoreCase = true)
                CompactFormatChip(
                    label = CanonicalGenreNormalizer.formatLabelFor(fmt),
                    count = count,
                    active = active,
                    accentColor = accentColor,
                    testTagId = "${tagPrefix}_$fmt",
                    onClick = { onSelectFormat(if (active) null else fmt) }
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(26.dp)
                .height(40.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, fadeColor)
                    )
                )
        )
    }
}

@Composable
private fun CompactFormatChip(
    label: String,
    count: Int,
    active: Boolean,
    accentColor: Color,
    testTagId: String,
    onClick: () -> Unit
) {
    val fill = if (active) accentColor.copy(alpha = 0.14f) else TagsChipSurface
    val stroke = if (active) accentColor.copy(alpha = 0.44f) else TagsChipBorder
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .drawBehind {
                val visH = 30.dp.toPx()
                val top = (size.height - visH) / 2f
                val cr = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, visH),
                    cornerRadius = cr
                )
                drawRoundRect(
                    color = stroke,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, visH),
                    cornerRadius = cr,
                    style = Stroke(width = 0.75.dp.toPx())
                )
            }
            .padding(horizontal = 11.dp)
            .testTag(testTagId),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                color = if (active) PureWhite else TextSecondary,
                fontFamily = InterFontFamily,
                fontSize = 11.5.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = "$count",
                color = if (active) accentColor else TextTertiary,
                fontFamily = InterFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TagFilterControlBar(
    matchCount: Int,
    selectedCount: Int,
    hasSelection: Boolean,
    filterMode: TagFilterMode,
    sortOption: TagSortOption,
    accentColor: Color,
    tagPrefix: String,
    onModeChange: (TagFilterMode) -> Unit,
    onCycleSort: () -> Unit,
    onClear: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = TagsCardSurface,
        border = BorderStroke(0.75.dp, if (hasSelection) accentColor.copy(alpha = 0.26f) else TagsCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${tagPrefix}_filter_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 6.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (hasSelection) accentColor else TextTertiary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (hasSelection) {
                            "$matchCount ${if (matchCount == 1) "match" else "matches"} · $selectedCount active"
                        } else {
                            "Combine genres with AND / OR"
                        },
                        color = if (hasSelection) PureWhite else TextSecondary,
                        fontFamily = InterFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (hasSelection) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onClear)
                            .drawBehind {
                                val visH = 26.dp.toPx()
                                val top = (size.height - visH) / 2f
                                val cr = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                                drawRoundRect(
                                    color = TagsChipSurface,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, visH),
                                    cornerRadius = cr
                                )
                                drawRoundRect(
                                    color = TagsChipBorder,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, visH),
                                    cornerRadius = cr,
                                    style = Stroke(width = 0.6.dp.toPx())
                                )
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("${tagPrefix}_filter_clear"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Clear", color = TextSecondary, fontFamily = InterFontFamily, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(TagFilterMode.AND, TagFilterMode.OR).forEach { m ->
                    val active = filterMode == m
                    val fill = if (active) accentColor.copy(alpha = 0.14f) else TagsChipSurface
                    val stroke = if (active) accentColor.copy(alpha = 0.42f) else TagsChipBorder
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 48.dp)
                            .clickable { onModeChange(m) }
                            .drawBehind {
                                val visH = 26.dp.toPx()
                                val top = (size.height - visH) / 2f
                                val cr = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                                drawRoundRect(
                                    color = fill,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, visH),
                                    cornerRadius = cr
                                )
                                drawRoundRect(
                                    color = stroke,
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, visH),
                                    cornerRadius = cr,
                                    style = Stroke(width = 0.75.dp.toPx())
                                )
                            }
                            .padding(horizontal = 11.dp)
                            .testTag("${tagPrefix}_mode_${m.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = m.label,
                            color = if (active) accentColor else TextTertiary,
                            fontFamily = InterFontFamily,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onCycleSort)
                        .drawBehind {
                            val visH = 26.dp.toPx()
                            val top = (size.height - visH) / 2f
                            val cr = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                            drawRoundRect(
                                color = TagsChipSurface,
                                topLeft = Offset(0f, top),
                                size = Size(size.width, visH),
                                cornerRadius = cr
                            )
                            drawRoundRect(
                                color = TagsChipBorder,
                                topLeft = Offset(0f, top),
                                size = Size(size.width, visH),
                                cornerRadius = cr,
                                style = Stroke(width = 0.75.dp.toPx())
                            )
                        }
                        .padding(horizontal = 10.dp)
                        .testTag("${tagPrefix}_sort_cycle"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Sort: ${sortOption.label}",
                        color = TextSecondary,
                        fontFamily = InterFontFamily,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TagChipPill(
    label: String,
    count: Int,
    accentColor: Color,
    selected: Boolean,
    dimmed: Boolean,
    visual: TagVisualMeta,
    testTagId: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val fill = if (selected) accentColor.copy(alpha = 0.16f) else TagsChipSurface
    val stroke = if (selected) accentColor.copy(alpha = 0.48f) else accentColor.copy(alpha = if (dimmed) 0.12f else 0.24f)
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .drawBehind {
                val visH = 30.dp.toPx()
                val top = (size.height - visH) / 2f
                val cr = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, visH),
                    cornerRadius = cr
                )
                drawRoundRect(
                    color = stroke,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, visH),
                    cornerRadius = cr,
                    style = Stroke(width = 0.75.dp.toPx())
                )
            }
            .padding(start = 6.dp, end = 10.dp)
            .testTag(testTagId),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NovaEmblemBadge(
                emblem = visual.emblem,
                monogram = visual.monogram,
                accentColor = accentColor,
                size = 18.dp,
                circular = true
            )
            Text(
                text = label,
                color = when {
                    selected -> PureWhite
                    dimmed -> TextTertiary
                    else -> TextPrimaryOrWhite
                },
                fontFamily = InterFontFamily,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
            Text(
                text = "$count",
                color = when {
                    selected -> accentColor
                    dimmed -> TextTertiary.copy(alpha = 0.6f)
                    else -> TextTertiary
                },
                fontFamily = InterFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagManagerDialog(
    tag: TagEntity,
    otherTags: List<TagEntity>,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onMergeInto: (TagEntity) -> Unit,
    onDelete: () -> Unit
) {
    var draftName by remember(tag.id) { mutableStateOf(tag.name) }
    var showMergeTargets by remember(tag.id) { mutableStateOf(false) }
    var confirmDelete by remember(tag.id) { mutableStateOf(false) }
    val cleanDraft = draftName.trim()
    val canRename = cleanDraft.isNotEmpty() && cleanDraft != tag.name

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xF511121A),
        titleContentColor = PureWhite,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = "Edit \"${tag.name}\"",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                color = PureWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = { Text("Tag name", color = TextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FrostCyan,
                        unfocusedBorderColor = GlassBorder,
                        focusedTextColor = PureWhite,
                        unfocusedTextColor = PureWhite,
                        cursorColor = FrostCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tag_manager_rename_input")
                )

                if (otherTags.isNotEmpty()) {
                    Surface(
                        onClick = { showMergeTargets = !showMergeTargets },
                        shape = RoundedCornerShape(12.dp),
                        color = OnyxRaised,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("tag_manager_merge_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MergeType, contentDescription = null, tint = FrostCyan, modifier = Modifier.size(18.dp))
                            Text("Merge into another tag", color = PureWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (showMergeTargets) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            otherTags.forEach { dest ->
                                Surface(
                                    onClick = { onMergeInto(dest) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = FrostCyan.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tag_manager_merge_dest_${dest.id}")
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                        Text(dest.name, color = PureWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                if (!confirmDelete) {
                    Surface(
                        onClick = { confirmDelete = true },
                        shape = RoundedCornerShape(12.dp),
                        color = AlertDotRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, AlertDotRed.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("tag_manager_delete_trigger")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = AlertDotRed, modifier = Modifier.size(18.dp))
                            Text("Delete tag from all titles", color = AlertDotRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Surface(
                        onClick = onDelete,
                        shape = RoundedCornerShape(12.dp),
                        color = AlertDotRed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("tag_manager_delete_confirm")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text("Confirm Delete \"${tag.name}\"", color = PureWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel", color = TextSecondary, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Button(
                onClick = { onRename(cleanDraft) },
                enabled = canRename,
                colors = ButtonDefaults.buttonColors(containerColor = FrostCyan, contentColor = VoidBlack),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("tag_manager_save_rename")
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun CompactTagResultCard(
    item: MediaItemEntity,
    onOpenDetails: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = TagsCardSurface,
        border = BorderStroke(0.75.dp, TagsCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onOpenDetails(item.id) }
            .testTag("tag_result_${item.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NovaPosterImage(
                title = item.title,
                posterUrlOrPath = item.posterUrl,
                accentHexA = item.accentA,
                accentHexB = item.accentB,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.width(38.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    item.title,
                    color = PureWhite,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${CanonicalGenreNormalizer.formatLabelFor(item.mediaType)} · ${item.status.replaceFirstChar { it.uppercase() }}",
                    color = TextSecondary,
                    fontFamily = InterFontFamily,
                    fontSize = 11.5.sp
                )
            }
        }
    }
}

@Composable
private fun EmptyFilterRecoveryCard(
    onSwitchToOr: () -> Unit,
    onClear: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = TagsCardSurface,
        border = BorderStroke(0.75.dp, TagsCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "No titles match all selected filters",
                color = PureWhite,
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onSwitchToOr)
                        .drawBehind {
                            val visH = 30.dp.toPx()
                            val top = (size.height - visH) / 2f
                            val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            drawRoundRect(
                                color = FrostCyan.copy(alpha = 0.12f),
                                topLeft = Offset(0f, top),
                                size = Size(size.width, visH),
                                cornerRadius = cr
                            )
                            drawRoundRect(
                                color = FrostCyan.copy(alpha = 0.34f),
                                topLeft = Offset(0f, top),
                                size = Size(size.width, visH),
                                cornerRadius = cr,
                                style = Stroke(width = 0.75.dp.toPx())
                            )
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Try Any (OR)", color = FrostCyan, fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onClear)
                        .drawBehind {
                            val visH = 30.dp.toPx()
                            val top = (size.height - visH) / 2f
                            val cr = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            drawRoundRect(
                                color = TagsChipSurface,
                                topLeft = Offset(0f, top),
                                size = Size(size.width, visH),
                                cornerRadius = cr
                            )
                            drawRoundRect(
                                color = TagsChipBorder,
                                topLeft = Offset(0f, top),
                                size = Size(size.width, visH),
                                cornerRadius = cr,
                                style = Stroke(width = 0.75.dp.toPx())
                            )
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Clear", color = PureWhite, fontFamily = InterFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
