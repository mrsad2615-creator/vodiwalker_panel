package ir.hadaf.labs.brain

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialEventRecord
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/** One span trial: a list of digits to reproduce in order. */
data class SpanTrial(val digits: List<Int>) {
    val length: Int get() = digits.size
}

/** The digits the user entered, in order. */
data class SpanResponse(val entered: List<Int>)

/**
 * Adaptive sequence span.
 *
 * Standard ascending-staircase design: two trials at each length, length grows by one after two
 * correct trials, and the exercise stops after two consecutive failures. The stopping rule lives
 * in [shouldStopEarly], which the engine applies after every trial.
 *
 * Two failures in a row end the task, because the span estimate is then stable to within one item.
 * Continuing would add fatigue instead of information.
 */
class SequenceSpanRuntime : ExerciseRuntime<SpanTrial, SpanResponse>() {

    override val exerciseId: String = ExerciseCatalog.BRAIN_SEQUENCE
    override val laboratory: Laboratory = Laboratory.BRAIN

    override fun trialCount(difficulty: Int): Int = 16

    override fun responseDeadlineMillis(difficulty: Int): Int = 20_000

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): SpanTrial {
        val length = startingLength(difficulty) + index / 2
        val digits = mutableListOf<Int>()
        while (digits.size < length) {
            val candidate = random.nextInt(1, 10)
            // A repeated digit would make an order error indistinguishable from an item error.
            if (digits.none { it == candidate }) digits += candidate
        }
        return SpanTrial(digits = digits)
    }

    override fun score(
        stimulus: SpanTrial,
        response: SpanResponse?,
        latencyMicros: Long,
    ): TrialScore {
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = "span_${stimulus.length}",
                errorType = "deadline",
                payload = "target=${stimulus.digits}",
            )
        }
        val target = stimulus.digits
        val entered = response.entered
        val exact = entered == target
        val sameSet = entered.size == target.size && entered.toSet() == target.toSet()
        val errorType = when {
            exact -> null
            sameSet -> "order_error"
            entered.size != target.size -> "length_mismatch"
            else -> "item_error"
        }
        return TrialScore(
            outcome = if (exact) TrialOutcome.CORRECT else TrialOutcome.INCORRECT,
            condition = "span_${stimulus.length}",
            errorType = errorType,
            payload = "target=$target;entered=$entered",
        )
    }

    override fun describe(stimulus: SpanTrial): String = "span(len=${stimulus.length})"

    /**
     * Stops after two consecutive failures.
     *
     * The check reads the two most recent records only, so an interruption that excluded a trial
     * does not trigger the stop rule: an excluded trial is not a failure.
     */
    override fun shouldStopEarly(records: List<TrialEventRecord>): Boolean {
        val scored = records.filter { it.valid }
        if (scored.size < 2) return false
        return scored.takeLast(2).all { !it.outcome.isCorrect }
    }

    companion object {
        fun startingLength(difficulty: Int): Int = (3 + (difficulty - 1) / 3).coerceIn(3, 6)
    }
}
