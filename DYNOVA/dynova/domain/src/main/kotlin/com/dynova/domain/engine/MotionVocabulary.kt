package com.dynova.domain.engine

import kotlin.math.roundToInt

/**
 * The vocabulary of motion: what a piece of animation is *for*.
 *
 * Distinct from [MotionKind], which names the object that moves — a capsule, a metaball, a
 * sheet — and is what a spring is chosen for. This names the intent, which is what a curve
 * and a duration are chosen for. A capsule arriving (ENTER) and a capsule leaving (EXIT)
 * are the same kind and opposite intents, and they need different curves.
 *
 * This lived in the Compose token file, which meant it could not be tested — the token file
 * needs the Compose runtime, and the engine does not. More importantly it was in the wrong
 * place: "an entrance decelerates and an exit accelerates" is a rule about animation, not
 * about colours or fonts, and it should be provable without a rendering surface.
 *
 * It is also the fix for a real problem. Every animation in the project was a spring,
 * because a spring was the only thing the token file offered. A spring is right for
 * something that was thrown and wrong for everything with a deadline.
 */
enum class MotionIntent {
    /** Something arriving on screen. */
    ENTER,

    /** Something leaving. */
    EXIT,

    /** Something moving while staying on screen. */
    MOVE,

    /** Something changing size, which reads as the same object transforming. */
    RESIZE,

    /** Pure opacity, where the curve is nearly irrelevant and the duration is not. */
    FADE,

    /** A group of the above, which needs a sequence rather than a single curve. */
    CHOREOGRAPHED;

    /**
     * The default curve for this kind.
     *
     * `ENTER` decelerates and `EXIT` accelerates. That asymmetry is what makes a transition
     * read as a replacement rather than as a crossfade: the outgoing thing leaves quickly
     * and the incoming one arrives deliberately, and the eye reads the deliberate arrival
     * as the thing that now exists.
     */
    val curve: Easing.CubicBezier
        get() = when (this) {
            ENTER -> Easing.emphasizedDecelerate
            EXIT -> Easing.emphasizedAccelerate
            MOVE -> Easing.standardEasing
            RESIZE -> Easing.standardEasing
            FADE -> Easing.linear
            CHOREOGRAPHED -> Easing.standardBoth
        }

    /**
     * The multiple of the base duration this kind takes.
     *
     * An entrance is allowed to be slower than a move because nothing is waiting for it; an
     * exit is faster because something else is about to happen and the old content is in
     * the way.
     */
    val durationFactor: Float
        get() = when (this) {
            ENTER -> 1.4f
            EXIT -> 0.55f
            MOVE, RESIZE -> 1f
            FADE -> 0.4f
            CHOREOGRAPHED -> 1.7f
        }

    /** True for kinds whose curve must be monotonic, which is all of them but none by
     * accident: an entrance that overshoots its own end position looks like a mistake. */
    val requiresMonotonicCurve: Boolean get() = true
}

/**
 * Resolves motion settings into curves and durations.
 *
 * A pure value object so the resolution can be tested without a display, the same way the
 * effect layer is.
 */
data class MotionProfile(
    /** >1 means slower, the same convention as the speed preset. */
    val speedMultiplier: Float = 1f,
    /** Base duration for a move, in milliseconds, before the speed multiplier. */
    val baseMs: Int = 220,
    /** The accessibility setting. */
    val reducedMotion: Boolean = false,
    /** The battery setting, which reduces ambient motion rather than transitions. */
    val batterySaver: Boolean = false
) {
    /**
     * The curve for a kind of motion.
     *
     * Under reduced motion every kind gets a smoothstep, which has a zero derivative at
     * both ends. That is not the same as a shortened animation: the motion still completes,
     * it just has no perceptible start or stop, which is what actually triggers motion
     * sickness. The old approach — shortening durations — left every transition happening,
     * only too fast to follow.
     */
    fun curveFor(kind: MotionIntent): (Float) -> Float =
        if (reducedMotion) Easing::smoothstep else kind.curve::invoke

    /** The duration for a kind, honouring the speed multiplier and a floor per kind. */
    fun durationFor(kind: MotionIntent): Int {
        val scaled = baseMs * kind.durationFactor * speedMultiplier
        val floor = when (kind) {
            MotionIntent.EXIT -> 70
            MotionIntent.FADE -> 55
            else -> 110
        }
        return scaled.roundToInt().coerceAtLeast(floor)
    }

    /**
     * The stagger between successive items of a group.
     *
     * Zero under reduced motion: a stagger is a sequence of arrivals, and someone who has
     * asked for no motion wants the content present rather than present in order.
     */
    fun staggerFor(count: Int, maximumMs: Int = 40): Int =
        if (reducedMotion || count <= 1) 0
        else minOf(maximumMs, Orchestration.recommendedStaggerMs(count))

    /** The standard screen change, timed from this profile. */
    fun screenChangeSequence(): Orchestration.Sequence = Orchestration.screenChange(
        outgoingMs = durationFor(MotionIntent.EXIT),
        incomingMs = durationFor(MotionIntent.ENTER),
        totalMs = durationFor(MotionIntent.CHOREOGRAPHED)
    )

    /**
     * True when ambient motion should run at all.
     *
     * Ambient decoration — the sweep, the breathe, the drifting rim — is the first thing to
     * go when the battery is low, and the first thing to go when motion is unwelcome. It is
     * distinct from transitions, which still have to happen for the interface to function.
     */
    val allowsAmbient: Boolean get() = !reducedMotion && !batterySaver

    /** The duration scaled by distance, for a motion that covers a real distance. */
    fun durationForDistance(distanceDp: Float): Int =
        Easing.durationForDistanceDp(
            distanceDp = distanceDp,
            baseMs = (baseMs * speedMultiplier).toInt(),
            minimumMs = if (reducedMotion) 60 else 120,
            maximumMs = (600 * speedMultiplier).toInt()
        )

    companion object {
        /** The default profile, for a device with no settings yet. */
        val Default = MotionProfile()

        /**
         * Builds a profile from the three settings that actually affect motion.
         *
         * One function rather than three constructors, because the three are not
         * independent: battery saver and reduced motion both quieten the ambient layer and
         * only reduced motion changes the curves.
         */
        fun fromSettings(
            speedMultiplier: Float,
            batterySaver: Boolean,
            reducedMotion: Boolean
        ): MotionProfile = MotionProfile(
            speedMultiplier = speedMultiplier.coerceIn(0.5f, 3f),
            reducedMotion = reducedMotion,
            batterySaver = batterySaver
        )
    }
}
