package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import com.example.ui.design.NovaMotion
import com.example.ui.design.rememberNovaReducedMotion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ai.AiRecapEngine
import com.example.ai.ParsedEpisodePage
import com.example.ai.RecapBullet
import com.example.ai.RecapChunkPlanner
import com.example.ai.RecapEntityChip
import com.example.ai.RecapHighlight
import com.example.ai.RecapPageSource
import com.example.ai.RecapPromptConfig
import com.example.ai.RecapPromptConfig.HighlightCategory
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
import com.example.ai.RecapSourceRegistry
import com.example.data.local.EpisodeMemoryEntity
import com.example.data.local.EpisodeRecapPageEntity
import com.example.data.local.MediaAssetRefEntity
import com.example.data.local.ProgressLogEntity
import com.example.data.local.SeasonUnitEntity
import com.example.data.local.VaultRollupEngine
import com.example.data.media.AdaptiveArtworkTint
import com.example.data.media.AdaptiveImagePolicy
import com.example.data.media.ArtworkPaletteExtractor
import com.example.data.media.AssetSlotKind
import com.example.data.media.EffectiveImageTier
import com.example.data.media.MediaRehydrationSummary
import com.example.data.remote.UnifiedCastMember
import com.example.domain.NovaTextUtils
import com.example.ui.design.NovaImagePipeline
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.GlassFillModalSheet
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimModal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val REACTION_TAGS = listOf("Peak", "Twist", "Emotional", "Hype", "Cozy", "Rewatch")

/**
 * Formats an episode/chapter/act display label respecting split-cour `episodeOffset`,
 * Manga volume omission for Manhwa/Manhua, and Movies.
 */
fun formatJournalDisplayLabel(
    page: EpisodeRecapPageEntity,
    unit: SeasonUnitEntity?,
    mediaType: String
): String {
    val cleanRaw = page.displayLabel.trim()
    val normType = mediaType.lowercase()
    val isMovie = normType == "movie"
    val isManhwaOrManhua = normType == "manhwa" || normType == "manhua"
    val isManga = normType == "manga"
    val offset = unit?.episodeOffset ?: 0
    val num = page.pageUnitNumber
    if (isMovie) {
        return cleanRaw.ifBlank { if (num <= 0) "PRE-WATCH" else "ACT $num" }
    }
    if (isManhwaOrManhua) {
        return "CHAPTER ${num.toString().padStart(2, '0')}"
    }
    if (isManga) {
        // Keep clean CH · VOL badge when present, omit empty/null volume labels
        return if (cleanRaw.isNotBlank() && !cleanRaw.contains("VOL 0", ignoreCase = true) && !cleanRaw.contains("null", ignoreCase = true)) {
            cleanRaw.uppercase()
        } else {
            "CHAPTER ${num.toString().padStart(2, '0')}"
        }
    }
    // Anime / Series / K-Drama (apply split-cour episodeOffset display cleanly when > 0)
    if (offset > 0) {
        return "EPISODE ${(offset + num).toString().padStart(2, '0')}"
    }
    return cleanRaw.ifBlank { "EPISODE ${num.toString().padStart(2, '0')}" }.uppercase()
}

private fun decodePulseLines(json: String): List<String> = runCatching {
    val arr = JSONArray(json)
    buildList {
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty()) add(s)
        }
    }
}.getOrDefault(emptyList())

private fun decodeBeats(json: String): List<RecapBullet> = runCatching {
    val arr = JSONArray(json)
    buildList {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val hlArr = obj.optJSONArray("highlights") ?: JSONArray()
            val highlights = buildList {
                for (j in 0 until hlArr.length()) {
                    val h = hlArr.optJSONObject(j) ?: continue
                    val txt = h.optString("text").trim()
                    if (txt.isEmpty()) continue
                    val cat = HighlightCategory.fromKey(h.optString("category"))
                    add(RecapHighlight(txt, cat))
                }
            }
            add(
                RecapBullet(
                    epRef = obj.optString("epRef").trim(),
                    content = obj.optString("content").trim(),
                    highlights = highlights,
                    title = obj.optString("title").trim(),
                    semanticPill = obj.optString("semanticPill", "Setup").trim(),
                    isMajorTwist = obj.optBoolean("isMajorTwist", false)
                )
            )
        }
    }
}.getOrDefault(emptyList())

private fun decodeEntityChips(json: String, cacheKey: String = ""): List<RecapEntityChip> =
    com.example.ai.RecapEntityCache.getOrDecode(cacheKey, json)

private fun resolveMediaUrl(
    ref: MediaAssetRefEntity?,
    fallbackBackdropUrl: String?,
    imageTier: EffectiveImageTier,
    allowFallbackBackdrop: Boolean = true,
    isSafeMode: Boolean = false
): String? {
    // Locked decision: Safe mode (en_sf / hing_sf) ALWAYS shows safe series banner or backdrop.
    if (isSafeMode) {
        val safeUrl = fallbackBackdropUrl?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        val isSafeTmdb = safeUrl.contains("tmdb.org") || safeUrl.startsWith("/")
        return if (isSafeTmdb) {
            AdaptiveImagePolicy.buildTmdbImageUrlForSlot(safeUrl, imageTier, AssetSlotKind.BACKDROP)
        } else {
            AdaptiveImagePolicy.upgradeAniListUrl(safeUrl, imageTier)
        }
    }
    val refCandidate = ref?.localResolvedUrl?.takeIf { it.isNotBlank() && it != "null" }
        ?: ref?.remotePath?.takeIf { it.isNotBlank() && it != "null" }
    val usingFallback = refCandidate == null
    val candidate = refCandidate
        ?: (if (allowFallbackBackdrop) fallbackBackdropUrl?.takeIf { it.isNotBlank() && it != "null" } else null)
        ?: return null
    val isTmdb = (ref?.provider.equals("tmdb", true) && !usingFallback) ||
        candidate.contains("tmdb.org") ||
        candidate.startsWith("/")
    if (!isTmdb) {
        return AdaptiveImagePolicy.upgradeAniListUrl(candidate, imageTier)
    }
    val slotKind = when {
        usingFallback -> AssetSlotKind.BACKDROP
        ref?.kind == com.example.data.local.MediaAssetKind.EP_STILL -> AssetSlotKind.EP_STILL
        else -> AssetSlotKind.BACKDROP
    }
    return AdaptiveImagePolicy.buildTmdbImageUrlForSlot(candidate, imageTier, slotKind)
}

@Composable
private fun ObsidianEditorialNumeralTile(
    numeralLabel: String,
    hookTitle: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF151821), Color(0xFF0E1016), Color(0xFF181512))
                )
            )
            .padding(horizontal = 9.dp, vertical = 7.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = numeralLabel,
                color = ChampagneGold.copy(alpha = 0.88f),
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 0.8.sp,
                maxLines = 1
            )
            if (hookTitle.isNotBlank()) {
                Text(
                    text = hookTitle,
                    color = TextSecondary.copy(alpha = 0.86f),
                    fontSize = 8.5.sp,
                    lineHeight = 10.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Collector-grade per-season `1 Episode = 1 Personal Page` glassmorphic journal book.
 * Preserves the exact `EPISODE 6` visual rhythm while adding adaptive 4K imagery,
 * real spoiler masking across API 24–37+, stream-shared `My Ep Memory`,
 * interactive `IN PLAY RIGHT NOW` character spotlights, and Jump Grid navigation.
 */
private data class InPlayModalPayload(
    val entities: List<RecapEntityChip>,
    val initialIndex: Int,
    val displayLabel: String,
    val workId: String,
    val unitId: String,
    val pageUnitNumber: Int,
    val episodeContext: String,
    val allowDeepDive: Boolean = true
)

@Composable
private fun MovieActJumpBar(
    actCount: Int,
    hasCast: Boolean,
    onJumpToAct: (Int) -> Unit,
    onJumpToCast: () -> Unit,
    onJumpToFinale: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val actLabels = remember(actCount) {
        buildList {
            if (actCount >= 1) add("Act I")
            if (actCount >= 2) add("Act II")
            if (actCount >= 3) add("Act III")
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(VoidBlack.copy(alpha = 0.86f))
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(actLabels) { idx, label ->
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onJumpToAct(idx)
                        }
                        .testTag("movie_jump_act_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = OnyxRaised,
                        border = BorderStroke(0.75.dp, ChampagneGold.copy(alpha = 0.30f)),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = ChampagneGold,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if (hasCast) {
                item(key = "movie_jump_cast") {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onJumpToCast()
                            }
                            .testTag("movie_jump_cast"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = OnyxRaised,
                            border = BorderStroke(0.75.dp, GlassBorder),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Cast",
                                    color = TextSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            item(key = "movie_jump_finale") {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onJumpToFinale()
                        }
                        .testTag("movie_jump_finale"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = OnyxRaised,
                        border = BorderStroke(0.75.dp, GlassBorder),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Finale",
                                color = TextSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = GlassBorder.copy(alpha = 0.45f), thickness = 0.75.dp)
    }
}

@Composable
fun EpisodeJournalBook(
    workTitle: String,
    mediaType: String,
    units: List<SeasonUnitEntity>,
    activeUnit: SeasonUnitEntity?,
    pages: List<EpisodeRecapPageEntity>,
    memories: List<EpisodeMemoryEntity>,
    mediaRefMap: Map<String, MediaAssetRefEntity>,
    progressLogs: List<ProgressLogEntity>,
    castRoster: List<UnifiedCastMember>,
    heroBackdropUrl: String?,
    currentProgress: Int,
    language: RecapLanguage,
    spoilerMode: SpoilerMode,
    imageTier: EffectiveImageTier,
    rehydrationSummary: MediaRehydrationSummary,
    isGenerating: Boolean,
    onSelectUnit: (String) -> Unit,
    onSaveEpisodeMemory: (unitId: String, pageUnitNumber: Int, rating10: Int?, reactionTag: String?, noteText: String) -> Unit,
    onOpenFullCast: (() -> Unit)?,
    onRebuild: () -> Unit,
    onDismissRehydrationBanner: () -> Unit,
    onOpenSystemHealth: () -> Unit,
    modifier: Modifier = Modifier,
    onActivePageLabelChanged: ((String) -> Unit)? = null,
    onRegeneratePage: ((pageUnitNumber: Int) -> Unit)? = null,
    hasPrebuiltLibraryEntry: ((pageUnitNumber: Int) -> Boolean) = { false },
    onCheckPrebuiltLibrary: ((unitId: String, pageUnitNumber: Int, onResult: (Boolean) -> Unit) -> Unit)? = null,
    onUsePrebuiltLibrary: ((pageUnitNumber: Int) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isMovie = mediaType.equals("movie", true)
    val sortedPages = remember(pages) { pages.sortedBy { it.pageUnitNumber } }
    val memoryByPage = remember(memories) { memories.associateBy { it.pageUnitNumber } }
    val skipCoverPage = isMovie && units.size <= 1 && currentProgress <= 0
    val showLastPage = remember(mediaType, activeUnit, sortedPages, currentProgress) {
        shouldShowJournalLastPage(mediaType, activeUnit, sortedPages, currentProgress)
    }
    val sequelUnit = remember(units, activeUnit) {
        if (activeUnit == null) null
        else {
            val ordered = units
                .filter { com.example.domain.ReleaseEligibilityResolver.isUnitActiveForSwitcher(it) }
                .sortedWith(compareBy({ it.sortOrder }, { it.seasonNumber }, { it.partNumber }))
            val curIdx = ordered.indexOfFirst { it.unitId == activeUnit.unitId }
            if (curIdx >= 0) ordered.getOrNull(curIdx + 1) else null
        }
    }

    // Total pages: optional Page 0 Season Cover + 1 page per episode + optional Last Page Finale spread
    val coverSlot = if (skipCoverPage) 0 else 1
    val lastPagePagerIndex = if (showLastPage) coverSlot + sortedPages.size else -1
    val totalPagerCount = (coverSlot + sortedPages.size + if (showLastPage) 1 else 0).coerceAtLeast(1)

    // Default landing page: LATEST watched episode page (swipe left for Cover, right for Finale)
    val initialLandingIndex = remember(activeUnit?.unitId, sortedPages.size, skipCoverPage) {
        if (sortedPages.isEmpty()) 0 else (coverSlot + sortedPages.lastIndex).coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(
        initialPage = initialLandingIndex,
        pageCount = { totalPagerCount }
    )

    // Keep landing anchored cleanly on latest episode when switching seasons
    LaunchedEffect(activeUnit?.unitId) {
        if (sortedPages.isNotEmpty()) {
            pagerState.scrollToPage((coverSlot + sortedPages.lastIndex).coerceAtLeast(0))
        }
    }

    // Emit active displayed page label upward so the Notes Header tracks the visible page live.
    val unitTag = if (com.example.domain.ReleaseEligibilityResolver.isPrintMedia(mediaType)) "CH" else "EP"
    LaunchedEffect(pagerState.currentPage, skipCoverPage, showLastPage, lastPagePagerIndex, sortedPages, activeUnit?.episodeOffset, isMovie) {
        val label = when {
            showLastPage && pagerState.currentPage == lastPagePagerIndex -> "FINALE"
            isMovie -> "MOVIE"
            !skipCoverPage && pagerState.currentPage == 0 -> "COVER"
            else -> {
                val epIdx = if (skipCoverPage) pagerState.currentPage else pagerState.currentPage - 1
                val epPage = sortedPages.getOrNull(epIdx)
                val absNum = if (epPage != null) (activeUnit?.episodeOffset ?: 0) + epPage.pageUnitNumber else currentProgress
                if (absNum > 0) "$unitTag ${absNum.toString().padStart(2, '0')}" else "COVER"
            }
        }
        onActivePageLabelChanged?.invoke(label)
    }

    val activeSwitcherUnits = remember(units) {
        units.filter { com.example.domain.ReleaseEligibilityResolver.isUnitActiveForSwitcher(it) }
    }
    val upcomingSwitcherUnits = remember(units) {
        units.filter { com.example.domain.ReleaseEligibilityResolver.isUnitUpcomingForSwitcher(it) }
    }

    var showJumpGrid by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }
    var showSeasonMenu by remember { mutableStateOf(false) }
    var activeCharacterModal by remember { mutableStateOf<InPlayModalPayload?>(null) }

    // Pure-Kotlin 64x36 adaptive tint extracted strictly from cached safe artwork.
    // Scope lock: passed ONLY to InPlayCharacterDetailModal and JournalLastPageSpread.
    val activeWorkId = activeUnit?.parentWorkId ?: sortedPages.firstOrNull()?.workId.orEmpty()
    val safePaletteUrl = remember(heroBackdropUrl, imageTier) {
        val raw = heroBackdropUrl?.takeIf { it.isNotBlank() && it != "null" } ?: return@remember null
        if (raw.contains("tmdb.org") || raw.startsWith("/")) {
            AdaptiveImagePolicy.buildTmdbImageUrlForSlot(raw, imageTier, AssetSlotKind.BACKDROP)
        } else {
            AdaptiveImagePolicy.upgradeAniListUrl(raw, imageTier)
        }
    }
    val artworkTint by produceState(
        initialValue = ArtworkPaletteExtractor.getCached(activeWorkId) ?: AdaptiveArtworkTint.DefaultObsidianGold,
        key1 = activeWorkId,
        key2 = safePaletteUrl
    ) {
        value = ArtworkPaletteExtractor.extractOrCached(context, activeWorkId, safePaletteUrl)
    }

    // Strict progress-gated debut chapter map for Manga / Manhwa character sheets
    val debutChapterByName: Map<String, Int> = remember(sortedPages, currentProgress) {
        buildMap<String, Int> {
            sortedPages
                .filter { it.pageUnitNumber in 1..currentProgress.coerceAtLeast(1) }
                .forEach { pg ->
                    val chips = decodeEntityChips(
                        json = pg.entitiesJson,
                        cacheKey = "${pg.storageKey}|${pg.workId}|${pg.unitId}|${pg.pageUnitNumber}|${pg.updatedAt}"
                    )
                    chips.forEach { chip ->
                        val norm = NovaTextUtils.normalizeTitle(chip.name)
                        if (norm.isNotEmpty()) {
                            val existing = this[norm]
                            if (existing == null || pg.pageUnitNumber < existing) {
                                this[norm] = pg.pageUnitNumber
                            }
                        }
                    }
                }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Subtle Season Switcher Pill + Jump Grid icon row (only shown when multi-unit or multiple pages)
        if (units.size > 1 || sortedPages.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (units.size > 1 && activeUnit != null) {
                    Box {
                        Surface(
                            onClick = { showSeasonMenu = true },
                            shape = RoundedCornerShape(999.dp),
                            color = GlassFillBright,
                            border = BorderStroke(1.dp, GlassBorder),
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .testTag("journal_season_switcher")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = VaultRollupEngine.formatUnitChipLabel(activeUnit),
                                    color = ChampagneGold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Switch season",
                                    tint = ChampagneGold,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showSeasonMenu,
                            onDismissRequest = { showSeasonMenu = false },
                            containerColor = Onyx
                        ) {
                            activeSwitcherUnits.forEach { u ->
                                val selected = u.unitId == activeUnit.unitId
                                val progLabel = com.example.domain.ReleaseEligibilityResolver.formatProgressLabel(
                                    mediaType = mediaType,
                                    watchedCount = u.watchedCount,
                                    totalEpisodes = u.totalEpisodes,
                                    verifiedAiredCount = u.verifiedAiredCount,
                                    episodeCountStatus = u.episodeCountStatus,
                                    volumesRead = u.volumesRead,
                                    totalVolumes = u.totalVolumes
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${VaultRollupEngine.formatUnitChipLabel(u)} · $progLabel",
                                            color = if (selected) ChampagneGold else TextPrimary,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            fontSize = 13.sp
                                        )
                                    },
                                    onClick = {
                                        showSeasonMenu = false
                                        onSelectUnit(u.unitId)
                                    }
                                )
                            }
                            if (upcomingSwitcherUnits.isNotEmpty()) {
                                androidx.compose.material3.HorizontalDivider(
                                    color = GlassBorder.copy(alpha = 0.6f),
                                    thickness = 0.75.dp,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                                Text(
                                    text = "UPCOMING",
                                    color = TextTertiary,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                                upcomingSwitcherUnits.forEach { u ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = com.example.domain.ReleaseEligibilityResolver.formatUpcomingRowLabel(u),
                                                color = TextTertiary,
                                                fontSize = 12.5.sp
                                            )
                                        },
                                        onClick = {
                                            showSeasonMenu = false
                                            android.widget.Toast.makeText(
                                                context,
                                                "Not aired yet — unlocks automatically when Ep 1 releases",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.width(4.dp))
                }

                if (sortedPages.size > 1) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showJumpGrid = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("journal_open_grid_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = "Open episode grid",
                                tint = FrostCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Jump",
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Artwork status is now consolidated into AiRecapPanel's single priority pill.

        // Main fluid glass book pager (beyondViewportPageCount = 1 for silky transitions & 4K RAM safety)
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { pageIdx ->
            val offsetFraction = ((pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction)
                .coerceIn(-1f, 1f)

            if (!skipCoverPage && pageIdx == 0) {
                SeasonCoverJournalPage(
                    workTitle = workTitle,
                    mediaType = mediaType,
                    unit = activeUnit,
                    pages = sortedPages,
                    mediaRefMap = mediaRefMap,
                    fallbackBackdropUrl = heroBackdropUrl,
                    currentProgress = currentProgress,
                    spoilerMode = spoilerMode,
                    imageTier = imageTier,
                    onJumpToPage = { epPageIdx ->
                        scope.launch { pagerState.animateScrollToPage(epPageIdx + 1) }
                    }
                )
            } else if (showLastPage && pageIdx == lastPagePagerIndex) {
                val movieActBeats = remember(sortedPages, isMovie) {
                    if (!isMovie) emptyList()
                    else sortedPages.firstOrNull()?.let { decodeBeats(it.beatsJson) }.orEmpty()
                }
                JournalLastPageSpread(
                    workId = activeWorkId,
                    workTitle = workTitle,
                    mediaType = mediaType,
                    unit = activeUnit,
                    sortedPages = sortedPages,
                    memoryByPage = memoryByPage,
                    castRoster = castRoster,
                    currentProgress = currentProgress,
                    language = language,
                    spoilerMode = spoilerMode,
                    imageTier = imageTier,
                    artworkTint = artworkTint,
                    sequelUnit = sequelUnit,
                    movieActBeats = movieActBeats,
                    onJumpToEpisodePage = { epIdx ->
                        val target = (coverSlot + epIdx).coerceIn(0, (totalPagerCount - 1).coerceAtLeast(0))
                        scope.launch { pagerState.animateScrollToPage(target) }
                    },
                    onOpenSeenCharacter = { entity, latestUnitNum, latestLabel ->
                        activeCharacterModal = InPlayModalPayload(
                            entities = listOf(entity),
                            initialIndex = 0,
                            displayLabel = latestLabel,
                            workId = activeWorkId,
                            unitId = activeUnit?.unitId.orEmpty(),
                            pageUnitNumber = latestUnitNum,
                            episodeContext = "",
                            allowDeepDive = false
                        )
                    },
                    onSelectSequelUnit = { nextUnitId -> onSelectUnit(nextUnitId) },
                    onShareFinale = { isMasked ->
                        scope.launch {
                            val avg = memoryByPage.values.mapNotNull { it.rating10?.takeIf { r -> r in 1..10 } }
                                .takeIf { it.isNotEmpty() }?.average()?.toInt()
                            val topMood = memoryByPage.values
                                .mapNotNull { it.reactionTag?.takeIf { t -> t.isNotBlank() } }
                                .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                            val file = EpisodeShareCardExporter.exportCard(
                                context = context,
                                payload = EpisodeShareCardPayload(
                                    workTitle = workTitle,
                                    displayLabel = if (isMovie) "FINALE" else "SEASON FINALE",
                                    hookTitle = sortedPages.lastOrNull()?.hookTitle.orEmpty().ifBlank { workTitle },
                                    pulseLines = listOf(
                                        "${sortedPages.size} ${if (com.example.domain.ReleaseEligibilityResolver.isPrintMedia(mediaType)) "chapters" else "episodes"} archived"
                                    ),
                                    rating10 = avg,
                                    reactionTag = topMood,
                                    isSpoilerMasked = isMasked,
                                    stillUrl = safePaletteUrl
                                )
                            )
                            EpisodeShareCardExporter.launchShareSheet(
                                context = context,
                                cardFile = file,
                                title = "$workTitle · Finale"
                            )
                        }
                    }
                )
            } else {
                val epIdx = if (skipCoverPage) pageIdx else pageIdx - 1
                val epPage = sortedPages.getOrNull(epIdx)
                if (epPage == null) {
                    RecapSkeletonCard()
                } else {
                    val memoryKey = if (isMovie) 0 else epPage.pageUnitNumber
                    val memory = memoryByPage[memoryKey]
                    val loggedAtMs = remember(progressLogs, epPage.pageUnitNumber) {
                        progressLogs.sortedByDescending { it.atUtc }.firstOrNull()?.atUtc
                    }
                    val nextPageIndex = when {
                        epIdx + 1 < sortedPages.size -> pageIdx + 1
                        showLastPage -> lastPagePagerIndex
                        else -> null
                    }
                    val stillRef = epPage.mediaRefId?.let { mediaRefMap[it] }
                    val isSafeStream = spoilerMode == SpoilerMode.SPOILER_FREE
                    val resolvedUrl = remember(stillRef, heroBackdropUrl, imageTier, isSafeStream) {
                        resolveMediaUrl(
                            ref = stillRef,
                            fallbackBackdropUrl = heroBackdropUrl,
                            imageTier = imageTier,
                            allowFallbackBackdrop = true,
                            isSafeMode = isSafeStream
                        )
                    }
                    val displayLabel = remember(epPage, activeUnit, mediaType) {
                        formatJournalDisplayLabel(epPage, activeUnit, mediaType)
                    }
                    val activeStorageKey = remember(language, spoilerMode) {
                        RecapPromptConfig.storageKeyFor(language, spoilerMode)
                    }
                    val pageSource = remember(epPage.workId, epPage.unitId, epPage.pageUnitNumber, activeStorageKey, epPage.updatedAt) {
                        RecapSourceRegistry.getSource(
                            workId = epPage.workId,
                            unitId = epPage.unitId,
                            pageUnitNumber = epPage.pageUnitNumber,
                            storageKey = activeStorageKey
                        )
                    }
                    EpisodeSingleJournalCard(
                        workTitle = workTitle,
                        page = epPage,
                        displayLabel = displayLabel,
                        mediaType = mediaType,
                        unit = activeUnit,
                        memory = memory,
                        memoryPageNumber = memoryKey,
                        loggedAtMs = loggedAtMs,
                        stillUrl = resolvedUrl,
                        parallaxOffset = offsetFraction,
                        castRoster = castRoster,
                        spoilerMode = spoilerMode,
                        imageTier = imageTier,
                        currentProgress = currentProgress,
                        hasNextWatchedPage = nextPageIndex != null,
                        isGenerating = isGenerating,
                        pageSource = pageSource,
                        hasPrebuiltLibraryEntry = hasPrebuiltLibraryEntry(epPage.pageUnitNumber),
                        onNextHookClick = {
                            if (nextPageIndex != null) {
                                scope.launch { pagerState.animateScrollToPage(nextPageIndex) }
                            }
                        },
                        onSaveMemory = { rating, tag, note ->
                            onSaveEpisodeMemory(
                                epPage.unitId,
                                memoryKey,
                                rating,
                                tag,
                                note
                            )
                        },
                        onSelectEntity = { entList, idx ->
                            activeCharacterModal = InPlayModalPayload(
                                entities = entList,
                                initialIndex = idx,
                                displayLabel = displayLabel,
                                workId = epPage.workId,
                                unitId = epPage.unitId,
                                pageUnitNumber = epPage.pageUnitNumber,
                                episodeContext = epPage.hookTitle + if (epPage.prevBridge.isNotBlank()) " — ${epPage.prevBridge}" else ""
                            )
                        },
                        onJumpToFinale = {
                            scope.launch { pagerState.animateScrollToPage((totalPagerCount - 1).coerceAtLeast(0)) }
                        },
                        onShareCard = { isMasked ->
                            scope.launch {
                                val file = EpisodeShareCardExporter.exportCard(
                                    context = context,
                                    payload = EpisodeShareCardPayload(
                                        workTitle = workTitle,
                                        displayLabel = displayLabel,
                                        hookTitle = epPage.hookTitle,
                                        pulseLines = decodePulseLines(epPage.pulseLinesJson),
                                        rating10 = memory?.rating10,
                                        reactionTag = memory?.reactionTag,
                                        isSpoilerMasked = isMasked,
                                        stillUrl = resolvedUrl
                                    )
                                )
                                EpisodeShareCardExporter.launchShareSheet(
                                    context = context,
                                    cardFile = file,
                                    title = "$workTitle · $displayLabel"
                                )
                            }
                        },
                        onRegeneratePage = {
                            onRegeneratePage?.invoke(epPage.pageUnitNumber) ?: onRebuild()
                        },
                        onRebuild = onRebuild,
                        onCheckPrebuiltLibrary = onCheckPrebuiltLibrary?.let { cb ->
                            { onResult -> cb(epPage.unitId, epPage.pageUnitNumber, onResult) }
                        },
                        onUsePrebuiltLibrary = onUsePrebuiltLibrary?.let { cb -> { cb(epPage.pageUnitNumber) } }
                    )
                }
            }
        }

        // Compact bottom page dock (tap to open Episode Scrubber Grid)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val activeLabel = remember(pagerState.currentPage, sortedPages, skipCoverPage, showLastPage, lastPagePagerIndex, activeUnit, mediaType) {
                when {
                    showLastPage && pagerState.currentPage == lastPagePagerIndex -> "Finale"
                    !skipCoverPage && pagerState.currentPage == 0 -> "Cover"
                    else -> {
                        val epIdx = if (skipCoverPage) pagerState.currentPage else pagerState.currentPage - 1
                        sortedPages.getOrNull(epIdx)?.let { formatJournalDisplayLabel(it, activeUnit, mediaType) } ?: "Page"
                    }
                }
            }
            Surface(
                onClick = { if (sortedPages.isNotEmpty()) showJumpGrid = true },
                shape = RoundedCornerShape(999.dp),
                color = OnyxRaised,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.heightIn(min = 34.dp).testTag("journal_page_dock")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = activeLabel,
                        color = ChampagneGold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} / $totalPagerCount",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
            }
        }
    }

    // Spring-expanded IN PLAY character detail modal (UI-only NovaMotion slide+fade; Ep-locked logic untouched)
    val modalReducedMotion = rememberNovaReducedMotion()
    var lastCharacterModalPayload by remember { mutableStateOf<InPlayModalPayload?>(null) }
    if (activeCharacterModal != null) {
        lastCharacterModalPayload = activeCharacterModal
    }
    AnimatedVisibility(
        visible = activeCharacterModal != null,
        enter = NovaMotion.sheetSlideEnter(modalReducedMotion),
        exit = NovaMotion.sheetSlideExit(modalReducedMotion)
    ) {
        lastCharacterModalPayload?.let { payload ->
            InPlayCharacterDetailModal(
                entities = payload.entities,
                initialIndex = payload.initialIndex,
                castRoster = castRoster,
                displayLabel = payload.displayLabel,
                imageTier = imageTier,
                mediaType = mediaType,
                spoilerMode = spoilerMode,
                language = language,
                workId = payload.workId,
                workTitle = workTitle,
                unitId = payload.unitId,
                pageUnitNumber = payload.pageUnitNumber,
                episodeContext = payload.episodeContext,
                debutChapterByName = debutChapterByName,
                artworkTint = artworkTint,
                allowDeepDive = payload.allowDeepDive,
                onDismiss = { activeCharacterModal = null }
            )
        }
    }

    // Episode Scrubber / Grid Jump Sheet
    if (showJumpGrid) {
        EpisodeJumpGridSheet(
            title = workTitle,
            unit = activeUnit,
            mediaType = mediaType,
            pages = sortedPages,
            memoriesByPage = memoryByPage,
            mediaRefMap = mediaRefMap,
            fallbackBackdropUrl = heroBackdropUrl,
            spoilerMode = spoilerMode,
            imageTier = imageTier,
            currentEpIndex = if (skipCoverPage) pagerState.currentPage else pagerState.currentPage - 1,
            onSelectEpIndex = { epIdx ->
                showJumpGrid = false
                val target = if (skipCoverPage) epIdx else epIdx + 1
                scope.launch { pagerState.animateScrollToPage(target.coerceIn(0, totalPagerCount - 1)) }
            },
            onDismiss = { showJumpGrid = false }
        )
    }

    // Fallback lazy-paginated full cast sheet for "+N Cast" when caller didn't supply one
    if (showCastSheet && castRoster.isNotEmpty()) {
        CastCharactersSheet(
            title = workTitle,
            cast = castRoster,
            useGridModeByDefault = castRoster.size >= 24,
            onDismiss = { showCastSheet = false }
        )
    }
}

@Composable
private fun SeasonCoverJournalPage(
    workTitle: String,
    mediaType: String,
    unit: SeasonUnitEntity?,
    pages: List<EpisodeRecapPageEntity>,
    mediaRefMap: Map<String, MediaAssetRefEntity>,
    fallbackBackdropUrl: String?,
    currentProgress: Int,
    spoilerMode: SpoilerMode,
    imageTier: EffectiveImageTier,
    onJumpToPage: (Int) -> Unit
) {
    val label = unit?.let { VaultRollupEngine.formatUnitChipLabel(it) } ?: mediaType.uppercase()
    val total = unit?.totalEpisodes
    val twistCount = remember(pages) { pages.count { it.isMajorTwist } }
    val headerImgUrl = remember(fallbackBackdropUrl, imageTier) {
        resolveMediaUrl(null, fallbackBackdropUrl, imageTier, allowFallbackBackdrop = true)
    }

    SpatialGlassSurface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "cover_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(OnyxRaised)
                ) {
                    AdaptiveSpoilerBannerImage(
                        imageUrl = headerImgUrl,
                        contentDescription = "$workTitle cover",
                        isSpoilerMasked = false,
                        parallaxOffset = 0f,
                        watermarkText = label
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, VoidBlack.copy(alpha = 0.35f), VoidBlack)
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "$label · JOURNAL COVER",
                            color = ChampagneGold,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.3.sp
                        )
                        Text(
                            text = workTitle,
                            color = PureWhite,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 21.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item(key = "cover_stats") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CoverStatPill(
                        label = "PROGRESS",
                        value = com.example.domain.ReleaseEligibilityResolver.formatProgressLabel(
                            mediaType = mediaType,
                            watchedCount = currentProgress,
                            totalEpisodes = total,
                            verifiedAiredCount = unit?.verifiedAiredCount,
                            episodeCountStatus = unit?.episodeCountStatus,
                            volumesRead = unit?.volumesRead,
                            totalVolumes = unit?.totalVolumes
                        ),
                        accent = FrostCyan,
                        modifier = Modifier.weight(1f)
                    )
                    CoverStatPill(
                        label = "PAGES",
                        value = "${pages.size}",
                        accent = ChampagneGold,
                        modifier = Modifier.weight(1f)
                    )
                    if (twistCount > 0) {
                        CoverStatPill(
                            label = "TWISTS",
                            value = "$twistCount",
                            accent = ChampagneGold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (pages.isNotEmpty()) {
                item(key = "cover_strip") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "EPISODE GALLERY",
                            color = TextTertiary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(
                                items = pages,
                                key = { _, p -> "${p.unitId}_${p.pageUnitNumber}" }
                            ) { idx, p ->
                                val ref = p.mediaRefId?.let { mediaRefMap[it] }
                                val isSafeThumb = spoilerMode == SpoilerMode.SPOILER_FREE
                                val thumbUrl = remember(ref, fallbackBackdropUrl, imageTier, isSafeThumb) {
                                    resolveMediaUrl(ref, fallbackBackdropUrl, imageTier, allowFallbackBackdrop = true, isSafeMode = isSafeThumb)
                                }
                                val shouldMask = !isSafeThumb && p.isMajorTwist
                                val tilePrefix = if (com.example.domain.ReleaseEligibilityResolver.isPrintMedia(mediaType)) "CH" else "EP"
                                val tileNumText = "$tilePrefix ${((unit?.episodeOffset ?: 0) + p.pageUnitNumber).toString().padStart(2, '0')}"
                                Column(
                                    modifier = Modifier
                                        .width(118.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onJumpToPage(idx) },
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(OnyxRaised)
                                            .border(0.75.dp, GlassBorder, RoundedCornerShape(12.dp))
                                    ) {
                                        if (thumbUrl != null) {
                                            AdaptiveSpoilerBannerImage(
                                                imageUrl = thumbUrl,
                                                contentDescription = p.displayLabel,
                                                isSpoilerMasked = shouldMask,
                                                parallaxOffset = 0f,
                                                watermarkText = p.pageUnitNumber.toString().padStart(2, '0'),
                                                compact = true
                                            )
                                        } else {
                                            ObsidianEditorialNumeralTile(
                                                numeralLabel = tileNumText,
                                                hookTitle = p.hookTitle
                                            )
                                        }
                                        if (p.isMajorTwist) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(ChampagneGold)
                                            )
                                        }
                                    }
                                    Text(
                                        text = p.displayLabel.ifBlank { "Ep ${p.pageUnitNumber}" },
                                        color = TextPrimary,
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
    }
}

@Composable
private fun CoverStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = OnyxRaised,
        border = BorderStroke(1.dp, GlassBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = TextTertiary,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Text(
                text = value,
                color = accent,
                fontFamily = OutfitFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EpisodeSingleJournalCard(
    workTitle: String,
    page: EpisodeRecapPageEntity,
    displayLabel: String,
    mediaType: String,
    unit: SeasonUnitEntity?,
    memory: EpisodeMemoryEntity?,
    memoryPageNumber: Int,
    loggedAtMs: Long?,
    stillUrl: String?,
    parallaxOffset: Float,
    castRoster: List<UnifiedCastMember>,
    spoilerMode: SpoilerMode,
    imageTier: EffectiveImageTier,
    currentProgress: Int,
    hasNextWatchedPage: Boolean,
    isGenerating: Boolean,
    pageSource: RecapPageSource,
    hasPrebuiltLibraryEntry: Boolean,
    onNextHookClick: () -> Unit,
    onSaveMemory: (rating10: Int?, reactionTag: String?, noteText: String) -> Unit,
    onSelectEntity: (List<RecapEntityChip>, Int) -> Unit,
    onJumpToFinale: () -> Unit,
    onShareCard: (isSpoilerMasked: Boolean) -> Unit,
    onRegeneratePage: () -> Unit,
    onRebuild: () -> Unit,
    onCheckPrebuiltLibrary: (((Boolean) -> Unit) -> Unit)?,
    onUsePrebuiltLibrary: (() -> Unit)?
) {
    val pulseLines = remember(page.pulseLinesJson) { decodePulseLines(page.pulseLinesJson) }
    val beats = remember(page.beatsJson) { decodeBeats(page.beatsJson) }
    val entities = remember(page.entitiesJson, page.storageKey, page.workId, page.unitId, page.pageUnitNumber, page.updatedAt) {
        decodeEntityChips(
            json = page.entitiesJson,
            cacheKey = "${page.storageKey}|${page.workId}|${page.unitId}|${page.pageUnitNumber}|${page.updatedAt}"
        )
    }
    val isSafeMode = spoilerMode == SpoilerMode.SPOILER_FREE
    var twistBannerRevealed by remember(page.unitId, page.pageUnitNumber, spoilerMode) {
        mutableStateOf(!(page.isMajorTwist && spoilerMode == SpoilerMode.FULL))
    }
    val bannerMasked = isSafeMode || !twistBannerRevealed
    val numeralWatermark = remember(page.pageUnitNumber, unit?.episodeOffset) {
        val displayed = (unit?.episodeOffset ?: 0) + page.pageUnitNumber
        if (displayed > 0) displayed.toString().padStart(2, '0') else ""
    }

    val isMovie = mediaType.equals("movie", true)
    val listState = rememberLazyListState()
    val localScope = rememberCoroutineScope()
    val hasMovieJumpBar = isMovie && beats.size >= 2
    val pulseOffset = if (pulseLines.isNotEmpty()) 1 else 0
    val beatsStartIndex = 2 + pulseOffset
    val castItemIndex = beatsStartIndex + beats.size
    val memoryItemIndex = castItemIndex + 1 + (if (page.nextUpHook.isNotBlank()) 1 else 0)

    SpatialGlassSurface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sleek Movie Act Jump Bar pinned above the watched Movie breakdown scroll area
            if (hasMovieJumpBar) {
                MovieActJumpBar(
                    actCount = beats.size.coerceAtMost(3),
                    hasCast = entities.isNotEmpty(),
                    onJumpToAct = { actIdx ->
                        val target = (beatsStartIndex + actIdx).coerceAtLeast(0)
                        localScope.launch { listState.animateScrollToItem(target) }
                    },
                    onJumpToCast = {
                        localScope.launch { listState.animateScrollToItem(castItemIndex) }
                    },
                    onJumpToFinale = {
                        if (hasNextWatchedPage) onJumpToFinale()
                        else localScope.launch { listState.animateScrollToItem(memoryItemIndex) }
                    }
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Adaptive 16:9 parallax banner + EPISODE 06 header badge
                    item(key = "ep_banner") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .background(OnyxRaised)
                            .then(
                                if (!isSafeMode && !twistBannerRevealed) {
                                    Modifier.clickable { twistBannerRevealed = true }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        AdaptiveSpoilerBannerImage(
                            imageUrl = stillUrl,
                            contentDescription = "$workTitle $displayLabel",
                            // Safe mode already shows the safe work banner/backdrop (never blur-gated).
                            isSpoilerMasked = !isSafeMode && !twistBannerRevealed,
                            parallaxOffset = parallaxOffset,
                            watermarkText = numeralWatermark,
                            applyFilmGrainScrim = !isSafeMode && stillUrl != null
                        )

                        // Seamless bottom fade into VoidBlack
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            VoidBlack.copy(alpha = 0.25f),
                                            Color.Transparent,
                                            VoidBlack.copy(alpha = 0.90f)
                                        )
                                    )
                                )
                        )

                        // Top header bar: EPISODE 06 pill + Spoiler-free / Share
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = VoidBlack.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = displayLabel,
                                    color = ChampagneGold,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isSafeMode) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = VoidBlack.copy(alpha = 0.72f),
                                        border = BorderStroke(1.dp, Color(HighlightCategory.CHARACTER.fgArgb).copy(alpha = 0.4f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Shield,
                                                contentDescription = null,
                                                tint = Color(HighlightCategory.CHARACTER.fgArgb),
                                                modifier = Modifier.size(10.dp)
                                            )
                                            Text(
                                                text = "Safe",
                                                color = Color(HighlightCategory.CHARACTER.fgArgb),
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onShareCard(bannerMasked) },
                                    modifier = Modifier.testTag("journal_share_button_${page.pageUnitNumber}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(VoidBlack.copy(alpha = 0.70f))
                                            .border(0.75.dp, GlassBorder, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.IosShare,
                                            contentDescription = "Share episode card",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Spoiler tap-to-reveal overlay for watched Twist episodes in Full mode
                        if (!isSafeMode && !twistBannerRevealed) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = VoidBlack.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        tint = ChampagneGold,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Tap to reveal twist frame",
                                        color = ChampagneGold,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Preserved EPISODE 6 Title + short prior context bridge
                item(key = "ep_title_bridge") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = page.hookTitle.ifBlank { displayLabel },
                            color = PureWhite,
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            lineHeight = 24.sp
                        )
                        if (page.prevBridge.isNotBlank()) {
                            Text(
                                text = page.prevBridge,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }

                // 3. 10-SECOND PULSE glass card
                if (pulseLines.isNotEmpty()) {
                    item(key = "ep_pulse") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = OnyxRaised,
                            border = BorderStroke(1.dp, GlassBorder),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "10-SECOND PULSE",
                                    color = TextTertiary,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                                pulseLines.take(2).forEach { line ->
                                    Text(
                                        text = line,
                                        color = TextPrimary,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Beat / Twist reveal cards
                if (beats.isNotEmpty()) {
                    itemsIndexed(
                        items = beats,
                        key = { idx, b -> "${page.unitId}_${page.pageUnitNumber}_b_${idx}_${b.epRef}" }
                    ) { _, bullet ->
                        JournalBeatRevealCard(
                            bullet = bullet,
                            allowTwistBlur = spoilerMode == SpoilerMode.FULL && bullet.isMajorTwist,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                    }
                }

                // 5. Strictly episode-scoped IN PLAY strip (with legacy Refresh chip when untagged)
                item(key = "ep_in_play") {
                    InPlayCharacterStrip(
                        entities = entities,
                        castRoster = castRoster,
                        imageTier = imageTier,
                        displayLabel = displayLabel,
                        onSelectEntityIndex = { idx -> onSelectEntity(entities, idx) },
                        onRefreshPage = if (entities.isEmpty()) onRegeneratePage else null,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }

                // 6. Clickable NEXT-UP HOOK
                if (page.nextUpHook.isNotBlank()) {
                    item(key = "ep_next_hook") {
                        val unitShort = if (mediaType.equals("manga", true) || mediaType.equals("manhwa", true) || mediaType.equals("manhua", true)) "Ch" else "Ep"
                        val nextDisplayedNum = (unit?.episodeOffset ?: 0) + page.pageUnitNumber + 1
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ChampagneGold.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp)
                                .then(
                                    if (hasNextWatchedPage) {
                                        Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onNextHookClick)
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = if (hasNextWatchedPage) "NEXT-UP HOOK" else "NEXT-UP · WATCH $unitShort $nextDisplayedNum TO UNLOCK",
                                        color = ChampagneGold,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.1.sp
                                    )
                                    Text(
                                        text = page.nextUpHook,
                                        color = TextPrimary,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                                if (hasNextWatchedPage) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = "Next episode page",
                                        tint = ChampagneGold,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = ChampagneGold.copy(alpha = 0.6f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 7. Quiet Collapsed Stream-Shared "My Ep Memory" Footer
                item(key = "ep_memory_footer") {
                    EpisodeMemoryFooterCard(
                        memory = memory,
                        isMovieUnit = mediaType.equals("movie", true) && memoryPageNumber == 0,
                        loggedAtMs = loggedAtMs,
                        onSave = onSaveMemory,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }

                item(key = "journal_source_actions_footer") {
                    RecapSourceActionsFooter(
                        mediaType = mediaType,
                        unit = unit,
                        page = page,
                        currentProgress = currentProgress,
                        pageSource = pageSource,
                        isGenerating = isGenerating,
                        hasPrebuiltLibraryEntry = hasPrebuiltLibraryEntry,
                        onRegeneratePage = onRegeneratePage,
                        onRebuildSeason = onRebuild,
                        onCheckPrebuiltLibrary = onCheckPrebuiltLibrary,
                        onUsePrebuiltLibrary = onUsePrebuiltLibrary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                    )
                }
            }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(22.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, VoidBlack.copy(alpha = 0.85f))))
                )
            }
        }
    }
}

/**
 * Adaptive 16:9 image renderer with real spoiler masking on BOTH API 31+ (`RenderEffect`)
 * AND API 24–30 (pre-downsampled tiny box-blurred bitmap + obsidian frost seal).
 * Never lets bright twist frames bleed through.
 */
@Composable
private fun AdaptiveSpoilerBannerImage(
    imageUrl: String?,
    contentDescription: String,
    isSpoilerMasked: Boolean,
    parallaxOffset: Float,
    watermarkText: String,
    compact: Boolean = false,
    applyFilmGrainScrim: Boolean = false
) {
    val context = LocalContext.current
    var failed by remember(imageUrl) { mutableStateOf(false) }

    // On API 24–30 when masked, decode a tiny downsampled box-blurred bitmap from disk cache if available
    val legacyBlurredBitmap by produceState<Bitmap?>(initialValue = null, imageUrl, isSpoilerMasked) {
        if (!isSpoilerMasked || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || imageUrl.isNullOrBlank()) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            val file = NovaImagePipeline.openCachedMasterFile(context, imageUrl) ?: return@withContext null
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
                val blurred = AdaptiveImagePolicy.createSpoilerBlurredBitmap(raw, targetWidth = 44, radius = 3)
                raw.recycle()
                blurred
            }.getOrNull()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(OnyxRaised)) {
        // Tier-Final branded obsidian artwork card underneath (deep vignette + titanium hairline + numeral monogram)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(OnyxRaised, Onyx, VoidBlack)
                    )
                ),
            contentAlignment = Alignment.CenterEnd
        ) {
            if (!compact) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .border(0.5.dp, GlassBorder.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                )
            }
            if (watermarkText.isNotBlank()) {
                Text(
                    text = watermarkText,
                    color = ChampagneGold.copy(alpha = if (compact) 0.18f else 0.13f),
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = if (compact) 28.sp else 92.sp,
                    modifier = Modifier.padding(end = if (compact) 8.dp else 22.dp)
                )
            }
        }

        if (!imageUrl.isNullOrBlank() && !failed) {
            if (isSpoilerMasked && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                // Real API 24–30 spoiler masking: show pre-blurred bitmap or solid frosted obsidian
                if (legacyBlurredBitmap != null) {
                    Image(
                        bitmap = legacyBlurredBitmap!!.asImageBitmap(),
                        contentDescription = contentDescription,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(VoidBlack.copy(alpha = if (legacyBlurredBitmap != null) 0.56f else 0.88f))
                )
            } else {
                val request = remember(context, imageUrl) {
                    ImageRequest.Builder(context)
                        .data(imageUrl)
                        .crossfade(true)
                        .build()
                }
                // Ambient soft wash behind cropped banner so mismatched aspects never look harsh
                if (!compact && !isSpoilerMasked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.35f,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(22.dp)
                    )
                }
                AsyncImage(
                    model = request,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    onError = { failed = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = parallaxOffset * 28f
                            scaleX = 1.06f
                            scaleY = 1.06f
                        }
                        .then(
                            if (isSpoilerMasked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.blur(26.dp)
                            } else {
                                Modifier
                            }
                        )
                )
                // Subtle cinematic dark scrim + procedural film grain so w300 stills feel intentional & refined
                if (applyFilmGrainScrim && !compact && !isSpoilerMasked) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        VoidBlack.copy(alpha = 0.16f),
                                        VoidBlack.copy(alpha = 0.08f),
                                        VoidBlack.copy(alpha = 0.34f)
                                    )
                                )
                            )
                    )
                    SubtleFilmGrainOverlay(modifier = Modifier.fillMaxSize())
                }
                if (isSpoilerMasked) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(VoidBlack.copy(alpha = 0.45f))
                    )
                }
            }
        } else if (!compact) {
            SubtleFilmGrainOverlay(modifier = Modifier.fillMaxSize())
        }
    }
}

/** Lightweight deterministic procedural grain (zero bitmap allocation) softening w300 stills & fallback cards. */
@Composable
private fun SubtleFilmGrainOverlay(modifier: Modifier = Modifier) {
    val points = remember {
        var seed = 0x5F3759DF
        List(160) {
            seed = seed * 1664525 + 1013904223
            val x = ((seed ushr 16) and 0xFFFF) / 65535f
            seed = seed * 1664525 + 1013904223
            val y = ((seed ushr 16) and 0xFFFF) / 65535f
            seed = seed * 1664525 + 1013904223
            val alpha = 0.025f + (((seed ushr 16) and 0xFF) / 255f) * 0.035f
            Triple(x, y, alpha)
        }
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        points.forEach { (fx, fy, a) ->
            drawCircle(
                color = PureWhite.copy(alpha = a),
                radius = 1.2f,
                center = Offset(fx * w, fy * h)
            )
        }
    }
}

@Composable
private fun JournalBeatRevealCard(
    bullet: RecapBullet,
    allowTwistBlur: Boolean,
    modifier: Modifier = Modifier
) {
    var revealed by remember(bullet.epRef, allowTwistBlur) { mutableStateOf(!allowTwistBlur) }
    val styled = remember(bullet.content, bullet.highlights) {
        buildJournalHighlightedText(bullet.content, bullet.highlights)
    }
    val pillColor = remember(bullet.semanticPill) {
        when (bullet.semanticPill.trim().lowercase()) {
            "twist" -> Color(HighlightCategory.TWIST.fgArgb)
            "fight", "power-up", "power up" -> Color(HighlightCategory.POWER.fgArgb)
            "emotional", "critical" -> Color(HighlightCategory.CRITICAL.fgArgb)
            "lore" -> Color(HighlightCategory.CHARACTER.fgArgb)
            else -> Color(HighlightCategory.LOCATION.fgArgb)
        }
    }

    Surface(
        onClick = { if (!revealed) revealed = true },
        shape = RoundedCornerShape(16.dp),
        color = OnyxRaised,
        border = BorderStroke(
            1.dp,
            if (bullet.isMajorTwist && revealed) ChampagneGold.copy(alpha = 0.36f) else GlassBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (bullet.epRef.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = GlassFillBright
                    ) {
                        Text(
                            text = formatEpBadge(bullet.epRef),
                            color = Color(HighlightCategory.LOCATION.fgArgb),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = pillColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = bullet.semanticPill.ifBlank { "Beat" },
                        color = pillColor,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                if (bullet.title.isNotBlank()) {
                    Text(
                        text = bullet.title,
                        color = TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Box {
                if (!revealed && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VoidBlack.copy(alpha = 0.90f),
                        modifier = Modifier.fillMaxWidth().height(54.dp)
                    ) {}
                } else {
                    Text(
                        text = styled,
                        color = TextPrimary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        modifier = if (!revealed) Modifier.blur(10.dp) else Modifier
                    )
                }
                if (!revealed) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(999.dp))
                            .background(VoidBlack.copy(alpha = 0.88f))
                            .border(0.75.dp, ChampagneGold.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = ChampagneGold,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Tap to reveal twist",
                            color = ChampagneGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeMemoryFooterCard(
    memory: EpisodeMemoryEntity?,
    isMovieUnit: Boolean,
    loggedAtMs: Long?,
    onSave: (rating10: Int?, reactionTag: String?, noteText: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val memoryToken = Triple(memory?.unitId, memory?.pageUnitNumber, memory?.updatedAt)
    var expanded by remember { mutableStateOf(false) }
    var rating by remember(memoryToken) { mutableStateOf(memory?.rating10) }
    var tag by remember(memoryToken) { mutableStateOf(memory?.reactionTag?.takeIf { it.isNotBlank() }) }
    var noteDraft by remember(memoryToken) { mutableStateOf(memory?.noteText.orEmpty()) }
    var isNoteFocused by remember { mutableStateOf(false) }

    val savedRating = memory?.rating10
    val savedTag = memory?.reactionTag?.takeIf { it.isNotBlank() }
    val savedNote = memory?.noteText?.trim().orEmpty()
    val maxNoteLen = remember(savedNote) { maxOf(200, savedNote.length) }
    val hasContent = memory != null && (savedRating != null || savedTag != null || savedNote.isNotEmpty())
    val isDirty = rating != savedRating || tag != savedTag || noteDraft.trim() != savedNote

    val watchedAgo = remember(loggedAtMs) {
        if (loggedAtMs != null && loggedAtMs > 0L) {
            DateUtils.getRelativeTimeSpanString(loggedAtMs).toString()
        } else ""
    }

    val collapsedPreview = remember(savedRating, savedTag, savedNote) {
        buildAnnotatedString {
            var needsDot = false
            if (savedRating != null) {
                pushStyle(SpanStyle(color = ChampagneGold, fontWeight = FontWeight.Bold))
                append("★ $savedRating/10")
                pop()
                needsDot = true
            }
            if (savedTag != null) {
                if (needsDot) {
                    pushStyle(SpanStyle(color = TextTertiary))
                    append(" · ")
                    pop()
                }
                pushStyle(SpanStyle(color = FrostCyan, fontWeight = FontWeight.Medium))
                append(savedTag)
                pop()
                needsDot = true
            }
            if (savedNote.isNotEmpty()) {
                if (needsDot) {
                    pushStyle(SpanStyle(color = TextTertiary))
                    append(" · ")
                    pop()
                }
                pushStyle(SpanStyle(color = TextSecondary))
                append("\"$savedNote\"")
                pop()
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = OnyxRaised,
        border = BorderStroke(
            1.dp,
            when {
                isDirty && expanded -> FrostCyan.copy(alpha = 0.42f)
                hasContent -> FrostCyan.copy(alpha = 0.24f)
                else -> GlassBorder
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .testTag("ep_memory_footer_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header + optional single-line collapsed summary preview
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (hasContent) Icons.Rounded.EditNote else Icons.Rounded.BookmarkBorder,
                        contentDescription = null,
                        tint = if (hasContent) FrostCyan else TextTertiary,
                        modifier = Modifier.size(17.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isMovieUnit) "My Movie Memory" else "My Ep Memory",
                                color = if (hasContent) PureWhite else TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            if (isDirty && !expanded) {
                                Text(
                                    text = "· Unsaved",
                                    color = ChampagneGold,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                        if (!expanded) {
                            if (hasContent) {
                                Text(
                                    text = collapsedPreview,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = "Tap to add rating or thought",
                                    color = TextTertiary,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (watchedAgo.isNotBlank() && !expanded && !hasContent) {
                        Text(
                            text = watchedAgo,
                            color = TextTertiary,
                            fontSize = 10.sp,
                            maxLines = 1
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse memory" else "Expand memory",
                        tint = TextTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 13.dp, end = 13.dp, bottom = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Calm human-friendly privacy & sync caption
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = if (watchedAgo.isNotBlank()) "Watched $watchedAgo · Personal & private" else "Personal & private",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Synced across EN/HING & Full/Safe",
                            color = TextTertiary,
                            fontSize = 10.sp
                        )
                    }

                    // 1–10 Rating Selector (2×5 balanced grid — zero clipping on narrow phones)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Your Rating",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (rating != null) "$rating / 10" else "Tap to rate",
                                color = if (rating != null) ChampagneGold else TextTertiary,
                                fontSize = 11.sp,
                                fontWeight = if (rating != null) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                        listOf(1..5, 6..10).forEach { rowScores ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowScores.forEach { score ->
                                    val selected = rating == score
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                rating = if (selected) null else score
                                            }
                                            .testTag("ep_memory_rating_$score"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) ChampagneGoldSoft else GlassFillBright,
                                            border = BorderStroke(
                                                0.85.dp,
                                                if (selected) ChampagneGold.copy(alpha = 0.62f) else GlassBorder
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "$score",
                                                    color = if (selected) ChampagneGold else TextSecondary,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Balanced 3×2 mood / reaction chips (zero orphan wrapping)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        REACTION_TAGS.chunked(3).forEach { rowTags ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowTags.forEach { label ->
                                    val selected = tag == label
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                tag = if (selected) null else label
                                            }
                                            .testTag("ep_memory_tag_${label.lowercase()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (selected) FrostCyan.copy(alpha = 0.16f) else GlassFillBright,
                                            border = BorderStroke(
                                                0.85.dp,
                                                if (selected) FrostCyan.copy(alpha = 0.5f) else GlassBorder
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(36.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = label,
                                                    color = if (selected) FrostCyan else TextSecondary,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 1–2 line personal note with focus border + gentle near-limit char counter
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(VoidBlack.copy(alpha = 0.58f))
                                .border(
                                    width = if (isNoteFocused) 1.dp else 0.75.dp,
                                    color = if (isNoteFocused) FrostCyan.copy(alpha = 0.55f) else GlassBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (noteDraft.isEmpty()) {
                                Text(
                                    text = "One quick thought from this episode…",
                                    color = TextTertiary,
                                    fontSize = 12.sp
                                )
                            }
                            BasicTextField(
                                value = noteDraft,
                                onValueChange = { noteDraft = it.take(maxNoteLen) },
                                textStyle = TextStyle(color = TextPrimary, fontSize = 12.5.sp, lineHeight = 18.sp),
                                cursorBrush = SolidColor(FrostCyan),
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { isNoteFocused = it.isFocused }
                                    .testTag("ep_memory_note_input")
                            )
                        }
                        if (noteDraft.length >= 150) {
                            Text(
                                text = "${noteDraft.length}/$maxNoteLen",
                                color = if (noteDraft.length >= maxNoteLen) ChampagneGold else TextTertiary,
                                fontSize = 10.sp,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth().padding(end = 2.dp)
                            )
                        }
                    }

                    // Explicit save states: Unsaved -> Save Memory | Saved & clean -> Saved ✓ + Clear
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasContent && !isDirty) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSave(null, null, "")
                                    }
                                    .padding(horizontal = 8.dp)
                                    .testTag("ep_memory_clear_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Clear memory",
                                    tint = TextTertiary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Clear",
                                    color = TextTertiary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(4.dp))
                        }

                        when {
                            isDirty -> {
                                Surface(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSave(rating, tag, noteDraft.trim())
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = FrostCyan.copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("ep_memory_save_button")
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Save Memory",
                                            color = FrostCyan,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            hasContent -> {
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = 6.dp, vertical = 12.dp)
                                        .testTag("ep_memory_saved_indicator"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Memory saved",
                                        tint = CompletedMint.copy(alpha = 0.9f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Saved",
                                        color = CompletedMint.copy(alpha = 0.9f),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = "Not saved yet",
                                    color = TextTertiary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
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
 * Calm dark-luxury footer replacing the detached `Rebuild pages` button.
 * Displays source provenance (`AI Recap` vs future `Library Recap`) and opens a compact
 * scope-clear bottom sheet for `Regenerate Ep X` vs `Rebuild season`.
 */
@Composable
private fun RecapSourceActionsFooter(
    mediaType: String,
    unit: SeasonUnitEntity?,
    page: EpisodeRecapPageEntity,
    currentProgress: Int,
    pageSource: RecapPageSource,
    isGenerating: Boolean,
    hasPrebuiltLibraryEntry: Boolean,
    onRegeneratePage: () -> Unit,
    onRebuildSeason: () -> Unit,
    onCheckPrebuiltLibrary: (((Boolean) -> Unit) -> Unit)?,
    onUsePrebuiltLibrary: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var showSheet by remember { mutableStateOf(false) }
    var sharedAvailableForSheet by remember(page.unitId, page.pageUnitNumber, hasPrebuiltLibraryEntry) {
        mutableStateOf(hasPrebuiltLibraryEntry)
    }
    LaunchedEffect(showSheet, pageSource, page.unitId, page.pageUnitNumber) {
        if (showSheet && pageSource == RecapPageSource.USER_OVERRIDDEN && onCheckPrebuiltLibrary != null) {
            onCheckPrebuiltLibrary { available ->
                sharedAvailableForSheet = available
            }
        } else if (!showSheet) {
            sharedAvailableForSheet = hasPrebuiltLibraryEntry
        }
    }
    val isMovie = mediaType.equals("movie", true)
    val isPrint = com.example.domain.ReleaseEligibilityResolver.isPrintMedia(mediaType)
    val absNumber = (unit?.episodeOffset ?: 0) + page.pageUnitNumber
    val shortTarget = when {
        isMovie -> "Movie"
        isPrint -> "Ch ${absNumber.toString().padStart(2, '0')}"
        else -> "Ep ${absNumber.toString().padStart(2, '0')}"
    }
    val seasonLabel = when {
        isMovie -> "Movie"
        unit != null && unit.partNumber > 0 -> "S${unit.seasonNumber} · P${unit.partNumber}"
        unit != null -> "S${unit.seasonNumber}"
        else -> "Season"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(
            color = GlassBorder.copy(alpha = 0.65f),
            thickness = 0.75.dp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (pageSource == RecapPageSource.LIBRARY_PREBUILT) CompletedMint.copy(alpha = 0.8f)
                            else FrostCyan.copy(alpha = 0.65f)
                        )
                )
                Text(
                    text = "${pageSource.footerPrefix} · $shortTarget",
                    color = TextTertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                onClick = { if (!isGenerating) showSheet = true },
                enabled = !isGenerating,
                shape = RoundedCornerShape(999.dp),
                color = GlassFillBright,
                border = BorderStroke(0.85.dp, GlassBorder),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("recap_source_regenerate_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Recap options for $shortTarget",
                        tint = if (isGenerating) TextTertiary else TextSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isGenerating) "Updating…" else "Regenerate $shortTarget",
                        color = if (isGenerating) TextTertiary else TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }

    if (showSheet) {
        val eligibleWatched = if (isMovie) 1 else currentProgress.coerceAtLeast(page.pageUnitNumber)
        val chunkSize = RecapChunkPlanner.chunkSizeFor(mediaType, mediaType)
        val estimatedCalls = if (isMovie) 1 else ((eligibleWatched + chunkSize - 1) / chunkSize).coerceAtLeast(1)
        RecapPageActionsSheet(
            shortTarget = shortTarget,
            seasonLabel = seasonLabel,
            isMovie = isMovie,
            estimatedSeasonCalls = estimatedCalls,
            eligibleWatchedCount = eligibleWatched,
            hasPrebuiltLibraryEntry = pageSource == RecapPageSource.USER_OVERRIDDEN && sharedAvailableForSheet,
            onRegeneratePage = {
                showSheet = false
                onRegeneratePage()
            },
            onRebuildSeason = {
                showSheet = false
                onRebuildSeason()
            },
            onUsePrebuiltLibrary = onUsePrebuiltLibrary?.let { cb ->
                {
                    showSheet = false
                    cb()
                }
            },
            onDismiss = { showSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecapPageActionsSheet(
    shortTarget: String,
    seasonLabel: String,
    isMovie: Boolean,
    estimatedSeasonCalls: Int,
    eligibleWatchedCount: Int,
    hasPrebuiltLibraryEntry: Boolean,
    onRegeneratePage: () -> Unit,
    onRebuildSeason: () -> Unit,
    onUsePrebuiltLibrary: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmSeasonRebuild by remember { mutableStateOf(false) }
    val callsText = if (estimatedSeasonCalls == 1) "1 call" else "$estimatedSeasonCalls calls"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Onyx,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(GlassBorder)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp)
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recap Actions",
                    color = PureWhite,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text(
                    text = if (isMovie) shortTarget else "$shortTarget · $seasonLabel",
                    color = ChampagneGold,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Primary: Regenerate this page only
            Surface(
                onClick = onRegeneratePage,
                shape = RoundedCornerShape(16.dp),
                color = OnyxRaised,
                border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .testTag("recap_sheet_regen_page_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = FrostCyan,
                        modifier = Modifier.size(19.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Regenerate this page ($shortTarget)",
                            color = PureWhite,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Fresh AI rewrite · 1 call · replaces only $shortTarget",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }

            // Secondary: Rebuild season with inline confirmation
            if (!isMovie) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = OnyxRaised,
                    border = BorderStroke(
                        1.dp,
                        if (confirmSeasonRebuild) ChampagneGold.copy(alpha = 0.45f) else GlassBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recap_sheet_rebuild_season_card")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .clickable { confirmSeasonRebuild = !confirmSeasonRebuild }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GridView,
                                contentDescription = null,
                                tint = ChampagneGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Rebuild season ($seasonLabel)",
                                    color = PureWhite,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Re-generates $eligibleWatchedCount watched · $callsText",
                                    color = TextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }
                        AnimatedVisibility(visible = confirmSeasonRebuild) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = { confirmSeasonRebuild = false },
                                    shape = RoundedCornerShape(999.dp),
                                    color = GlassFillBright,
                                    border = BorderStroke(0.75.dp, GlassBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "Cancel",
                                            color = TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                Surface(
                                    onClick = onRebuildSeason,
                                    shape = RoundedCornerShape(999.dp),
                                    color = ChampagneGoldSoft,
                                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .heightIn(min = 48.dp)
                                        .testTag("recap_sheet_confirm_rebuild_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "Confirm ($callsText)",
                                            color = ChampagneGold,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Conditional hook for future pre-built GitHub Recap Library (hidden unless available)
            if (hasPrebuiltLibraryEntry && onUsePrebuiltLibrary != null) {
                Surface(
                    onClick = onUsePrebuiltLibrary,
                    shape = RoundedCornerShape(16.dp),
                    color = OnyxRaised,
                    border = BorderStroke(1.dp, CompletedMint.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .testTag("recap_sheet_use_library_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkBorder,
                            contentDescription = null,
                            tint = CompletedMint,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Use Pre-Built Library",
                                color = PureWhite,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Load curated recap · 0 AI calls",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
            }

            // Reassurance micro-note
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Your My Ep Memory & Manual notes stay safe.",
                    color = TextTertiary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun EpisodeJumpGridSheet(
    title: String,
    unit: SeasonUnitEntity?,
    mediaType: String,
    pages: List<EpisodeRecapPageEntity>,
    memoriesByPage: Map<Int, EpisodeMemoryEntity>,
    mediaRefMap: Map<String, MediaAssetRefEntity>,
    fallbackBackdropUrl: String?,
    spoilerMode: SpoilerMode,
    imageTier: EffectiveImageTier,
    currentEpIndex: Int,
    onSelectEpIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScrimModal)
                .clickable(onClick = onDismiss)
                .padding(horizontal = 16.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = GlassFillModalSheet,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .clickable(enabled = false) {}
                    .testTag("episode_jump_grid_sheet")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Jump to Episode",
                                color = PureWhite,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = "$title · ${pages.size} pages",
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close grid", tint = TextSecondary)
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    ) {
                        items(pages.size, key = { pages[it].pageUnitNumber }) { idx ->
                            val p = pages[idx]
                            val ref = p.mediaRefId?.let { mediaRefMap[it] }
                            val isSafeThumb = spoilerMode == SpoilerMode.SPOILER_FREE
                            val thumb = remember(ref, imageTier, isSafeThumb) {
                                resolveMediaUrl(ref, null, imageTier, allowFallbackBackdrop = false, isSafeMode = isSafeThumb)
                            }
                            val hasMemory = memoriesByPage[if (mediaType.equals("movie", true)) 0 else p.pageUnitNumber] != null
                            val selected = idx == currentEpIndex
                            val shouldMask = !isSafeThumb && p.isMajorTwist
                            val numText = ((unit?.episodeOffset ?: 0) + p.pageUnitNumber).toString().padStart(2, '0')
                            val tilePrefix = if (com.example.domain.ReleaseEligibilityResolver.isPrintMedia(mediaType)) "CH" else "EP"

                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) ChampagneGoldSoft else OnyxRaised)
                                    .border(
                                        1.dp,
                                        if (selected) ChampagneGold.copy(alpha = 0.65f) else GlassBorder,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelectEpIndex(idx) }
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(8.dp))
                                ) {
                                    if (thumb != null) {
                                        AdaptiveSpoilerBannerImage(
                                            imageUrl = thumb,
                                            contentDescription = p.displayLabel,
                                            isSpoilerMasked = shouldMask,
                                            parallaxOffset = 0f,
                                            watermarkText = numText,
                                            compact = true
                                        )
                                    } else {
                                        ObsidianEditorialNumeralTile(
                                            numeralLabel = "$tilePrefix $numText",
                                            hookTitle = p.hookTitle
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        if (p.isMajorTwist) {
                                            Box(Modifier.size(6.dp).clip(CircleShape).background(ChampagneGold))
                                        }
                                        if (hasMemory) {
                                            Box(Modifier.size(6.dp).clip(CircleShape).background(FrostCyan))
                                        }
                                    }
                                }
                                Text(
                                    text = formatJournalDisplayLabel(p, unit, mediaType),
                                    color = if (selected) ChampagneGold else TextPrimary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildJournalHighlightedText(
    rawText: String,
    highlights: List<RecapHighlight>
): AnnotatedString {
    if (highlights.isEmpty() || rawText.isBlank()) return AnnotatedString(rawText)
    return buildAnnotatedString {
        append(rawText)
        val occupied = BooleanArray(rawText.length)
        val sorted = highlights
            .filter { it.text.length >= 2 }
            .sortedWith(
                compareByDescending<RecapHighlight> { it.category.priority }
                    .thenByDescending { it.text.length }
            )
            .take(com.example.ai.RecapPromptConfig.MAX_HIGHLIGHTS_PER_BULLET)
        for (h in sorted) {
            val idx = rawText.indexOf(h.text, ignoreCase = false)
            if (idx < 0) continue
            val end = (idx + h.text.length).coerceAtMost(rawText.length)
            var overlaps = false
            for (i in idx until end) {
                if (occupied[i]) { overlaps = true; break }
            }
            if (!overlaps) {
                for (i in idx until end) occupied[i] = true
                addStyle(
                    style = SpanStyle(
                        color = Color(h.category.fgArgb),
                        background = Color(h.category.bgArgb),
                        fontWeight = FontWeight.Medium
                    ),
                    start = idx,
                    end = end
                )
            }
        }
    }
}
