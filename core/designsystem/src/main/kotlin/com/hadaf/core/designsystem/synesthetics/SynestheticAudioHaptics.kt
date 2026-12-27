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
    MASTERY_CHIME,
    COGNITIVE_ERROR_DAMPED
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
            SynestheticCue.MASTERY_CHIME -> 115
            SynestheticCue.COGNITIVE_ERROR_DAMPED -> 65
        }
        val totalSamples = (SAMPLE_RATE_HZ * durationMs) / 1000
        val pcm = ShortArray(totalSamples)

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / SAMPLE_RATE_HZ.toDouble()
            val progress = i.toDouble() / totalSamples.toDouble()

            val rawSample = when (cue) {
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
