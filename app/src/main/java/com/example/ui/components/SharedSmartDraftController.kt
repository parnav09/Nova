package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import com.example.ui.design.NovaMotion
import com.example.ui.design.rememberNovaReducedMotion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.ChampagneGoldSoft
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.DroppedSoftRed
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OnHoldAmber
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold
import kotlin.math.roundToInt

/** First-class UI media categories mapped cleanly onto existing Room v8 core media types. */
enum class SmartDraftMediaKind(
    val label: String,
    val coreMediaType: String,
    val isReading: Boolean
) {
    ANIME("Anime", "anime", false),
    SERIES("Series", "series", false),
    KDRAMA("K-Drama", "series", false),
    MOVIE("Movie", "movie", false),
    MANGA("Manga", "manga", true),
    MANHWA("Manhwa", "manga", true)
}

fun resolveSmartDraftMediaKind(
    mediaType: String,
    originCountry: String?,
    genres: List<String>,
    providerFormat: String? = null
): SmartDraftMediaKind {
    val normType = mediaType.trim().lowercase()
    val normCountry = originCountry?.trim()?.uppercase().orEmpty()
    val isKorean = normCountry == "KR" ||
        genres.any { it.contains("korean", true) || it.contains("k-drama", true) || it.contains("manhwa", true) }
    val isMovieFmt = providerFormat.equals("MOVIE", true)
    return when {
        normType == "movie" || isMovieFmt -> SmartDraftMediaKind.MOVIE
        normType == "manga" || normType == "manhwa" || normType == "manhua" ->
            if (isKorean || normType == "manhwa") SmartDraftMediaKind.MANHWA else SmartDraftMediaKind.MANGA
        normType == "kdrama" -> SmartDraftMediaKind.KDRAMA
        normType == "series" || normType == "tv" ->
            if (isKorean) SmartDraftMediaKind.KDRAMA else SmartDraftMediaKind.SERIES
        else -> SmartDraftMediaKind.ANIME
    }
}

enum class DraftChangeOrigin {
    AUTO_FROM_PROGRESS,
    MANUAL_PILL
}

/**
 * Structurally decoupled progress bounds preventing episode counts from ever leaking
 * into Movie runtime sliders (or inventing fake durations when runtime is unknown).
 */
sealed interface DraftBounds {
    val isUnreleased: Boolean

    data class Episodic(
        val maxEpisodes: Int? = null,
        val knownTotalEpisodes: Int? = null,
        val isOngoing: Boolean = false,
        val isHiatus: Boolean = false,
        override val isUnreleased: Boolean = false
    ) : DraftBounds

    data class Reading(
        val maxChapters: Int? = null,
        val knownTotalChapters: Int? = null,
        val isOngoing: Boolean = false,
        val isHiatus: Boolean = false,
        override val isUnreleased: Boolean = false
    ) : DraftBounds

    data class Movie(
        val durationMinutes: Int? = null,
        override val isUnreleased: Boolean = false
    ) : DraftBounds {
        val hasKnownRuntime: Boolean get() = durationMinutes != null && durationMinutes > 0
    }
}

/** Pure immutable draft snapshot shared by Single Add and Bulk Import drawers. */
data class SmartDraftState(
    val mediaKind: SmartDraftMediaKind,
    val status: String = "watchlist", // watchlist | watching | completed | onhold | dropped
    val progress: Int = 0,            // Episode for video, Chapter for print, Minutes for movie
    val maxAvailable: Int? = null,    // Legacy constructor convenience; derived strictly from bounds for Movie/Episodic/Reading
    val knownTotal: Int? = null,      // Total when truly ended / finished (null for unknown ongoing or unknown movie runtime)
    val volume: Int = 0,              // Never drives status auto-switch!
    val isOngoing: Boolean = false,
    val isHiatus: Boolean = false,
    val isUnreleased: Boolean = false,
    val releaseDate: String = "",
    val watchCount: Int = 0,
    val changeOrigin: DraftChangeOrigin = DraftChangeOrigin.AUTO_FROM_PROGRESS,
    val bounds: DraftBounds? = null
) {
    val isMovie: Boolean get() = mediaKind == SmartDraftMediaKind.MOVIE
    val isReading: Boolean get() = mediaKind.isReading

    /** Resolved structural bounds guaranteed to match `mediaKind` (zero cross-media cap leakage). */
    val effectiveBounds: DraftBounds
        get() = when {
            bounds != null && (
                (isMovie && bounds is DraftBounds.Movie) ||
                    (isReading && bounds is DraftBounds.Reading) ||
                    (!isMovie && !isReading && bounds is DraftBounds.Episodic)
                ) -> bounds
            isMovie -> DraftBounds.Movie(
                durationMinutes = maxAvailable?.takeIf { it > 0 },
                isUnreleased = isUnreleased
            )
            isReading -> DraftBounds.Reading(
                maxChapters = maxAvailable,
                knownTotalChapters = knownTotal,
                isOngoing = isOngoing,
                isHiatus = isHiatus,
                isUnreleased = isUnreleased
            )
            else -> DraftBounds.Episodic(
                maxEpisodes = maxAvailable,
                knownTotalEpisodes = knownTotal,
                isOngoing = isOngoing,
                isHiatus = isHiatus,
                isUnreleased = isUnreleased
            )
        }

    val effectiveMaxAvailable: Int?
        get() = when (val b = effectiveBounds) {
            is DraftBounds.Movie -> if (b.isUnreleased) 0 else b.durationMinutes?.takeIf { it > 0 }
            is DraftBounds.Reading -> if (b.isUnreleased) 0 else b.maxChapters
            is DraftBounds.Episodic -> if (b.isUnreleased) 0 else b.maxEpisodes
        }

    val effectiveKnownTotal: Int?
        get() = when (val b = effectiveBounds) {
            is DraftBounds.Movie -> if (b.isUnreleased) null else b.durationMinutes?.takeIf { it > 0 }
            is DraftBounds.Reading -> if (b.isOngoing || b.isHiatus) null else b.knownTotalChapters
            is DraftBounds.Episodic -> if (b.isOngoing || b.isHiatus) null else b.knownTotalEpisodes
        }

    val effectiveIsUnreleased: Boolean get() = effectiveBounds.isUnreleased || isUnreleased
    val isEffectivelyOngoing: Boolean
        get() = when (val b = effectiveBounds) {
            is DraftBounds.Movie -> false
            is DraftBounds.Reading -> !b.isUnreleased && (b.isOngoing || b.isHiatus)
            is DraftBounds.Episodic -> !b.isUnreleased && (b.isOngoing || b.isHiatus)
        }
    val hasKnownMovieRuntime: Boolean
        get() = (effectiveBounds as? DraftBounds.Movie)?.hasKnownRuntime == true

    val isCaughtUp: Boolean
        get() {
            val cap = effectiveMaxAvailable
            return isEffectivelyOngoing && cap != null && cap > 0 && progress >= cap
        }
    val activeLabel: String get() = if (isReading) "Reading" else "Watching"
}

data class DraftTransitionResult(
    val state: SmartDraftState,
    val notice: String? = null
)

/**
 * Pure stateless reducer powering both Single Add and Bulk Import batch status overrides.
 * Guarantees:
 * - Zero auto-save side effects (strictly draft state).
 * - Upcoming items stay locked to Plan (`watchlist`).
 * - Ongoing / Airing / Hiatus items NEVER falsely stamp permanent Completed; hitting latest release
 *   or tapping Completed maps cleanly to Watching/Reading + `Caught Up` badge.
 * - Manga / Manhwa auto-switching is driven strictly by Chapter progress (never Volume).
 * - Movies use `DraftBounds.Movie.durationMinutes` exclusively (never episode caps!).
 */
object SmartDraftReducer {

    fun applyProgress(current: SmartDraftState, rawProgress: Int): DraftTransitionResult {
        if (current.effectiveIsUnreleased) {
            return DraftTransitionResult(
                state = current.copy(
                    status = "watchlist",
                    progress = 0,
                    watchCount = 0,
                    changeOrigin = DraftChangeOrigin.AUTO_FROM_PROGRESS
                ),
                notice = releaseLockedNotice(current)
            )
        }
        val b = current.effectiveBounds
        if (b is DraftBounds.Movie && !b.hasKnownRuntime) {
            val clamped = rawProgress.coerceAtLeast(0)
            return DraftTransitionResult(
                state = current.copy(
                    status = if (clamped > 0) "watching" else "watchlist",
                    progress = clamped,
                    watchCount = 0,
                    changeOrigin = DraftChangeOrigin.AUTO_FROM_PROGRESS
                ),
                notice = "Runtime unavailable — use Plan / Watching / Completed pills"
            )
        }
        val cap = current.effectiveMaxAvailable
        val clamped = when {
            rawProgress < 0 -> 0
            cap != null && cap >= 0 -> rawProgress.coerceAtMost(cap)
            else -> rawProgress
        }
        val hitCap = cap != null && cap > 0 && clamped >= cap
        val nextStatus = when {
            clamped <= 0 -> "watchlist"
            current.isEffectivelyOngoing -> "watching" // Stays Watching/Reading (+ Caught Up when hitCap)
            hitCap && (current.isMovie || current.effectiveKnownTotal != null || cap > 0) -> "completed"
            else -> "watching"
        }
        val nextWatchCount = if (current.isMovie) {
            if (nextStatus == "completed") current.watchCount.coerceAtLeast(1) else 0
        } else current.watchCount

        val notice = if (cap != null && rawProgress > cap) {
            if (current.isMovie) "Max runtime is $cap min"
            else if (current.isEffectivelyOngoing) "Caught up at latest release ($cap)"
            else "Max available is $cap"
        } else null

        return DraftTransitionResult(
            state = current.copy(
                status = nextStatus,
                progress = clamped,
                watchCount = nextWatchCount,
                changeOrigin = DraftChangeOrigin.AUTO_FROM_PROGRESS
            ),
            notice = notice
        )
    }

    /** Volume updates NEVER alter status or trigger Completed. */
    fun applyVolume(current: SmartDraftState, rawVolume: Int): SmartDraftState =
        current.copy(volume = rawVolume.coerceAtLeast(0))

    /**
     * Manual 3-pill tap (also reused verbatim by Bulk Import batch status override).
     * Never creates dead taps or surprising bounce-backs.
     */
    fun applyManualStatus(current: SmartDraftState, requestedStatus: String): DraftTransitionResult {
        val target = requestedStatus.trim().lowercase()
        if (current.effectiveIsUnreleased && target != "watchlist") {
            return DraftTransitionResult(
                state = current.copy(status = "watchlist", progress = 0, watchCount = 0),
                notice = releaseLockedNotice(current)
            )
        }
        return when (target) {
            "watchlist", "plan" -> DraftTransitionResult(
                state = current.copy(
                    status = "watchlist",
                    progress = 0,
                    watchCount = 0,
                    changeOrigin = DraftChangeOrigin.MANUAL_PILL
                )
            )
            "watching", "reading" -> {
                val cap = current.effectiveMaxAvailable
                val nextProgress = when {
                    current.isMovie && !current.hasKnownMovieRuntime -> 0
                    current.progress <= 0 -> if (cap == 0) 0 else 1
                    current.status == "completed" && cap != null && cap > 1 && current.progress >= cap ->
                        (cap - 1).coerceAtLeast(1)
                    else -> current.progress
                }
                DraftTransitionResult(
                    state = current.copy(
                        status = "watching",
                        progress = nextProgress,
                        watchCount = if (current.isMovie) 0 else current.watchCount,
                        changeOrigin = DraftChangeOrigin.MANUAL_PILL
                    )
                )
            }
            "completed", "done" -> {
                if (current.isEffectivelyOngoing) {
                    val caughtUpProg = current.effectiveMaxAvailable?.takeIf { it > 0 } ?: current.progress.coerceAtLeast(1)
                    DraftTransitionResult(
                        state = current.copy(
                            status = "watching",
                            progress = caughtUpProg,
                            changeOrigin = DraftChangeOrigin.MANUAL_PILL
                        ),
                        notice = "Ongoing — marked Caught Up in ${current.activeLabel}"
                    )
                } else {
                    val completeProg = when {
                        current.isMovie && !current.hasKnownMovieRuntime -> 0
                        else -> current.effectiveKnownTotal?.takeIf { it > 0 }
                            ?: current.effectiveMaxAvailable?.takeIf { it > 0 }
                            ?: current.progress
                    }
                    DraftTransitionResult(
                        state = current.copy(
                            status = "completed",
                            progress = completeProg,
                            watchCount = if (current.isMovie) current.watchCount.coerceAtLeast(1) else current.watchCount,
                            changeOrigin = DraftChangeOrigin.MANUAL_PILL
                        )
                    )
                }
            }
            "onhold", "dropped" -> DraftTransitionResult(
                state = current.copy(
                    status = target,
                    changeOrigin = DraftChangeOrigin.MANUAL_PILL
                )
            )
            else -> DraftTransitionResult(state = current)
        }
    }

    fun ctaLabel(state: SmartDraftState, isEditing: Boolean): String {
        if (isEditing) return "Save Changes"
        if (state.effectiveIsUnreleased) return "Add to Plan"
        return when (state.status.lowercase()) {
            "watchlist" -> "Add to Plan"
            "completed" -> "Add as Completed"
            "onhold" -> "Add as On Hold"
            "dropped" -> "Add as Dropped"
            else -> when {
                state.isCaughtUp -> "Add as ${state.activeLabel} · Caught Up"
                state.isMovie && state.progress > 0 -> "Add as Watching · ${state.progress}m"
                state.isReading && state.progress > 0 -> "Add as Reading · Ch ${state.progress}"
                state.progress > 0 -> "Add as Watching · Ep ${state.progress}"
                else -> "Add as ${state.activeLabel}"
            }
        }
    }

    private fun releaseLockedNotice(state: SmartDraftState): String {
        val date = state.releaseDate.trim()
        return if (date.length >= 4) "Not released yet ($date) — locked to Plan"
        else "Not released yet — locked to Plan"
    }
}

/**
 * Calm dark-luxury 3-segment status pill bar (`Plan · Watching/Reading · Completed`).
 * Shared verbatim across Single Add and Bulk Import drawers.
 */
@Composable
fun SmartThreePillStatusBar(
    draft: SmartDraftState,
    onSelectStatus: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val reducedMotion = rememberNovaReducedMotion()
    val density = LocalDensity.current
    val pills = remember(draft.isReading) {
        listOf(
            "watchlist" to "Plan",
            "watching" to if (draft.isReading) "Reading" else "Watching",
            "completed" to "Completed"
        )
    }
    val selectedIndex = pills.indexOfFirst { (k, _) -> draft.status.equals(k, ignoreCase = true) }.coerceAtLeast(0)
    val isCompletedActive = draft.status.equals("completed", ignoreCase = true)
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (reducedMotion) tween(NovaMotion.REDUCED_FADE_MS) else NovaMotion.pillSpring(),
        label = "smart_pill_slide_index"
    )
    val capsuleFill by animateColorAsState(
        targetValue = if (isCompletedActive) CompletedMint.copy(alpha = 0.16f) else ChampagneGoldSoft,
        animationSpec = tween(if (reducedMotion) NovaMotion.REDUCED_FADE_MS else 180),
        label = "smart_pill_capsule_fill"
    )
    val capsuleBorder by animateColorAsState(
        targetValue = if (isCompletedActive) CompletedMint.copy(alpha = 0.55f) else ChampagneGold.copy(alpha = 0.62f),
        animationSpec = tween(if (reducedMotion) NovaMotion.REDUCED_FADE_MS else 180),
        label = "smart_pill_capsule_border"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Onyx,
            border = BorderStroke(1.dp, GlassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            ) {
                val gapPx = with(density) { 4.dp.toPx() }
                val segWidth = (maxWidth - 8.dp) / pills.size.toFloat()
                val segWidthPx = with(density) { segWidth.toPx() }

                Box(
                    modifier = Modifier
                        .width(segWidth)
                        .height(48.dp)
                        .graphicsLayer {
                            translationX = animatedIndex * (segWidthPx + gapPx)
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .background(capsuleFill)
                        .border(1.dp, capsuleBorder, RoundedCornerShape(12.dp))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    pills.forEach { (key, label) ->
                        val selected = draft.status.equals(key, ignoreCase = true)
                        val isLockedUpcoming = draft.isUnreleased && key != "watchlist"
                        val isOngoingMutedComplete = draft.isEffectivelyOngoing && key == "completed"
                        val textColor by animateColorAsState(
                            targetValue = when {
                                isLockedUpcoming -> TextTertiary.copy(alpha = 0.55f)
                                isOngoingMutedComplete -> TextTertiary
                                selected && key == "completed" -> CompletedMint
                                selected -> ChampagneGold
                                else -> TextSecondary
                            },
                            animationSpec = tween(if (reducedMotion) NovaMotion.REDUCED_FADE_MS else 180),
                            label = "smart_pill_text_$key"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    if (isLockedUpcoming) {
                                        haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                    } else {
                                        haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    }
                                    onSelectStatus(key)
                                }
                                .testTag("smart_status_pill_$key"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                            if (isLockedUpcoming) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Locked until release",
                                    tint = textColor,
                                    modifier = Modifier.size(12.dp)
                                )
                            } else if (selected && key == "completed") {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = textColor,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = if (isOngoingMutedComplete) "Caught Up" else label,
                                color = textColor,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            }
        }

        // Calm contextual sub-line (never noisy, explains locks/ongoing states cleanly)
        AnimatedVisibility(
            visible = draft.isUnreleased || draft.isCaughtUp || draft.isEffectivelyOngoing,
            enter = fadeIn(tween(150)) + expandVertically(tween(150)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(120))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                draft.isUnreleased -> WatchlistGold
                                draft.isCaughtUp -> ChampagneGold
                                else -> TextTertiary
                            }
                        )
                )
                val caption = when {
                    draft.isUnreleased && draft.releaseDate.isNotBlank() ->
                        "Upcoming (${draft.releaseDate.take(10)}) · locked to Plan"
                    draft.isUnreleased -> "Not released yet · locked to Plan"
                    draft.isCaughtUp && draft.isHiatus ->
                        "On hiatus · caught up at ${if (draft.isReading) "Ch" else "Ep"} ${draft.progress}"
                    draft.isCaughtUp ->
                        "Caught up with latest release · stays in ${draft.activeLabel}"
                    draft.isHiatus -> "On hiatus · progress clamped to released count"
                    else -> "Ongoing · tap Caught Up to jump to latest release"
                }
                Text(
                    text = caption,
                    color = if (draft.isUnreleased) WatchlistGold else TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Calm release-status badge used on preview cards, search rows, and Bulk Import cards. */
@Composable
fun SmartDraftStatusChip(
    label: String,
    tone: Color = TextSecondary,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tone.copy(alpha = 0.12f),
        border = BorderStroke(0.75.dp, tone.copy(alpha = 0.34f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = tone,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

fun releaseChipTone(airingStatus: String, isOngoing: Boolean, isUnreleased: Boolean): Pair<String, Color> {
    val norm = airingStatus.trim().lowercase()
    return when {
        isUnreleased || norm.contains("upcoming") || norm.contains("not_yet") -> "Upcoming" to WatchlistGold
        norm.contains("hiatus") -> "Hiatus" to OnHoldAmber
        isOngoing || norm.contains("airing") || norm.contains("releasing") || norm.contains("returning") ->
            "Ongoing" to ChampagneGold
        norm.contains("cancel") -> "Cancelled" to DroppedSoftRed
        norm.contains("finish") || norm.contains("end") || norm.contains("released") || norm.contains("complete") ->
            "Finished" to CompletedMint
        else -> "" to TextTertiary
    }
}

/**
 * Obsidian compact stepper with direct numeric entry modal (tapping the number opens a clamped keypad).
 * Touch targets strictly >= 48.dp.
 */
@Composable
fun SmartCompactStepper(
    label: String,
    value: Int,
    maxValue: Int?,
    unitSuffix: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    onChange: (Int) -> Unit,
    onBlockedMax: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    testTagPrefix: String = "smart_stepper"
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    var showKeypad by remember { mutableStateOf(false) }
    val atMin = value <= 0
    val atMax = maxValue != null && value >= maxValue

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = label,
                color = if (enabled) TextPrimary else TextTertiary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TextTertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = OnyxRaised,
            border = BorderStroke(1.dp, if (enabled) GlassBorder else GlassBorder.copy(alpha = 0.45f))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (!enabled || atMin) {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                        } else {
                            haptics.decrementTick(view, tier.hapticsEnabled, tier.activeTier)
                            onChange((value - 1).coerceAtLeast(0))
                        }
                    },
                    modifier = Modifier.testTag("${testTagPrefix}_dec")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Decrease $label",
                        tint = if (!enabled || atMin) TextTertiary else TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = enabled) { showKeypad = true }
                        .padding(horizontal = 6.dp)
                        .testTag("${testTagPrefix}_value"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (maxValue != null) "$value / $maxValue" else "$value $unitSuffix",
                        color = if (enabled) PureWhite else TextTertiary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }

                IconButton(
                    onClick = {
                        if (!enabled) {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                        } else if (atMax) {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            onBlockedMax?.invoke()
                        } else {
                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                            onChange(value + 1)
                        }
                    },
                    modifier = Modifier.testTag("${testTagPrefix}_inc")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = if (atMax) "At limit" else "Increase $label",
                        tint = if (!enabled || atMax) TextTertiary else ChampagneGold,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showKeypad) {
        var input by remember { mutableStateOf(value.toString()) }
        AlertDialog(
            onDismissRequest = { showKeypad = false },
            containerColor = OnyxRaised,
            title = {
                Text(
                    text = "Set $label",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = PureWhite,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { raw -> input = raw.filter { it.isDigit() }.take(5) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = {
                            Text(if (maxValue != null) "0 – $maxValue" else "0 or higher")
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ChampagneGold,
                            unfocusedBorderColor = GlassBorder,
                            focusedTextColor = PureWhite,
                            unfocusedTextColor = PureWhite,
                            cursorColor = ChampagneGold
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = input.toIntOrNull() ?: 0
                    val clamped = if (maxValue != null) parsed.coerceIn(0, maxValue) else parsed.coerceAtLeast(0)
                    onChange(clamped)
                    showKeypad = false
                }) {
                    Text("Apply", color = ChampagneGold, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showKeypad = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

/**
 * Movie-only minutes/percentage progress slider (NO fake episode steppers!).
 */
@Composable
fun SmartMovieRuntimeControl(
    watchedMinutes: Int,
    runtimeMin: Int?,
    isUnreleased: Boolean,
    releaseDate: String,
    onMinutesChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isUnreleased) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = OnyxRaised,
                border = BorderStroke(1.dp, WatchlistGold.copy(alpha = 0.38f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = WatchlistGold, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (releaseDate.isNotBlank()) "Releases ${releaseDate.take(10)} · locked to Plan" else "Upcoming movie · locked to Plan",
                        color = WatchlistGold,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            return@Column
        }

        if (runtimeMin == null || runtimeMin <= 0) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = OnyxRaised,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Runtime unavailable — use Plan / Watching / Completed pills above.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
            return@Column
        }

        val safeRuntime = runtimeMin.coerceAtLeast(1)
        val clamped = watchedMinutes.coerceIn(0, safeRuntime)
        val pct = ((clamped.toFloat() / safeRuntime.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        val isDone = clamped >= safeRuntime

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$clamped / $safeRuntime min · $pct%",
                color = if (isDone) CompletedMint else TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(OnyxRaised)
                        .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
                        .clickable {
                            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                            onMinutesChange((clamped + 15).coerceAtMost(safeRuntime))
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("movie_plus_15m"),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+15m", color = ChampagneGold, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isDone) CompletedMint.copy(alpha = 0.16f) else GlassFillBright)
                        .border(1.dp, if (isDone) CompletedMint else GlassBorder, RoundedCornerShape(999.dp))
                        .clickable {
                            if (isDone) {
                                haptics.decrementTick(view, tier.hapticsEnabled, tier.activeTier)
                                onMinutesChange(0)
                            } else {
                                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                                onMinutesChange(safeRuntime)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("movie_mark_watched"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isDone) "Watched ✓" else "Mark Watched",
                        color = if (isDone) CompletedMint else TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Slider(
            value = clamped.toFloat(),
            onValueChange = { raw -> onMinutesChange(raw.roundToInt().coerceIn(0, safeRuntime)) },
            valueRange = 0f..safeRuntime.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = if (isDone) CompletedMint else ChampagneGold,
                activeTrackColor = if (isDone) CompletedMint else ChampagneGold,
                inactiveTrackColor = Color(0x28FFFFFF)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("movie_runtime_slider")
        )
    }
}
