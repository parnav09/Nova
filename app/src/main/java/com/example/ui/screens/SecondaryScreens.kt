package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.NotePageEntity
import com.example.data.local.SystemLogEntity
import com.example.data.local.TagEntity
import com.example.domain.NovaTextUtils
import com.example.domain.SmartIdentityEngine
import com.example.ui.design.BackChevronButton
import com.example.ui.design.ChameleonColor
import com.example.ui.design.FranchiseLogoBadge
import com.example.ui.design.NovaEmblemBadge
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SkeletonGloss
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.LogoViolet
import com.example.ui.theme.OnHoldAmber
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.delay

@Composable
fun SubScreenHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BackChevronButton(onClick = onBack)
        Text(
            title,
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = PureWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Paginated Secret Notes plain-text diary + optional spoiler-safe AI Recap mode. */
@Composable
fun SecretNotesScreen(
    title: String,
    pageLimit: Int,
    pages: List<NotePageEntity>,
    onSavePage: (Int, String) -> Unit,
    onBack: () -> Unit,
    mediaType: String = "anime",
    currentProgress: Int = 0,
    aiNotesEn: List<NotePageEntity> = emptyList(),
    aiNotesHing: List<NotePageEntity> = emptyList(),
    recapState: com.example.ui.components.RecapUiState = com.example.ui.components.RecapUiState(),
    isCurrentItemGenerating: Boolean = false,
    onTriggerRecap: (com.example.ai.RecapPromptConfig.RecapLanguage, Boolean) -> Unit = { _, _ -> },
    onCancelRecap: () -> Unit = {}
) {
    var mode by remember { mutableStateOf(com.example.ui.components.NotesMode.MANUAL) }
    var selectedLang by remember { mutableStateOf(com.example.ai.RecapPromptConfig.RecapLanguage.EN) }
    val manualPages = remember(pages) {
        pages.filter { !it.isAutoGenerated && it.pageIndex >= 0 }
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageLimit.coerceAtLeast(2) })
    val pageMap = remember(manualPages) { manualPages.associateBy { it.pageIndex } }
    val activeAiPages = if (selectedLang == com.example.ai.RecapPromptConfig.RecapLanguage.HING) {
        aiNotesHing
    } else {
        aiNotesEn
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BackChevronButton(onClick = onBack)
            Text(
                "$title · Notes",
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = PureWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            com.example.ui.components.NotesModeToggle(
                mode = mode,
                onSelect = { mode = it }
            )
        }

        if (mode == com.example.ui.components.NotesMode.MANUAL) {
            Text(
                "Page ${pagerState.currentPage + 1} of $pageLimit  ·  Swipe horizontally to turn pages",
                color = TextTertiary,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp)
            ) { pageIdx ->
                var text by remember(pageIdx, pageMap[pageIdx]?.text) {
                    mutableStateOf(pageMap[pageIdx]?.text.orEmpty())
                }
                LaunchedEffect(text) {
                    delay(500L)
                    if (text != pageMap[pageIdx]?.text.orEmpty()) {
                        onSavePage(pageIdx, text)
                    }
                }
                SpatialGlassSurface(modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(24.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = { Text("Write private plain-text thoughts for page ${pageIdx + 1}…", color = TextTertiary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FrostCyan.copy(alpha = 0.4f),
                            unfocusedBorderColor = GlassBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = OnyxRaised,
                            unfocusedContainerColor = OnyxRaised
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    )
                }
            }
        } else {
            Spacer(Modifier.height(4.dp))
            com.example.ui.components.AiRecapPanel(
                mediaType = mediaType,
                currentProgress = currentProgress,
                language = selectedLang,
                aiPages = activeAiPages,
                recapState = recapState,
                isCurrentItemGenerating = isCurrentItemGenerating,
                onLanguageChange = { selectedLang = it },
                onTriggerRecap = { forceRestart -> onTriggerRecap(selectedLang, forceRestart) },
                onCancelRecap = onCancelRecap,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Franchise Super Tag macro view (Blueprint 3.7). */
@Composable
fun SuperTagScreen(
    tag: TagEntity?,
    allItems: List<MediaItemEntity>,
    itemTags: List<ItemTagEntity>,
    onOpenDetails: (String) -> Unit,
    onBack: () -> Unit,
    logoUrl: String? = null,
    overrideItems: List<MediaItemEntity>? = null
) {
    val linkedIds = remember(tag?.id, itemTags, overrideItems) {
        if (overrideItems != null || tag == null) emptySet()
        else itemTags.filter { it.tagId == tag.id }.map { it.itemId }.toSet()
    }
    val matching = remember(allItems, linkedIds, overrideItems) {
        overrideItems ?: allItems.filter { it.id in linkedIds }
    }
    val grouped = remember(matching) { matching.groupBy { it.mediaType.lowercase() } }

    Column(modifier = Modifier.fillMaxSize().background(VoidBlack)) {
        SubScreenHeader(tag?.name ?: "Super Tag", onBack)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                val summaryLine = grouped.entries.joinToString(" · ") { (type, list) ->
                    val done = list.count { it.status == "completed" }
                    "${com.example.domain.CanonicalGenreNormalizer.formatLabelFor(type)} $done/${list.size}"
                }
                val visual = tag?.let { SmartIdentityEngine.resolveTagVisual(it.name) }
                val tagAccent = tag?.let { ChameleonColor.parseHexOrNull(it.colorHex) }
                    ?: visual?.let { ChameleonColor.parseHexOrNull(it.accentHex) }
                    ?: FrostCyan
                SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), auroraAccent = tagAccent) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (visual != null) {
                            FranchiseLogoBadge(
                                franchiseName = tag?.name.orEmpty(),
                                logoUrl = logoUrl,
                                emblem = visual.emblem,
                                monogram = visual.monogram,
                                accentColor = tagAccent,
                                height = 46.dp
                            )
                        }
                        Column {
                            Text(
                                if (overrideItems != null) "FRANCHISE OVERVIEW" else "TAG OVERVIEW",
                                color = tagAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(summaryLine.ifBlank { "No linked items" }, color = PureWhite, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            grouped.forEach { (type, list) ->
                item {
                    Text(
                        com.example.domain.CanonicalGenreNormalizer.formatLabelFor(type),
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = PureWhite
                    )
                }
                items(list, key = { it.id }) { item ->
                    SpatialGlassSurface(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenDetails(item.id) },
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            NovaPosterImage(
                                title = item.title,
                                posterUrlOrPath = item.posterUrl,
                                accentHexA = item.accentA,
                                accentHexB = item.accentB,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.width(46.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, color = PureWhite, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.status.replaceFirstChar { it.uppercase() }, color = TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Trash screen with 60-day expiry + irreversible confirmation #1 (Delete Forever, Blueprint D-06). */
@Composable
fun TrashScreen(
    trashItems: List<MediaItemEntity>,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
    onBack: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    var confirmDelete by remember { mutableStateOf<MediaItemEntity?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(VoidBlack)) {
        SubScreenHeader("Trash · 60-Day Recovery", onBack)
        if (trashItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Trash is empty", color = TextSecondary, fontSize = 15.sp)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(trashItems, key = { it.id }) { item ->
                    val daysLeft = item.trashExpiresAt?.let {
                        ((it - NovaTextUtils.utcNowMs()) / 86_400_000L).coerceAtLeast(0L)
                    } ?: 60L
                    SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, color = PureWhite, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Expires in $daysLeft days", color = TextTertiary, fontSize = 12.sp)
                            }
                            Surface(
                                onClick = {
                                    haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                    onRestore(item.id)
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = CompletedMint.copy(alpha = 0.16f),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Restore, contentDescription = null, tint = CompletedMint, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.action_restore), color = CompletedMint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Surface(
                                onClick = { confirmDelete = item },
                                shape = RoundedCornerShape(999.dp),
                                color = DroppedSoftRed.copy(alpha = 0.14f),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.DeleteForever, contentDescription = stringResource(R.string.action_delete_forever), tint = DroppedSoftRed, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = Onyx,
            title = { Text("Delete forever?", color = PureWhite) },
            text = { Text("\"${target.title}\" and its notes will be removed permanently.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                    onDeleteForever(target.id)
                    confirmDelete = null
                }) {
                    Text(stringResource(R.string.action_delete_forever), color = DroppedSoftRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.action_cancel), color = TextSecondary) }
            }
        )
    }
}

/** Calm System Health Inbox (Blueprint 3.10: max 5 cards visible, smart grouping). */
@Composable
fun SystemHealthScreen(
    logs: List<SystemLogEntity>,
    onMarkRead: () -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    LaunchedEffect(Unit) { onMarkRead() }
    Column(modifier = Modifier.fillMaxSize().background(VoidBlack)) {
        SubScreenHeader("System Health", onBack)
        if (logs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Everything is calm. Your Vault is healthy.", color = CompletedMint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(logs.take(5), key = { it.id }) { log ->
                    val chipColor = when (log.category) {
                        "sync" -> AlertDotRed
                        "network" -> OnHoldAmber
                        "api_limit" -> LogoViolet
                        else -> FrostCyan
                    }
                    SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), auroraAccent = chipColor) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Surface(shape = RoundedCornerShape(999.dp), color = chipColor.copy(alpha = 0.2f)) {
                                    Text(
                                        log.category.uppercase(),
                                        color = chipColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                if (log.count > 1) {
                                    Text("x${log.count}", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(log.title, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(log.humanText, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                    }
                }
                item {
                    Surface(
                        onClick = {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            onClearAll()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = GlassFillBright,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Clear Inbox", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

/** Exact TMDB & AniList attributions (Blueprint 3.11). */
@Composable
fun DataSourcesScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(VoidBlack)) {
        SubScreenHeader("Data Sources & Legal", onBack)
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), auroraAccent = FrostCyan) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("TMDB", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = FrostCyan)
                    Text(stringResource(R.string.attribution_tmdb), color = TextPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
            SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), auroraAccent = LogoViolet) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("AniList", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = LogoViolet)
                    Text(stringResource(R.string.attribution_anilist), color = TextPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}

/** Hidden Developer Logs screen behind 7 taps on version (Blueprint 3.10). */
@Composable
fun DevLogsScreen(
    logs: List<SystemLogEntity>,
    onOpenDesignLab: () -> Unit,
    onBack: () -> Unit,
    searchDebug: com.example.domain.SearchDebugSnapshot? = null
) {
    val clipboard = LocalClipboardManager.current
    var showSearchScores by remember { mutableStateOf(false) }
    val report = remember(logs) {
        if (logs.isEmpty()) "NOVA v1.0.0 — Zero open system health entries."
        else logs.joinToString("\n") { "[${it.category}] ${it.title} (x${it.count}): ${it.humanText} | ${it.rawJson}" }
    }
    Column(modifier = Modifier.fillMaxSize().background(VoidBlack)) {
        SubScreenHeader("Developer Logs", onBack)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = { clipboard.setText(AnnotatedString(report)) },
                        shape = RoundedCornerShape(999.dp),
                        color = FrostCyan,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = VoidBlack, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Error Report", color = VoidBlack, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                    Surface(
                        onClick = onOpenDesignLab,
                        shape = RoundedCornerShape(999.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Design Lab", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
            }
            item {
                SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Text(report, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
                }
            }
            item {
                SpatialGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showSearchScores = !showSearchScores },
                    shape = RoundedCornerShape(16.dp),
                    auroraAccent = if (showSearchScores) FrostCyan else null
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (showSearchScores) "Hide Search Score Breakdown" else "Search Score Breakdown (Debug)",
                            color = FrostCyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (showSearchScores) {
                            if (searchDebug == null) {
                                Text("Run any Universe search (2+ chars) to inspect scoring.", color = TextSecondary, fontSize = 12.sp)
                            } else {
                                Text(
                                    text = "Query: \"${searchDebug.rawQuery}\" -> clean=\"${searchDebug.cleanQuery}\" | typeHint=${searchDebug.mediaTypeHint ?: "-"} | yearHint=${searchDebug.yearHint ?: "-"} | cat=${searchDebug.activeCategory} | pool=${searchDebug.fetchedPoolSize}->${searchDebug.mergedPoolSize}",
                                    color = PureWhite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                searchDebug.topEntries.forEachIndexed { idx, entry ->
                                    Text(
                                        text = "${idx + 1}. ${entry.title} (${entry.mediaType}, ${entry.year ?: "?"}) = ${entry.total} [txt:${entry.textMatchScore} ${entry.matchReason}, pop:${entry.popularityBonus}, vote:${entry.voteBonus}, rate:${entry.ratingBonus}, rec:${entry.recencyBonus}, int:${entry.intentBonus}, vlt:${entry.vaultBonus}]",
                                        color = TextSecondary,
                                        fontSize = 11.sp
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

/** Hidden Design Lab previewing core glass tokens & Skeleton Gloss (Blueprint Phase 2.13). */
@Composable
fun DesignLabScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(VoidBlack)) {
        SubScreenHeader("Design Lab", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SpatialGlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), auroraAccent = FrostCyan) {
                    Text("Spatial Glass Surface (Aurora Cyan)", color = PureWhite, modifier = Modifier.padding(16.dp))
                }
            }
            item {
                SkeletonGloss(modifier = Modifier.fillMaxWidth().height(72.dp))
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(FrostCyan, CompletedMint, LogoViolet, AlertDotRed, OnHoldAmber).forEach { c ->
                        Box(modifier = Modifier.size(36.dp).clip(CircleShape).background(c))
                    }
                }
            }
        }
    }
}
