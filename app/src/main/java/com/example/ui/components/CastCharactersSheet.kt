package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.remote.UnifiedCastMember
import com.example.domain.CastChangeKind
import com.example.domain.CastSyncEngine
import com.example.domain.PosterUrlUpgrader
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import com.example.ui.theme.WatchlistGold

private enum class CastRoleFilter(val key: String, val label: String) {
    ALL("ALL", "All"),
    MAIN("MAIN", "Main"),
    SUPPORTING("SUPPORTING", "Supporting"),
    CAST("CAST", "Cast")
}

/**
 * Full-screen dark-obsidian modal sheet displaying the complete Cast & Characters roster
 * with instant search (character, actor, Japanese VA), role filter chips, portrait previews,
 * and subtle NEW / UPDATED badges synced from CastSyncEngine diffs.
 */
@Composable
fun CastCharactersSheet(
    title: String,
    cast: List<UnifiedCastMember>,
    changeKindByKey: Map<String, CastChangeKind> = emptyMap(),
    useGridModeByDefault: Boolean = false,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(CastRoleFilter.ALL) }
    var gridMode by remember(useGridModeByDefault) { mutableStateOf(useGridModeByDefault) }

    val availableFilters = remember(cast) {
        buildList {
            add(CastRoleFilter.ALL)
            if (cast.any { it.roleCategory.equals("MAIN", true) }) add(CastRoleFilter.MAIN)
            if (cast.any { it.roleCategory.equals("SUPPORTING", true) }) add(CastRoleFilter.SUPPORTING)
            if (cast.any { it.roleCategory.equals("CAST", true) }) add(CastRoleFilter.CAST)
        }
    }

    val filteredCast = remember(cast, query, activeFilter) {
        val q = query.trim().lowercase()
        cast.filter { member ->
            val catMatch = activeFilter == CastRoleFilter.ALL ||
                member.roleCategory.equals(activeFilter.key, ignoreCase = true)
            if (!catMatch) return@filter false
            if (q.isEmpty()) return@filter true
            member.name.lowercase().contains(q) ||
                member.role.lowercase().contains(q) ||
                member.secondaryLabel.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VoidBlack)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("cast_sheet_root")
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cast & Characters",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$title · ${cast.size} listed",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (cast.size >= 12) {
                        IconButton(
                            onClick = { gridMode = !gridMode },
                            modifier = Modifier.testTag("cast_sheet_layout_toggle")
                        ) {
                            Icon(
                                imageVector = if (gridMode) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                                contentDescription = if (gridMode) "Switch to list view" else "Switch to grid view",
                                tint = FrostCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("cast_sheet_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close cast sheet",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Sticky Obsidian Search Field
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF13151E))
                    .border(0.75.dp, GlassBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(18.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search actor, character, or voice actor...",
                            fontFamily = InterFontFamily,
                            fontSize = 13.sp,
                            color = TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = InterFontFamily,
                            fontSize = 13.5.sp,
                            color = TextPrimary
                        ),
                        cursorBrush = SolidColor(FrostCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cast_sheet_search_input")
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { query = "" }
                            .testTag("cast_sheet_clear_search"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Role Filter Chips
            if (availableFilters.size > 2) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    items(availableFilters, key = { it.key }) { filter ->
                        val selected = filter == activeFilter
                        val count = if (filter == CastRoleFilter.ALL) {
                            cast.size
                        } else {
                            cast.count { it.roleCategory.equals(filter.key, true) }
                        }
                        val fill = if (selected) FrostCyan.copy(alpha = 0.14f) else Color(0xFF13151E)
                        val stroke = if (selected) FrostCyan.copy(alpha = 0.45f) else GlassBorder
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .drawBehind {
                                    val pillH = 30.dp.toPx().coerceAtMost(size.height)
                                    val pillTop = (size.height - pillH) / 2f
                                    val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                                    val sw = 0.75.dp.toPx()
                                    drawRoundRect(
                                        color = fill,
                                        topLeft = Offset(0f, pillTop),
                                        size = Size(size.width, pillH),
                                        cornerRadius = corner
                                    )
                                    drawRoundRect(
                                        color = stroke,
                                        topLeft = Offset(sw / 2f, pillTop + sw / 2f),
                                        size = Size((size.width - sw).coerceAtLeast(0f), (pillH - sw).coerceAtLeast(0f)),
                                        cornerRadius = corner,
                                        style = Stroke(width = sw)
                                    )
                                }
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { activeFilter = filter }
                                .padding(horizontal = 12.dp)
                                .testTag("cast_filter_${filter.key.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${filter.label} · $count",
                                fontFamily = InterFontFamily,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 12.sp,
                                color = if (selected) FrostCyan else TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Roster List
            if (filteredCast.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = if (query.isNotBlank()) "No matches for \"$query\"" else "No cast listed in this role",
                            fontFamily = OutfitFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = "Try searching a different character, actor, or voice actor.",
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            } else if (gridMode) {
                val sortedGrid = remember(filteredCast) {
                    filteredCast.sortedWith(compareBy<UnifiedCastMember> { it.order }.thenBy { it.name })
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    gridItems(
                        items = sortedGrid,
                        key = { CastSyncEngine.memberKey(it) }
                    ) { member ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF10121A))
                                .border(0.75.dp, Color(0xFF1E2230), RoundedCornerShape(14.dp))
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CastPortraitAvatar(
                                name = member.name,
                                imageUrl = member.imageUrl,
                                size = 56.dp,
                                requestWidthPx = 220,
                                contentDescription = member.name
                            )
                            Text(
                                text = member.name,
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (member.role.isNotBlank()) {
                                Text(
                                    text = member.role,
                                    fontFamily = InterFontFamily,
                                    fontSize = 10.sp,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = filteredCast,
                        key = { CastSyncEngine.memberKey(it) }
                    ) { member ->
                        val changeKind = changeKindByKey[CastSyncEngine.memberKey(member)]
                        CastSheetRow(member = member, changeKind = changeKind)
                    }
                }
            }
        }
    }
}

@Composable
private fun CastSheetRow(
    member: UnifiedCastMember,
    changeKind: CastChangeKind?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF10121A))
            .border(0.75.dp, Color(0xFF1E2230), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CastPortraitAvatar(
            name = member.name,
            imageUrl = member.imageUrl,
            size = 54.dp,
            contentDescription = member.name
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
                    text = member.name,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.5.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (changeKind != null) {
                    val (label, badgeColor) = when (changeKind) {
                        CastChangeKind.ADDED -> "NEW" to CompletedMint
                        CastChangeKind.UPDATED -> "UPDATED" to WatchlistGold
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(badgeColor.copy(alpha = 0.14f))
                            .border(0.6.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = label,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            color = badgeColor,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }
            if (member.role.isNotBlank()) {
                Text(
                    text = member.role,
                    fontFamily = InterFontFamily,
                    fontSize = 12.5.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (member.secondaryLabel.isNotBlank()) {
                Text(
                    text = member.secondaryLabel,
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = FrostCyan.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val catLabel = when (member.roleCategory.uppercase()) {
            "MAIN" -> "MAIN"
            "SUPPORTING" -> "SUPPORT"
            else -> null
        }
        if (catLabel != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF171A26))
                    .border(0.6.dp, GlassBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = catLabel,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.sp,
                    color = TextTertiary,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}
