package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.max

/**
 * Choreography: the order and overlap of several animations that belong together.
 *
 * Every animation in this project has been authored one at a time. That is why a screen
 * transition currently fades one element, moves another, and scales a third all starting at
 * the same millisecond — technically synchronized, and it reads as a scene change rather
 * than as a gesture.
 *
 * Two things make a set of animations read as one thing:
 *
 *  * **Stagger** — successive elements start a few dozen milliseconds apart. Simultaneous
 *    is read as a single object; staggered is read as a group arriving in order.
 *  * **Overlap** — the next element starts before the previous has finished. Waiting for a
 *    full finish before starting the next is what makes a sequence feel slow even when
 *    every individual duration is short.
 *
 * This module is pure timing arithmetic: given a list of steps it answers "what is this
 * step's local progress at time t". It does not know what any step animates.
 */
object Orchestration {

    /** One animation in a sequence. */
    data class Step(
        val name: String,
        /** Milliseconds from the sequence's start until this step begins. */
        val startMs: Int,
        /** How long this step runs, once it begins. */
        val durationMs: Int,
        /** The curve this step uses; see [Easing]. */
        val curve: (Float) -> Float = Easing.standardEasing::invoke
    ) {
        init {
            require(startMs >= 0) { "$name: startMs must be >= 0, was $startMs" }
            require(durationMs > 0) { "$name: durationMs must be > 0, was $durationMs" }
        }

        val endMs: Int get() = startMs + durationMs

        /** The step's local progress at an absolute sequence time. */
        fun progressAt(elapsedMs: Long): Float =
            Easing.progress(elapsedMs - startMs, durationMs)

        /** The eased output at an absolute sequence time. */
        fun valueAt(elapsedMs: Long): Float = curve(progressAt(elapsedMs))

        /** True before the step has begun. */
        fun isPending(elapsedMs: Long): Boolean = elapsedMs < startMs

        /** True once the step has run to completion. */
        fun isComplete(elapsedMs: Long): Boolean = elapsedMs >= endMs

        /** The global progress including the step's own delay, for a progress bar. */
        fun overallProgressAt(elapsedMs: Long): Float {
            val total = max(1, endMs)
            return (elapsedMs.toFloat() / total).coerceIn(0f, 1f)
        }
    }

    /** A whole sequence. */
    data class Sequence(val name: String, val steps: List<Step>) {
        init {
            require(steps.isNotEmpty()) { "$name: a sequence needs at least one step" }
            require(steps.map { it.name }.toSet().size == steps.size) {
                "$name: step names must be unique"
            }
        }

        /** When the last step finishes. */
        val totalMs: Int get() = steps.maxOf { it.endMs }

        /** The first step's start, which is usually zero. */
        val firstStartMs: Int get() = steps.minOf { it.startMs }

        /** Looks a step up by name. */
        fun step(name: String): Step? = steps.firstOrNull { it.name == name }

        /** Every step's eased value at a time, keyed by name. */
        fun valuesAt(elapsedMs: Long): Map<String, Float> =
            steps.associate { it.name to it.valueAt(elapsedMs) }

        /**
         * The names of the steps running at a given time.
         *
         * Useful for assertions: "at 200 ms exactly three of the five are in flight" is a
         * property a choreography can actually be tested against.
         */
        fun activeAt(elapsedMs: Long): List<String> =
            steps.filter { elapsedMs >= it.startMs && elapsedMs < it.endMs }.map { it.name }

        /** The overlap between two steps in milliseconds; negative means a gap. */
        fun overlapMs(a: String, b: String): Int? {
            val first = step(a) ?: return null
            val second = step(b) ?: return null
            val earlier = if (first.startMs <= second.startMs) first else second
            val later = if (earlier === first) second else first
            return earlier.endMs - later.startMs
        }

        /** The fraction of the sequence that is spent with more than one step running. */
        fun concurrentFraction(): Float {
            if (totalMs <= 0) return 0f
            var busy = 0
            for (ms in 0 until totalMs) {
                if (activeAt(ms.toLong()).size > 1) busy++
            }
            return busy.toFloat() / totalMs
        }

        /** True once every step has finished. */
        fun isComplete(elapsedMs: Long): Boolean = elapsedMs >= totalMs
    }

    /**
     * Builds a staggered run.
     *
     * Each element starts [staggerMs] after the previous one. The stagger is subtracted from
     * the following step's duration implicitly by [overlapFraction]: a chain where each step
     * waits for the previous to finish has a stagger equal to the previous duration, which is
     * the slowest possible arrangement.
     */
    fun stagger(
        names: List<String>,
        durationMs: Int,
        staggerMs: Int,
        curve: (Float) -> Float = Easing.decelerate::invoke
    ): Sequence {
        require(names.isNotEmpty()) { "stagger needs at least one element" }
        require(durationMs > 0) { "durationMs must be positive" }
        require(staggerMs >= 0) { "staggerMs must not be negative" }
        return Sequence(
            "stagger",
            names.mapIndexed { i, name ->
                Step(name, i * staggerMs, durationMs, curve)
            }
        )
    }

    /**
     * Builds a sequence where each step starts when the previous one is
     * [overlapFraction] of the way through its own run.
     *
     * `0.0` is a strict waterfall — each waits for a full finish — and `1.0` is fully
     * simultaneous. Real choreography sits between 0.25 and 0.5, which is the difference
     * between a sequence that drags and one that flows.
     */
    fun overlapping(
        names: List<String>,
        durationMs: Int,
        overlapFraction: Float,
        curve: (Float) -> Float = Easing.standardEasing::invoke
    ): Sequence {
        require(names.isNotEmpty()) { "overlapping needs at least one element" }
        require(durationMs > 0) { "durationMs must be positive" }
        val f = overlapFraction.coerceIn(0f, 1f)
        // Advance is the *gap* between starts, so it is the complement of the overlap:
        // at f = 1 every step starts together and advance is zero, at f = 0 each one waits
        // for a full finish. Writing `duration * f` here inverted the parameter, which the
        // waterfall and simultaneous tests caught.
        val advance = (durationMs * (1f - f)).toInt()
        return Sequence(
            "overlapping",
            names.mapIndexed { i, name ->
                Step(name, i * advance, durationMs, curve)
            }
        )
    }

    /**
     * A fade-through-motion transition, which is the standard screen change.
     *
     * Three steps on purpose: the outgoing content fades first and quickly, the incoming
     * content follows, and the background shift runs across the whole thing so that the two
     * fades sit on top of something continuous rather than on a discontinuity.
     */
    fun screenChange(
        outgoing: String = "outgoing",
        incoming: String = "incoming",
        scrim: String = "scrim",
        outgoingMs: Int = 90,
        incomingMs: Int = 210,
        totalMs: Int = 300
    ): Sequence = Sequence(
        "screenChange",
        listOf(
            Step(outgoing, startMs = 0, durationMs = outgoingMs, curve = Easing.accelerate::invoke),
            Step(scrim, startMs = 0, durationMs = totalMs, curve = Easing.standardBoth::invoke),
            Step(incoming, startMs = outgoingMs / 2, durationMs = incomingMs, curve = Easing.decelerate::invoke)
        )
    )

    /**
     * A press-then-release on a single element: down fast, up slower with a small overshoot.
     *
     * The asymmetry is the point. A press that takes as long to return as it did to arrive
     * feels like a toggle rather than a button.
     */
    fun press(
        name: String = "press",
        downMs: Int = 90,
        upMs: Int = 220
    ): Sequence = Sequence(
        "press",
        listOf(
            Step("down", 0, downMs, Easing.accelerate::invoke),
            Step("up", downMs, upMs, Easing::backOut)
        )
    )

    /** Looks for a step that starts before every other step has finished, which is normal —
     * but reports the case where a step starts before the first one has moved at all,
     * because that produces two animations starting from rest together. */
    fun simultaneousStarts(sequence: Sequence): Map<Int, List<String>> =
        sequence.steps.groupBy { it.startMs }.filterValues { it.size > 1 }
            .mapValues { (_, steps) -> steps.map { it.name } }

    /**
     * The recommended stagger for a group of [count] items.
     *
     * A fixed stagger cannot be right for both four items and twenty: with a 40 ms stagger
     * the tenth item starts at 360 ms, after the first has finished. Total time is held
     * roughly constant and the stagger is derived from it.
     */
    fun recommendedStaggerMs(count: Int, targetTotalMs: Int = 420, perItemMs: Int = 180): Int {
        if (count <= 1) return 0
        val spare = max(0, targetTotalMs - perItemMs)
        return (spare / (count - 1)).coerceIn(0, 80)
    }

    /**
     * Whether a sequence can be reversed and still read as the same gesture.
     *
     * Only true when the steps are symmetric in start and duration — otherwise the reverse
     * is a different animation, and playing it will look wrong rather than backwards.
     */
    fun isReversible(sequence: Sequence): Boolean {
        // The first version of this asked every step to hug both ends of the sequence,
        // which no sequence with more than one step can satisfy — it was a slip of the
        // algebra, not a tolerance choice. The real test is that reflecting a step through
        // the sequence's midpoint lands on a step that already exists.
        val total = sequence.totalMs
        fun mirrorOf(startMs: Int, durationMs: Int) = total - startMs - durationMs
        return sequence.steps.all { step ->
            sequence.steps.any { other ->
                mirrorOf(step.startMs, step.durationMs) == other.startMs &&
                    other.durationMs == step.durationMs
            }
        }
    }
}
