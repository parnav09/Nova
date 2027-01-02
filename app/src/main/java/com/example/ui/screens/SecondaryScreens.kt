package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import coil.compose.AsyncImage
import com.example.R
import com.example.ai.RecapIdentityKey
import com.example.ai.RecapJobState
import com.example.ai.RecapPromptConfig
import com.example.ai.RecapTone
import com.example.data.local.ItemTagEntity
import com.example.data.local.RecapJobEntity
import com.example.data.local.RecapStreamCursorEntity
import com.example.data.local.SeasonUnitEntity
import com.example.data.local.VaultWorkView
import com.example.data.local.NotePageEntity
import com.example.data.local.SystemLogEntity
import com.example.data.local.TagEntity
import com.example.domain.NovaTextUtils
import com.example.domain.SmartIdentityEngine
import com.example.domain.VaultVerificationEngine
import com.example.ui.design.BackChevronButton
import com.example.ui.design.ChameleonColor
import com.example.ui.design.FranchiseLogoBadge
import com.example.ui.design.NovaEmblemBadge
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SkeletonGloss
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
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
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

/** Paginated dark-luxury Manual Notes diary + AI Recap mode sharing a unified peek pager. */
@Composable
fun SecretNotesScreen(
    title: String,
    @Suppress("UNUSED_PARAMETER") pageLimit: Int,
    pages: List<NotePageEntity>,
    onSavePage: (Int, String) -> Unit,
    onBack: () -> Unit,
    mediaType: String = "anime",
    currentProgress: Int = 0,
    heroBackdropUrl: String? = null,
    headerSubtitle: String = "",
    isSeasonCompleted: Boolean = false,
    lastProgressAtMs: Long? = null,
    initialLang: RecapPromptConfig.RecapLanguage = RecapPromptConfig.RecapLanguage.EN,
    initialSpoilerMode: RecapPromptConfig.SpoilerMode = RecapPromptConfig.SpoilerMode.FULL,
    recapTone: RecapTone = RecapTone.CINEMATIC,
    recapJobsForWork: List<RecapJobEntity> = emptyList(),
    recapCursorsForWork: List<RecapStreamCursorEntity> = emptyList(),
    aiNotesEn: List<NotePageEntity> = emptyList(),
    aiNotesHing: List<NotePageEntity> = emptyList(),
    aiNotesEnSafe: List<NotePageEntity> = emptyList(),
    aiNotesHingSafe: List<NotePageEntity> = emptyList(),
    recapState: com.example.ui.components.RecapUiState = com.example.ui.components.RecapUiState(),
    isCurrentItemGenerating: Boolean = false,
    onSelectionChange: (RecapPromptConfig.RecapLanguage, RecapPromptConfig.SpoilerMode) -> Unit = { _, _ -> },
    onToneChange: (RecapTone) -> Unit = {},
    onTriggerRecap: (
        RecapPromptConfig.RecapLanguage,
        RecapPromptConfig.SpoilerMode,
        Boolean
    ) -> Unit = { _, _, _ -> },
    onCancelRecap: (RecapPromptConfig.RecapLanguage, RecapPromptConfig.SpoilerMode) -> Unit = { _, _ -> },
    onContinueJob: (String) -> Unit = {},
    onOpenSystemHealth: () -> Unit = {},
    onOpenByokDialog: () -> Unit = {},
    units: List<SeasonUnitEntity> = emptyList(),
    activeUnit: SeasonUnitEntity? = null,
    episodePages: List<com.example.data.local.EpisodeRecapPageEntity> = emptyList(),
    episodeMemories: List<com.example.data.local.EpisodeMemoryEntity> = emptyList(),
    mediaRefMap: Map<String, com.example.data.local.MediaAssetRefEntity> = emptyMap(),
    progressLogs: List<com.example.data.local.ProgressLogEntity> = emptyList(),
    castRoster: List<com.example.data.remote.UnifiedCastMember> = emptyList(),
    imageTier: com.example.data.media.EffectiveImageTier = com.example.data.media.EffectiveImageTier.BALANCED_HD,
    rehydrationSummary: com.example.data.media.MediaRehydrationSummary = com.example.data.media.MediaRehydrationSummary(),
    onSelectUnit: (String) -> Unit = {},
    onSaveEpisodeMemory: (unitId: String, pageUnitNumber: Int, rating10: Int?, reactionTag: String?, noteText: String) -> Unit = { _, _, _, _, _ -> },
    onUpgradeLegacyBatch: () -> Unit = {},
    onDismissRehydrationBanner: () -> Unit = {},
    onRegenerateEpisodePage: (
        pageUnitNumber: Int,
        RecapPromptConfig.RecapLanguage,
        RecapPromptConfig.SpoilerMode
    ) -> Unit = { _, _, _ -> },
    onCheckPrebuiltLibrary: (
        unitId: String,
        pageUnitNumber: Int,
        RecapPromptConfig.RecapLanguage,
        RecapPromptConfig.SpoilerMode,
        onResult: (Boolean) -> Unit
    ) -> Unit = { _, _, _, _, cb -> cb(false) },
    onUsePrebuiltLibrary: (
        unitId: String,
        pageUnitNumber: Int,
        RecapPromptConfig.RecapLanguage,
        RecapPromptConfig.SpoilerMode
    ) -> Unit = { _, _, _, _ -> }
) {
    var mode by remember { mutableStateOf(com.example.ui.components.NotesMode.MANUAL) }
    var selectedLang by remember(initialLang) { mutableStateOf(initialLang) }
    var selectedSpoilerMode by remember(initialSpoilerMode) { mutableStateOf(initialSpoilerMode) }
    val manualPages = remember(pages) {
        pages.filter { !it.isAutoGenerated && it.pageIndex >= 0 }
    }
    val pageMap = remember(manualPages) { manualPages.associateBy { it.pageIndex } }
    var localFilledTrigger by remember { mutableStateOf(-1) }
    val highestSavedFilledIndex = remember(manualPages) {
        manualPages.filter { it.text.isNotBlank() }.maxOfOrNull { it.pageIndex } ?: -1
    }
    val highestFilledCount = (maxOf(highestSavedFilledIndex, localFilledTrigger) + 1).coerceAtLeast(0)
    val manualSoftCap = remember(highestFilledCount) {
        com.example.ui.components.computeSoftPageCap(
            filledOrHighestCount = highestFilledCount,
            baseCap = 5,
            step = 5
        )
    }

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { manualSoftCap })
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var showManualJumpSheet by remember { mutableStateOf(false) }

    val activeStorageKey = remember(selectedLang, selectedSpoilerMode) {
        RecapPromptConfig.storageKeyFor(selectedLang, selectedSpoilerMode)
    }
    val activeAiPages = remember(selectedLang, selectedSpoilerMode, aiNotesEn, aiNotesHing, aiNotesEnSafe, aiNotesHingSafe) {
        when {
            selectedLang == RecapPromptConfig.RecapLanguage.EN &&
                selectedSpoilerMode == RecapPromptConfig.SpoilerMode.FULL -> aiNotesEn
            selectedLang == RecapPromptConfig.RecapLanguage.HING &&
                selectedSpoilerMode == RecapPromptConfig.SpoilerMode.FULL -> aiNotesHing
            selectedLang == RecapPromptConfig.RecapLanguage.EN &&
                selectedSpoilerMode == RecapPromptConfig.SpoilerMode.SPOILER_FREE -> aiNotesEnSafe
            else -> aiNotesHingSafe
        }
    }
    val activeStreamJob = remember(recapJobsForWork, activeStorageKey) {
        recapJobsForWork.firstOrNull { it.storageKey == activeStorageKey }
    }
    val activeStreamCursor = remember(recapCursorsForWork, activeStorageKey) {
        recapCursorsForWork.firstOrNull { it.storageKey == activeStorageKey }
    }
    val effectiveGenerating = (isCurrentItemGenerating &&
        recapState.activeLanguage == selectedLang &&
        recapState.activeSpoilerMode == selectedSpoilerMode) ||
        activeStreamJob?.state == RecapJobState.RUNNING ||
        activeStreamJob?.state == RecapJobState.QUEUED

    var activeJournalPageLabel by remember { mutableStateOf("") }
    val hasInboxAlert = activeStreamJob?.state in setOf(
        RecapJobState.PAUSED_AUTH,
        RecapJobState.PAUSED_QUOTA,
        RecapJobState.PAUSED_RATE_LIMIT,
        RecapJobState.PAUSED_OFFLINE,
        RecapJobState.PAUSED_FORMAT_ERROR
    ) || !recapState.errorMessage.isNullOrBlank() || rehydrationSummary.isPaused

    val computedSubtitle = remember(headerSubtitle, mediaType, currentProgress, mode, activeJournalPageLabel) {
        if (headerSubtitle.isNotBlank()) headerSubtitle
        else {
            val modeLabel = if (mode == com.example.ui.components.NotesMode.AI) "AI RECAP" else "NOTES"
            val unit = if (com.example.domain.ReleaseEligibilityResolver.isPrintMedia(mediaType)) "CH" else "EP"
            when {
                mode == com.example.ui.components.NotesMode.AI && activeJournalPageLabel.isNotBlank() ->
                    "$modeLabel · $activeJournalPageLabel"
                mediaType.equals("movie", true) -> "$modeLabel · MOVIE"
                currentProgress > 0 -> "$modeLabel · $unit ${currentProgress.toString().padStart(2, '0')}"
                else -> modeLabel
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
    ) {
        // Subtle blurred ~8% hero artwork wash fading seamlessly into VoidBlack
        if (!heroBackdropUrl.isNullOrBlank()) {
            AsyncImage(
                model = heroBackdropUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.09f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .blur(32.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, VoidBlack.copy(alpha = 0.72f), VoidBlack)
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding()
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = PureWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = computedSubtitle,
                        color = TextTertiary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSystemHealth)
                        .testTag("notes_header_inbox_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Inbox,
                        contentDescription = "Open System Health Inbox",
                        tint = if (hasInboxAlert) ChampagneGold else TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                    if (hasInboxAlert) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(ChampagneGold)
                        )
                    }
                }
                com.example.ui.components.NotesModeToggle(
                    mode = mode,
                    onSelect = { mode = it }
                )
            }

            if (mode == com.example.ui.components.NotesMode.MANUAL) {
                Spacer(Modifier.height(4.dp))
                val starterPrompts = remember {
                    listOf("Theory", "Favorite Scene", "Quote", "Clue")
                }
                com.example.ui.components.NovaPeekPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f)
                ) { pageIdx, _ ->
                    val savedText = pageMap[pageIdx]?.text.orEmpty()
                    var text by remember(pageIdx, savedText) { mutableStateOf(savedText) }
                    var saveLabel by remember(pageIdx) { mutableStateOf("") }
                    var isFocused by remember(pageIdx) { mutableStateOf(false) }

                    LaunchedEffect(text) {
                        if (text.isNotBlank() && pageIdx >= manualSoftCap - 1) {
                            localFilledTrigger = maxOf(localFilledTrigger, pageIdx)
                        }
                        if (text != savedText) {
                            saveLabel = "Saving…"
                            delay(450L)
                            onSavePage(pageIdx, text)
                            saveLabel = "Saved ✓"
                            delay(1600L)
                            saveLabel = ""
                        }
                    }

                    val wordCount = remember(text) {
                        val trimmed = text.trim()
                        if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).size
                    }
                    val borderTint by androidx.compose.animation.animateColorAsState(
                        targetValue = if (isFocused) FrostCyan.copy(alpha = 0.28f) else GlassBorder,
                        animationSpec = androidx.compose.animation.core.tween(200),
                        label = "manual_card_border"
                    )

                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xF20B0C11),
                        border = BorderStroke(1.dp, borderTint)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 18.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "PAGE ${(pageIdx + 1).toString().padStart(2, '0')}",
                                        color = FrostCyan.copy(alpha = 0.88f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.4.sp
                                    )
                                    if (wordCount > 0) {
                                        Text(
                                            text = "· $wordCount ${if (wordCount == 1) "word" else "words"}",
                                            color = TextTertiary.copy(alpha = 0.72f),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = saveLabel.isNotBlank(),
                                    enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)),
                                    exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(280))
                                ) {
                                    Text(
                                        text = saveLabel,
                                        color = if (saveLabel.startsWith("Saved")) CompletedMint.copy(alpha = 0.85f) else TextTertiary,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Color(0x14FFFFFF))
                            )
                            Spacer(Modifier.height(12.dp))

                            // Quiet starter chips when page is empty
                            if (text.isBlank()) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(bottom = 12.dp)
                                ) {
                                    items(starterPrompts) { label ->
                                        Surface(
                                            onClick = { text = "$label: " },
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            border = BorderStroke(1.dp, GlassBorder),
                                            modifier = Modifier
                                                .heightIn(min = 32.dp)
                                                .testTag("note_starter_${label.lowercase().replace(' ', '_')}")
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = TextSecondary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                if (text.isEmpty()) {
                                    Text(
                                        text = "Capture thoughts, theories, or favorite moments for page ${pageIdx + 1}…",
                                        color = TextTertiary,
                                        fontSize = 14.5.sp,
                                        lineHeight = 22.5.sp
                                    )
                                }
                                androidx.compose.foundation.text.BasicTextField(
                                    value = text,
                                    onValueChange = {
                                        text = it
                                        if (it.isNotBlank() && pageIdx >= manualSoftCap - 1) {
                                            localFilledTrigger = maxOf(localFilledTrigger, pageIdx)
                                        }
                                    },
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        color = TextPrimary,
                                        fontSize = 14.5.sp,
                                        lineHeight = 22.5.sp
                                    ),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(FrostCyan),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .onFocusChanged { isFocused = it.isFocused }
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    com.example.ui.components.NovaPageIndicator(
                        currentPage = pagerState.currentPage,
                        pageCount = manualSoftCap,
                        accentColor = FrostCyan,
                        useTabularFormat = true,
                        onTapJump = { showManualJumpSheet = true },
                        onAddPage = {
                            val nextEmpty = (0 until manualSoftCap).firstOrNull { pageMap[it]?.text.isNullOrBlank() }
                                ?: (manualSoftCap - 1)
                            if (nextEmpty >= manualSoftCap - 1) {
                                localFilledTrigger = maxOf(localFilledTrigger, nextEmpty)
                            }
                            coroutineScope.launch { pagerState.animateScrollToPage(nextEmpty) }
                        },
                        testTag = "manual_notes_page_indicator"
                    )
                }

                if (showManualJumpSheet) {
                    val jumpItems = remember(manualSoftCap, pageMap) {
                        (0 until manualSoftCap).map { idx ->
                            val preview = pageMap[idx]?.text?.trim().orEmpty().lineSequence().firstOrNull().orEmpty()
                            com.example.ui.components.NovaJumpPageItem(
                                index = idx,
                                badge = "P${(idx + 1).toString().padStart(2, '0')}",
                                title = if (preview.isNotBlank()) preview else "Page ${idx + 1}",
                                subtitle = if (preview.isNotBlank()) "" else "Empty page"
                            )
                        }
                    }
                    com.example.ui.components.NovaPageJumpSheet(
                        title = "Jump to Page",
                        items = jumpItems,
                        currentIndex = pagerState.currentPage,
                        accentColor = FrostCyan,
                        onSelectPage = { idx ->
                            showManualJumpSheet = false
                            coroutineScope.launch { pagerState.animateScrollToPage(idx) }
                        },
                        onDismiss = { showManualJumpSheet = false }
                    )
                }
            } else {
                Spacer(Modifier.height(4.dp))
                com.example.ui.components.AiRecapPanel(
                    mediaType = mediaType,
                    currentProgress = currentProgress,
                    language = selectedLang,
                    spoilerMode = selectedSpoilerMode,
                    tone = recapTone,
                    aiPages = activeAiPages,
                    recapState = recapState,
                    activeJob = activeStreamJob,
                    streamCursor = activeStreamCursor,
                    isSeasonCompleted = isSeasonCompleted,
                    lastProgressAtMs = lastProgressAtMs,
                    isCurrentItemGenerating = effectiveGenerating,
                    onLanguageChange = {
                        selectedLang = it
                        onSelectionChange(it, selectedSpoilerMode)
                    },
                    onSpoilerModeChange = {
                        selectedSpoilerMode = it
                        onSelectionChange(selectedLang, it)
                    },
                    onToneChange = onToneChange,
                    onTriggerRecap = { forceRestart ->
                        onTriggerRecap(selectedLang, selectedSpoilerMode, forceRestart)
                    },
                    onCancelRecap = { onCancelRecap(selectedLang, selectedSpoilerMode) },
                    onContinueJob = onContinueJob,
                    onOpenSystemHealth = onOpenSystemHealth,
                    onOpenByokDialog = onOpenByokDialog,
                    workTitle = title,
                    units = units,
                    activeUnit = activeUnit,
                    episodePages = episodePages,
                    episodeMemories = episodeMemories,
                    mediaRefMap = mediaRefMap,
                    progressLogs = progressLogs,
                    castRoster = castRoster,
                    heroBackdropUrl = heroBackdropUrl,
                    imageTier = imageTier,
                    rehydrationSummary = rehydrationSummary,
                    onSelectUnit = onSelectUnit,
                    onSaveEpisodeMemory = onSaveEpisodeMemory,
                    onUpgradeLegacyBatch = onUpgradeLegacyBatch,
                    onDismissRehydrationBanner = onDismissRehydrationBanner,
                    onActivePageLabelChanged = { activeJournalPageLabel = it },
                    onRegenerateEpisodePage = { pageNum ->
                        onRegenerateEpisodePage(pageNum, selectedLang, selectedSpoilerMode)
                    },
                    onCheckPrebuiltLibrary = { unitId, pageNum, onResult ->
                        onCheckPrebuiltLibrary(unitId, pageNum, selectedLang, selectedSpoilerMode, onResult)
                    },
                    onUsePrebuiltLibrary = { pageNum ->
                        val unitId = activeUnit?.unitId ?: episodePages.firstOrNull { it.pageUnitNumber == pageNum }?.unitId.orEmpty()
                        if (unitId.isNotBlank()) {
                            onUsePrebuiltLibrary(unitId, pageNum, selectedLang, selectedSpoilerMode)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** Franchise Super Tag macro view (Blueprint 3.7). */
@Composable
fun SuperTagScreen(
    tag: TagEntity?,
    allItems: List<VaultWorkView>,
    itemTags: List<ItemTagEntity>,
    onOpenDetails: (String) -> Unit,
    onBack: () -> Unit,
    logoUrl: String? = null,
    overrideItems: List<VaultWorkView>? = null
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
    trashItems: List<VaultWorkView>,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
    onBack: () -> Unit
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    var confirmDelete by remember { mutableStateOf<VaultWorkView?>(null) }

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

/** Calm System Health Inbox with Reviewable Vault Fixes & Auto-Update summaries. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemHealthScreen(
    logs: List<SystemLogEntity>,
    onMarkRead: () -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    onApplyFix: (String) -> Unit = {},
    onDismissLog: (String) -> Unit = {},
    onVerifyNow: () -> Unit = {},
    recapJobs: List<RecapJobEntity> = emptyList(),
    onContinueRecapJob: (String) -> Unit = {},
    onContinueAllPausedRecapJobs: () -> Unit = {},
    onDismissRecapJob: (String) -> Unit = {},
    onOpenByokDialog: () -> Unit = {},
    mediaRehydrationSummary: com.example.data.media.MediaRehydrationSummary = com.example.data.media.MediaRehydrationSummary(),
    onResumeMediaRehydration: () -> Unit = {},
    onDismissMediaRehydration: () -> Unit = {}
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val recentPerfLines by com.example.ai.RecapQueueCoordinator.recentPerfLines.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { onMarkRead() }

    val pausedRecapJobs = remember(recapJobs) {
        recapJobs.filter { it.state in RecapJobState.pausedStates }
            .sortedBy { it.priority }
    }
    val nonAuthPausedCount = remember(pausedRecapJobs) {
        pausedRecapJobs.count { it.state != RecapJobState.PAUSED_AUTH }
    }
    val showGroupedArtworkCard = mediaRehydrationSummary.isPaused || mediaRehydrationSummary.isActive
    val pendingFixes = remember(logs) {
        logs.filter { it.category == VaultVerificationEngine.CATEGORY_FIX_PENDING }
    }
    val autoUpdates = remember(logs) {
        logs.filter { it.category == VaultVerificationEngine.CATEGORY_FIX_AUTO }.take(5)
    }
    val generalLogs = remember(logs) {
        logs.filter {
            it.category != VaultVerificationEngine.CATEGORY_FIX_PENDING &&
                it.category != VaultVerificationEngine.CATEGORY_FIX_AUTO &&
                it.category != RecapIdentityKey.CATEGORY_RECAP_PAUSED &&
                it.category != com.example.data.media.MediaRehydrationCoordinator.CATEGORY_MEDIA_REHYDRATE
        }.take(5)
    }

    Column(modifier = Modifier.fillMaxSize().background(VoidBlack).navigationBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(modifier = Modifier.weight(1f)) {
                SubScreenHeader("System Health", onBack)
            }
            Surface(
                onClick = {
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    onVerifyNow()
                },
                shape = RoundedCornerShape(999.dp),
                color = GlassFillBright,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier
                    .statusBarsPadding()
                    .heightIn(min = 48.dp)
                    .testTag("health_verify_vault_button")
            ) {
                Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text("Verify Vault", color = FrostCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (!showGroupedArtworkCard && pausedRecapJobs.isEmpty() && pendingFixes.isEmpty() && autoUpdates.isEmpty() && generalLogs.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Everything is calm. Your Vault is healthy.",
                            color = CompletedMint,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Background checks monitor ongoing titles daily and verify completed metadata once.",
                            color = TextTertiary,
                            fontSize = 12.sp
                        )
                    }
                }
                RecapPerfDebugRow(lines = recentPerfLines)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Single deduplicated grouped card for paused/active artwork rehydration
                if (showGroupedArtworkCard) {
                    item(key = "grouped_media_rehydration_card") {
                        val isPausedArt = mediaRehydrationSummary.isPaused
                        val artAccent = if (isPausedArt) ChampagneGold else FrostCyan
                        SpatialGlassSurface(
                            modifier = Modifier.fillMaxWidth().testTag("grouped_artwork_health_card"),
                            shape = RoundedCornerShape(20.dp),
                            auroraAccent = artAccent
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = artAccent.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, artAccent.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = if (isPausedArt) "Artwork Paused" else "Restoring Artwork",
                                            color = artAccent,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                    Text(
                                        text = "${mediaRehydrationSummary.completed} / ${mediaRehydrationSummary.total}",
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = mediaRehydrationSummary.statusText,
                                    color = PureWhite,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.5.sp
                                )
                                Text(
                                    text = "Your journal text, notes, and ratings remain fully readable offline. Missing 404 stills fall back silently to obsidian gradients.",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = onDismissMediaRehydration,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("dismiss_artwork_rehydration_button")
                                    ) {
                                        Text("Dismiss", color = TextTertiary, fontSize = 12.sp)
                                    }
                                    if (isPausedArt) {
                                        Surface(
                                            onClick = onResumeMediaRehydration,
                                            shape = RoundedCornerShape(999.dp),
                                            color = FrostCyan.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.42f)),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("resume_artwork_rehydration_button")
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("Resume", color = FrostCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (pausedRecapJobs.isNotEmpty()) {
                    item(key = "paused_recaps_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PAUSED AI RECAPS (${pausedRecapJobs.size})",
                                color = ChampagneGold,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                            if (nonAuthPausedCount >= 2) {
                                Surface(
                                    onClick = {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                        onContinueAllPausedRecapJobs()
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = ChampagneGoldSoft,
                                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("health_continue_all_recaps")
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "Continue All",
                                            color = ChampagneGold,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(pausedRecapJobs, key = { "rjob_${it.jobId}" }) { job ->
                        val toggleBadge = remember(job.storageKey) {
                            RecapPromptConfig.toggleBadgeLabel(job.storageKey)
                        }
                        val isModelError = job.lastErrorCode == "MODEL_UNAVAILABLE_404"
                        val statusLabel = when {
                            job.state == RecapJobState.PAUSED_AUTH -> "Needs Key"
                            isModelError -> "Model 404"
                            job.state == RecapJobState.PAUSED_RATE_LIMIT ||
                                job.state == RecapJobState.PAUSED_OFFLINE -> "Auto-resuming"
                            else -> "Paused"
                        }
                        val statusColor = when {
                            job.state == RecapJobState.PAUSED_AUTH || isModelError -> DroppedSoftRed
                            job.state == RecapJobState.PAUSED_RATE_LIMIT ||
                                job.state == RecapJobState.PAUSED_OFFLINE -> FrostCyan
                            else -> ChampagneGold
                        }
                        val rangeText = if (job.completedUpToCount > 0) {
                            "Saved 1–${job.completedUpToCount} · Pending ${job.completedUpToCount + 1}–${job.targetCount}"
                        } else {
                            "Pending 1–${job.targetCount}"
                        }
                        val errorText = job.lastErrorHuman?.trim()?.takeIf { it.isNotEmpty() }
                            ?: "Paused safely — tap Continue whenever you're ready."
                        val isLongError = errorText.length > 140 || errorText.contains(" | ")
                        var errorExpanded by remember(job.jobId, errorText) { mutableStateOf(false) }

                        SpatialGlassSurface(
                            modifier = Modifier.fillMaxWidth().testTag("paused_recap_card_${job.jobId}"),
                            shape = RoundedCornerShape(20.dp),
                            auroraAccent = statusColor
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(16.dp)
                                    .animateContentSize(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = statusColor.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
                                        ) {
                                            Text(
                                                text = statusLabel,
                                                color = statusColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            border = BorderStroke(1.dp, GlassBorder)
                                        ) {
                                            Text(
                                                text = toggleBadge,
                                                color = TextSecondary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "S${job.seasonNumber.toString().padStart(2, '0')}",
                                        color = TextTertiary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(job.canonicalTitle, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                                Text(
                                    text = rangeText,
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = VoidBlack.copy(alpha = 0.42f),
                                    border = BorderStroke(1.dp, GlassBorder.copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (isLongError) {
                                                Modifier
                                                    .heightIn(min = 48.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                                        errorExpanded = !errorExpanded
                                                    }
                                                    .testTag("toggle_error_details_${job.jobId}")
                                            } else {
                                                Modifier
                                            }
                                        )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = errorText,
                                            color = if (isModelError) TextPrimary else TextSecondary,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            maxLines = if (errorExpanded || !isLongError) Int.MAX_VALUE else 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isLongError) {
                                            Text(
                                                text = if (errorExpanded) "Show less" else "Tap to show full details",
                                                color = FrostCyan,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TextButton(
                                        onClick = { onDismissRecapJob(job.jobId) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("dismiss_recap_${job.jobId}")
                                    ) {
                                        Text("Dismiss", color = TextTertiary, fontSize = 12.sp)
                                    }
                                    if (isModelError && job.state != RecapJobState.PAUSED_AUTH) {
                                        Surface(
                                            onClick = onOpenByokDialog,
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f)),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("update_models_recap_${job.jobId}")
                                        ) {
                                            Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                                Text("Update Models", color = ChampagneGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                    if (job.state == RecapJobState.PAUSED_AUTH) {
                                        Surface(
                                            onClick = onOpenByokDialog,
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f)),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("update_key_recap_${job.jobId}")
                                        ) {
                                            Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                                Text("Update API Key", color = ChampagneGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    } else {
                                        Surface(
                                            onClick = { onContinueRecapJob(job.jobId) },
                                            shape = RoundedCornerShape(999.dp),
                                            color = FrostCyan.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.42f)),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("continue_recap_${job.jobId}")
                                        ) {
                                            Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                                Text("Continue", color = FrostCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                items(pendingFixes, key = { it.id }) { log ->
                    val proposal = remember(log.rawJson) { VaultVerificationEngine.VaultFixProposal.fromJson(log.rawJson) }
                    val sectionLabel = proposal?.let { VaultVerificationEngine.formatSectionLabel(it.currentStatus) }
                    SpatialGlassSurface(
                        modifier = Modifier.fillMaxWidth().testTag("pending_fix_card_${log.id}"),
                        shape = RoundedCornerShape(20.dp),
                        auroraAccent = ChampagneGold
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = RoundedCornerShape(999.dp), color = ChampagneGoldSoft) {
                                        Text(
                                            "FIX PENDING",
                                            color = ChampagneGold,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                    if (!sectionLabel.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = GlassFillBright,
                                            border = BorderStroke(1.dp, GlassBorder)
                                        ) {
                                            Text(
                                                sectionLabel,
                                                color = TextSecondary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                if (log.count > 1) {
                                    Text("x${log.count}", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Text(log.title, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(log.humanText, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                            if (proposal != null && proposal.diffs.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    proposal.diffs.forEach { diff ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, GlassBorder)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("${diff.field}:", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                Text(diff.before, color = TextSecondary, fontSize = 11.sp)
                                                Text("→", color = ChampagneGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                Text(diff.after, color = ChampagneGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    onClick = {
                                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                        onApplyFix(log.id)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = ChampagneGold,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("apply_fix_${log.id}")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Apply", color = VoidBlack, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Surface(
                                    onClick = {
                                        haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                        onDismissLog(log.id)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = GlassFillBright,
                                    border = BorderStroke(1.dp, GlassBorder),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("dismiss_fix_${log.id}")
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                                        Text("Dismiss", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                items(autoUpdates, key = { it.id }) { log ->
                    val proposal = remember(log.rawJson) { VaultVerificationEngine.VaultFixProposal.fromJson(log.rawJson) }
                    SpatialGlassSurface(
                        modifier = Modifier.fillMaxWidth().testTag("auto_fix_card_${log.id}"),
                        shape = RoundedCornerShape(18.dp),
                        auroraAccent = CompletedMint
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(shape = RoundedCornerShape(999.dp), color = CompletedMint.copy(alpha = 0.16f)) {
                                    Text(
                                        "AUTO-UPDATED",
                                        color = CompletedMint,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    onClick = {
                                        haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                        onDismissLog(log.id)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = GlassFillBright,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("dismiss_auto_${log.id}")
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                        Text("Dismiss", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                            Text(log.title, color = PureWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(log.humanText, color = TextSecondary, fontSize = 12.sp, lineHeight = 18.sp)
                            if (proposal != null && proposal.diffs.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    proposal.diffs.forEach { diff ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, GlassBorder)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("${diff.field}:", color = TextTertiary, fontSize = 11.sp)
                                                Text(diff.before, color = TextSecondary, fontSize = 11.sp)
                                                Text("→", color = CompletedMint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                Text(diff.after, color = CompletedMint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                items(generalLogs, key = { it.id }) { log ->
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
                item(key = "recap_perf_debug_row") {
                    RecapPerfDebugRow(lines = recentPerfLines)
                }
            }
        }
    }
}

@Composable
private fun RecapPerfDebugRow(
    lines: List<String>,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    var expanded by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1500L)
            copied = false
        }
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = OnyxRaised.copy(alpha = 0.45f),
        border = BorderStroke(0.75.dp, GlassBorder.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("recap_perf_debug_row")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Latest RecapPerf",
                    color = TextTertiary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (lines.isEmpty()) "0/5" else "${lines.size}/5",
                        color = TextTertiary,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = if (expanded) "Hide" else "Show",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (lines.isEmpty()) {
                        Text(
                            text = "No RecapPerf runs recorded in this session yet.",
                            color = TextTertiary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        lines.forEach { line ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = VoidBlack.copy(alpha = 0.5f),
                                border = BorderStroke(0.5.dp, GlassBorder.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = line,
                                    color = TextSecondary,
                                    fontSize = 9.5.sp,
                                    lineHeight = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                onClick = {
                                    clipboard.setText(AnnotatedString(lines.joinToString("\n")))
                                    copied = true
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = GlassFillBright,
                                border = BorderStroke(0.75.dp, GlassBorder),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("copy_recap_perf_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy RecapPerf lines",
                                        tint = FrostCyan,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (copied) "Copied" else "Copy",
                                        color = if (copied) CompletedMint else TextPrimary,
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
                    if (com.example.BuildConfig.DEBUG) {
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
