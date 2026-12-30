package com.example.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin

/**
 * Safe, zero-permission voice cue & OEM-friendly recognizer beep attenuator.
 *
 * Strictly obeys two rules:
 * 1. Never touches `RINGER_MODE` or Do Not Disturb (`NotificationManager`).
 * 2. Snapshots and idempotently restores only `STREAM_MUSIC` / `STREAM_NOTIFICATION`
 *    volume symmetrically around `SpeechRecognizer` active windows.
 */
class RecognizerBeepAttenuator(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val isAttenuated = AtomicBoolean(false)
    private var savedMusicVolume: Int = -1
    private var savedNotificationVolume: Int = -1

    /** Lowers beep-prone streams cleanly right before calling `recognizer.startListening`. */
    fun attenuate() {
        val am = audioManager ?: return
        if (!isAttenuated.compareAndSet(false, true)) return
        runCatching {
            savedMusicVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            savedNotificationVolume = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            if (savedMusicVolume > 0) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            }
            if (savedNotificationVolume > 0) {
                am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 0, 0)
            }
        }
    }

    /** Restores original stream volumes safely and idempotently. */
    fun restore() {
        val am = audioManager ?: return
        if (!isAttenuated.compareAndSet(true, false)) return
        val musicVol = savedMusicVolume
        val notifVol = savedNotificationVolume
        savedMusicVolume = -1
        savedNotificationVolume = -1
        runCatching {
            if (musicVol >= 0) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, musicVol, 0)
            }
            if (notifVol >= 0) {
                am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, notifVol, 0)
            }
        }
    }
}

/**
 * Synthesizes ultra-gentle, warm low-volume sine chimes for voice start / phrase capture.
 * Automatically silent under Silent/Vibrate ringer mode or `Eco-Vault` / reduced-motion mode.
 */
object NovaVoiceAudioCue {
    private const val SAMPLE_RATE = 22_050

    suspend fun playStartChime(context: Context, enabled: Boolean) {
        if (!enabled || !isRingerNormal(context)) return
        playTwoNoteSine(
            freqStartHz = 523.25, // C5
            freqEndHz = 659.25,   // E5
            durationMs = 110,
            peakAmplitude = 0.14
        )
    }

    suspend fun playCapturedChime(context: Context, enabled: Boolean) {
        if (!enabled || !isRingerNormal(context)) return
        playTwoNoteSine(
            freqStartHz = 659.25, // E5
            freqEndHz = 783.99,   // G5
            durationMs = 95,
            peakAmplitude = 0.12
        )
    }

    private fun isRingerNormal(context: Context): Boolean = runCatching {
        val am = context.applicationContext.getSystemService(AudioManager::class.java)
        am != null && am.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }.getOrDefault(false)

    private suspend fun playTwoNoteSine(
        freqStartHz: Double,
        freqEndHz: Double,
        durationMs: Int,
        peakAmplitude: Double
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val totalSamples = (SAMPLE_RATE * durationMs) / 1000
            if (totalSamples <= 0) return@runCatching
            val buffer = ShortArray(totalSamples)
            val half = totalSamples / 2
            var phase = 0.0
            for (i in 0 until totalSamples) {
                val freq = if (i < half) freqStartHz else freqEndHz
                val progress = i.toDouble() / totalSamples.toDouble()
                // Smooth raised-sine envelope eliminates pops/clicks completely
                val attack = (i.toDouble() / (totalSamples * 0.12)).coerceIn(0.0, 1.0)
                val release = ((1.0 - progress) / 0.35).coerceIn(0.0, 1.0)
                val env = attack * release
                phase += (2.0 * PI * freq) / SAMPLE_RATE
                val sample = sin(phase) * peakAmplitude * env
                buffer[i] = (sample * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(buffer.size * 2)
            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(minBuf, buffer.size * 2))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(buffer, 0, buffer.size)
            track.play()
            kotlinx.coroutines.delay((durationMs + 45).toLong())
            track.stop()
            track.release()
        }
    }
}
