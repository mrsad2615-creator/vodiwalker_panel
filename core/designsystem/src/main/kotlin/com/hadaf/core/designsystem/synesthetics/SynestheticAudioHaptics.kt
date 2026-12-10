package com.hadaf.core.designsystem.synesthetics

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

enum class SynestheticCue {
    VISION_CRYSTALLINE_LOCK,
    TYPE_MECHANICAL_SWITCH,
    READ_WARM_PAGE_HARMONIC,
    BRAIN_RESONANT_PULSE,

    /** A struck bell with one echo: MEMORY's cue, because recall is a return to a place. */
    MEMORY_ECHO_BELL,
    MASTERY_CHIME,
    COGNITIVE_ERROR_DAMPED,

    /** A stage of the 36-stage path has opened: a short rising two-note glide. */
    STAGE_OPENED,

    /** A gate has sealed the end of a phase: a low bronze body with a metallic edge. */
    GATE_SEALED,

    /** The run cleared its bar: a three-step rise, the loudest thing the path ever says. */
    STAGE_CLEARED,

    /** The run did not clear its bar: a damped fall, deliberately quiet — a hold, not a penalty. */
    STAGE_HELD
}

/**
 * Pure deterministic 44.1 kHz 16-bit PCM synthesizer generating zero-asset, sub-millisecond
 * laboratory sonic waveforms. Directly testable on JVM.
 */
object ProceduralWaveformSynthesizer {
    const val SAMPLE_RATE_HZ = 44_100

    fun synthesizePcm16Mono(cue: SynestheticCue, masterGain: Float = 0.8f): ShortArray {
        val gain = masterGain.coerceIn(0f, 1f)
        val durationMs = when (cue) {
            SynestheticCue.VISION_CRYSTALLINE_LOCK -> 22
            SynestheticCue.TYPE_MECHANICAL_SWITCH -> 14
            SynestheticCue.READ_WARM_PAGE_HARMONIC -> 52
            SynestheticCue.BRAIN_RESONANT_PULSE -> 38
            SynestheticCue.MEMORY_ECHO_BELL -> 78
            SynestheticCue.MASTERY_CHIME -> 115
            SynestheticCue.COGNITIVE_ERROR_DAMPED -> 65
            SynestheticCue.STAGE_OPENED -> 80
            SynestheticCue.GATE_SEALED -> 150
            SynestheticCue.STAGE_CLEARED -> 190
            SynestheticCue.STAGE_HELD -> 95
        }
        val totalSamples = (SAMPLE_RATE_HZ * durationMs) / 1000
        val pcm = ShortArray(totalSamples)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE_HZ.toDouble()
            val progress = i.toDouble() / totalSamples.toDouble()

            val rawSample = when (cue) {
                // Struck bell with one echo for MEMORY — a return, not a strike.
                SynestheticCue.MEMORY_ECHO_BELL -> {
                    val body = exp(-progress * 5.2)
                    val echo = if (progress > 0.38) exp(-(progress - 0.38) * 9.0) * 0.42 else 0.0
                    (body + echo) * (0.62 * sin(2.0 * PI * 528.0 * t) + 0.38 * sin(2.0 * PI * 792.0 * t))
                }
                // Crystalline high-clarity click for VISION
                SynestheticCue.VISION_CRYSTALLINE_LOCK -> {
                    val env = exp(-progress * 8.5)
                    env * (0.65 * sin(2.0 * PI * 1480.0 * t) + 0.35 * sin(2.0 * PI * 2960.0 * t))
                }
                // Crisp anodized mechanical switch actuation for TYPE
                SynestheticCue.TYPE_MECHANICAL_SWITCH -> {
                    val env = exp(-progress * 11.0)
                    env * (0.55 * sin(2.0 * PI * 640.0 * t) + 0.45 * sin(2.0 * PI * 1920.0 * t))
                }
                // Warm paper/editorial harmonic fifth for READ
                SynestheticCue.READ_WARM_PAGE_HARMONIC -> {
                    val raisedCos = 0.5 * (1.0 - cos(2.0 * PI * progress))
                    raisedCos * (0.70 * sin(2.0 * PI * 432.0 * t) + 0.30 * sin(2.0 * PI * 648.0 * t))
                }
                // Deep resonant triad pulse for BRAIN
                SynestheticCue.BRAIN_RESONANT_PULSE -> {
                    val env = exp(-progress * 5.2)
                    env * (0.55 * sin(2.0 * PI * 220.0 * t) + 0.30 * sin(2.0 * PI * 330.0 * t) + 0.15 * sin(2.0 * PI * 440.0 * t))
                }
                // Champagne Gold mastery cadence
                SynestheticCue.MASTERY_CHIME -> {
                    val env = exp(-progress * 3.8)
                    val freq = if (progress < 0.45) 528.0 else 792.0
                    env * (0.75 * sin(2.0 * PI * freq * t) + 0.25 * sin(4.0 * PI * freq * t))
                }
                // Controlled low-frequency damped error feedback
                SynestheticCue.COGNITIVE_ERROR_DAMPED -> {
                    val env = exp(-progress * 5.8)
                    env * (0.65 * sin(2.0 * PI * 185.0 * t) + 0.35 * sin(2.0 * PI * 262.0 * t))
                }
                // A door opening: a soft attack, then a glide from G4 to D5
                SynestheticCue.STAGE_OPENED -> {
                    val attack = (progress / 0.14).coerceAtMost(1.0)
                    val env = attack * exp(-progress * 2.6)
                    val freq = 392.0 + 195.0 * progress
                    env * (0.70 * sin(2.0 * PI * freq * t) + 0.30 * sin(4.0 * PI * freq * t))
                }
                // A seal: bronze body (D3 + A3) with a short metallic partial
                SynestheticCue.GATE_SEALED -> {
                    val env = exp(-progress * 5.4)
                    val body = 0.46 * sin(2.0 * PI * 146.83 * t) +
                        0.28 * sin(2.0 * PI * 220.0 * t) +
                        0.14 * sin(2.0 * PI * 293.66 * t)
                    val edge = 0.12 * exp(-progress * 14.0) * sin(2.0 * PI * 1174.66 * t)
                    env * (body + edge)
                }
                // Cleared: three rising steps (C5, E5, G5) with one shimmer partial
                SynestheticCue.STAGE_CLEARED -> {
                    val env = exp(-progress * 2.2)
                    val freq = when {
                        progress < 0.34 -> 523.25
                        progress < 0.67 -> 659.25
                        else -> 783.99
                    }
                    env * (0.74 * sin(2.0 * PI * freq * t) + 0.26 * sin(4.0 * PI * freq * t))
                }
                // Held: a damped fall of a minor third (E4 to C4), no bright partials
                SynestheticCue.STAGE_HELD -> {
                    val attack = (progress / 0.10).coerceAtMost(1.0)
                    val env = attack * exp(-progress * 4.2)
                    val freq = 329.63 - 67.0 * progress
                    env * (0.80 * sin(2.0 * PI * freq * t) + 0.20 * sin(2.0 * PI * (freq / 2.0) * t))
                }
            }

            val scaled = (rawSample * gain * Short.MAX_VALUE * 0.72).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcm[i] = scaled.toShort()
        }
        return pcm
    }

    fun cueForLaboratory(lab: LaboratoryId): SynestheticCue = when (lab) {
        LaboratoryId.VISION -> SynestheticCue.VISION_CRYSTALLINE_LOCK
        LaboratoryId.TYPE -> SynestheticCue.TYPE_MECHANICAL_SWITCH
        LaboratoryId.READ -> SynestheticCue.READ_WARM_PAGE_HARMONIC
        LaboratoryId.BRAIN -> SynestheticCue.BRAIN_RESONANT_PULSE
        LaboratoryId.MEMORY -> SynestheticCue.MEMORY_ECHO_BELL
    }
}

/**
 * Hardware Low-Latency Synesthetic Audio & Precision Haptic Feedback Controller.
 * Provides independent Tactile SFX and Ambient Drone volume mixers plus millisecond-aligned haptics.
 */
class SynestheticFeedbackController(context: Context) {

    private val appContext = context.applicationContext

    @Volatile
    var tactileSfxVolume: Float = 0.75f

    @Volatile
    var ambientDroneVolume: Float = 0.35f

    @Volatile
    var hapticsEnabled: Boolean = true

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun triggerLabAction(lab: LaboratoryId) {
        playTactileCue(ProceduralWaveformSynthesizer.cueForLaboratory(lab))
        vibrateTick()
    }

    fun triggerKeystroke() {
        playTactileCue(SynestheticCue.TYPE_MECHANICAL_SWITCH)
        vibrateTick()
    }

    fun triggerTargetLocked() {
        playTactileCue(SynestheticCue.VISION_CRYSTALLINE_LOCK)
        vibrateClick()
    }

    fun triggerMastery() {
        playTactileCue(SynestheticCue.MASTERY_CHIME)
        vibrateClick()
    }

    fun triggerCognitiveError() {
        playTactileCue(SynestheticCue.COGNITIVE_ERROR_DAMPED)
        vibrateHeavyError()
    }

    /** The next stage of the path is open — the smallest possible acknowledgement. */
    fun triggerStageOpened() {
        playTactileCue(SynestheticCue.STAGE_OPENED)
        vibrateTick()
    }

    /** The open stage is a gate: one heavier, sealed acknowledgement before the run starts. */
    fun triggerGateSealed() {
        playTactileCue(SynestheticCue.GATE_SEALED)
        vibratePattern(longArrayOf(0L, 22L, 54L, 30L), intArrayOf(0, 170, 0, 120))
    }

    /** The run cleared the stage's bar: the same chime language as mastery, one step lower. */
    fun triggerStageCleared() {
        playTactileCue(SynestheticCue.STAGE_CLEARED)
        vibratePattern(longArrayOf(0L, 18L, 46L, 26L, 40L, 34L), intArrayOf(0, 120, 0, 170, 0, 210))
    }

    /** The run stayed on the same stage: a quiet hold, never a buzz of failure. */
    fun triggerStageHeld() {
        playTactileCue(SynestheticCue.STAGE_HELD)
        vibrateTick()
    }

    fun playTactileCue(cue: SynestheticCue) {
        val vol = tactileSfxVolume
        if (vol <= 0.02f) return
        runCatching {
            val samples = ProceduralWaveformSynthesizer.synthesizePcm16Mono(cue, masterGain = vol)
            val byteSize = samples.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(ProceduralWaveformSynthesizer.SAMPLE_RATE_HZ)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(byteSize)
                .build()

            track.write(samples, 0, samples.size)
            track.setNotificationMarkerPosition(samples.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(audioTrack: AudioTrack?) {
                    runCatching {
                        audioTrack?.stop()
                        audioTrack?.release()
                    }
                }

                override fun onPeriodicNotification(audioTrack: AudioTrack?) = Unit
            })
            track.play()
        }
    }

    private fun vibrateTick() {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        } else {
            vib.vibrate(VibrationEffect.createOneShot(10L, 80))
        }
    }

    private fun vibrateClick() {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        } else {
            vib.vibrate(VibrationEffect.createOneShot(18L, 140))
        }
    }

    /**
     * A short amplitude-shaped waveform. Falls back to a single click when the device cannot
     * shape amplitude, so the pattern never becomes an unmodulated buzz.
     */
    private fun vibratePattern(timings: LongArray, amplitudes: IntArray) {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (vib.hasAmplitudeControl()) {
            runCatching { vib.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1)) }
        } else {
            vibrateTick()
        }
    }

    private fun vibrateHeavyError() {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        } else {
            vib.vibrate(VibrationEffect.createOneShot(35L, 220))
        }
    }
}
