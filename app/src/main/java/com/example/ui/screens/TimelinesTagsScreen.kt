package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ItemTagEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.TagEntity
import com.example.domain.NovaTextUtils
import com.example.ui.design.ChameleonColor
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.design.statusAccentColor
import com.example.ui.theme.AlertDotRed
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelinesTagsScreen(
    allItems: List<MediaItemEntity>,
    tags: List<TagEntity>,
    itemTags: List<ItemTagEntity>,
    onOpenDetails: (String) -> Unit,
    onOpenSuperTag: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableStateOf("timeline") } // "timeline" or "tags"
    var matrixOrder by remember { mutableStateOf("release") } // "release" or "my"
    var activeTagId by remember { mutableStateOf<String?>(null) }

    // Blueprint 3.7: Status-aware timeline includes Watching and Watchlist only
    val timelineItems = remember(allItems, matrixOrder) {
        val eligible = allItems.filter { it.status == "watching" || it.status == "watchlist" }
        if (matrixOrder == "release") {
            eligible.sortedWith(
                compareBy<MediaItemEntity> { it.nextAiringAt == null }
                    .thenBy { it.nextAiringAt ?: Long.MAX_VALUE }
                    .thenBy { it.releaseDate.ifBlank { "9999" } }
            )
        } else {
            eligible.sortedWith(compareBy<MediaItemEntity> { it.sortOrder }.thenByDescending { it.updatedAt })
        }
    }

    val tagCounts = remember(itemTags, allItems) {
        val activeIds = allItems.map { it.id }.toSet()
        itemTags.filter { it.itemId in activeIds }.groupBy { it.tagId }.mapValues { it.value.size }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBlack)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Timelines & Tags",
            fontFamily = OutfitFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = PureWhite
        )
        Spacer(Modifier.height(12.dp))

        // Top Segmented Switch: Timeline | Tags
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(OnyxRaised)
                .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
                .padding(4.dp)
        ) {
            listOf("timeline" to "Timeline", "tags" to "Tags").forEach { (key, label) ->
                val selected = mode == key
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) FrostCyan.copy(alpha = 0.2f) else Color.Transparent)
                        .clickable { mode = key }
                        .testTag("timelines_tab_$key"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (selected) FrostCyan else TextSecondary,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 14.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (mode == "timeline") {
            // Franchise Matrix Toggle: Release Order | My Order
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("release" to "Release Order", "my" to "My Order").forEach { (key, label) ->
                    val active = matrixOrder == key
                    Surface(
                        onClick = { matrixOrder = key },
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) FrostCyan.copy(alpha = 0.16f) else GlassFillBright,
                        border = BorderStroke(1.dp, if (active) FrostCyan else GlassBorder),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (active) FrostCyan else TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (timelineItems.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = FrostCyan.copy(alpha = 0.6f), modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No active drops yet", fontFamily = OutfitFontFamily, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                    Spacer(Modifier.height(6.dp))
                    Text("Items in Watching and Watchlist appear here automatically with live UTC countdowns.", color = TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 124.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(timelineItems, key = { it.id }) { item ->
                        val isToday = item.nextAiringAt?.let { NovaTextUtils.isSameLocalDay(it, NovaTextUtils.utcNowMs()) } == true
                        val dotColor = if (isToday) AlertDotRed else statusAccentColor(item.status)
                        val countdown = item.nextAiringAt?.let {
                            val epLabel = item.nextAiringEp?.let { ep -> "Ep $ep · " }.orEmpty()
                            epLabel + NovaTextUtils.formatRelativeCountdown(it)
                        } ?: if (item.releaseDate.isNotBlank()) "Release ${item.releaseDate}" else "Schedule pending"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Vertical glowing line + dot (masked cleanly around card, A-03)
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .fillMaxSize()
                                        .background(FrostCyan.copy(alpha = 0.25f))
                                )
                                Box(
                                    modifier = Modifier
                                        .size(11.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            SpatialGlassSurface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenDetails(item.id) },
                                shape = RoundedCornerShape(18.dp),
                                auroraAccent = if (isToday) AlertDotRed else null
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
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.width(46.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            item.title,
                                            color = PureWhite,
                                            fontFamily = OutfitFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(countdown, color = if (isToday) AlertDotRed else FrostCyan, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${item.mediaType.replaceFirstChar { it.uppercase() }} · ${item.status.replaceFirstChar { it.uppercase() }}",
                                            color = TextTertiary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // TAGS MODE (Title Case normalized, deterministic color, Super Tag macro view!)
            if (tags.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = FrostCyan.copy(alpha = 0.6f), modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No tags yet", fontFamily = OutfitFontFamily, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = PureWhite)
                    Spacer(Modifier.height(6.dp))
                    Text("Add franchise or mood tags inside the Plus sheet to group anime, manga, and movies together.", color = TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 124.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            tags.forEach { tag ->
                                val tagColor = ChameleonColor.parseHexOrNull(tag.colorHex) ?: FrostCyan
                                val selected = activeTagId == tag.id
                                val count = tagCounts[tag.id] ?: 0
                                Surface(
                                    onClick = {
                                        if (selected) onOpenSuperTag(tag.id) else activeTagId = tag.id
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) tagColor.copy(alpha = 0.25f) else OnyxRaised,
                                    border = BorderStroke(1.dp, if (selected) tagColor else tagColor.copy(alpha = 0.45f)),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(tagColor))
                                        Text("${tag.name} · $count", color = if (selected) PureWhite else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    val selectedTag = tags.firstOrNull { it.id == activeTagId }
                    if (selectedTag != null) {
                        val linkedIds = itemTags.filter { it.tagId == selectedTag.id }.map { it.itemId }.toSet()
                        val matching = allItems.filter { it.id in linkedIds }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(selectedTag.name, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = PureWhite)
                                Surface(
                                    onClick = { onOpenSuperTag(selectedTag.id) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = FrostCyan.copy(alpha = 0.16f),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                        Text("Open Super Tag", color = FrostCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        items(matching, key = { it.id }) { item ->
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
                                        modifier = Modifier.width(42.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, color = PureWhite, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${item.mediaType.replaceFirstChar { it.uppercase() }} · ${item.status.replaceFirstChar { it.uppercase() }}", color = TextSecondary, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
