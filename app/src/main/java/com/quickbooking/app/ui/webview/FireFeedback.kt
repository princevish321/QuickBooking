package com.quickbooking.app.ui.webview

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Audible/tactile "fire" signal for the booking-window moment: a distinct
 * double-pulse haptic plus a two-note ToneGenerator chime.
 *
 * Main-thread only (re-posts onto the main looper when called from
 * elsewhere), respects the ringer mode and notification-stream volume (no
 * tone while silent/vibrate or volume is 0; the tone loudness tracks the
 * stream volume), and never throws.
 */
object FireFeedback {

    fun fire(context: Context) {
        try {
            val appContext = context.applicationContext
            if (Looper.myLooper() == Looper.getMainLooper()) {
                fireOnMain(appContext)
            } else {
                Handler(Looper.getMainLooper()).post { fireOnMain(appContext) }
            }
        } catch (_: Throwable) {
            // Feedback must never crash the booking flow.
        }
    }

    private fun fireOnMain(context: Context) {
        runCatching { haptic(context) }
        runCatching { chime(context) }
    }

    private fun haptic(context: Context) {
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return
        // Distinct double pulse: short buzz, gap, longer buzz.
        val pattern = longArrayOf(0L, 70L, 90L, 140L)
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun chime(context: Context) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)
        val volume = audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
        if (maxVolume <= 0 || volume <= 0) return
        val volumePercent = (volume * 100 / maxVolume).coerceIn(1, 100)

        val tone = try {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, volumePercent)
        } catch (_: Throwable) {
            return
        }
        try {
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 160)
            // Second, longer note; ownership of [tone] moves to this runnable.
            Handler(Looper.getMainLooper()).postDelayed(
                {
                    runCatching { tone.startTone(ToneGenerator.TONE_PROP_ACK, 240) }
                    runCatching { tone.release() }
                },
                210L
            )
        } catch (_: Throwable) {
            runCatching { tone.release() }
        }
    }
}
