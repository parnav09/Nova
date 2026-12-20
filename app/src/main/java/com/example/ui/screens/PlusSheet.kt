package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.data.remote.UnifiedMediaSummary
import com.example.ui.PlusSheetState
import com.example.ui.design.HapticPickerWheel
import com.example.ui.design.MagneticStatusTrack
import com.example.ui.design.NovaPosterImage
import com.example.ui.design.SpatialGlassSurface
import com.example.ui.theme.CompletedMint
import com.example.ui.theme.FrostCyan
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.GlassFillBright
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.ScrimDim
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun PlusBottomSheet(
    state: PlusSheetState,
    existingItem: MediaItemEntity?,
    searchResults: List<UnifiedMediaSummary>,
    onSearchQuery: (String) -> Unit,
    onImportGallery: suspend (Uri) -> String?,
    onSaveDraft: (String, String, String, String?) -> Unit,
    onDiscardDraft: () -> Unit,
    onSave: (
        editingItemId: String?,
        source: String,
        providerId: String,
        mediaType: String,
        title: String,
        status: String,
        isOngoing: Boolean,
        season: Int,
        episode: Int,
        totalEpisodes: Int?,
        chapter: Int,
        volume: Int,
        totalChapters: Int?,
        watchCount: Int,
        runtimeOverrideMin: Int?,
        providerRuntimeMin: Int?,
        posterUrl: String?,
        backdropUrl: String?,
        accentHex: String?,
        publicRating: Float?,
        synopsis: String,
        studio: String,
        releaseDate: String,
        tagsRaw: String,
        saveAndAddAnother: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val prefill = state.prefilledSummary
    val scope = rememberCoroutineScope()

    var source by remember(state, existingItem) { mutableStateOf(existingItem?.source ?: prefill?.source ?: "custom") }
    var providerId by remember(state, existingItem) { mutableStateOf(existingItem?.providerId ?: prefill?.providerId ?: "") }
    var mediaType by remember(state, existingItem) { mutableStateOf(existingItem?.mediaType ?: prefill?.mediaType ?: "anime") }
    var title by remember(state, existingItem) { mutableStateOf(existingItem?.title ?: prefill?.title ?: "") }
    var status by remember(state, existingItem) { mutableStateOf(existingItem?.status ?: "watchlist") }
    var isOngoing by remember(state, existingItem) { mutableStateOf(existingItem?.isOngoing ?: prefill?.isOngoing ?: false) }
    var season by remember(state, existingItem) { mutableIntStateOf(existingItem?.season ?: 1) }
    var episode by remember(state, existingItem) { mutableIntStateOf(existingItem?.episode ?: 0) }
    var totalEpisodes by remember(state, existingItem) { mutableStateOf(existingItem?.totalEpisodes ?: prefill?.totalEpisodes) }
    var chapter by remember(state, existingItem) { mutableIntStateOf(existingItem?.chapter ?: 0) }
    var volume by remember(state, existingItem) { mutableIntStateOf(existingItem?.volume ?: 0) }
    var totalChapters by remember(state, existingItem) { mutableStateOf(existingItem?.totalChapters ?: prefill?.totalChapters) }
    var watchCount by remember(state, existingItem) { mutableIntStateOf(existingItem?.watchCount ?: 0) }
    var runtimeOverride by remember(state, existingItem) { mutableStateOf(existingItem?.runtimeUserOverride) }
    var providerRuntime by remember(state, existingItem) {
        mutableStateOf(prefill?.runtimeMin ?: existingItem?.runtimeMin?.takeIf { existingItem.runtimeSource == "provider" })
    }
    var posterUrl by remember(state, existingItem) { mutableStateOf(existingItem?.posterUrl ?: prefill?.posterUrl) }
    var backdropUrl by remember(state, existingItem) { mutableStateOf(existingItem?.backdropUrl ?: prefill?.backdropUrl) }
    var accentHex by remember(state, existingItem) { mutableStateOf(existingItem?.accentA ?: prefill?.accentHex) }
    var publicRating by remember(state, existingItem) { mutableStateOf(existingItem?.publicRating ?: prefill?.publicRating) }
    var synopsis by remember(state, existingItem) { mutableStateOf(existingItem?.synopsis ?: prefill?.synopsis ?: "") }
    var studio by remember(state, existingItem) { mutableStateOf(existingItem?.studio ?: prefill?.studio ?: "") }
    var releaseDate by remember(state, existingItem) { mutableStateOf(existingItem?.releaseDate ?: prefill?.releaseDate ?: "") }
    var tagsRaw by remember(state, existingItem) { mutableStateOf("") }
    var advancedExpanded by remember(state) { mutableStateOf(existingItem != null || prefill != null) }
    var saveAndAddAnother by remember { mutableStateOf(false) }
    var savedLock by remember { mutableStateOf(false) }
    var totalInputText by remember(state, existingItem) {
        mutableStateOf((existingItem?.totalEpisodes ?: prefill?.totalEpisodes ?: existingItem?.totalChapters ?: prefill?.totalChapters)?.toString().orEmpty())
    }

    // Zero-permission Android Photo Picker (Blueprint 4.8 & Play Policy!)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = onImportGallery(uri)
                if (path != null) {
                    posterUrl = path
                    source = if (providerId.isBlank()) "custom" else source
                }
            }
        }
    }

    // Debounced draft autosave (Blueprint 3.5, C-23)
    LaunchedEffect(title, mediaType, status, posterUrl) {
        if (existingItem == null && title.isNotBlank()) {
            delay(400L)
            onSaveDraft(title, mediaType, status, posterUrl)
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = FrostCyan,
        unfocusedBorderColor = GlassBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = FrostCyan,
        focusedContainerColor = OnyxRaised,
        unfocusedContainerColor = OnyxRaised
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimDim)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("plus_sheet_scrim"),
        contentAlignment = Alignment.BottomCenter
    ) {
        SpatialGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .imePadding()
                .navigationBarsPadding(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            isSheetLayer = true
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Sheet Handle & Title
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color(0x44FFFFFF))
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (existingItem != null) "Edit Title" else "Add to Vault",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = PureWhite
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("plus_close_button")) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close), tint = TextSecondary)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Draft recovery pill (Blueprint 3.5)
                    state.restoredDraft?.let { draft ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = FrostCyan.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, FrostCyan.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.draft_found_message),
                                    color = FrostCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        onClick = {
                                            runCatching {
                                                val o = JSONObject(draft.fieldsJson)
                                                title = o.optString("title", title)
                                                mediaType = o.optString("mediaType", mediaType)
                                                status = o.optString("status", status)
                                                posterUrl = draft.imagePath ?: posterUrl
                                            }
                                            onDiscardDraft()
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        color = FrostCyan,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                            Text(stringResource(R.string.action_continue_draft), color = VoidBlack, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Surface(
                                        onClick = onDiscardDraft,
                                        shape = RoundedCornerShape(999.dp),
                                        color = GlassFillBright,
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                            Text(stringResource(R.string.action_start_fresh), color = TextSecondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // QUICK ZONE: Preview + Title/Search field + Gallery Picker
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(72.dp)
                                .clickable {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                        ) {
                            NovaPosterImage(
                                title = title.ifBlank { "NOVA" },
                                posterUrlOrPath = posterUrl,
                                accentHexA = accentHex,
                                accentHexB = null,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Surface(
                                shape = CircleShape,
                                color = Color(0xCC0A0A10),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .size(26.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Image,
                                    contentDescription = "Choose poster from gallery",
                                    tint = FrostCyan,
                                    modifier = Modifier.padding(5.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                if (existingItem == null) {
                                    onSearchQuery(it)
                                }
                            },
                            label = { Text("Title or search…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary) },
                            singleLine = true,
                            colors = fieldColors,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("plus_title_input")
                        )
                    }

                    // Instant provider autofill suggestions while typing
                    if (existingItem == null && searchResults.isNotEmpty() && title.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Suggestions", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            searchResults.take(4).forEach { result ->
                                Surface(
                                    onClick = {
                                        source = result.source
                                        providerId = result.providerId
                                        mediaType = result.mediaType
                                        title = result.title
                                        isOngoing = result.isOngoing
                                        totalEpisodes = result.totalEpisodes
                                        totalChapters = result.totalChapters
                                        totalInputText = (result.totalEpisodes ?: result.totalChapters)?.toString().orEmpty()
                                        providerRuntime = result.runtimeMin
                                        posterUrl = result.posterUrl
                                        backdropUrl = result.backdropUrl
                                        accentHex = result.accentHex
                                        publicRating = result.publicRating
                                        synopsis = result.synopsis
                                        studio = result.studio
                                        releaseDate = result.releaseDate
                                        onSearchQuery("")
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = OnyxRaised,
                                    border = BorderStroke(1.dp, GlassBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            result.title,
                                            color = TextPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            result.mediaType.replaceFirstChar { it.uppercase() },
                                            color = FrostCyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Media Type Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("anime" to "Anime", "manga" to "Manga", "series" to "Series", "movie" to "Movie").forEach { (k, label) ->
                            val selected = mediaType == k
                            Surface(
                                onClick = { mediaType = k },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) FrostCyan.copy(alpha = 0.2f) else OnyxRaised,
                                border = BorderStroke(1.dp, if (selected) FrostCyan else GlassBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("plus_type_$k")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        label,
                                        color = if (selected) FrostCyan else TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Advanced Options Expander (collapsed by default for quick add)
                    Surface(
                        onClick = { advancedExpanded = !advancedExpanded },
                        shape = RoundedCornerShape(14.dp),
                        color = GlassFillBright,
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("plus_advanced_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Advanced Options", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Icon(
                                if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = TextSecondary
                            )
                        }
                    }

                    AnimatedVisibility(visible = advancedExpanded) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            // Magnetic Liquid-Morph Status Track (Blueprint 3.5)
                            val statusOptions = if (mediaType == "movie") {
                                listOf("watchlist", "completed")
                            } else {
                                listOf("watching", "watchlist", "completed", "onhold", "dropped")
                            }
                            MagneticStatusTrack(
                                options = statusOptions,
                                selectedStatus = if (status in statusOptions) status else statusOptions.first(),
                                isManga = mediaType == "manga",
                                onSelect = { status = it }
                            )

                            if (mediaType != "movie") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Ongoing / Currently Airing", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text("Allows tracking past known total (+1 unlock)", color = TextTertiary, fontSize = 11.sp)
                                    }
                                    Switch(
                                        checked = isOngoing,
                                        onCheckedChange = { isOngoing = it },
                                        colors = SwitchDefaults.colors(checkedThumbColor = VoidBlack, checkedTrackColor = FrostCyan)
                                    )
                                }
                            }

                            // Type-morphing Progress Inputs (zero keyboard for numbers!)
                            when (mediaType) {
                                "movie" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Times watched", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        StepperPill(
                                            value = watchCount,
                                            onDec = { watchCount = (watchCount - 1).coerceAtLeast(0) },
                                            onInc = { watchCount++; status = "completed" }
                                        )
                                    }
                                }
                                "manga" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Chapter", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        StepperPill(
                                            value = chapter,
                                            onDec = { chapter = (chapter - 1).coerceAtLeast(0) },
                                            onInc = { chapter++ }
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Volume", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        StepperPill(
                                            value = volume,
                                            onDec = { volume = (volume - 1).coerceAtLeast(0) },
                                            onInc = { volume++ }
                                        )
                                    }
                                }
                                "series" -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly
                                    ) {
                                        HapticPickerWheel(
                                            label = "Season",
                                            value = season,
                                            minValue = 1,
                                            maxValue = 99,
                                            onValueChange = { season = it }
                                        )
                                        HapticPickerWheel(
                                            label = "Episode",
                                            value = episode,
                                            minValue = 0,
                                            maxValue = (totalEpisodes ?: 9999).let { if (isOngoing) it + 1 else it },
                                            isOngoingUnlockActive = isOngoing && totalEpisodes != null && episode > totalEpisodes!!,
                                            onValueChange = { episode = it }
                                        )
                                    }
                                }
                                else -> {
                                    // Anime: Episode Wheel or TBA pill when known total is 0
                                    if (!isOngoing && totalEpisodes == 0) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = OnyxRaised,
                                            border = BorderStroke(1.dp, GlassBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                "TBA — Episode count not announced yet",
                                                color = TextSecondary,
                                                fontSize = 13.sp,
                                                modifier = Modifier.padding(16.dp)
                                            )
                                        }
                                    } else {
                                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            HapticPickerWheel(
                                                label = "Episode",
                                                value = episode,
                                                minValue = 0,
                                                maxValue = (totalEpisodes ?: 9999).let { if (isOngoing) it + 1 else it },
                                                isOngoingUnlockActive = isOngoing && totalEpisodes != null && episode > totalEpisodes!!,
                                                onValueChange = { episode = it }
                                            )
                                        }
                                    }
                                }
                            }

                            // Episode / Movie length override stepper (Blueprint 10.5 Step 4)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Length override (min)", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = if (runtimeOverride != null) "Custom user value" else "Auto-resolved from content type",
                                        color = TextTertiary,
                                        fontSize = 11.sp
                                    )
                                }
                                val shownLen = runtimeOverride ?: providerRuntime ?: when (mediaType) {
                                    "manga" -> 10
                                    "movie" -> 105
                                    "series" -> 45
                                    else -> 24
                                }
                                StepperPill(
                                    value = shownLen,
                                    onDec = { runtimeOverride = (shownLen - 1).coerceAtLeast(1) },
                                    onInc = { runtimeOverride = (shownLen + 1).coerceAtMost(360) }
                                )
                            }

                            if (!isOngoing && mediaType != "movie") {
                                OutlinedTextField(
                                    value = totalInputText,
                                    onValueChange = { txt ->
                                        val digits = txt.filter { it.isDigit() }.take(4)
                                        totalInputText = digits
                                        val parsed = digits.toIntOrNull()
                                        if (mediaType == "manga") totalChapters = parsed else totalEpisodes = parsed
                                    },
                                    label = { Text(if (mediaType == "manga") "Total chapters (optional)" else "Total episodes (optional)") },
                                    singleLine = true,
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            OutlinedTextField(
                                value = tagsRaw,
                                onValueChange = { tagsRaw = it },
                                label = { Text("Tags (comma separated, e.g. Marvel, Sci-Fi)") },
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (existingItem == null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { saveAndAddAnother = !saveAndAddAnother }
                                ) {
                                    Checkbox(
                                        checked = saveAndAddAnother,
                                        onCheckedChange = { saveAndAddAnother = it },
                                        colors = CheckboxDefaults.colors(checkedColor = FrostCyan, checkmarkColor = VoidBlack)
                                    )
                                    Text(stringResource(R.string.action_save_and_add_another), color = TextSecondary, fontSize = 13.sp)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }

                // Bottom Save CTA
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Button(
                        onClick = {
                            if (title.isBlank() || savedLock) return@Button
                            savedLock = true
                            onSave(
                                existingItem?.id,
                                source,
                                providerId,
                                mediaType,
                                title,
                                status,
                                isOngoing,
                                season,
                                episode,
                                totalEpisodes,
                                chapter,
                                volume,
                                totalChapters,
                                watchCount,
                                runtimeOverride,
                                providerRuntime,
                                posterUrl,
                                backdropUrl,
                                accentHex,
                                publicRating,
                                synopsis,
                                studio,
                                releaseDate,
                                tagsRaw,
                                saveAndAddAnother
                            )
                            if (saveAndAddAnother) {
                                title = ""
                                providerId = ""
                                source = "custom"
                                episode = 0
                                chapter = 0
                                posterUrl = null
                                totalInputText = ""
                                tagsRaw = ""
                                savedLock = false
                            }
                        },
                        enabled = title.isNotBlank(),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (savedLock) CompletedMint else FrostCyan,
                            contentColor = VoidBlack,
                            disabledContainerColor = GlassFillBright,
                            disabledContentColor = TextTertiary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("plus_save_button")
                    ) {
                        if (savedLock) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_saved), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        } else {
                            Text(
                                text = if (existingItem != null) "Save Changes" else stringResource(R.string.action_add_to_vault),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepperPill(
    value: Int,
    onDec: () -> Unit,
    onInc: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(OnyxRaised)
            .border(1.dp, GlassBorder, RoundedCornerShape(999.dp))
    ) {
        IconButton(onClick = onDec) {
            Icon(Icons.Rounded.Remove, contentDescription = "Decrease", tint = TextPrimary, modifier = Modifier.size(18.dp))
        }
        Text(
            text = value.toString(),
            color = PureWhite,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        IconButton(onClick = onInc) {
            Icon(Icons.Rounded.Add, contentDescription = "Increase", tint = FrostCyan, modifier = Modifier.size(18.dp))
        }
    }
}
