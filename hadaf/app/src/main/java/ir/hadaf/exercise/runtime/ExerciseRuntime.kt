package ir.hadaf.exercise.runtime

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory

/**
 * The contract between the session engine and one exercise.
 *
 * An implementation generates stimuli and scores responses. It does not know about Android, the
 * database, or the screen. That separation is what allows every exercise to be unit tested with
 * a [ir.hadaf.core.time.ManualClock] and a fixed seed.
 *
 * @param S the stimulus type, produced by [generate]
 * @param R the response type, produced by the user interface
 */
abstract class ExerciseRuntime<S : Any, R : Any> {

    /** Stable identifier, stored in the database. Never change an existing value. */
    abstract val exerciseId: String

    abstract val laboratory: Laboratory

    /** The number of scored trials for this difficulty level. */
    abstract fun trialCount(difficulty: Int): Int

    /** The per-trial response deadline in milliseconds. Zero means "no deadline". */
    abstract fun responseDeadlineMillis(difficulty: Int): Int

    /**
     * Produces the stimulus for trial [index].
     *
     * The method must be deterministic for a given ([index], [difficulty], [random]) triple.
     * It must not read the clock: the engine owns time.
     */
    abstract fun generate(index: Int, difficulty: Int, random: DeterministicRandom): S

    /** Scores a response. [latencyMicros] is measured by the engine, not by the runtime. */
    abstract fun score(stimulus: S, response: R?, latencyMicros: Long): TrialScore

    /** A short machine-readable description of the stimulus, stored with the raw event. */
    open fun describe(stimulus: S): String = stimulus.toString()

    /** True when the exercise has a noise condition and can produce d-prime. */
    open val supportsSignalDetection: Boolean = false

    /** The lower and upper bounds of a legal difficulty level. */
    open val difficultyRange: IntRange = 1..10

    /**
     * True when the exercise must end before the planned trial count.
     *
     * The adaptive span exercises use this hook: they stop after two consecutive failures, which is
     * the standard stopping rule for a span task. The engine owns the decision to stop; the runtime
     * only reports the condition.
     */
    open fun shouldStopEarly(records: List<TrialEventRecord>): Boolean = false
}

/** The scoring result of one trial. */
data class TrialScore(
    val outcome: TrialOutcome,
    val condition: String,
    val targetPresent: Boolean? = null,
    val selected: Boolean? = null,
    val setSize: Int? = null,
    val errorType: String? = null,
    val payload: String? = null,
)
