package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ai.LocalJournalAiHelper
import com.example.ai.RecapEntityChip
import com.example.ai.RecapPromptConfig
import com.example.ai.RecapPromptConfig.RecapLanguage
import com.example.ai.RecapPromptConfig.SpoilerMode
import com.example.data.local.InternalJournalNotes
import com.example.data.local.NovaDatabase
import com.example.data.media.AdaptiveArtworkTint
import com.example.data.media.AdaptiveImagePolicy
import com.example.data.media.AssetSlotKind
import com.example.data.media.EffectiveImageTier
import com.example.data.remote.UnifiedCastMember
import com.example.domain.CastPortraitGate
import com.example.domain.NovaTextUtils
import com.example.domain.ReleaseEligibilityResolver
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.GlassFillModalSheet
import com.example.ui.theme.LogoViolet
import com.example.ui.theme.OnHoldAmber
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

private val CardPortraitAlignment = BiasAlignment(horizontalBias = 0f, verticalBias = -0.55f)
private const val DEFAULT_VISIBLE_STRIP_LIMIT = 6

/**
 * Work-scoped safe character/entity match against the fetched roster of the single active work.
 * Matches BOTH `member.name` and `member.role` so TMDB (Actor in `name`, Character in `role`)
 * and AniList (Character in `name`, JP VA in `secondaryLabel`) both resolve reliably.
 * NEVER trusts raw numeric IDs from an LLM response.
 */
fun resolveSafeCastMemberForEntity(
    entity: RecapEntityChip,
    castRoster: List<UnifiedCastMember>
): UnifiedCastMember? {
    if (castRoster.isEmpty()) return null
    val normTarget = NovaTextUtils.normalizeTitle(entity.name)
    if (normTarget.length < 2) return null

    // 1. Exact match on name or role (handles TMDB character-in-role cleanly)
    castRoster.firstOrNull {
        NovaTextUtils.normalizeTitle(it.name) == normTarget ||
            NovaTextUtils.normalizeTitle(it.role) == normTarget
    }?.let { return it }

    // 2. Strip trailing parentheticals like "(voice)" or slash variants in TMDB role strings
    castRoster.firstOrNull { member ->
        val roleCandidates = member.role
            .split('/', ',')
            .map { seg -> NovaTextUtils.normalizeTitle(seg.replace(Regex("\\([^)]*\\)"), "")) }
            .filter { it.length >= 2 }
        roleCandidates.any { it == normTarget }
    }?.let { return it }

    // 3. Unique token containment match across name or role
    val tokenMatches = castRoster.filter { member ->
        val nameNorm = NovaTextUtils.normalizeTitle(member.name)
        val roleNorm = NovaTextUtils.normalizeTitle(member.role)
        (nameNorm.length >= 2 && (nameNorm.contains(normTarget) || normTarget.contains(nameNorm))) ||
            (roleNorm.length >= 2 && (roleNorm.contains(normTarget) || normTarget.contains(roleNorm)))
    }
    return if (tokenMatches.size == 1) tokenMatches.first() else null
}

private fun resolveCastPortraitUrl(
    member: UnifiedCastMember?,
    imageTier: EffectiveImageTier
): String? {
    val raw = member?.imageUrl?.takeIf { CastPortraitGate.isValidPortraitUrl(it) } ?: return null
    return if (raw.contains("tmdb.org") || raw.startsWith("/")) {
        AdaptiveImagePolicy.buildTmdbImageUrlForSlot(raw, imageTier, AssetSlotKind.CAST_PROFILE)
    } else {
        AdaptiveImagePolicy.upgradeAniListUrl(raw, imageTier)
    }
}

private fun buildMediaAwareCreditLine(
    entity: RecapEntityChip,
    member: UnifiedCastMember?,
    mediaType: String,
    debutChapterByName: Map<String, Int>
): String {
    val normType = mediaType.trim().lowercase()
    val isPrint = ReleaseEligibilityResolver.isPrintMedia(normType)
    val isLiveAction = normType == "series" || normType == "tv" || normType == "kdrama" || normType == "movie"
    val normEntity = NovaTextUtils.normalizeTitle(entity.name)
    val debutCh = debutChapterByName[normEntity]

    if (isPrint) {
        val parts = buildList {
            if (debutCh != null && debutCh > 0) add("Debut Ch. $debutCh")
            if (entity.archetype.isNotBlank()) add(entity.archetype)
        }
        return parts.joinToString(" · ")
    }

    if (isLiveAction && member != null) {
        val roleNorm = NovaTextUtils.normalizeTitle(member.role)
        val nameNorm = NovaTextUtils.normalizeTitle(member.name)
        val actorCredit = when {
            roleNorm.isNotEmpty() && (roleNorm == normEntity || roleNorm.contains(normEntity) || normEntity.contains(roleNorm)) ->
                member.name.takeIf { it.isNotBlank() }?.let { "Played by $it" }.orEmpty()
            nameNorm.isNotEmpty() && member.role.isNotBlank() && !member.role.equals("CAST", true) ->
                member.role
            else -> member.secondaryLabel
        }
        return actorCredit.ifBlank { entity.archetype }
    }

    // Anime: prefer JP VA in secondaryLabel
    if (member != null) {
        val va = member.secondaryLabel.takeIf { it.isNotBlank() }
        if (va != null) return "VA · $va"
        if (member.role.isNotBlank() && !member.role.equals("MAIN", true) && !member.role.equals("SUPPORTING", true)) {
            return member.role
        }
    }
    return entity.archetype
}

private fun entityTypeIcon(entityType: String): ImageVector = when (entityType.trim().uppercase()) {
    "ABILITY", "POWER", "TECHNIQUE" -> Icons.Rounded.AutoAwesome
    "OBJECT", "ARTIFACT", "ITEM", "WEAPON" -> Icons.Rounded.Inventory2
    "LOCATION", "PLACE" -> Icons.Rounded.LocationOn
    "THREAT", "MONSTER", "CURSE" -> Icons.Rounded.WarningAmber
    else -> Icons.Rounded.Person
}

private fun isHumanEntityType(entityType: String): Boolean {
    val norm = entityType.trim().uppercase()
    return norm.isEmpty() || norm == "CHARACTER" || norm == "PERSON" || norm == "ACTOR" || norm == "HERO" || norm == "VILLAIN"
}

private fun roleBadgeColor(roleBadge: String): Color = when (roleBadge.trim().lowercase()) {
    "lead", "protagonist", "main" -> ChampagneGold
    "antagonist", "villain", "threat" -> DroppedSoftRed
    "ability", "power" -> LogoViolet
    "object", "artifact" -> OnHoldAmber
    else -> FrostCyan
}

/**
 * Strictly episode-scoped "IN PLAY RIGHT NOW" strip.
 * - Default row surfaces `MAIN` + `KEY` entities active in THIS episode only (up to 6 pills).
 * - `All` toggle reveals every entity confirmed in THIS episode (`MAIN + KEY + MINOR`), never the full-season roster.
 * - Legacy v3 pages with empty `entities` show a calm inline notice + explicit `Refresh` chip.
 */
@Composable
fun InPlayCharacterStrip(
    entities: List<RecapEntityChip>,
    castRoster: List<UnifiedCastMember>,
    imageTier: EffectiveImageTier,
    onSelectEntityIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
    displayLabel: String = "This Ep",
    onRefreshPage: (() -> Unit)? = null
) {
    val haptics = LocalHapticFeedback.current
    var showAllEpisodeEntities by remember(displayLabel, entities.size) { mutableStateOf(false) }

    val primaryIndices = remember(entities) {
        val mainAndKey = entities.indices.filter { idx ->
            val imp = entities[idx].importance.uppercase()
            imp == "MAIN" || imp == "KEY"
        }
        val pool = if (mainAndKey.isNotEmpty()) mainAndKey else entities.indices.toList()
        pool.take(DEFAULT_VISIBLE_STRIP_LIMIT)
    }

    val displayedIndices = if (showAllEpisodeEntities) {
        entities.indices.toList()
    } else {
        primaryIndices
    }
    val hasHiddenInEpisode = entities.size > primaryIndices.size

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "IN PLAY · ${displayLabel.uppercase()}",
                color = TextTertiary,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            if (entities.isNotEmpty()) {
                Text(
                    text = "${entities.size} tagged",
                    color = TextTertiary,
                    fontSize = 10.sp
                )
            }
        }

        if (entities.isEmpty()) {
            // Calm legacy fallback — never dump raw full-season cast onto an episode card.
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = OnyxRaised,
                border = BorderStroke(0.75.dp, GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Episode cast not tagged in this older recap",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    if (onRefreshPage != null) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRefreshPage()
                                }
                                .testTag("in_play_refresh_legacy_cast"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = ChampagneGoldSoft,
                                border = BorderStroke(0.75.dp, ChampagneGold.copy(alpha = 0.42f)),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = ChampagneGold,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Refresh $displayLabel",
                                        color = ChampagneGold,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
            return@Column
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(start = 0.dp, end = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(
                    items = displayedIndices,
                    key = { _, originalIdx -> "${entities[originalIdx].name}_$originalIdx" }
                ) { _, originalIdx ->
                    val entity = entities[originalIdx]
                    val matched = remember(entity, castRoster) {
                        resolveSafeCastMemberForEntity(entity, castRoster)
                    }
                    val isHuman = isHumanEntityType(entity.entityType)
                    val portraitUrl = remember(matched?.imageUrl, imageTier) {
                        resolveCastPortraitUrl(matched, imageTier)
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onSelectEntityIndex(originalIdx) }
                            .testTag("in_play_chip_$originalIdx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = GlassFillBright,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (entity.isNew) ChampagneGold.copy(alpha = 0.42f) else GlassBorder
                            ),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 5.dp, end = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box {
                                    if (isHuman && portraitUrl != null) {
                                        CastPortraitAvatar(
                                            name = entity.name,
                                            imageUrl = portraitUrl,
                                            size = 24.dp,
                                            requestWidthPx = 128,
                                            contentDescription = entity.name
                                        )
                                    } else if (isHuman) {
                                        MonogramAvatar(name = entity.name, size = 24.dp)
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(roleBadgeColor(entity.roleBadge).copy(alpha = 0.16f))
                                                .border(0.75.dp, roleBadgeColor(entity.roleBadge).copy(alpha = 0.42f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = entityTypeIcon(entity.entityType),
                                                contentDescription = null,
                                                tint = roleBadgeColor(entity.roleBadge),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                    if (entity.isNew) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .align(Alignment.TopEnd)
                                                .clip(CircleShape)
                                                .background(ChampagneGold)
                                                .border(1.dp, VoidBlack, CircleShape)
                                        )
                                    }
                                }
                                Text(
                                    text = entity.name,
                                    color = TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 126.dp)
                                )
                            }
                        }
                    }
                }

                if (hasHiddenInEpisode) {
                    item(key = "ep_all_toggle_chip") {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showAllEpisodeEntities = !showAllEpisodeEntities
                                }
                                .testTag("in_play_ep_all_toggle"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (showAllEpisodeEntities) OnyxRaised else ChampagneGoldSoft,
                                border = BorderStroke(
                                    1.dp,
                                    if (showAllEpisodeEntities) GlassBorder else ChampagneGold.copy(alpha = 0.42f)
                                ),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (showAllEpisodeEntities) "Less" else "All (${entities.size})",
                                        color = if (showAllEpisodeEntities) TextSecondary else ChampagneGold,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(20.dp)
                    .height(44.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Onyx.copy(alpha = 0.72f))
                        )
                    )
            )
        }
    }
}

/**
 * Dark-luxury obsidian "In Play Now" character & entity detail sheet.
 * Scope lock:
 * - Adaptive muted artwork tint (`ambientWash` + `accentHighlight`) is applied ONLY here and on Last Page.
 * - Top character pill strip synced bidirectionally with an internal `HorizontalPager`.
 * - Strictly episode-locked (never dumps full-season cast).
 * - Reuses `episodeRoleSummary` for "THIS EPISODE" bullets (no duplicate actions array).
 * - Explicit tap-only `Deep Dive (This Ep)` button stored locally in `InternalJournalNotes`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InPlayCharacterDetailModal(
    entities: List<RecapEntityChip>,
    initialIndex: Int,
    castRoster: List<UnifiedCastMember>,
    displayLabel: String,
    imageTier: EffectiveImageTier,
    onDismiss: () -> Unit,
    mediaType: String = "anime",
    spoilerMode: SpoilerMode = SpoilerMode.FULL,
    language: RecapLanguage = RecapLanguage.EN,
    workId: String = "",
    workTitle: String = "",
    unitId: String = "",
    pageUnitNumber: Int = 1,
    episodeContext: String = "",
    debutChapterByName: Map<String, Int> = emptyMap(),
    artworkTint: AdaptiveArtworkTint = AdaptiveArtworkTint.DefaultObsidianGold,
    allowDeepDive: Boolean = true
) {
    if (entities.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, entities.lastIndex),
        pageCount = { entities.size }
    )
    val chipListState = rememberLazyListState()
    var appeared by remember { mutableStateOf(false) }

    // Per-entity local Deep Dive state cached in memory for this modal session + persisted in Room notes
    val deepDiveCache = remember { mutableStateMapOf<String, String>() }
    val deepDiveLoading = remember { mutableStateMapOf<String, Boolean>() }
    val deepDiveError = remember { mutableStateMapOf<String, String>() }

    val activeStorageKey = remember(language, spoilerMode) {
        RecapPromptConfig.storageKeyFor(language, spoilerMode)
    }

    LaunchedEffect(Unit) { appeared = true }
    LaunchedEffect(pagerState.currentPage) {
        chipListState.animateScrollToItem(pagerState.currentPage.coerceIn(0, entities.lastIndex))
    }

    // Load any previously saved Deep Dive for the currently visible character
    val currentEntity = entities[pagerState.currentPage.coerceIn(0, entities.lastIndex)]
    val canQueryLocalDb = allowDeepDive && workId.isNotBlank() && unitId.isNotBlank()
    LaunchedEffect(currentEntity.name, workId, unitId, pageUnitNumber, activeStorageKey) {
        if (!canQueryLocalDb) return@LaunchedEffect
        val key = InternalJournalNotes.deepDiveId(workId, unitId, pageUnitNumber, activeStorageKey, currentEntity.name)
        if (deepDiveCache.containsKey(key)) return@LaunchedEffect
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                NovaDatabase.getInstance(context).novaDao().getNoteById(key)?.text?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
        if (saved != null) {
            deepDiveCache[key] = saved
        }
    }

    val cardScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
        label = "char_card_scale"
    )
    val cardAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "char_card_alpha"
    )

    val isMovie = mediaType.equals("movie", true)
    val isPrint = ReleaseEligibilityResolver.isPrintMedia(mediaType)
    val isSafe = spoilerMode == SpoilerMode.SPOILER_FREE
    val modeBadgeText = when {
        isSafe && isMovie -> "SAFE · PART-LOCKED"
        isSafe -> "SAFE · SPOILER-FREE"
        isMovie -> "FULL · FILM-LOCKED"
        else -> "FULL · ${displayLabel.uppercase()} LOCKED"
    }
    val bulletsHeading = when {
        isMovie -> "IN THIS FILM"
        isPrint -> "THIS CHAPTER"
        else -> "THIS EPISODE"
    }
    val statusHeading = when {
        isMovie -> "STATUS AFTER FILM"
        else -> "STATUS AFTER ${displayLabel.uppercase()}"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScrimModal)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(horizontal = 14.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            // Subtle muted ambient wash halo (API 31+ blur; calm alpha tint on API 24-30)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp)
                    .height(340.dp)
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = cardAlpha * 0.34f
                    }
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(40.dp) else Modifier
                    )
                    .background(
                        Brush.radialGradient(
                            colors = listOf(artworkTint.accentHighlight.copy(alpha = 0.28f), Color.Transparent)
                        ),
                        shape = RoundedCornerShape(30.dp)
                    )
            )

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = GlassFillModalSheet,
                border = BorderStroke(1.dp, artworkTint.accentHighlight.copy(alpha = 0.22f)),
                shadowElevation = 24.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp)
                    .heightIn(max = 650.dp)
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = cardAlpha
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("in_play_character_modal")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0f to artworkTint.ambientWash,
                                    0.38f to VoidBlack.copy(alpha = 0.96f),
                                    1f to VoidBlack
                                )
                            )
                        )
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Top bar: Mode lock pill + Close
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isSafe) FrostCyan.copy(alpha = 0.12f) else artworkTint.accentHighlight.copy(alpha = 0.12f),
                                border = BorderStroke(
                                    0.75.dp,
                                    if (isSafe) FrostCyan.copy(alpha = 0.42f) else artworkTint.accentHighlight.copy(alpha = 0.40f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isSafe) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shield,
                                            contentDescription = null,
                                            tint = FrostCyan,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                    Text(
                                        text = modeBadgeText,
                                        color = if (isSafe) FrostCyan else artworkTint.accentHighlight,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.1.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("in_play_modal_close")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close character spotlight",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Synced top character pill strip
                        if (entities.size > 1) {
                            LazyRow(
                                state = chipListState,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                itemsIndexed(
                                    items = entities,
                                    key = { idx, ent -> "modal_pill_${ent.name}_$idx" }
                                ) { idx, ent ->
                                    val selected = idx == pagerState.currentPage
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                scope.launch { pagerState.animateScrollToPage(idx) }
                                            }
                                            .testTag("in_play_modal_pill_$idx"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (selected) artworkTint.accentHighlight.copy(alpha = 0.16f) else OnyxRaised,
                                            border = BorderStroke(
                                                width = if (selected) 1.dp else 0.75.dp,
                                                color = if (selected) artworkTint.accentHighlight.copy(alpha = 0.55f) else GlassBorder
                                            ),
                                            modifier = Modifier.height(30.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                if (ent.isNew) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(5.dp)
                                                            .clip(CircleShape)
                                                            .background(ChampagneGold)
                                                    )
                                                }
                                                Text(
                                                    text = ent.name,
                                                    color = if (selected) PureWhite else TextSecondary,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.widthIn(max = 118.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // HorizontalPager synced with pill strip
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                        ) { idx ->
                            val ent = entities[idx.coerceIn(0, entities.lastIndex)]
                            val member = remember(ent, castRoster) {
                                resolveSafeCastMemberForEntity(ent, castRoster)
                            }
                            val roleAccent = remember(ent.roleBadge) { roleBadgeColor(ent.roleBadge) }
                            val portraitUrl = remember(member?.imageUrl, imageTier) {
                                resolveCastPortraitUrl(member, imageTier)
                            }
                            var imgFailed by remember(portraitUrl) { mutableStateOf(false) }
                            val isHuman = isHumanEntityType(ent.entityType)
                            val creditLine = remember(ent, member, mediaType, debutChapterByName) {
                                buildMediaAwareCreditLine(ent, member, mediaType, debutChapterByName)
                            }
                            val ddKey = remember(workId, unitId, pageUnitNumber, activeStorageKey, ent.name) {
                                InternalJournalNotes.deepDiveId(workId, unitId, pageUnitNumber, activeStorageKey, ent.name)
                            }
                            val savedDeepDive = deepDiveCache[ddKey]
                            val isLoadingDd = deepDiveLoading[ddKey] == true
                            val errorDd = deepDiveError[ddKey]
                            val scrollState = rememberScrollState()

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(scrollState)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Hero header row: portrait + identity
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(96.dp)
                                            .aspectRatio(0.72f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Brush.verticalGradient(listOf(OnyxRaised, Onyx, VoidBlack)))
                                            .border(1.dp, roleAccent.copy(alpha = 0.30f), RoundedCornerShape(16.dp))
                                    ) {
                                        if (isHuman && portraitUrl != null && !imgFailed) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data(portraitUrl)
                                                    .crossfade(true)
                                                    .build(),
                                                contentDescription = ent.name,
                                                contentScale = ContentScale.Crop,
                                                alignment = CardPortraitAlignment,
                                                filterQuality = FilterQuality.High,
                                                onError = { imgFailed = true },
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .fillMaxHeight(0.36f)
                                                    .align(Alignment.BottomCenter)
                                                    .background(
                                                        Brush.verticalGradient(
                                                            listOf(Color.Transparent, VoidBlack.copy(alpha = 0.85f))
                                                        )
                                                    )
                                            )
                                        } else if (isHuman) {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                MonogramAvatar(name = ent.name, size = 48.dp)
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Brush.radialGradient(
                                                            listOf(roleAccent.copy(alpha = 0.22f), VoidBlack)
                                                        )
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = entityTypeIcon(ent.entityType),
                                                    contentDescription = ent.entityType,
                                                    tint = roleAccent,
                                                    modifier = Modifier.size(34.dp)
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = VoidBlack.copy(alpha = 0.82f),
                                            border = BorderStroke(0.75.dp, roleAccent.copy(alpha = 0.50f)),
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(6.dp)
                                        ) {
                                            Text(
                                                text = ent.roleBadge.ifBlank { if (isHuman) "Support" else ent.entityType }.uppercase(),
                                                color = roleAccent,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.6.sp,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = OnyxRaised,
                                                border = BorderStroke(0.75.dp, GlassBorder)
                                            ) {
                                                Text(
                                                    text = ent.importance.uppercase(),
                                                    color = if (ent.importance.equals("MAIN", true)) ChampagneGold else TextTertiary,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = 0.8.sp,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (ent.isNew) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = ChampagneGoldSoft,
                                                    border = BorderStroke(0.75.dp, ChampagneGold.copy(alpha = 0.55f))
                                                ) {
                                                    Text(
                                                        text = "NEW",
                                                        color = ChampagneGold,
                                                        fontSize = 8.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        letterSpacing = 0.8.sp,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = ent.name,
                                            color = PureWhite,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp,
                                            lineHeight = 24.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (creditLine.isNotBlank()) {
                                            Text(
                                                text = creditLine,
                                                color = FrostCyan.copy(alpha = 0.88f),
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isMovie && ent.actTags.isNotEmpty()) {
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                ent.actTags.take(3).forEach { act ->
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = OnyxRaised,
                                                        border = BorderStroke(0.75.dp, artworkTint.accentHighlight.copy(alpha = 0.32f))
                                                    ) {
                                                        Text(
                                                            text = act,
                                                            color = artworkTint.accentHighlight,
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Status section
                                val statusBody = ent.statusAfter.ifBlank { ent.statusLine }
                                if (statusBody.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = OnyxRaised,
                                        border = BorderStroke(0.75.dp, GlassBorder),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = statusHeading,
                                                color = artworkTint.accentHighlight,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.1.sp
                                            )
                                            Text(
                                                text = statusBody,
                                                color = TextPrimary,
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }
                                }

                                // THIS EPISODE bullets — strictly reusing episodeRoleSummary
                                if (ent.episodeRoleSummary.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = bulletsHeading,
                                            color = TextTertiary,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.1.sp
                                        )
                                        ent.episodeRoleSummary.take(4).forEach { line ->
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(top = 6.dp)
                                                        .size(4.5.dp)
                                                        .clip(CircleShape)
                                                        .background(roleAccent.copy(alpha = 0.85f))
                                                )
                                                Text(
                                                    text = line,
                                                    color = TextPrimary,
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 18.sp,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }

                                // Standout moment
                                if (ent.standout.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ChampagneGold.copy(alpha = 0.06f),
                                        border = BorderStroke(0.75.dp, ChampagneGold.copy(alpha = 0.24f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = "STANDOUT MOMENT",
                                                color = ChampagneGold,
                                                fontSize = 8.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.1.sp
                                            )
                                            Text(
                                                text = ent.standout,
                                                color = TextPrimary,
                                                fontSize = 12.sp,
                                                fontStyle = FontStyle.Italic,
                                                lineHeight = 17.sp
                                            )
                                        }
                                    }
                                }

                                // Key connections
                                if (ent.connections.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "KEY CONNECTIONS",
                                            color = TextTertiary,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.1.sp
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            ent.connections.take(6).forEach { conn ->
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = OnyxRaised,
                                                    border = BorderStroke(0.75.dp, GlassBorder)
                                                ) {
                                                    Text(
                                                        text = conn,
                                                        color = TextSecondary,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Explicit tap-only local Deep Dive (This Ep)
                                if (allowDeepDive && workId.isNotBlank() && unitId.isNotBlank()) {
                                    HorizontalDivider(color = GlassBorder.copy(alpha = 0.6f), thickness = 0.75.dp)
                                    AnimatedVisibility(
                                        visible = !savedDeepDive.isNullOrBlank(),
                                        enter = fadeIn(),
                                        exit = fadeOut()
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = Onyx,
                                            border = BorderStroke(0.75.dp, artworkTint.accentHighlight.copy(alpha = 0.28f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Text(
                                                    text = "DEEP DIVE · ${if (isSafe) "SAFE" else displayLabel.uppercase()} · PRIVATE LOCAL",
                                                    color = artworkTint.accentHighlight,
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = 1.sp
                                                )
                                                Text(
                                                    text = savedDeepDive.orEmpty(),
                                                    color = TextPrimary,
                                                    fontSize = 12.sp,
                                                    lineHeight = 18.sp
                                                )
                                            }
                                        }
                                    }
                                    if (!errorDd.isNullOrBlank()) {
                                        Text(
                                            text = errorDd,
                                            color = DroppedSoftRed,
                                            fontSize = 11.sp
                                        )
                                    }
                                    if (savedDeepDive.isNullOrBlank()) {
                                        Surface(
                                            onClick = {
                                                if (isLoadingDd) return@Surface
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                deepDiveLoading[ddKey] = true
                                                deepDiveError.remove(ddKey)
                                                scope.launch {
                                                    val res = LocalJournalAiHelper.generateCharacterDeepDive(
                                                        workTitle = workTitle.ifBlank { displayLabel },
                                                        displayLabel = displayLabel,
                                                        episodeNumber = pageUnitNumber,
                                                        entity = ent,
                                                        episodeContext = episodeContext,
                                                        language = language,
                                                        spoilerMode = spoilerMode
                                                    )
                                                    res.onSuccess { text ->
                                                        deepDiveCache[ddKey] = text
                                                        withContext(Dispatchers.IO) {
                                                            runCatching {
                                                                val note = InternalJournalNotes.buildDeepDiveEntity(
                                                                    workId = workId,
                                                                    unitId = unitId,
                                                                    pageUnitNumber = pageUnitNumber,
                                                                    storageKey = activeStorageKey,
                                                                    entityName = ent.name,
                                                                    analysisText = text
                                                                )
                                                                NovaDatabase.getInstance(context).novaDao().upsertNotePage(note)
                                                            }
                                                        }
                                                    }.onFailure { err ->
                                                        deepDiveError[ddKey] = err.message
                                                            ?.take(90)
                                                            ?.ifBlank { "Unable to generate deep dive right now." }
                                                            ?: "Unable to generate deep dive right now."
                                                    }
                                                    deepDiveLoading[ddKey] = false
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, artworkTint.accentHighlight.copy(alpha = 0.36f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("in_play_deep_dive_button")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (isLoadingDd) {
                                                    CircularProgressIndicator(
                                                        color = artworkTint.accentHighlight,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        text = "Analyzing ${ent.name}…",
                                                        color = TextSecondary,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Psychology,
                                                        contentDescription = null,
                                                        tint = artworkTint.accentHighlight,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(Modifier.width(7.dp))
                                                    Text(
                                                        text = "Deep Dive (${if (isSafe) "Safe" else "This Ep"})",
                                                        color = artworkTint.accentHighlight,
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

                        // Strictly episode-locked bottom pager navigation (no full-season cast dump)
                        if (entities.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        if (pagerState.currentPage > 0) {
                                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                        }
                                    },
                                    enabled = pagerState.currentPage > 0,
                                    modifier = Modifier.testTag("in_play_prev_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                        contentDescription = "Previous character",
                                        tint = if (pagerState.currentPage > 0) TextPrimary else TextTertiary
                                    )
                                }
                                Text(
                                    text = "${pagerState.currentPage + 1} / ${entities.size} · ${displayLabel.uppercase()}",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.6.sp
                                )
                                IconButton(
                                    onClick = {
                                        if (pagerState.currentPage < entities.lastIndex) {
                                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                        }
                                    },
                                    enabled = pagerState.currentPage < entities.lastIndex,
                                    modifier = Modifier.testTag("in_play_next_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Next character",
                                        tint = if (pagerState.currentPage < entities.lastIndex) TextPrimary else TextTertiary
                                    )
                                }
                            }
                        } else {
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}
