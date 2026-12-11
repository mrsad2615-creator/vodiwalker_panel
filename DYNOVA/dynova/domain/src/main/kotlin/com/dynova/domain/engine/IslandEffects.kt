package com.dynova.domain.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The visual effects the capsule can play, and the maths behind each one.
 *
 * The island already had a set of hard-coded animations — an ambient sweep, a waveform, a
 * specular highlight — each with its own period buried in a different file and none of
 * them composable. Adding a new effect meant finding every place that had a `sin(t)` in it
 * and hoping the phases lined up.
 *
 * This is the effect layer: one phase clock, a declared set of effects, and a sampler that
 * produces the values the renderer draws. Every effect is a pure function of
 * `(time, parameters)`, so it can be tested, previewed off-device, and combined.
 *
 * Everything below returns *normalised* values. The renderer decides what an intensity of
 * 0.7 means in alpha or in pixels; the effect only says how excited it is.
 */

/** The effects available to the renderer. */
enum class IslandEffect {
    /** A slow light band travelling across the glass. Ambient, always on. */
    AMBIENT_SWEEP,

    /** A travelling wave that reacts to audio level. */
    WAVEFORM,

    /** A rim that brightens on the side the island is drifting toward. */
    DIRECTIONAL_RIM,

    /** A pulse that runs once when an activity arrives. */
    ARRIVAL_BLOOM,

    /** A ripple from the press point. */
    PRESS_RIPPLE,

    /** A heat shimmer, used only when the battery is genuinely hot. */
    THERMAL_HAZE,

    /** A slow breathing scale, used while music is paused. */
    IDLE_BREATHE,

    /** A sweep that runs once when the island is dismissed. */
    DISMISS_FADE
}

/**
 * How an effect should be sampled.
 *
 * [amplitude] is the caller's opinion of how strong the effect is (a music level, a
 * battery temperature), [reducedMotion] is the accessibility setting, and [batterySaver]
 * is the power setting. Both of the latter have to be able to switch an effect off
 * entirely, which is different from setting its amplitude to zero: an effect at zero
 * amplitude still costs a frame's worth of work.
 */
data class EffectParams(
    val amplitude: Float = 1f,
    val phaseOffset: Float = 0f,
    val reducedMotion: Boolean = false,
    val batterySaver: Boolean = false,
    val isPersian: Boolean = false
)

/**
 * The values one frame of effects produces.
 *
 * A single struct rather than a call per effect, because the renderer wants all of them at
 * once and because allocating eight floats per frame per effect is how a 120 Hz animation
 * ends up in the GC.
 */
data class EffectFrame(
    /** The ambient sweep's position, 0..1 across the capsule. */
    val sweepPosition: Float,

    /** The sweep's intensity at that position, 0..1. */
    val sweepIntensity: Float,

    /** The direction the light is coming from, as an angle in radians. */
    val lightAngleRad: Float,

    /** Waveform samples, already scaled by the audio level. */
    val waveform: FloatArray,

    /** A one-shot bloom, 0 when it has finished. */
    val bloomIntensity: Float,

    /** A ripple radius as a fraction of the capsule's width. */
    val rippleRadius: Float,

    /** A ripple's opacity, 0 when finished. */
    val rippleAlpha: Float,

    /** A breathing scale multiplier, 1 when not breathing. */
    val breatheScale: Float,

    /** How much heat haze to apply, 0..1. */
    val hazeIntensity: Float,

    /** How present the island is, 0..1, for the dismiss fade. */
    val presence: Float
) {
    // FloatArray has identity equality, so a data class needs these written out or every
    // comparison is false and every list of frames looks different.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EffectFrame) return false
        return sweepPosition == other.sweepPosition &&
            sweepIntensity == other.sweepIntensity &&
            lightAngleRad == other.lightAngleRad &&
            waveform.contentEquals(other.waveform) &&
            bloomIntensity == other.bloomIntensity &&
            rippleRadius == other.rippleRadius &&
            rippleAlpha == other.rippleAlpha &&
            breatheScale == other.breatheScale &&
            hazeIntensity == other.hazeIntensity &&
            presence == other.presence
    }

    override fun hashCode(): Int {
        var result = sweepPosition.hashCode()
        result = 31 * result + sweepIntensity.hashCode()
        result = 31 * result + lightAngleRad.hashCode()
        result = 31 * result + waveform.contentHashCode()
        result = 31 * result + bloomIntensity.hashCode()
        result = 31 * result + rippleRadius.hashCode()
        result = 31 * result + rippleAlpha.hashCode()
        result = 31 * result + breatheScale.hashCode()
        result = 31 * result + hazeIntensity.hashCode()
        result = 31 * result + presence.hashCode()
        return result
    }
}

/** A one-shot effect that has been triggered and is running. */
data class RunningOneShot(
    val effect: IslandEffect,
    val startedAtMs: Long,
    val durationMs: Long,
    val originFraction: Float = 0.5f
) {
    /** How far through its run it is, 0..1, clamped. */
    fun progressAt(nowMs: Long): Float {
        if (durationMs <= 0L) return 1f
        val elapsed = nowMs - startedAtMs
        if (elapsed <= 0L) return 0f
        if (elapsed >= durationMs) return 1f
        return elapsed.toFloat() / durationMs.toFloat()
    }

    fun isFinishedAt(nowMs: Long): Boolean = nowMs - startedAtMs >= durationMs
}

object IslandEffects {

    /** The ambient sweep's period. Slow enough to read as light rather than as motion. */
    const val SWEEP_PERIOD_MS = 5_600L

    /** The idle breathe cycle. A full breath is 4.2 s, which is close to a calm human one. */
    const val BREATHE_PERIOD_MS = 4_200L

    /** The scale range of the idle breathe: 1.0 at rest, this at the top of the breath. */
    const val BREATHE_PEAK_SCALE = 1.018f

    /** The number of waveform samples the capsule draws. */
    const val WAVEFORM_BINS = 32

    /** The default arrive bloom length. */
    const val BLOOM_MS = 520L

    /** The default press ripple length. */
    const val RIPPLE_MS = 420L

    /** The default dismiss fade length. */
    const val DISMISS_MS = 260L

    /**
     * Which effects are allowed to run at all.
     *
     * Reduced motion is not "the same effects, quieter". A travelling wave and a ripple are
     * *motion*, and the setting exists because motion makes some people ill. Only opacity
     * changes survive; anything that moves or scales is switched off. This is the rule the
     * old code did not have — it reduced durations, which is the opposite of what the
     * setting asks for.
     */
    fun isAllowed(effect: IslandEffect, params: EffectParams): Boolean {
        if (!params.reducedMotion) {
            // battery saver keeps the cheap effects and drops the expensive ones
            if (!params.batterySaver) return true
            return when (effect) {
                IslandEffect.AMBIENT_SWEEP -> false
                IslandEffect.WAVEFORM -> false
                IslandEffect.THERMAL_HAZE -> false
                else -> true
            }
        }
        return when (effect) {
            // opacity-only effects are safe under reduced motion
            IslandEffect.ARRIVAL_BLOOM, IslandEffect.DISMISS_FADE -> true
            else -> false
        }
    }

    /**
     * The ambient sweep at a moment.
     *
     * A raised cosine rather than a triangle so the band has soft edges, and a triangle
     * falloff across the capsule so the light does not appear to have a hard boundary.
     */
    fun sweep(nowMs: Long, params: EffectParams): Pair<Float, Float> {
        if (!isAllowed(IslandEffect.AMBIENT_SWEEP, params)) return 0f to 0f
        val period = SWEEP_PERIOD_MS.toFloat()
        val phase = phaseOf(nowMs, SWEEP_PERIOD_MS, params.phaseOffset)
        // position runs -0.3..1.3 so the band enters and leaves off-screen
        val position = -0.3f + phase * 1.6f
        val intensity = (0.5f - 0.5f * cos(phase * 2f * PI.toFloat())) * params.amplitude.coerceIn(0f, 1f)
        return position to intensity
    }

    /**
     * A wave sampled across the capsule, reacting to [params.amplitude].
     *
     * Each bin is offset in phase, so the wave travels rather than pulsing in place. The
     * amplitude is square-rooted because loud music would otherwise saturate the glyph:
     * perceived loudness is roughly logarithmic, and a linear mapping spends most of the
     * dynamic range in the top third.
     */
    fun waveform(nowMs: Long, params: EffectParams, bins: Int = WAVEFORM_BINS): FloatArray {
        val count = bins.coerceIn(1, 256)
        if (!isAllowed(IslandEffect.WAVEFORM, params)) return FloatArray(count)
        val level = sqrt(params.amplitude.coerceIn(0f, 1f))
        val basePhase = phaseOf(nowMs, DynovaEffectTiming.WAVE_CYCLE_MS, params.phaseOffset)
        return FloatArray(count) { i ->
            val x = i.toFloat() / (count - 1).coerceAtLeast(1)
            // two travelling sines at different rates, so the wave does not repeat visibly
            val p = basePhase * 2f * PI.toFloat()
            val a = sin(p + x * 5.4f)
            val b = sin(p * 1.7f + x * 11.3f) * 0.35f
            val envelope = sin(x * PI.toFloat()).coerceAtLeast(0f)
            ((a + b) * 0.5f * envelope * level).coerceIn(-1f, 1f)
        }
    }

    /**
     * The direction the rim light comes from.
     *
     * A slow rotation with an amplitude of about 30 degrees, so the highlight drifts rather
     * than spins. A spinning highlight reads as a loading spinner, which is not what an
     * always-on ambient effect should say.
     */
    fun lightAngle(nowMs: Long, params: EffectParams): Float {
        if (!isAllowed(IslandEffect.DIRECTIONAL_RIM, params)) return -PI.toFloat() / 3f
        val phase = phaseOf(nowMs, SWEEP_PERIOD_MS * 2, params.phaseOffset)
        val swing = 0.55f
        return -PI.toFloat() / 3f + sin(phase * 2f * PI.toFloat()) * swing
    }

    /**
     * The arrive bloom: a short flash that decays.
     *
     * An exponential decay rather than a linear ramp, because a linear flash reads as a
     * switch being thrown and an exponential one reads as light arriving.
     */
    fun bloom(oneShot: RunningOneShot?, nowMs: Long, params: EffectParams): Float {
        if (oneShot == null || oneShot.effect != IslandEffect.ARRIVAL_BLOOM) return 0f
        if (!isAllowed(IslandEffect.ARRIVAL_BLOOM, params)) return 0f
        if (oneShot.isFinishedAt(nowMs)) return 0f
        val t = oneShot.progressAt(nowMs)
        val decay = exp(-t * 4.2f)
        // a fast attack so the flash is instant rather than fading in
        val attack = min(1f, t / 0.08f)
        return (attack * decay * params.amplitude.coerceIn(0f, 1f)).coerceIn(0f, 1f)
    }

    /**
     * The press ripple: a ring that expands and fades.
     *
     * Radius uses a square root so the ring slows as it grows, which is how a real ripple
     * in a medium behaves. A linear radius reads as a mechanical wipe.
     */
    fun ripple(oneShot: RunningOneShot?, nowMs: Long, params: EffectParams): Pair<Float, Float> {
        if (oneShot == null || oneShot.effect != IslandEffect.PRESS_RIPPLE) return 0f to 0f
        if (!isAllowed(IslandEffect.PRESS_RIPPLE, params)) return 0f to 0f
        if (oneShot.isFinishedAt(nowMs)) return 0f to 0f
        val t = oneShot.progressAt(nowMs)
        val radius = sqrt(t)
        val alpha = (1f - t) * (1f - t) * params.amplitude.coerceIn(0f, 1f)
        return radius to alpha.coerceIn(0f, 1f)
    }

    /**
     * The idle breathe.
     *
     * A scale multiplier around 1. The asymmetry matters: the rise takes 40 % of the cycle
     * and the fall 60 %, because a symmetric breath reads as machinery. This is the same
     * curve the capsule uses while music is paused and nothing else is happening.
     */
    fun breathe(nowMs: Long, params: EffectParams): Float {
        if (!isAllowed(IslandEffect.IDLE_BREATHE, params)) return 1f
        val phase = phaseOf(nowMs, BREATHE_PERIOD_MS, params.phaseOffset)
        val shaped = if (phase < 0.4f) {
            // rise
            phase / 0.4f
        } else {
            // fall
            1f - (phase - 0.4f) / 0.6f
        }
        // smoothstep so there is no visible corner at the turn
        val smooth = shaped * shaped * (3f - 2f * shaped)
        return 1f + (BREATHE_PEAK_SCALE - 1f) * smooth * params.amplitude.coerceIn(0f, 1f)
    }

    /**
     * The thermal haze, driven by the battery temperature rather than by a clock.
     *
     * [params.amplitude] is expected to be the over-temperature fraction: 0 at 40 °C and 1
     * at 52 °C. Below 40 the effect is off entirely — a warm phone is not an emergency and
     * a permanent shimmer would be noise.
     */
    fun haze(nowMs: Long, params: EffectParams): Float {
        if (!isAllowed(IslandEffect.THERMAL_HAZE, params)) return 0f
        val heat = params.amplitude.coerceIn(0f, 1f)
        if (heat <= 0f) return 0f
        // two incommensurate rates so the shimmer never visibly repeats
        val p = nowMs / 1_000f
        val wobble = (sin(p * 3.1f) + sin(p * 5.7f) * 0.6f) * 0.5f
        return ((wobble * 0.5f + 0.5f) * heat).coerceIn(0f, 1f)
    }

    /**
     * The dismiss fade.
     *
     * An ease-out rather than a linear ramp so the island leaves with momentum.
     */
    fun presence(oneShot: RunningOneShot?, nowMs: Long, params: EffectParams): Float {
        if (oneShot == null || oneShot.effect != IslandEffect.DISMISS_FADE) return 1f
        if (!isAllowed(IslandEffect.DISMISS_FADE, params)) return 0f
        if (oneShot.isFinishedAt(nowMs)) return 0f
        val t = oneShot.progressAt(nowMs)
        val eased = 1f - (1f - t) * (1f - t) * (1f - t)
        return (1f - eased).coerceIn(0f, 1f)
    }

    /** The temperature at which the haze starts, in tenths of a degree. */
    const val HAZE_START_TENTHS = 400

    /** The temperature at which the haze is at full strength. */
    const val HAZE_FULL_TENTHS = 520

    /**
     * The haze amplitude for a temperature, or 0 when it is cool enough not to matter.
     */
    fun hazeAmplitudeFor(temperatureTenthsC: Int?): Float {
        val t = temperatureTenthsC ?: return 0f
        if (t <= HAZE_START_TENTHS) return 0f
        val span = (HAZE_FULL_TENTHS - HAZE_START_TENTHS).toFloat()
        return ((t - HAZE_START_TENTHS) / span).coerceIn(0f, 1f)
    }

    /**
     * Every effect sampled for one frame.
     *
     * The single call the renderer makes. It is deliberately a struct rather than eight
     * calls so the phase computations are shared and so the whole frame can be asserted in
     * a test.
     */
    fun sample(
        nowMs: Long,
        params: EffectParams,
        oneShots: List<RunningOneShot> = emptyList(),
        bins: Int = WAVEFORM_BINS
    ): EffectFrame {
        val (sweepPos, sweepInt) = sweep(nowMs, params)
        val bloomShot = oneShots.firstOrNull { it.effect == IslandEffect.ARRIVAL_BLOOM }
        val rippleShot = oneShots.firstOrNull { it.effect == IslandEffect.PRESS_RIPPLE }
        val dismissShot = oneShots.firstOrNull { it.effect == IslandEffect.DISMISS_FADE }
        val (rippleRadius, rippleAlpha) = ripple(rippleShot, nowMs, params)
        return EffectFrame(
            sweepPosition = sweepPos,
            sweepIntensity = sweepInt,
            lightAngleRad = lightAngle(nowMs, params),
            waveform = waveform(nowMs, params, bins),
            bloomIntensity = bloom(bloomShot, nowMs, params),
            rippleRadius = rippleRadius,
            rippleAlpha = rippleAlpha,
            breatheScale = breathe(nowMs, params),
            hazeIntensity = haze(nowMs, params),
            presence = presence(dismissShot, nowMs, params)
        )
    }

    /** One-shots that are still worth drawing, so the caller can prune its list. */
    fun activeOneShots(oneShots: List<RunningOneShot>, nowMs: Long): List<RunningOneShot> =
        oneShots.filterNot { it.isFinishedAt(nowMs) }

    /** Drops a one-shot's effect from a frame, for a caller that only wants a subset. */
    fun without(frame: EffectFrame, effect: IslandEffect): EffectFrame = when (effect) {
        IslandEffect.AMBIENT_SWEEP -> frame.copy(sweepPosition = 0f, sweepIntensity = 0f)
        IslandEffect.WAVEFORM -> frame.copy(waveform = FloatArray(frame.waveform.size))
        IslandEffect.DIRECTIONAL_RIM -> frame.copy(lightAngleRad = -PI.toFloat() / 3f)
        IslandEffect.ARRIVAL_BLOOM -> frame.copy(bloomIntensity = 0f)
        IslandEffect.PRESS_RIPPLE -> frame.copy(rippleRadius = 0f, rippleAlpha = 0f)
        IslandEffect.IDLE_BREATHE -> frame.copy(breatheScale = 1f)
        IslandEffect.THERMAL_HAZE -> frame.copy(hazeIntensity = 0f)
        IslandEffect.DISMISS_FADE -> frame.copy(presence = 1f)
    }

    /** The phase at a moment, in `0..1`, offset and wrapped. */
    private fun phaseOf(nowMs: Long, periodMs: Long, offset: Float): Float {
        if (periodMs <= 0L) return 0f
        val raw = (nowMs % periodMs).toFloat() / periodMs.toFloat()
        val shifted = raw + (if (offset.isFinite()) offset else 0f)
        return shifted - kotlin.math.floor(shifted)
    }
}

/** Periods the effect layer shares, so two effects cannot drift apart by accident. */
object DynovaEffectTiming {
    /** The waveform's travel period. */
    const val WAVE_CYCLE_MS = 200L
}
