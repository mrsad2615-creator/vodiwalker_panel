package com.sukoon.dhikr.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Haptic feedback with configurable intensity.
 */
class Haptics(context: Context) {
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        manager.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    fun count(level: HapticLevel) {
        if (level == HapticLevel.OFF || !vibrator.hasVibrator()) return
        val ms = when (level) {
            HapticLevel.LIGHT -> 9L
            HapticLevel.MEDIUM -> 16L
            HapticLevel.OFF -> 0L
        }
        if (ms <= 0) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(ms)
        }
    }

    fun celebrate(level: HapticLevel) {
        if (level == HapticLevel.OFF || !vibrator.hasVibrator()) return
        val pattern = longArrayOf(0, 18, 60, 26, 90, 40)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(pattern, -1)
        }
    }
}

/**
 * Synthesized tactile sound — generated at runtime with zero audio assets.
 * Soft: a warm filtered click. Wood: a short pitched knock like a bead tap.
 */
class SoundEngine {
    private var track: AudioTrack? = null
    private val cache = HashMap<String, ShortArray>()

    @Synchronized
    fun play(style: SoundStyle) {
        if (style == SoundStyle.OFF) return
        val samples = cache.getOrPut(style.name) { synthesize(style) }
        try {
            val t = track ?: AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
                .also { track = it }

            t.stop()
            t.reloadStaticData()
            t.write(samples, 0, samples.size)
            t.setVolume(if (style == SoundStyle.WOOD) 0.32f else 0.18f)
            t.play()
        } catch (_: Exception) {
            // Sound is decorative — never let it break counting.
        }
    }

    @Synchronized
    fun release() {
        try {
            track?.release()
        } catch (_: Exception) {
        }
        track = null
    }

    private fun synthesize(style: SoundStyle): ShortArray {
        val length = if (style == SoundStyle.WOOD) 3200 else 2200
        val out = ShortArray(length)
        for (i in 0 until length) {
            val t = i.toFloat() / SAMPLE_RATE
            val env = exp(-t * if (style == SoundStyle.WOOD) 34f else 22f)
            val freq = if (style == SoundStyle.WOOD) 392f else 233f
            val fundamental = sin(2 * PI * freq * t)
            val harmonic = 0.32 * sin(2 * PI * freq * 2.02 * t)
            val body = 0.18 * sin(2 * PI * freq * 0.5 * t)
            val click = 0.25 * exp(-t * 220.0) * sin(2 * PI * 1800 * t)
            val sample = (fundamental + harmonic + body + click) * env
            out[i] = (sample * 11000).toInt().coerceIn(-32768, 32767).toShort()
        }
        return out
    }

    companion object {
        const val SAMPLE_RATE = 22050
    }
}
