package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.local.BulkImportDraftStore
import com.example.domain.BulkCommitBanner
import com.example.domain.BulkFileImporter
import com.example.domain.BulkScanPhase
import com.example.domain.BulkScanUiState
import com.example.domain.BulkTitleParser
import com.example.domain.BulkFuzzyMatcher
import com.example.ui.components.NovaVoiceAudioCue
import com.example.ui.components.RecognizerBeepAttenuator
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.rememberNovaReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.ui.design.BulkObsidianTokens
import com.example.ui.theme.LocalNovaTier
import com.example.ui.theme.Onyx
import com.example.ui.theme.OnyxRaised
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.PureWhite
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.VoidBlack

private const val MAX_CONSECUTIVE_VOICE_ERRORS = 3

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkImportInputPanel(
    scanState: BulkScanUiState,
    availableDraft: BulkImportDraftStore.BulkDraftPayload?,
    onInputTextChange: (String) -> Unit,
    onAddVoiceChips: (List<String>) -> Unit,
    onUpdateVoiceChip: (Int, String) -> Unit,
    onSplitVoiceChip: (Int) -> Unit,
    onRemoveVoiceChip: (Int) -> Unit,
    onClearAll: () -> Unit,
    onStartScan: () -> Unit,
    onPauseScan: () -> Unit,
    onResumeScan: () -> Unit,
    onStopScan: () -> Unit,
    onResumeDraft: () -> Unit,
    onDiscardDraft: () -> Unit,
    commitBanner: BulkCommitBanner? = null,
    onUndoCommit: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    onParseFileUri: (suspend (Uri) -> BulkFileImporter.ImportResult)? = null,
    onApplyFileImport: ((BulkFileImporter.ImportResult.Success, Boolean) -> Unit)? = null,
    biasingTitles: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tier = LocalNovaTier.current
    val view = LocalView.current
    val haptics = rememberNovaHaptics()
    val reducedMotion = rememberNovaReducedMotion()
    val voiceScope = rememberCoroutineScope()

    val parsedPreview = remember(scanState.rawPastedText, scanState.voiceChips) {
        BulkTitleParser.parse(scanState.rawPastedText, scanState.voiceChips)
    }

    // SpeechRecognizer state with OEM-safe beep attenuation, soft sine chime & auto-pause guard
    val speechAvailable = remember(context) { SpeechRecognizer.isRecognitionAvailable(context) }
    val beepAttenuator = remember(context) { RecognizerBeepAttenuator(context) }
    var isListening by remember { mutableStateOf(false) }
    var partialTranscript by remember { mutableStateOf("") }
    var voiceStatusNotice by remember { mutableStateOf<String?>(null) }
    var voiceRmsLevel by remember { mutableFloatStateOf(0f) }
    var consecutiveErrors by remember { mutableIntStateOf(0) }
    var editingChipIndex by remember { mutableStateOf<Int?>(null) }
    var retryJob by remember { mutableStateOf<Job?>(null) }
    var isImportingFile by remember { mutableStateOf(false) }
    var fileImportNotice by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // message to isError
    var pendingFileImport by remember { mutableStateOf<BulkFileImporter.ImportResult.Success?>(null) }
    val voiceCueEnabled = tier.hapticsEnabled && !reducedMotion

    val recognizerHolder = remember { arrayOfNulls<SpeechRecognizer>(1) }
    val mergedBiasingCorpus = remember(biasingTitles) {
        (biasingTitles + BulkFuzzyMatcher.allKnownDictionaryTitles())
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinctBy { it.lowercase() }
            .take(100)
    }

    fun stopListeningSafely(notice: String? = null, flushPartial: Boolean = true) {
        retryJob?.cancel()
        retryJob = null
        val pendingPartial = partialTranscript.trim()
        isListening = false
        partialTranscript = ""
        voiceRmsLevel = 0f
        runCatching { recognizerHolder[0]?.stopListening() }
        runCatching { recognizerHolder[0]?.cancel() }
        // Always restore stream volumes BEFORE playing any capture chime!
        beepAttenuator.restore()
        if (flushPartial && pendingPartial.isNotEmpty()) {
            onAddVoiceChips(listOf(pendingPartial))
            haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
            voiceScope.launch { NovaVoiceAudioCue.playCapturedChime(context, voiceCueEnabled) }
            voiceStatusNotice = notice ?: "Captured \"$pendingPartial\" — tap chip to edit or split"
        } else if (notice != null) {
            voiceStatusNotice = notice
        }
    }

    fun scheduleRetryStart(recognizer: SpeechRecognizer, intent: Intent, delayMs: Long) {
        retryJob?.cancel()
        retryJob = voiceScope.launch {
            delay(delayMs)
            if (isListening) {
                beepAttenuator.attenuate()
                runCatching { recognizer.startListening(intent) }.onFailure {
                    stopListeningSafely("Could not listen right now — try keyboard dictation.", flushPartial = true)
                }
            }
        }
    }

    fun startListeningInternal() {
        if (!speechAvailable) {
            voiceStatusNotice = "Speech recognition unavailable here — use your keyboard microphone key instead."
            return
        }
        val recognizer = recognizerHolder[0] ?: runCatching {
            SpeechRecognizer.createSpeechRecognizer(context)
        }.getOrNull()?.also { sr ->
            recognizerHolder[0] = sr
        }
        if (recognizer == null) {
            voiceStatusNotice = "Could not start voice capture — use keyboard dictation instead."
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_800L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_HIDE_PARTIAL_TRAILING_PUNCTUATION, true)
                if (mergedBiasingCorpus.isNotEmpty()) {
                    putStringArrayListExtra(
                        RecognizerIntent.EXTRA_BIASING_STRINGS,
                        ArrayList(mergedBiasingCorpus)
                    )
                }
            }
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                voiceStatusNotice = "Listening — say a title, pause briefly to add chip"
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                voiceRmsLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                voiceRmsLevel = 0f
                beepAttenuator.restore()
            }

            override fun onError(error: Int) {
                voiceRmsLevel = 0f
                beepAttenuator.restore()
                val isLoopable = error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_AUDIO
                if (isLoopable) {
                    consecutiveErrors++
                    if (consecutiveErrors >= MAX_CONSECUTIVE_VOICE_ERRORS) {
                        stopListeningSafely(
                            "Voice paused after $MAX_CONSECUTIVE_VOICE_ERRORS quiet attempts — tap Voice Chips or use keyboard dictation.",
                            flushPartial = true
                        )
                        return
                    }
                    if (isListening) {
                        scheduleRetryStart(recognizer, intent, delayMs = 450L)
                    }
                } else {
                    stopListeningSafely(
                        "Voice paused — tap Voice Chips to try again or use keyboard dictation.",
                        flushPartial = true
                    )
                }
            }

            override fun onResults(results: Bundle?) {
                voiceRmsLevel = 0f
                // Restore stream volumes BEFORE playing capture confirmation chime
                beepAttenuator.restore()
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val bestSpoken = BulkFuzzyMatcher.pickBestTranscript(matches, mergedBiasingCorpus)
                    .ifBlank { partialTranscript.trim() }
                partialTranscript = ""
                if (bestSpoken.isNotEmpty()) {
                    consecutiveErrors = 0
                    onAddVoiceChips(listOf(bestSpoken))
                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                    voiceStatusNotice = "Added \"$bestSpoken\" — tap chip to edit or split"
                    voiceScope.launch {
                        NovaVoiceAudioCue.playCapturedChime(context, voiceCueEnabled)
                        if (isListening) {
                            delay(160L)
                            if (isListening) {
                                beepAttenuator.attenuate()
                                runCatching { recognizer.startListening(intent) }.onFailure {
                                    stopListeningSafely("Could not listen right now — try keyboard dictation.", flushPartial = false)
                                }
                            }
                        }
                    }
                } else if (isListening) {
                    scheduleRetryStart(recognizer, intent, delayMs = 300L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) partialTranscript = partial
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        consecutiveErrors = 0
        isListening = true
        haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
        // Strict ordering: play start chime FIRST while STREAM_MUSIC is normal, THEN attenuate beep stream!
        voiceScope.launch {
            NovaVoiceAudioCue.playStartChime(context, voiceCueEnabled)
            if (isListening) {
                beepAttenuator.attenuate()
                runCatching { recognizer.startListening(intent) }.onFailure {
                    stopListeningSafely("Could not listen right now — try keyboard dictation.", flushPartial = false)
                }
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startListeningInternal()
        } else {
            voiceStatusNotice = "Mic permission denied — tap the microphone icon on your keyboard to dictate titles."
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val parser = onParseFileUri
        val apply = onApplyFileImport
        if (uri == null || parser == null || apply == null) return@rememberLauncherForActivityResult
        isImportingFile = true
        fileImportNotice = null
        voiceScope.launch {
            val result = runCatching { parser(uri) }.getOrElse { err ->
                BulkFileImporter.ImportResult.Error(
                    err.message?.takeIf { it.isNotBlank() } ?: "Could not read that file."
                )
            }
            isImportingFile = false
            when (result) {
                is BulkFileImporter.ImportResult.Error -> {
                    haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                    fileImportNotice = result.message to true
                }
                is BulkFileImporter.ImportResult.Success -> {
                    val hasExistingDraft = scanState.rawPastedText.isNotBlank() || scanState.voiceChips.isNotEmpty()
                    if (!hasExistingDraft) {
                        haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                        apply(result, true)
                        fileImportNotice = result.summaryMessage to false
                    } else {
                        haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                        pendingFileImport = result
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            retryJob?.cancel()
            runCatching { recognizerHolder[0]?.cancel() }
            runCatching { recognizerHolder[0]?.destroy() }
            recognizerHolder[0] = null
            beepAttenuator.restore()
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = BulkObsidianTokens.BorderActive,
        unfocusedBorderColor = BulkObsidianTokens.BorderHairline,
        focusedTextColor = BulkObsidianTokens.TextPrimary,
        unfocusedTextColor = BulkObsidianTokens.TextPrimary,
        cursorColor = BulkObsidianTokens.AccentIvory,
        focusedContainerColor = BulkObsidianTokens.SurfaceElevated,
        unfocusedContainerColor = BulkObsidianTokens.SurfaceElevated
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Commit / Rollback Undo Banner (stays visible after committing all items)
        AnimatedVisibility(visible = commitBanner != null) {
            commitBanner?.let { banner ->
                val bannerTint = if (banner.isUndone) BulkObsidianTokens.StatusLinen else BulkObsidianTokens.StatusSage
                val bannerBg = if (banner.isUndone) BulkObsidianTokens.StatusLinenSoft else BulkObsidianTokens.StatusSageSoft
                val canUndo = !banner.isUndone && banner.createdIds.isNotEmpty()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = bannerBg,
                    border = BorderStroke(1.dp, bannerTint.copy(alpha = 0.42f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_input_commit_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = banner.message,
                            color = bannerTint,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (canUndo) {
                            Surface(
                                onClick = {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    onUndoCommit()
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = BulkObsidianTokens.SurfaceElevated,
                                border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("bulk_input_banner_undo_button")
                            ) {
                                Text(
                                    text = "Undo",
                                    color = BulkObsidianTokens.AccentIvory,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        IconButton(onClick = onDismissBanner) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = BulkObsidianTokens.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Resume Draft Banner
        if (availableDraft != null && availableDraft.hasMeaningfulContent && !scanState.isActiveOrPaused) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = BulkObsidianTokens.SurfaceElevated,
                border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bulk_resume_draft_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = BulkObsidianTokens.AccentIvory,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Unfinished draft",
                            color = BulkObsidianTokens.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        val countLabel = if (availableDraft.items.isNotEmpty()) {
                            "${availableDraft.items.size} saved · Vault refreshes on resume"
                        } else {
                            "${availableDraft.voiceChips.size} chips saved"
                        }
                        Text(
                            text = countLabel,
                            color = BulkObsidianTokens.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onResumeDraft()
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.AccentIvory,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bulk_resume_draft_button")
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            Text("Resume", color = BulkObsidianTokens.OnAccentInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(
                        onClick = {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            onDiscardDraft()
                        },
                        modifier = Modifier.testTag("bulk_discard_draft_button")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Discard bulk draft",
                            tint = BulkObsidianTokens.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Live Scan Progress Header (persists even if sheet closes & reopens!)
        AnimatedVisibility(
            visible = scanState.phase != BulkScanPhase.IDLE || scanState.items.isNotEmpty(),
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
        ) {
            BulkScanProgressCard(
                scanState = scanState,
                onPause = onPauseScan,
                onResume = onResumeScan,
                onStop = onStopScan
            )
        }

        // Multi-line Paste Box
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "One title per line",
                    color = BulkObsidianTokens.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onParseFileUri != null && onApplyFileImport != null) {
                        Surface(
                            onClick = {
                                if (!isImportingFile) {
                                    haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                                    stopListeningSafely()
                                    filePickerLauncher.launch(
                                        arrayOf(
                                            "text/*",
                                            "application/json",
                                            "application/xml",
                                            "text/xml",
                                            "text/csv",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                            },
                            enabled = !isImportingFile,
                            shape = RoundedCornerShape(999.dp),
                            color = BulkObsidianTokens.SurfaceElevated,
                            border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("bulk_import_file_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isImportingFile) {
                                    CircularProgressIndicator(
                                        strokeWidth = 1.8.dp,
                                        color = BulkObsidianTokens.AccentIvory,
                                        modifier = Modifier.size(14.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.UploadFile,
                                        contentDescription = "Import file",
                                        tint = BulkObsidianTokens.AccentIvory,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = if (isImportingFile) "Reading…" else "Import File",
                                    color = BulkObsidianTokens.AccentIvory,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    if (scanState.rawPastedText.isNotBlank() || scanState.voiceChips.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                                stopListeningSafely()
                                fileImportNotice = null
                                onClearAll()
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Clear", color = BulkObsidianTokens.StatusRosewood, fontSize = 12.sp)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = fileImportNotice != null) {
                fileImportNotice?.let { (noticeMsg, isError) ->
                    val tone = if (isError) BulkObsidianTokens.StatusRosewood else BulkObsidianTokens.StatusLinen
                    val bg = if (isError) BulkObsidianTokens.StatusRosewoodSoft else BulkObsidianTokens.StatusLinenSoft
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = bg,
                        border = BorderStroke(1.dp, tone.copy(alpha = 0.38f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bulk_file_import_notice")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = noticeMsg,
                                color = tone,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = { fileImportNotice = null }) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Dismiss file notice",
                                    tint = tone.copy(alpha = 0.85f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = scanState.rawPastedText,
                onValueChange = onInputTextChange,
                placeholder = {
                    Text(
                        text = "Spy x Family (Season 1, 2)\nJohn Wick\nBreaking Bad s1-s2 done",
                        color = BulkObsidianTokens.TextMuted,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                },
                minLines = 4,
                maxLines = 8,
                colors = fieldColors,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bulk_paste_input")
            )

            if (parsedPreview.totalRawEntries > 0) {
                val metaParts = buildList {
                    add("${parsedPreview.entries.size} ready")
                    if (parsedPreview.dedupedCount > 0) add("${parsedPreview.dedupedCount} merged")
                    if (parsedPreview.cappedOutCount > 0) add("${parsedPreview.cappedOutCount} over ${parsedPreview.softCap} cap")
                }.joinToString(" · ")
                Text(
                    text = metaParts,
                    color = if (parsedPreview.cappedOutCount > 0) BulkObsidianTokens.StatusLinen else BulkObsidianTokens.TextMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        // Voice Chips bar — quiet matte obsidian surface with single hairline
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = BulkObsidianTokens.SurfaceElevated,
            border = BorderStroke(
                1.dp,
                if (isListening) BulkObsidianTokens.BorderActive else BulkObsidianTokens.BorderHairline
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Voice Chips",
                            color = BulkObsidianTokens.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isListening) {
                                partialTranscript.ifBlank { "Listening…" }
                            } else {
                                voiceStatusNotice ?: if (speechAvailable) {
                                    "Dictate editable title chips"
                                } else {
                                    "Use keyboard mic to dictate"
                                }
                            },
                            color = if (isListening) BulkObsidianTokens.AccentIvory else BulkObsidianTokens.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        AnimatedVisibility(visible = isListening) {
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(0.55f, 0.9f, 1.0f, 0.72f, 0.45f).forEach { weight ->
                                    val barHeight = (4f + (12f * voiceRmsLevel.coerceAtLeast(0.14f) * weight)).dp
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(barHeight)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(BulkObsidianTokens.AccentIvoryMuted)
                                    )
                                }
                            }
                        }
                    }
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            if (isListening) {
                                stopListeningSafely("Voice paused")
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    startListeningInternal()
                                } else {
                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (isListening) BulkObsidianTokens.StatusRosewoodSoft else BulkObsidianTokens.AccentIvorySoft,
                        border = BorderStroke(
                            1.dp,
                            if (isListening) BulkObsidianTokens.StatusRosewood.copy(alpha = 0.45f) else BulkObsidianTokens.BorderActiveSoft
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bulk_voice_chips_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = if (isListening) "Stop voice input" else "Start voice input",
                                tint = if (isListening) BulkObsidianTokens.StatusRosewood else BulkObsidianTokens.AccentIvory,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isListening) "Pause" else "Speak",
                                color = if (isListening) BulkObsidianTokens.StatusRosewood else BulkObsidianTokens.AccentIvory,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (scanState.voiceChips.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        scanState.voiceChips.forEachIndexed { idx, chip ->
                            Surface(
                                onClick = {
                                    haptics.tick(view, tier.hapticsEnabled, tier.activeTier)
                                    editingChipIndex = idx
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = BulkObsidianTokens.SurfaceSubtle,
                                border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("bulk_voice_chip_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = chip,
                                        color = BulkObsidianTokens.TextPrimary,
                                        fontSize = 12.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Primary muted champagne-ivory Scan CTA
        Button(
            onClick = {
                stopListeningSafely()
                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                onStartScan()
            },
            enabled = parsedPreview.entries.isNotEmpty() && scanState.phase != BulkScanPhase.SCANNING,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = BulkObsidianTokens.AccentIvory,
                contentColor = BulkObsidianTokens.OnAccentInk,
                disabledContainerColor = BulkObsidianTokens.SurfaceSubtle,
                disabledContentColor = BulkObsidianTokens.TextMuted
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .testTag("bulk_start_scan_button")
        ) {
            Text(
                text = when {
                    parsedPreview.entries.isEmpty() -> "Enter or Dictate Titles"
                    parsedPreview.entries.size == 1 -> "Scan 1 Title"
                    else -> "Scan ${parsedPreview.entries.size} Titles"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }

    // Voice Chip Edit / Split / Delete modal
    val activeChipIdx = editingChipIndex
    if (activeChipIdx != null && activeChipIdx in scanState.voiceChips.indices) {
        val original = scanState.voiceChips[activeChipIdx]
        var draftText by remember(activeChipIdx, original) { mutableStateOf(original) }
        val canSplit = remember(draftText) { BulkTitleParser.splitVoicePhrase(draftText).size >= 2 }

        AlertDialog(
            onDismissRequest = { editingChipIndex = null },
            containerColor = BulkObsidianTokens.SurfaceElevated,
            title = {
                Text(
                    text = "Edit Voice Chip",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = BulkObsidianTokens.TextPrimary,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        singleLine = false,
                        maxLines = 3,
                        colors = fieldColors,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canSplit) {
                            Surface(
                                onClick = {
                                    onUpdateVoiceChip(activeChipIdx, draftText)
                                    onSplitVoiceChip(activeChipIdx)
                                    editingChipIndex = null
                                },
                                shape = RoundedCornerShape(999.dp),
                                color = BulkObsidianTokens.AccentIvorySoft,
                                border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Rounded.CallSplit, contentDescription = null, tint = BulkObsidianTokens.AccentIvory, modifier = Modifier.size(15.dp))
                                    Text("Split Phrase", color = BulkObsidianTokens.AccentIvory, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Surface(
                            onClick = {
                                onRemoveVoiceChip(activeChipIdx)
                                editingChipIndex = null
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = BulkObsidianTokens.StatusRosewoodSoft,
                            border = BorderStroke(1.dp, BulkObsidianTokens.StatusRosewood.copy(alpha = 0.4f)),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = BulkObsidianTokens.StatusRosewood, modifier = Modifier.size(15.dp))
                                Text("Delete", color = BulkObsidianTokens.StatusRosewood, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateVoiceChip(activeChipIdx, draftText)
                    editingChipIndex = null
                }) {
                    Text("Save", color = BulkObsidianTokens.AccentIvory, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingChipIndex = null }) {
                    Text("Cancel", color = BulkObsidianTokens.TextSecondary)
                }
            }
        )
    }

    // Quiet obsidian File Import merge prompt (shown only when draft already has text or chips)
    val stagedImport = pendingFileImport
    if (stagedImport != null && onApplyFileImport != null) {
        AlertDialog(
            onDismissRequest = { pendingFileImport = null },
            containerColor = BulkObsidianTokens.SurfaceElevated,
            title = {
                Text(
                    text = "Import ${stagedImport.format.label} list?",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = BulkObsidianTokens.TextPrimary,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = buildString {
                            append(stagedImport.summaryMessage)
                            append(". Your current draft already has titles — choose how to combine them.")
                        },
                        color = BulkObsidianTokens.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    Button(
                        onClick = {
                            haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                            onApplyFileImport(stagedImport, false)
                            fileImportNotice = stagedImport.summaryMessage to false
                            pendingFileImport = null
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BulkObsidianTokens.AccentIvory,
                            contentColor = BulkObsidianTokens.OnAccentInk
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("bulk_file_merge_append_button")
                    ) {
                        Text(
                            text = "Append & Dedupe",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        )
                    }
                    Surface(
                        onClick = {
                            haptics.selection(view, tier.hapticsEnabled, tier.activeTier)
                            onApplyFileImport(stagedImport, true)
                            fileImportNotice = stagedImport.summaryMessage to false
                            pendingFileImport = null
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.SurfaceSubtle,
                        border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("bulk_file_merge_replace_button")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
                            Text(
                                text = "Replace Draft",
                                color = BulkObsidianTokens.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { pendingFileImport = null },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("bulk_file_merge_cancel_button")
                ) {
                    Text("Cancel", color = BulkObsidianTokens.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun BulkScanProgressCard(
    scanState: BulkScanUiState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit
) {
    val progress = if (scanState.totalCount > 0) {
        (scanState.scannedCount.toFloat() / scanState.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val headline = when (scanState.phase) {
        BulkScanPhase.SCANNING -> "Scanning ${scanState.scannedCount} / ${scanState.totalCount}"
        BulkScanPhase.PAUSED -> "Paused · ${scanState.scannedCount} / ${scanState.totalCount}"
        BulkScanPhase.RATE_LIMITED -> "Cooldown · ${scanState.cooldownRemainingSec}s"
        BulkScanPhase.DONE -> "Scanned ${scanState.scannedCount} / ${scanState.totalCount}"
        BulkScanPhase.STOPPED -> "Stopped · ${scanState.scannedCount} resolved"
        BulkScanPhase.IDLE -> "Draft · ${scanState.items.size} items"
    }
    val accent = when (scanState.phase) {
        BulkScanPhase.RATE_LIMITED -> BulkObsidianTokens.StatusLinen
        BulkScanPhase.DONE -> BulkObsidianTokens.StatusSage
        BulkScanPhase.PAUSED -> BulkObsidianTokens.StatusSlate
        else -> BulkObsidianTokens.AccentIvory
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BulkObsidianTokens.SurfaceElevated,
        border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bulk_scan_progress_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(
                        text = headline,
                        color = BulkObsidianTokens.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (scanState.etaLabel.isNotBlank()) {
                    SmartDraftStatusChip(label = scanState.etaLabel, tone = BulkObsidianTokens.TextSecondary)
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = accent,
                trackColor = BulkObsidianTokens.SurfaceSubtle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmartDraftStatusChip(label = "Matched ${scanState.autoMatchedCount}", tone = BulkObsidianTokens.StatusSage)
                SmartDraftStatusChip(label = "Check ${scanState.needsCheckCount}", tone = BulkObsidianTokens.StatusLinen)
                SmartDraftStatusChip(label = "Vault ${scanState.alreadyAddedCount}", tone = BulkObsidianTokens.TextSecondary)
                if (scanState.notFoundCount + scanState.failedCount > 0) {
                    SmartDraftStatusChip(
                        label = "Miss ${scanState.notFoundCount + scanState.failedCount}",
                        tone = BulkObsidianTokens.StatusRosewood
                    )
                }
            }

            if (!scanState.statusMessage.isNullOrBlank()) {
                Text(
                    text = scanState.statusMessage,
                    color = BulkObsidianTokens.TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (scanState.isActiveOrPaused) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (scanState.phase == BulkScanPhase.PAUSED) {
                        Surface(
                            onClick = onResume,
                            shape = RoundedCornerShape(999.dp),
                            color = BulkObsidianTokens.AccentIvorySoft,
                            border = BorderStroke(1.dp, BulkObsidianTokens.BorderActiveSoft),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("bulk_scan_resume_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = BulkObsidianTokens.AccentIvory, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume", color = BulkObsidianTokens.AccentIvory, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        Surface(
                            onClick = onPause,
                            shape = RoundedCornerShape(999.dp),
                            color = BulkObsidianTokens.SurfaceSubtle,
                            border = BorderStroke(1.dp, BulkObsidianTokens.BorderHairline),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("bulk_scan_pause_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Pause, contentDescription = null, tint = BulkObsidianTokens.TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Pause", color = BulkObsidianTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Surface(
                        onClick = onStop,
                        shape = RoundedCornerShape(999.dp),
                        color = BulkObsidianTokens.StatusRosewoodSoft,
                        border = BorderStroke(1.dp, BulkObsidianTokens.StatusRosewood.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bulk_scan_stop_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, tint = BulkObsidianTokens.StatusRosewood, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop", color = BulkObsidianTokens.StatusRosewood, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
