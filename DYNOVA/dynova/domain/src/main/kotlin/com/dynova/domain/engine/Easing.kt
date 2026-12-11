package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.pow

/**
 * Easing curves, specified rather than approximated.
 *
 * The app animates with three motions that were all written as springs — which is right for
 * things that are being moved and wrong for everything else. A spring has no notion of
 * arriving at a time; it settles when it settles. That is the correct model for a capsule
 * that was flung, and the wrong one for a sheet that must be out of the way before a screen
 * reader reads the next line, or for a fade that should be perceptually linear.
 *
 * This module is the other half: curves with a defined duration and a defined shape.
 *
 * The two that matter most are here for opposite reasons.
 *
 * [cubicBezier] is general, and [Material]'s standard curves are particular cases of it.
 * [standardEasing] and [decelerate] are what nearly everything should use.
 *
 * The unusual one is [smoothstep] and its relatives. A smoothstep is *not* the same as a
 * bezier that looks similar: its derivative is zero at both ends, which means an object
 * moved by it has no visible start or stop. For a satellite view that follows a finger that
 * is wrong; for a card that appears it is exactly right.
 */
object Easing {

    /**
     * A cubic Bézier easing curve, as the two control points after `(0,0)` and before
     * `(1,1)`.
     *
     * Evaluated by solving for the parameter at a given x rather than by sampling, because a
     * sampled curve is either wrong between samples or far too expensive.
     */
    data class CubicBezier(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {

        init {
            require(x1 in 0f..1f && x2 in 0f..1f) {
                "control x must lie in 0..1 or the curve is not a function: $x1, $x2"
            }
        }

        private fun bezier(t: Float, p1: Float, p2: Float): Float {
            val u = 1f - t
            return 3f * u * u * t * p1 + 3f * u * t * t * p2 + t * t * t
        }

        private fun derivative(t: Float, p1: Float, p2: Float): Float {
            val u = 1f - t
            return 3f * u * u * p1 + 6f * u * t * (p2 - p1) + 3f * t * t * (1f - p2)
        }

        /**
         * The parameter at which the curve's x equals [x], by Newton's method with a
         * bisection fallback.
         *
         * Newton alone diverges on near-vertical curves — `ease-in` is one — so the
         * fallback is not optional.
         */
        fun solveT(x: Float): Float {
            val target = x.coerceIn(0f, 1f)
            var t = target
            repeat(8) {
                val current = bezier(t, x1, x2)
                val error = current - target
                if (abs(error) < 1e-5f) return t
                val d = derivative(t, x1, x2)
                if (abs(d) < 1e-6f) return@repeat
                t -= error / d
            }
            // bisection to finish
            var lo = 0f
            var hi = 1f
            repeat(24) {
                t = (lo + hi) / 2f
                val current = bezier(t, x1, x2)
                if (abs(current - target) < 1e-5f) return t
                if (current < target) lo = t else hi = t
            }
            return t
        }

        /** The eased value at progress [x]. */
        operator fun invoke(x: Float): Float {
            if (x <= 0f) return 0f
            if (x >= 1f) return 1f
            return bezier(solveT(x), y1, y2)
        }
    }

    /**
     * A straight line.
     *
     * Not a cop-out: an opacity crossfade that is eased looks like it hesitates, because
     * alpha is already perceived non-linearly by the eye. Where a curve is genuinely wrong,
     * saying so is better than picking one that is merely close.
     */
    val linear = CubicBezier(0f, 0f, 1f, 1f)

    /** The standard curve for something that moves while staying on screen. */
    val standardEasing = CubicBezier(0.2f, 0f, 0f, 1f)

    /** For something arriving: fast out of the gate, long tail. */
    val decelerate = CubicBezier(0f, 0f, 0f, 1f)

    /** For something leaving: slow start, then gone. */
    val accelerate = CubicBezier(0.3f, 0f, 1f, 1f)

    /** Symmetric, for a thing that goes and comes back. */
    val standardBoth = CubicBezier(0.4f, 0f, 0.2f, 1f)

    /** For a large surface entering: it must not appear to lurch. */
    val emphasizedDecelerate = CubicBezier(0.05f, 0.7f, 0.1f, 1f)

    /** For a large surface leaving. */
    val emphasizedAccelerate = CubicBezier(0.3f, 0f, 0.8f, 0.15f)

    /**
     * The smoothstep family, whose derivative is zero at both ends.
     *
     * Used where a value must not appear to start or stop — the island's breathe, a
     * crossfade, a colour shift. Not used for a drag, where zero derivative at the finger
     * feels like lag.
     */
    fun smoothstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** A smoother smoothstep, derivable twice at the ends. */
    fun smootherstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * x * (x * (x * 6f - 15f) + 10f)
    }

    /** The inverse of [smoothstep]: the t at which the output is [y]. */
    fun inverseSmoothstep(y: Float): Float {
        val v = y.coerceIn(0f, 1f)
        // solve 3t² − 2t³ = v by bisection; the function is monotonic so this is exact
        // to the iteration count and has no branch cases
        var lo = 0f
        var hi = 1f
        repeat(30) {
            val mid = (lo + hi) / 2f
            if (smoothstep(mid) < v) lo = mid else hi = mid
        }
        return (lo + hi) / 2f
    }

    /** Quadratic ease-in: slow, then fast. */
    fun easeIn(t: Float): Float = t.coerceIn(0f, 1f).pow(2)

    /** Quadratic ease-out: fast, then slow. */
    fun easeOut(t: Float): Float {
        val x = 1f - t.coerceIn(0f, 1f)
        return 1f - x * x
    }

    /** Cubic ease-out, a slightly longer tail than the quadratic. */
    fun cubicOut(t: Float): Float {
        val x = 1f - t.coerceIn(0f, 1f)
        return 1f - x * x * x
    }

    /** Cubic ease-in-out. */
    fun easeInOut(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
    }

    /**
     * An elastic overshoot, for a one-shot that should feel physical.
     *
     * Not for anything that has to stop dead — an overshoot on a sheet's edge reads as a
     * bug rather than as a bounce.
     */
    fun elasticOut(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        if (x == 0f) return 0f
        if (x == 1f) return 1f
        val c4 = (2.0 * Math.PI / 3.0).toFloat()
        return (2f.pow(-10f * x) * kotlin.math.sin((x * 10f - 0.75f) * c4) + 1f)
    }

    /** A single decaying overshoot, gentler than [elasticOut]. */
    fun backOut(t: Float, overshoot: Float = 1.70158f): Float {
        val x = t.coerceIn(0f, 1f) - 1f
        return 1f + (overshoot + 1f) * x * x * x + overshoot * x * x
    }

    /**
     * A bounce on landing.
     *
     * Only for something that has fallen — the island's arrival bloom uses it. A bounce on
     * an element that slid in horizontally is a category error, because nothing fell.
     */
    fun bounceOut(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        val n1 = 7.5625f
        val d1 = 2.75f
        return when {
            x < 1f / d1 -> n1 * x * x
            x < 2f / d1 -> {
                val y = x - 1.5f / d1
                n1 * y * y + 0.75f
            }
            x < 2.5f / d1 -> {
                val y = x - 2.25f / d1
                n1 * y * y + 0.9375f
            }
            else -> {
                val y = x - 2.625f / d1
                n1 * y * y + 0.984375f
            }
        }
    }

    /**
     * The duration a distance should take, all else equal.
     *
     * A 20 dp move and a 400 dp move that take the same time cannot both look right: the
     * short one crawls and the long one teleports. Duration scales with distance, but
     * sub-linearly, because a long move is allowed to be faster per unit.
     */
    fun durationForDistanceDp(
        distanceDp: Float,
        baseDp: Float = 200f,
        baseMs: Int = 300,
        minimumMs: Int = 120,
        maximumMs: Int = 600
    ): Int {
        if (distanceDp <= 0f) return minimumMs
        val scale = (distanceDp / baseDp).pow(0.5f)
        return (baseMs * scale).toInt().coerceIn(minimumMs, maximumMs)
    }

    /**
     * Progress through a duration, clamped.
     *
     * A helper rather than four copies of `(now - start) / duration`.
     */
    fun progress(elapsedMs: Long, durationMs: Int): Float {
        if (durationMs <= 0) return 1f
        if (elapsedMs <= 0) return 0f
        if (elapsedMs >= durationMs) return 1f
        return elapsedMs.toFloat() / durationMs
    }

    /**
     * Whether a curve is monotonic, which every easing for a positional animation must be.
     *
     * Checked by sampling rather than by analysis: a bezier with y control points outside
     * 0..1 can overshoot, and an overshoot is only acceptable on a chosen few curves.
     */
    fun isMonotonic(curve: (Float) -> Float, samples: Int = 256): Boolean {
        var previous = curve(0f)
        for (i in 1..samples) {
            val value = curve(i.toFloat() / samples)
            if (value < previous - 1e-5f) return false
            previous = value
        }
        return true
    }

    /** The peak value a curve reaches, which is how an overshoot is measured. */
    fun peak(curve: (Float) -> Float, samples: Int = 512): Float {
        var best = Float.NEGATIVE_INFINITY
        for (i in 0..samples) {
            val value = curve(i.toFloat() / samples)
            if (value > best) best = value
        }
        return best
    }
}
