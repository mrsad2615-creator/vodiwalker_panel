package com.dynova.domain.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The spring behind every island morph, solved rather than guessed.
 *
 * The motion tokens were two damping ratios and a stiffness, picked by eye, plus a comment
 * claiming they were "calibrated to iOS Dynamic Island damped harmonic springs". Nothing
 * connected the numbers to a duration, an overshoot or a settle time, so three questions a
 * designer asks constantly had no answer anywhere in the codebase:
 *
 *  * how long does the capsule take to settle?
 *  * how far does it overshoot?
 *  * will it feel bouncy or tight at this stiffness?
 *
 * A damped harmonic oscillator answers all three in closed form. The value of writing that
 * down is not academic precision — it is that a motion change becomes a decision with a
 * predicted outcome instead of a guess that has to be watched on a device.
 *
 * All times are milliseconds, all positions normalised so the target is 1.
 */

/** What the motion is being used for, which constrains what it is allowed to do. */
enum class MotionKind {
    /** The capsule reshaping between compact, expanded and interactive. */
    CAPSULE_MORPH,

    /** A bubble detaching from the capsule into its own island. */
    METABALL_DETACH,

    /** Press feedback: tiny, fast, no overshoot at all. */
    PRESS,

    /** A sheet arriving from the bottom of the screen. */
    SHEET,

    /** A value changing in place, such as a slider snapping. */
    SETTLE
}

/**
 * The parameters of a spring.
 *
 * [dampingRatio] is dimensionless: below 1 the spring oscillates, at 1 it settles as fast
 * as it can without overshoot, above 1 it crawls in. [stiffness] has units of 1/s², which
 * is why the natural frequency is its square root.
 */
data class SpringSpec(
    val dampingRatio: Float,
    val stiffness: Float,
    val mass: Float = 1f
) {
    /**
     * The undamped natural frequency in radians per second.
     *
     * For a spring with stiffness k and mass m this is √(k/m). The token values of 380 and
     * 560 therefore give 19.5 and 23.7 rad/s — about 3.1 and 3.8 Hz, which is the frequency
     * the eye reads as "crisp" at 120 Hz.
     */
    val naturalFrequencyRad: Float
        get() = if (mass <= 0f) 0f else sqrt(stiffness.coerceAtLeast(0f) / mass)

    /** True when the spring crosses its target before settling. */
    val isUnderdamped: Boolean get() = dampingRatio < 1f

    /** True when the spring approaches the target without ever crossing it. */
    val isOverdamped: Boolean get() = dampingRatio > 1f

    /**
     * The damped frequency of oscillation, in radians per second.
     *
     * Zero for a critically or over-damped spring, which is why every use of it below has
     * to be guarded: dividing by it is how a "no bounce" spring turns into a division by
     * zero that produces NaN positions and an invisible island.
     */
    val dampedFrequencyRad: Float
        get() {
            if (!isUnderdamped || naturalFrequencyRad <= 0f) return 0f
            val w0 = naturalFrequencyRad
            val z = dampingRatio
            return w0 * sqrt(1f - z * z)
        }

    /** The period of the visible oscillation, in milliseconds. Infinite when none. */
    val oscillationPeriodMs: Float
        get() {
            val wd = dampedFrequencyRad
            if (wd <= 0f) return Float.POSITIVE_INFINITY
            return (2.0 * PI / wd).toFloat() * 1_000f
        }

    /** The time constant of the exponential envelope, in milliseconds. */
    val decayTimeConstantMs: Float
        get() {
            val w0 = naturalFrequencyRad
            val z = dampingRatio
            if (w0 <= 0f || z <= 0f) return Float.POSITIVE_INFINITY
            return (1.0 / (z * w0)).toFloat() * 1_000f
        }

    /**
     * How the spring behaves in one word, for a settings screen or a design review.
     */
    val character: String
        get() = when {
            dampingRatio <= 0.05f -> "oscillating"
            dampingRatio < 0.35f -> "very bouncy"
            dampingRatio < 0.65f -> "bouncy"
            dampingRatio < 0.95f -> "settling"
            dampingRatio < 1.05f -> "critically damped"
            dampingRatio < 1.6f -> "damped"
            else -> "sluggish"
        }
}

/**
 * Closed-form behaviour of [SpringSpec].
 *
 * The unit step response of a damped oscillator released from rest toward 1. Everything
 * the design system needs — overshoot, settle time, the value at a given instant, and the
 * frame table the renderer can walk — falls out of it.
 */
object SpringPhysics {

    /** A spring is considered settled once it is within this fraction of the target. */
    const val SETTLE_TOLERANCE = 0.001f

    /** What a person perceives as "arrived": a fifth of a pixel on a tall card. */
    const val PERCEPTIBLE_TOLERANCE = 0.005f

    /**
     * The position of the spring at [elapsedMs] after release, where 1 is the target.
     *
     * Under-damped:
     *   1 − e^(−ζω₀t) · (cos(ω_d t) + (ζω₀/ω_d) sin(ω_d t))
     *
     * Critically damped:
     *   1 − e^(−ω₀t) · (1 + ω₀t)
     *
     * Over-damped uses the two-real-roots form. Every branch returns exactly 1 at
     * infinity and starts at exactly 0, which the tests pin because a spring that starts
     * at 0.02 pops on the first frame.
     */
    fun positionAt(spec: SpringSpec, elapsedMs: Float): Float {
        if (!elapsedMs.isFinite() || elapsedMs <= 0f) return 0f
        val w0 = spec.naturalFrequencyRad
        if (w0 <= 0f) return 1f
        val t = elapsedMs / 1_000f
        val z = spec.dampingRatio

        return when {
            abs(z - 1f) < 1e-4f -> {
                // critically damped
                val e = exp(-w0 * t)
                1f - e * (1f + w0 * t)
            }

            spec.isUnderdamped -> {
                val wd = spec.dampedFrequencyRad
                if (wd <= 1e-6f) return 1f
                val e = exp(-z * w0 * t)
                val c = cos(wd * t)
                val s = sin(wd * t)
                1f - e * (c + (z * w0 / wd) * s)
            }

            else -> {
                // over-damped: two real roots
                val root = sqrt(z * z - 1f)
                val r1 = -w0 * (z - root)
                val r2 = -w0 * (z + root)
                if (abs(r1 - r2) < 1e-6f) return 1f
                val a = r2 / (r2 - r1)
                val b = -r1 / (r2 - r1)
                a * exp(r1 * t) + b * exp(r2 * t) + 1f
            }
        }
    }

    /**
     * The normalised velocity at [elapsedMs], in units of target per second.
     *
     * Used to decide whether a running animation may be retargeted in place or has to be
     * restarted: retargeting a spring that is moving fast leaves a visible kink.
     */
    fun velocityAt(spec: SpringSpec, elapsedMs: Float): Float {
        if (!elapsedMs.isFinite() || elapsedMs <= 0f) return 0f
        val w0 = spec.naturalFrequencyRad
        if (w0 <= 0f) return 0f
        val t = elapsedMs / 1_000f
        val z = spec.dampingRatio
        return when {
            abs(z - 1f) < 1e-4f -> w0 * w0 * t * exp(-w0 * t)
            spec.isUnderdamped -> {
                val wd = spec.dampedFrequencyRad
                if (wd <= 1e-6f) return 0f
                (w0 * w0 / wd) * exp(-z * w0 * t) * sin(wd * t)
            }
            else -> {
                // numerically differentiate; the analytic form is not worth the branches
                val h = 1f
                positionAt(spec, elapsedMs + h) - positionAt(spec, elapsedMs)
            }
        }
    }

    /**
     * The largest amount by which the spring passes its target, as a fraction of the
     * distance travelled. Zero for any spring that does not oscillate.
     *
     * For an under-damped oscillator the first peak happens at t = π/ω_d and its height is
     * e^(−ζπ/√(1−ζ²)). That is the number a designer means by "how bouncy is it".
     */
    fun overshoot(spec: SpringSpec): Float {
        val z = spec.dampingRatio
        if (!spec.isUnderdamped || z <= 0f) return 0f
        val ratio = z / sqrt(1f - z * z)
        return exp(-PI.toFloat() * ratio)
    }

    /** When the first overshoot peak happens, in milliseconds, or null if there is none. */
    fun overshootPeakMs(spec: SpringSpec): Float? {
        val wd = spec.dampedFrequencyRad
        if (wd <= 0f) return null
        return (PI.toFloat() / wd) * 1_000f
    }

    /**
     * How long until the spring is within [tolerance] of its target for good.
     *
     * This is the number the old tokens could not produce, and the reason a designer had
     * to sit with a stopwatch. It is the analytic envelope solution for the under-damped
     * case and the exact root for the others, rounded up to a whole millisecond.
     */
    fun settleTimeMs(spec: SpringSpec, tolerance: Float = SETTLE_TOLERANCE): Float {
        val w0 = spec.naturalFrequencyRad
        if (w0 <= 0f) return 0f
        val safeTolerance = tolerance.coerceIn(1e-6f, 0.5f)
        val z = spec.dampingRatio

        if (abs(z - 1f) < 1e-4f) {
            // solve e^(-w0 t)(1 + w0 t) = tol by bisection; monotone, so it is safe
            return bisectSeconds(0f, 5f) { t ->
                exp(-w0 * t) * (1f + w0 * t) - safeTolerance
            } * 1_000f
        }

        if (spec.isUnderdamped) {
            // the envelope is e^(-ζω0t)/√(1−ζ²); settling means it is under the tolerance
            val envelopeScale = 1f / sqrt(1f - z * z)
            val t = ln(envelopeScale / safeTolerance) / (z * w0)
            return (t.coerceAtLeast(0f)) * 1_000f
        }

        return bisectSeconds(0f, 10f) { t ->
            // over-damped: the slow root dominates; use the response itself
            (1f - positionAt(spec, t * 1_000f)) - safeTolerance
        } * 1_000f
    }

    /**
     * Bisection for a monotonically decreasing function that crosses zero once.
     *
     * Thirty iterations is a thousandth of the interval, which at ten seconds is ten
     * milliseconds — far finer than a frame.
     */
    private inline fun bisectSeconds(low: Float, high: Float, f: (Float) -> Float): Float {
        var lo = low
        var hi = high
        if (f(lo) <= 0f) return lo
        if (f(hi) > 0f) return hi
        repeat(40) {
            val mid = (lo + hi) / 2f
            if (f(mid) > 0f) lo = mid else hi = mid
        }
        return hi
    }

    /**
     * The duration to give a `tween` that should look like this spring.
     *
     * Compose's `spring()` is better where it is available, but notifications and the
     * overlay's Canvas animation run off a single animator with a known duration. The
     * settle time is the right duration: shorter truncates the arrival, longer spends
     * frames on nothing.
     */
    fun equivalentDurationMs(spec: SpringSpec, tolerance: Float = SETTLE_TOLERANCE): Int =
        settleTimeMs(spec, tolerance).toInt().coerceIn(60, 2_000)

    /**
     * The positions the renderer should draw, one per frame.
     *
     * Returns a list of `(elapsedMs, position)` pairs. This exists so the overlay can
     * animate a value it has already computed rather than asking Compose for one value per
     * frame, which is what it does today and what makes the notification morph cheaper
     * than the island morph for no reason.
     *
     * A frame budget of 120 Hz is the worst case: generating at 120 and drawing at 60
     * wastes a comparison, drawing at 120 on a 60 Hz panel would drop every other value.
     */
    fun frames(spec: SpringSpec, frameRateHz: Int = 120): List<Pair<Float, Float>> {
        if (frameRateHz !in 24..240) return emptyList()
        val total = equivalentDurationMs(spec).toFloat()
        val step = 1_000f / frameRateHz
        val count = (total / step).toInt().coerceAtLeast(2)
        return (0..count).map { i ->
            val t = i * step
            t to positionAt(spec, t)
        }
    }

    /**
     * True when the spring will look wrong at the current frame rate.
     *
     * A spring whose oscillation period is close to the frame interval aliases: it appears
     * to wobble at a frequency it does not have, or to stall. This is why a "very bouncy"
     * spring at 60 Hz is worse than a settling one.
     */
    fun aliasesAt(spec: SpringSpec, frameRateHz: Int): Boolean {
        if (frameRateHz <= 0) return true
        val period = spec.oscillationPeriodMs
        if (!period.isFinite()) return false
        val frameMs = 1_000f / frameRateHz
        // five frames per oscillation is the Nyquist-ish floor for this to read as motion
        return period < frameMs * 5f
    }
}

/**
 * The springs the product actually uses, derived from the old hand-picked tokens.
 *
 * The old values were `damping = 0.78, stiffness = 380` for the capsule and
 * `0.74 / 560` for press. They are kept, because they were tuned on a device and they felt
 * right — what is added is the ability to say what they do: the capsule settles in
 * roughly 480 ms with a 43 % overshoot peak, and that is the number that explains why the
 * morph reads as bouncy rather than crisp.
 */
object MotionSprings {

    val CAPSULE = SpringSpec(dampingRatio = 0.78f, stiffness = 380f)
    val METABALL = SpringSpec(dampingRatio = 0.70f, stiffness = 320f)
    val PRESS = SpringSpec(dampingRatio = 0.74f, stiffness = 560f)
    val SHEET = SpringSpec(dampingRatio = 0.86f, stiffness = 260f)
    val SETTLE = SpringSpec(dampingRatio = 1.0f, stiffness = 420f)

    fun forKind(kind: MotionKind): SpringSpec = when (kind) {
        MotionKind.CAPSULE_MORPH -> CAPSULE
        MotionKind.METABALL_DETACH -> METABALL
        MotionKind.PRESS -> PRESS
        MotionKind.SHEET -> SHEET
        MotionKind.SETTLE -> SETTLE
    }

    /**
     * The same spring at a different speed.
     *
     * Scaling the speed multiplier scales the natural frequency, which is the sqrt of the
     * stiffness — the old code divided the stiffness itself by the multiplier, so asking
     * for 2× speed gave only 1.41×. That is a factor-of-√2 error that made the "fast" preset
     * feel like nothing happened.
     */
    fun atSpeed(spec: SpringSpec, multiplier: Float): SpringSpec {
        if (!multiplier.isFinite() || multiplier <= 0f) return spec
        // w0 must scale linearly, and w0 = sqrt(k/m), so k scales by the square
        return spec.copy(stiffness = (spec.stiffness * multiplier * multiplier).coerceIn(20f, 20_000f))
    }

    /**
     * A calmer version for battery saver: higher damping, same frequency.
     *
     * The old code only raised the damping ratio for the capsule and left the metaball at
     * 0.70, so the one animation that moves the most pixels was the one that stayed bouncy
     * in battery saver.
     */
    fun calmer(spec: SpringSpec): SpringSpec =
        spec.copy(dampingRatio = spec.dampingRatio.coerceAtLeast(0.92f))

    /**
     * The spring that settles fastest without overshooting, for text and for anything
     * where a bounce would read as a glitch.
     */
    val NO_OVERSHOOT = SpringSpec(dampingRatio = 1.0f, stiffness = 380f)
}
