package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MediaItemEntity
import com.example.domain.NovaTextUtils
import com.example.domain.ReleaseBucket
import com.example.domain.UpcomingReleaseEntry
import com.example.domain.UpcomingReleasesEngine
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TabularCounterStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.delay

/**
 * Dedicated Next 7 Days Release Radar screen opened from the Home `TIMELINE` card.
 * Offline-first: reads locally cached Vault schedules immediately with zero on-open API storms.
 */
@Composable
fun UpcomingReleasesScreen(
    allItems: List<MediaItemEntity>,
    globalNotifOn: Boolean,
    mutedItemIds: Set<String>,
    lastSyncedAtMs: Long?,
    onToggleMute: (itemId: String, title: String) -> Unit,
    onOpenItem: (itemId: String) -> Unit,
    onRefreshIfStale: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()

    // Live local ticker so Today countdowns advance smoothly with zero network calls
    var nowMs by remember { mutableLongStateOf(NovaTextUtils.utcNowMs()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMs = NovaTextUtils.utcNowMs()
        }
    }

    val entries = remember(allItems, nowMs) {
        UpcomingReleasesEngine.resolveSevenDayDrops(allItems, nowMs)
    }
    val groups = remember(entries) {
        UpcomingReleasesEngine.groupChronologically(entries)
    }
    val syncSubtitle = remember(lastSyncedAtMs, nowMs) {
        if (lastSyncedAtMs == null || lastSyncedAtMs <= 0L) {
            "Cached offline"
        } else {
            val mins = ((nowMs - lastSyncedAtMs).coerceAtLeast(0L) / 60_000L)
            when {
                mins < 2L -> "Synced just now"
                mins < 60L -> "Synced ${mins}m ago"
                mins < 1440L -> "Synced ${mins / 60L}h ago"
                else -> "Synced ${mins / 1440L}d ago"
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("upcoming_releases_screen")
    ) {
        // Minimal dark-luxury top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                    onBack()
                },
                modifier = Modifier.testTag("upcoming_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = PureWhite,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    text = "Upcoming Releases",
                    color = PureWhite,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Next 7 days · $syncSubtitle",
                    color = TextTertiary,
                    fontFamily = InterFontFamily,
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
            IconButton(
                onClick = {
                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                    onRefreshIfStale()
                },
                modifier = Modifier.testTag("upcoming_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh release schedule",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Restrained hairline divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(GlassBorder.copy(alpha = 0.5f))
        )

        AnimatedVisibility(
            visible = !globalNotifOn,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                color = Color(0xFF141821),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.75.dp, Color(0x28C9D1DC)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsOff,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Drop alerts are paused globally in Profile Settings.",
                        color = TextSecondary,
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF12161F)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = FrostCyan.copy(alpha = 0.7f),
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = "Nothing drops this week",
                        color = PureWhite,
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp
                    )
                    Text(
                        text = "Active Watching, Reading, and Watchlist releases scheduled within the next 7 days appear here automatically.",
                        color = TextSecondary,
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                groups.forEach { group ->
                    item(key = "header_${group.bucket.name}") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = group.bucket.label.uppercase(),
                                color = if (group.bucket == ReleaseBucket.TODAY) FrostCyan else TextSecondary,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 1.4.sp
                            )
                            Text(
                                text = "${group.entries.size}",
                                color = TextTertiary,
                                style = TabularCounterStyle,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    items(
                        items = group.entries,
                        key = { it.fingerprint }
                    ) { entry ->
                        val isMuted = entry.item.id in mutedItemIds
                        UpcomingReleaseRowCard(
                            entry = entry,
                            bellOn = globalNotifOn && !isMuted,
                            bellMutedIndividually = isMuted,
                            onClick = {
                                haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                onOpenItem(entry.item.id)
                            },
                            onToggleBell = {
                                haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                onToggleMute(entry.item.id, entry.item.title)
                            }
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun UpcomingReleaseRowCard(
    entry: UpcomingReleaseEntry,
    bellOn: Boolean,
    bellMutedIndividually: Boolean,
    onClick: () -> Unit,
    onToggleBell: () -> Unit
) {
    val item = entry.item
    val isToday = entry.bucket == ReleaseBucket.TODAY

    SpatialGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("upcoming_row_${item.id}"),
        shape = RoundedCornerShape(16.dp),
        auroraAccent = if (isToday) FrostCyan else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NovaPosterImage(
                title = item.title,
                posterUrlOrPath = item.posterUrl,
                accentHexA = item.accentA,
                accentHexB = item.accentB,
                modifier = Modifier
                    .width(48.dp)
                    .height(68.dp)
                    .clip(RoundedCornerShape(10.dp))
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    color = TextPrimary,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = Color(0x1AC9D1DC),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.5.dp, Color(0x28C9D1DC))
                    ) {
                        Text(
                            text = entry.mediaBadge,
                            color = TextSecondary,
                            fontFamily = InterFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = entry.unitLabel,
                        color = if (isToday) FrostCyan else TextPrimary,
                        fontFamily = InterFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                Text(
                    text = when (entry.bucket) {
                        ReleaseBucket.TODAY -> "${entry.countdownLabel} · ${entry.exactTimeLabel.substringAfter("· ").trim()}"
                        ReleaseBucket.TOMORROW -> "Tomorrow · ${entry.countdownLabel}"
                        ReleaseBucket.THIS_WEEK -> "${entry.exactTimeLabel} · ${entry.countdownLabel}"
                    },
                    color = if (isToday) FrostCyan.copy(alpha = 0.85f) else TextTertiary,
                    fontFamily = InterFontFamily,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleBell,
                modifier = Modifier.testTag("upcoming_bell_${item.id}")
            ) {
                Icon(
                    imageVector = if (bellOn) Icons.Rounded.NotificationsActive else Icons.Outlined.NotificationsOff,
                    contentDescription = if (bellMutedIndividually) {
                        "Enable drop notification for ${item.title}"
                    } else {
                        "Mute drop notification for ${item.title}"
                    },
                    tint = if (bellOn) FrostCyan else TextTertiary.copy(alpha = 0.55f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
