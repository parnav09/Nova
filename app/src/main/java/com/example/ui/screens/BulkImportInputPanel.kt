package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.domain.BulkScanPhase
import com.example.domain.BulkScanUiState
import com.example.domain.BulkTitleParser
import com.example.domain.FuzzySearchEngine
import com.example.ui.components.NovaVoiceAudioCue
import com.example.ui.components.RecognizerBeepAttenuator
import com.example.ui.components.SmartDraftStatusChip
import com.example.ui.design.rememberNovaHaptics
import com.example.ui.design.rememberNovaReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    val voiceCueEnabled = tier.hapticsEnabled && !reducedMotion

    val recognizerHolder = remember { arrayOfNulls<SpeechRecognizer>(1) }
    val mergedBiasingCorpus = remember(biasingTitles) {
        (biasingTitles + FuzzySearchEngine.allKnownDictionaryTitles())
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
                val bestSpoken = FuzzySearchEngine.pickBestTranscript(matches, mergedBiasingCorpus)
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
        focusedBorderColor = ChampagneGold,
        unfocusedBorderColor = GlassBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = ChampagneGold,
        focusedContainerColor = OnyxRaised,
        unfocusedContainerColor = OnyxRaised
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Resume Draft Banner
        if (availableDraft != null && availableDraft.hasMeaningfulContent && !scanState.isActiveOrPaused) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ChampagneGoldSoft,
                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.42f)),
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
                        tint = ChampagneGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Unfinished draft found",
                            color = ChampagneGold,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        val countLabel = if (availableDraft.items.isNotEmpty()) {
                            "${availableDraft.items.size} scanned · Vault status will refresh"
                        } else {
                            "${availableDraft.voiceChips.size} chips & saved text"
                        }
                        Text(
                            text = countLabel,
                            color = TextSecondary,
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
                        color = ChampagneGold,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bulk_resume_draft_button")
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text("Resume", color = VoidBlack, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                            tint = TextSecondary,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Paste titles (one per line)",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (scanState.rawPastedText.isNotBlank() || scanState.voiceChips.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            haptics.warning(view, tier.hapticsEnabled, tier.activeTier)
                            stopListeningSafely()
                            onClearAll()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Clear", color = TextTertiary, fontSize = 12.sp)
                    }
                }
            }

            OutlinedTextField(
                value = scanState.rawPastedText,
                onValueChange = onInputTextChange,
                placeholder = {
                    Text(
                        text = "Title One ep 12\nTitle Two, Subtitle\nTitle Three s1-s2 done",
                        color = TextTertiary,
                        fontSize = 13.sp
                    )
                },
                minLines = 4,
                maxLines = 8,
                colors = fieldColors,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bulk_paste_input")
            )

            // Parsed hint / dedupe / soft-cap summary strip
            if (parsedPreview.totalRawEntries > 0) {
                val metaParts = buildList {
                    add("${parsedPreview.entries.size} ready")
                    if (parsedPreview.dedupedCount > 0) add("${parsedPreview.dedupedCount} merged")
                    if (parsedPreview.cappedOutCount > 0) add("${parsedPreview.cappedOutCount} over ${parsedPreview.softCap} cap")
                }.joinToString(" · ")
                Text(
                    text = metaParts,
                    color = if (parsedPreview.cappedOutCount > 0) WatchlistGold else TextTertiary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        // Voice Chips bar + runtime permission button
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Onyx,
            border = BorderStroke(1.dp, if (isListening) ChampagneGold.copy(alpha = 0.55f) else GlassBorder),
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
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isListening) {
                                partialTranscript.ifBlank { "Listening… pause between titles" }
                            } else {
                                voiceStatusNotice ?: if (speechAvailable) {
                                    "Dictate titles into editable chips (auto-pauses when quiet)"
                                } else {
                                    "Use your keyboard microphone icon for dictation"
                                }
                            },
                            color = if (isListening) ChampagneGold else TextTertiary,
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
                                            .background(ChampagneGold.copy(alpha = 0.78f))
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
                        color = if (isListening) DroppedSoftRed.copy(alpha = 0.16f) else ChampagneGoldSoft,
                        border = BorderStroke(
                            1.dp,
                            if (isListening) DroppedSoftRed.copy(alpha = 0.55f) else ChampagneGold.copy(alpha = 0.55f)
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
                                tint = if (isListening) DroppedSoftRed else ChampagneGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isListening) "Pause" else "Speak",
                                color = if (isListening) DroppedSoftRed else ChampagneGold,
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
                                color = OnyxRaised,
                                border = BorderStroke(1.dp, GlassBorder),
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
                                        color = TextPrimary,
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

        // Start Scan Primary Button
        Button(
            onClick = {
                stopListeningSafely()
                haptics.success(view, tier.hapticsEnabled, tier.activeTier)
                onStartScan()
            },
            enabled = parsedPreview.entries.isNotEmpty() && scanState.phase != BulkScanPhase.SCANNING,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = ChampagneGold,
                contentColor = VoidBlack,
                disabledContainerColor = GlassFillBright,
                disabledContentColor = TextTertiary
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

        // Calm Phase 2 note
        Text(
            text = "Scans run safely in the background with 1 primary lookup per title. Review list, poster grid, Switch picker, and batch commit land in Phase 3.",
            color = TextTertiary,
            fontSize = 11.sp,
            lineHeight = 15.5.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }

    // Voice Chip Edit / Split / Delete modal
    val activeChipIdx = editingChipIndex
    if (activeChipIdx != null && activeChipIdx in scanState.voiceChips.indices) {
        val original = scanState.voiceChips[activeChipIdx]
        var draftText by remember(activeChipIdx, original) { mutableStateOf(original) }
        val canSplit = remember(draftText) { BulkTitleParser.splitVoicePhrase(draftText).size >= 2 }

        AlertDialog(
            onDismissRequest = { editingChipIndex = null },
            containerColor = OnyxRaised,
            title = {
                Text(
                    text = "Edit Voice Chip",
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = PureWhite,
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
                                color = ChampagneGoldSoft,
                                border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.5f)),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Rounded.CallSplit, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(15.dp))
                                    Text("Split Phrase", color = ChampagneGold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Surface(
                            onClick = {
                                onRemoveVoiceChip(activeChipIdx)
                                editingChipIndex = null
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = DroppedSoftRed.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, DroppedSoftRed.copy(alpha = 0.45f)),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = DroppedSoftRed, modifier = Modifier.size(15.dp))
                                Text("Delete", color = DroppedSoftRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                    Text("Save", color = ChampagneGold, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingChipIndex = null }) {
                    Text("Cancel", color = TextSecondary)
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
        BulkScanPhase.RATE_LIMITED -> OnHoldAmber
        BulkScanPhase.DONE -> CompletedMint
        BulkScanPhase.PAUSED -> WatchlistGold
        else -> ChampagneGold
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = OnyxRaised,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.36f)),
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
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(
                        text = headline,
                        color = PureWhite,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (scanState.etaLabel.isNotBlank()) {
                    SmartDraftStatusChip(label = scanState.etaLabel, tone = accent)
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = accent,
                trackColor = Color(0x22FFFFFF),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            // Compact live bucket summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SmartDraftStatusChip(label = "Matched ${scanState.autoMatchedCount}", tone = CompletedMint)
                SmartDraftStatusChip(label = "Check ${scanState.needsCheckCount}", tone = WatchlistGold)
                SmartDraftStatusChip(label = "In Vault ${scanState.alreadyAddedCount}", tone = ChampagneGold)
                if (scanState.notFoundCount + scanState.failedCount > 0) {
                    SmartDraftStatusChip(
                        label = "Miss ${scanState.notFoundCount + scanState.failedCount}",
                        tone = DroppedSoftRed
                    )
                }
            }

            if (!scanState.statusMessage.isNullOrBlank()) {
                Text(
                    text = scanState.statusMessage,
                    color = TextSecondary,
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
                            color = ChampagneGoldSoft,
                            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("bulk_scan_resume_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume", color = ChampagneGold, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        Surface(
                            onClick = onPause,
                            shape = RoundedCornerShape(999.dp),
                            color = Onyx,
                            border = BorderStroke(1.dp, GlassBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("bulk_scan_pause_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Pause, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Pause", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Surface(
                        onClick = onStop,
                        shape = RoundedCornerShape(999.dp),
                        color = DroppedSoftRed.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, DroppedSoftRed.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bulk_scan_stop_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, tint = DroppedSoftRed, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop", color = DroppedSoftRed, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
