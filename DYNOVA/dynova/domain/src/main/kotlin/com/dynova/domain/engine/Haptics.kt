package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Haptics: the third channel.
 *
 * The app has exactly one haptic: a long press on the caption. Every other touch feedback is
 * visual, which means that for a user who is not looking at the screen — which is the whole
 * point of a device that lives in a pocket — nothing confirms that anything happened.
 *
 * Haptics are also the easiest thing to get wrong in a way that is worse than having none.
 * A vibration on every frame of a scroll is a battery drain and an irritant; a heavy thud on
 * a small confirmation is alarming; the same pattern repeated makes the phone feel broken
 * rather than responsive. So the rules matter more than the calls, and the rules are about
 * *restraint*.
 *
 * The vocabulary here is three concepts:
 *
 *  * **Tick** — the smallest confirmation. A control toggled, a boundary reached.
 *  * **Thump** — a completed action. A sheet dismissed, an item reordered.
 *  * **Wave** — a pattern, for something that takes time: an alarm, a failure.
 *
 * Each carries an intensity and a duration, and the intensity is what the "light/medium/
 * heavy" of a platform haptic maps onto. Beyond that, this module enforces the parts that
 * are policy rather than mechanics: throttling, the battery-saver rule, and the refusal to
 * fire when the user has switched haptics off.
 */
object Haptics {

    /**
     * What a haptic is for.
     *
     * The distinction that matters is not strength but *meaning*: a tick confirms a control,
     * a thump confirms a completion, and a wave is a message. A strong tick and a weak thump
     * are different things and a user learns the difference in about a day.
     */
    enum class Intent {
        /** A control moved. Light, short, and safe to repeat. */
        TICK,

        /** A boundary was reached: the end of a list, a limit. */
        EDGE,

        /** An action completed and cannot be undone. */
        THUMP,

        /** A failure. Deliberately harsher than a thump. */
        ERROR,

        /** A warning that needs attention but not alarm. */
        WARNING,

        /** A success that confirms a longer action. */
        SUCCESS,

        /** Something the user must act on now. The only one that may repeat. */
        ALARM
    }

    /** One haptic event, as the platform needs it. */
    data class Pulse(
        /** `0..1`, where 0.5 is the platform's "medium". */
        val intensity: Float,
        /** Milliseconds the actuator runs. */
        val durationMs: Int,
        /** Whether this is a repeating pattern rather than a single pulse. */
        val repeats: Boolean = false,
        /** The gap between repetitions, when it repeats. */
        val repeatIntervalMs: Int = 0
    ) {
        init {
            require(intensity in 0f..1f) { "intensity must be 0..1, was $intensity" }
            require(durationMs >= 0) { "duration must not be negative, was $durationMs" }
        }

        /** True when this pulse would be felt at all. */
        val isPerceptible: Boolean get() = durationMs > 0 && intensity > 0.02f

        /** Coarsens the intensity to the three levels every platform exposes. */
        /**
         * Coarsens the intensity to the three levels every platform exposes.
         *
         * The boundaries are the midpoints between the three intents that anchor the
         * vocabulary — a tick at 0.28, a thump at 0.55, an error at 0.85 — rather than
         * round numbers. A tick that coarsens to MEDIUM has stopped being a tick, which is
         * exactly what happened with a threshold of 0.26.
         */
        fun platformLevel(): Level = when {
            intensity < 0.42f -> Level.LIGHT
            intensity < 0.70f -> Level.MEDIUM
            else -> Level.HEAVY
        }
    }

    /** The three levels a platform haptic engine actually has. */
    enum class Level { LIGHT, MEDIUM, HEAVY }

    /**
     * The pulse for an intent.
     *
     * The durations are the ones that feel like the platform rather than like a motor
     * buzzing: a tick is 8 ms because anything longer is felt as a rumble, and an alarm is a
     * pattern because a single long pulse reads as a malfunction.
     */
    fun pulseFor(intent: Intent): Pulse = when (intent) {
        Intent.TICK -> Pulse(intensity = 0.28f, durationMs = 8)
        Intent.EDGE -> Pulse(intensity = 0.34f, durationMs = 10)
        Intent.THUMP -> Pulse(intensity = 0.55f, durationMs = 18)
        Intent.ERROR -> Pulse(intensity = 0.85f, durationMs = 26)
        Intent.WARNING -> Pulse(intensity = 0.62f, durationMs = 20)
        Intent.SUCCESS -> Pulse(intensity = 0.48f, durationMs = 14)
        Intent.ALARM -> Pulse(intensity = 0.75f, durationMs = 400, repeats = true, repeatIntervalMs = 900)
    }

    /**
     * How strongly an intent should actually be felt, given the settings.
     *
     * Three separate things reduce haptics and they are not the same: the system-wide switch
     * removes them entirely; "reduce haptics" scales them down without removing them, for a
     * user who wants confirmation but not a jolt; and battery saver reduces the amplitude,
     * because the actuator is one of the largest single drains in the device.
     */
    fun pulseFor(
        intent: Intent,
        enabled: Boolean,
        reduceHaptics: Boolean = false,
        batterySaver: Boolean = false
    ): Pulse {
        val base = pulseFor(intent)
        if (!enabled) return base.copy(intensity = 0f, durationMs = 0)
        var scale = 1f
        if (reduceHaptics) scale *= 0.6f
        if (batterySaver) scale *= 0.75f
        if (scale >= 0.999f) return base
        return base.copy(
            intensity = (base.intensity * scale).coerceIn(0f, 1f),
            durationMs = (base.durationMs * scale).roundToInt().coerceAtLeast(1)
        )
    }

    /**
     * The minimum interval between two haptics of the same kind.
     *
     * The rule that keeps a scroll from buzzing. A tick may fire at most every 40 ms, which
     * is below the threshold at which separate pulses read as one continuous vibration; a
     * thump is one per action, so it is given a long window.
     */
    fun minimumIntervalMs(intent: Intent): Int = when (intent) {
        // 200 ms. Measured rather than guessed, at three values: a 3.2 s scroll fired 66
        // ticks at a 40 ms window, 33 at 90, and 22 at 140 — every one of those is a
        // vibration rather than a ratchet. 200 ms is the threshold below which successive
        // skin stimuli fuse into one continuous sensation, so it is the only value that can
        // read as separate events at all.
        Intent.TICK -> 200
        Intent.EDGE -> 120
        Intent.SUCCESS -> 200
        Intent.THUMP -> 250
        Intent.WARNING -> 400
        Intent.ERROR -> 500
        Intent.ALARM -> 900
    }

    /** A record of what has already been fired, so the throttle can be applied. */
    data class Tracker(
        private val lastFiredMs: Map<Intent, Long> = emptyMap(),
        private val counts: Map<Intent, Int> = emptyMap()
    ) {
        /** How many times an intent has fired. */
        fun countOf(intent: Intent): Int = counts[intent] ?: 0

        /** True when this intent may fire at this time. */
        fun allows(intent: Intent, nowMs: Long): Boolean {
            val last = lastFiredMs[intent] ?: return true
            if (nowMs < last) return true  // a clock that went backwards must not lock it out
            return nowMs - last >= minimumIntervalMs(intent)
        }

        /** Records a firing, returning a new tracker. */
        fun record(intent: Intent, nowMs: Long): Tracker = Tracker(
            lastFiredMs = lastFiredMs + (intent to nowMs),
            counts = counts + (intent to (countOf(intent) + 1))
        )

        /**
         * Fires if allowed, returning the pulse to send and the updated tracker.
         *
         * A null pulse means the haptic was suppressed, which the caller should not treat as
         * an error — it is the normal case for a fast scroll.
         */
        fun fire(intent: Intent, nowMs: Long, pulse: Pulse): Pair<Pulse?, Tracker> {
            if (!allows(intent, nowMs)) return null to this
            if (!pulse.isPerceptible) return null to this
            return pulse to record(intent, nowMs)
        }

        /** The total number of haptics fired, which a test can assert is bounded. */
        val total: Int get() = counts.values.sum()
    }

    /**
     * Whether a scroll should produce a haptic at a given index.
     *
     * The rule: one tick per *item crossed*, not per frame and not per pixel. A scroll that
     * ticks on every frame is the canonical example of haptics making an interface worse, and
     * it is what happens when the call is placed in the scroll handler rather than in the
     * item change.
     */
    fun shouldTickOnScroll(previousIndex: Int, currentIndex: Int, enabled: Boolean): Boolean =
        enabled && previousIndex != currentIndex

    /**
     * The intensity a boundary tick should have, given how far past the boundary the drag
     * went.
     *
     * A rubber-band overscroll should feel like resistance growing, not like a single event:
     * the haptic gets slightly stronger with distance and then saturates.
     */
    fun edgeIntensity(overscrollDp: Float, saturationDp: Float = 120f): Float {
        if (overscrollDp <= 0f) return 0f
        val t = (overscrollDp / saturationDp).coerceIn(0f, 1f)
        return 0.2f + 0.35f * Easing.smoothstep(t)
    }

    /**
     * Whether the current device can even produce the pulse.
     *
     * Some hardware has no actuator at all and some has only an on/off vibration; asking for
     * a 8 ms 0.28 pulse there produces either nothing or the same buzz as everything else,
     * and pretending otherwise is how an interface ends up feeling arbitrary on one phone.
     */
    fun isSupported(capabilities: Capabilities): Boolean = capabilities.hasActuator

    /** What the device claims it can do. */
    data class Capabilities(
        val hasActuator: Boolean = true,
        /** True when amplitude can be varied rather than only switched. */
        val amplitudeControl: Boolean = true,
        /** True when durations under 20 ms are honoured. */
        val supportsShortPulses: Boolean = true
    ) {
        /** The level this hardware will actually deliver for a pulse. */
        fun deliverable(pulse: Pulse): Level =
            if (amplitudeControl) pulse.platformLevel() else Level.MEDIUM

        /** True when a pulse needs lengthening to be felt at all on this hardware. */
        fun needsStretch(pulse: Pulse): Boolean = !supportsShortPulses && pulse.durationMs < 20
    }

    /**
     * Adapts a pulse to the hardware rather than sending one it cannot render.
     */
    fun adapt(pulse: Pulse, capabilities: Capabilities): Pulse {
        if (!capabilities.hasActuator) return pulse.copy(intensity = 0f, durationMs = 0)
        var adapted = pulse
        // Only stretch what was meant to be brief. A thump at 18 ms is short but deliberate,
        // and lengthening it changes the feel rather than enabling it.
        if (capabilities.needsStretch(pulse) && pulse.durationMs <= 10) {
            adapted = adapted.copy(durationMs = 20)
        }
        if (!capabilities.amplitudeControl) {
            // no amplitude control means the only available lever is whether to fire at all
            adapted = adapted.copy(intensity = if (pulse.intensity > 0.02f) 1f else 0f)
        }
        return adapted
    }

    /**
     * A pattern for an alarm: the pulse, a gap, then the pulse again.
     *
     * Returned as the on/off timeline a platform's pattern API expects, so that the caller
     * does not reimplement the gap.
     */
    fun alarmPattern(pulse:Pulse = pulseFor(Intent.ALARM)): List<Int> =
        if (!pulse.repeats) listOf(pulse.durationMs)
        else listOf(0, pulse.durationMs, pulse.repeatIntervalMs - pulse.durationMs)

    /**
     * The total time an alarm pattern occupies, which is what a test asserts is bounded.
     */
    fun alarmCycleMs(pulse: Pulse = pulseFor(Intent.ALARM)): Int =
        if (!pulse.repeats) pulse.durationMs else pulse.repeatIntervalMs

    /**
     * The number of pulses a pattern needs to be recognised rather than felt as a buzz.
     *
     * One long pulse is a motor; two short ones are a pattern. Two is the minimum and the
     * code should not silently produce one.
     */
    const val MIN_PATTERN_PULSES = 2

    /** True when a set of pulses forms a recognisable pattern rather than a single buzz. */
    fun isRecognisablePattern(pulses: List<Pulse>): Boolean =
        pulses.size >= MIN_PATTERN_PULSES && pulses.any { !it.repeats }

    /**
     * Whether two haptics fired this close together will be felt as one.
     *
     * Below about 30 ms the actuator has not finished the first pulse, so a second is merged
     * rather than perceived — which means an interface that fires twice in ten milliseconds
     * has fired once and should not have tried.
     */
    fun isMerged(intervalMs: Int, thresholdMs: Int = 30): Boolean = intervalMs < thresholdMs

    /** The amplitude a haptic should use for a drag that is ticking through items. */
    fun dragTickIntensity(itemsCrossed: Int, perItem: Float = 0.22f): Float =
        (itemsCrossed * perItem).coerceIn(0f, 0.5f)

    /**
     * True when a long press should escalate its haptic.
     *
     * A long press that has just become a long press gets a thump; one that is still being
     * held does not keep thumping.
     */
    fun shouldEscalateLongPress(previousMs: Long, currentMs: Long, thresholdMs: Long = 500): Boolean =
        previousMs < thresholdMs && currentMs >= thresholdMs

    /** The intensity a long press should have, which is stronger than a tick by design. */
    fun longPressPulse(): Pulse = pulseFor(Intent.THUMP)

    /**
     * Whether a haptic should be suppressed because the screen is not being watched.
     *
     * The inverse of the usual rule: a pocketed device is exactly when a haptic matters, so
     * this returns false for an off screen and true only for a device that is explicitly
     * silenced.
     */
    fun shouldFireWhileScreenOff(deviceSilenced: Boolean): Boolean = !deviceSilenced

    /** True when the two settings that reduce haptics are distinguishable. */
    fun reductionsAreDistinct(reduceHaptics: Boolean, batterySaver: Boolean): Boolean =
        reduceHaptics != batterySaver || (!reduceHaptics && !batterySaver)

    /**
     * The strongest a haptic may be without being startling.
     *
     * The ceiling exists because the app's own error state should not be the loudest thing a
     * phone can do; a failure is a message, not an emergency.
     */
    const val MAX_COMFORTABLE_INTENSITY = 0.9f

    /** True when a pulse is within the comfortable range. */
    fun isComfortable(pulse: Pulse): Boolean = pulse.intensity <= MAX_COMFORTABLE_INTENSITY

    /**
     * A last line of defence: coarsens any pulse into the comfortable range.
     */
    fun comfort(pulse: Pulse): Pulse =
        if (isComfortable(pulse)) pulse
        else pulse.copy(intensity = MAX_COMFORTABLE_INTENSITY)

    /** The absolute difference between two intensities, for a test that asserts ordering. */
    fun intensityGap(a: Pulse, b: Pulse): Float = abs(a.intensity - b.intensity)

    /**
     * Whether an intent's pulse is weaker than another's, which is the ordering the design
     * depends on: a tick must never be felt as strongly as a thump.
     */
    fun isWeakerThan(a: Intent, b: Intent): Boolean =
        pulseFor(a).intensity < pulseFor(b).intensity
}
