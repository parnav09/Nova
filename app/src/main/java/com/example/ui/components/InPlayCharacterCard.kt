package com.example.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ai.RecapEntityChip
import com.example.data.media.AdaptiveImagePolicy
import com.example.data.media.EffectiveImageTier
import com.example.data.remote.UnifiedCastMember
import com.example.domain.CastPortraitGate
import com.example.domain.NovaTextUtils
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

private val CardPortraitAlignment = BiasAlignment(horizontalBias = 0f, verticalBias = -0.55f)

/**
 * Work-scoped safe character/entity match against the fetched roster of the single active work.
 * NEVER trusts raw numeric IDs from an LLM response.
 */
fun resolveSafeCastMemberForEntity(
    entity: RecapEntityChip,
    castRoster: List<UnifiedCastMember>
): UnifiedCastMember? {
    if (castRoster.isEmpty()) return null
    val normTarget = NovaTextUtils.normalizeTitle(entity.name)
    if (normTarget.length < 2) return null
    castRoster.firstOrNull { NovaTextUtils.normalizeTitle(it.name) == normTarget }?.let { return it }
    val tokenMatches = castRoster.filter { member ->
        val mNorm = NovaTextUtils.normalizeTitle(member.name)
        mNorm.isNotEmpty() && (mNorm.contains(normTarget) || normTarget.contains(mNorm))
    }
    return if (tokenMatches.size == 1) tokenMatches.first() else null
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
 * Single-line horizontally scrollable "IN PLAY RIGHT NOW" chip strip preserving clean card rhythm.
 * Includes optional "+N Cast" chip for massive ensemble movies (e.g., Avengers: Doomsday).
 */
@Composable
fun InPlayCharacterStrip(
    entities: List<RecapEntityChip>,
    castRoster: List<UnifiedCastMember>,
    totalCastCount: Int,
    imageTier: EffectiveImageTier,
    onSelectEntityIndex: (Int) -> Unit,
    onOpenFullCast: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    if (entities.isEmpty() && (totalCastCount <= 0 || onOpenFullCast == null)) return
    val visibleEntities = remember(entities) { entities.take(8) }
    val extraCastCount = (totalCastCount - visibleEntities.size).coerceAtLeast(0)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "IN PLAY RIGHT NOW",
            color = TextTertiary,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(start = 0.dp, end = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
            itemsIndexed(
                items = visibleEntities,
                key = { idx, ent -> "${ent.name}_$idx" }
            ) { idx, entity ->
                val matched = remember(entity, castRoster) {
                    resolveSafeCastMemberForEntity(entity, castRoster)
                }
                val isHuman = isHumanEntityType(entity.entityType)
                val upgradedUrl = remember(matched?.imageUrl, imageTier) {
                    matched?.imageUrl?.takeIf { CastPortraitGate.isValidPortraitUrl(it) }?.let { raw ->
                        AdaptiveImagePolicy.upgradeAniListUrl(
                            AdaptiveImagePolicy.buildTmdbImageUrl(raw, imageTier, isBackdropOrStill = false),
                            imageTier
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onSelectEntityIndex(idx) }
                        .testTag("in_play_chip_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 5.dp, end = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            if (isHuman && upgradedUrl != null) {
                                CastPortraitAvatar(
                                    name = entity.name,
                                    imageUrl = upgradedUrl,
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

            if (extraCastCount > 0 && onOpenFullCast != null) {
                item(key = "more_cast_chip") {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenFullCast)
                            .testTag("in_play_more_cast_chip"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ChampagneGoldSoft,
                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.38f)),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Groups,
                                    contentDescription = null,
                                    tint = ChampagneGold,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "+$extraCastCount Cast",
                                    color = ChampagneGold,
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
            // Subtle right-edge fade to frame overflowing chips without clipping the +N badge
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(18.dp)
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
 * Spring-expanded side-by-side glassmorphism character/entity detail card popover.
 * - Left (~36%): Vertical 2:3/3:4 portrait with top-biased face alignment + role badge pill
 *   (or curated obsidian vector emblem for non-human abilities/objects/locations).
 * - Right (~64%): Outfit name, actor/VA subtitle, 2-4 strictly episode-scoped bullets, 1-line status.
 * - Swipe left/right or tap < / > to switch entities seamlessly.
 * - API 31+ RenderEffect backdrop polish with layered dark alpha-glass fallback on API 24-30.
 */
@Composable
fun InPlayCharacterDetailModal(
    entities: List<RecapEntityChip>,
    initialIndex: Int,
    castRoster: List<UnifiedCastMember>,
    displayLabel: String,
    imageTier: EffectiveImageTier,
    onOpenFullCast: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    if (entities.isEmpty()) return
    var currentIndex by remember(initialIndex, entities.size) {
        mutableIntStateOf(initialIndex.coerceIn(0, entities.lastIndex))
    }
    var dragAccum by remember { mutableFloatStateOf(0f) }
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    val cardScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "char_card_scale"
    )
    val cardAlpha by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "char_card_alpha"
    )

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
                .padding(horizontal = 18.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            val activeEntity = entities[currentIndex.coerceIn(0, entities.lastIndex)]
            val matched = remember(activeEntity, castRoster) {
                resolveSafeCastMemberForEntity(activeEntity, castRoster)
            }
            val accentColor = remember(activeEntity.roleBadge) {
                roleBadgeColor(activeEntity.roleBadge)
            }

            // Ambient blurred glow halo behind glass card (API 31+ RenderEffect; graceful alpha wash on 24–30)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .height(260.dp)
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = cardAlpha * 0.28f
                    }
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(38.dp)
                        } else {
                            Modifier
                        }
                    )
                    .background(
                        Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.42f), Color.Transparent)
                        ),
                        shape = RoundedCornerShape(28.dp)
                    )
            )

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = GlassFillModalSheet,
                border = BorderStroke(1.dp, GlassBorder),
                shadowElevation = 24.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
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
                    .pointerInput(entities.size) {
                        if (entities.size <= 1) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = { dragAccum = 0f },
                            onDragEnd = {
                                if (dragAccum < -70f && currentIndex < entities.lastIndex) {
                                    currentIndex++
                                } else if (dragAccum > 70f && currentIndex > 0) {
                                    currentIndex--
                                }
                                dragAccum = 0f
                            },
                            onHorizontalDrag = { _, delta -> dragAccum += delta }
                        )
                    }
                    .testTag("in_play_character_modal")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${displayLabel.uppercase()} · SPOTLIGHT",
                            color = accentColor,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.3.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("in_play_modal_close")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close character spotlight",
                                tint = TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Side-by-side glass body
                    AnimatedContent(
                        targetState = currentIndex,
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                                slideInHorizontally { it / 6 * dir }) togetherWith
                                (fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                                    slideOutHorizontally { -it / 6 * dir })
                        },
                        label = "in_play_entity_swap"
                    ) { idx ->
                        val ent = entities[idx.coerceIn(0, entities.lastIndex)]
                        val member = remember(ent, castRoster) {
                            resolveSafeCastMemberForEntity(ent, castRoster)
                        }
                        val roleAccent = remember(ent.roleBadge) { roleBadgeColor(ent.roleBadge) }
                        val context = LocalContext.current
                        val portraitUrl = remember(member?.imageUrl, imageTier) {
                            member?.imageUrl?.takeIf { CastPortraitGate.isValidPortraitUrl(it) }?.let { raw ->
                                AdaptiveImagePolicy.upgradeAniListUrl(
                                    AdaptiveImagePolicy.buildTmdbImageUrl(raw, imageTier, isBackdropOrStill = false),
                                    imageTier
                                )
                            }
                        }
                        var imgFailed by remember(portraitUrl) { mutableStateOf(false) }
                        val isHuman = isHumanEntityType(ent.entityType)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Left ~36%: Vertical 2:3 / 3:4 portrait or curated obsidian emblem
                            Box(
                                modifier = Modifier
                                    .weight(0.36f)
                                    .aspectRatio(0.72f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(OnyxRaised, Onyx, VoidBlack)
                                        )
                                    )
                                    .border(1.dp, roleAccent.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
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
                                        MonogramAvatar(name = ent.name, size = 56.dp)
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
                                            modifier = Modifier.size(40.dp)
                                        )
                                    }
                                }

                                // Role badge pinned bottom-start
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = VoidBlack.copy(alpha = 0.78f),
                                    border = BorderStroke(0.75.dp, roleAccent.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(7.dp)
                                ) {
                                    Text(
                                        text = ent.roleBadge.ifBlank { if (isHuman) "Support" else ent.entityType }.uppercase(),
                                        color = roleAccent,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.7.sp,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            // Right ~64%: Outfit name, actor subtitle, episode-scoped bullets, status
                            Column(
                                modifier = Modifier.weight(0.64f),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text(
                                    text = ent.name,
                                    color = PureWhite,
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    lineHeight = 22.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = remember(member) {
                                    when {
                                        member == null -> ""
                                        member.role.isNotBlank() && member.secondaryLabel.isNotBlank() ->
                                            "${member.role} · ${member.secondaryLabel}"
                                        member.role.isNotBlank() -> member.role
                                        else -> member.secondaryLabel
                                    }
                                }
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        color = FrostCyan.copy(alpha = 0.85f),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                val bullets = remember(ent) {
                                    if (ent.episodeRoleSummary.isNotEmpty()) {
                                        ent.episodeRoleSummary.take(4)
                                    } else {
                                        ent.statusLine.takeIf { it.isNotBlank() }?.let { listOf(it) }.orEmpty()
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    bullets.forEach { line ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(top = 6.dp)
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(roleAccent.copy(alpha = 0.85f))
                                            )
                                            Text(
                                                text = line,
                                                color = TextPrimary,
                                                fontSize = 12.sp,
                                                lineHeight = 16.5.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                if (ent.statusLine.isNotBlank() && ent.episodeRoleSummary.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = OnyxRaised,
                                        border = BorderStroke(0.75.dp, GlassBorder),
                                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                                    ) {
                                        Text(
                                            text = ent.statusLine,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom navigation & full cast link
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 12.dp, top = 2.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { if (currentIndex > 0) currentIndex-- },
                                enabled = currentIndex > 0,
                                modifier = Modifier.testTag("in_play_prev_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "Previous character",
                                    tint = if (currentIndex > 0) TextPrimary else TextTertiary
                                )
                            }
                            Text(
                                text = "${currentIndex + 1} / ${entities.size}",
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            IconButton(
                                onClick = { if (currentIndex < entities.lastIndex) currentIndex++ },
                                enabled = currentIndex < entities.lastIndex,
                                modifier = Modifier.testTag("in_play_next_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Next character",
                                    tint = if (currentIndex < entities.lastIndex) TextPrimary else TextTertiary
                                )
                            }
                        }

                        if (onOpenFullCast != null && castRoster.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable {
                                        onDismiss()
                                        onOpenFullCast()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("in_play_open_full_cast"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Full Cast",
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
}
