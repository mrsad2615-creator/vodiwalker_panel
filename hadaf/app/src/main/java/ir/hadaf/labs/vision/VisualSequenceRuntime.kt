package ir.hadaf.labs.vision

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/**
 * A sequence of grid cells to reproduce, in order.
 *
 * [cells] holds indices into a 4 by 4 grid. [flashMillis] and [gapMillis] control presentation.
 */
data class VisualSequence(val cells: List<Int>, val flashMillis: Int, val gapMillis: Int) {
    val length: Int get() = cells.size
}

/** The cells the user touched, in the order of the touches. */
data class SequenceResponse(val pressed: List<Int>)

/**
 * Visual sequence recall on a 4 by 4 grid.
 *
 * Scoring separates two failures that learners need to tell apart:
 *  - item error: the reproduced list contains a cell that was not in the sequence
 *  - order error: every cell is correct but the order differs
 *
 * A trial is correct only when both the set and the order match.
 */
class VisualSequenceRuntime : ExerciseRuntime<VisualSequence, SequenceResponse>() {

    override val exerciseId: String = ExerciseCatalog.VISION_SEQUENCE
    override val laboratory: Laboratory = Laboratory.VISION

    override fun trialCount(difficulty: Int): Int = 12

    override fun responseDeadlineMillis(difficulty: Int): Int = 15_000

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): VisualSequence {
        val length = lengthFor(difficulty)
        val cells = mutableListOf<Int>()
        while (cells.size < length) {
            val candidate = random.nextInt(0, 16)
            // A repeated cell would turn an order error into an item error and confuse the score.
            if (cells.none { it == candidate }) cells += candidate
        }
        return VisualSequence(
            cells = cells,
            flashMillis = flashFor(difficulty),
            gapMillis = 220,
        )
    }

    override fun score(
        stimulus: VisualSequence,
        response: SequenceResponse?,
        latencyMicros: Long,
    ): TrialScore {
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = "length_${stimulus.length}",
                errorType = "deadline",
                payload = "sequence=${stimulus.cells}",
            )
        }
        val target = stimulus.cells
        val produced = response.pressed
        val exact = produced == target
        val sameSet = produced.size == target.size && produced.toSet() == target.toSet()
        val errorType = when {
            exact -> null
            sameSet -> "order_error"
            produced.size != target.size -> "length_mismatch"
            else -> "item_error"
        }
        return TrialScore(
            outcome = if (exact) TrialOutcome.CORRECT else TrialOutcome.INCORRECT,
            condition = "length_${stimulus.length}",
            errorType = errorType,
            payload = "sequence=$target;produced=$produced",
        )
    }

    override fun describe(stimulus: VisualSequence): String =
        "sequence(len=${stimulus.length})"

    companion object {
        fun lengthFor(difficulty: Int): Int = (3 + (difficulty - 1) / 2).coerceIn(3, 8)

        fun flashFor(difficulty: Int): Int = (620 - (difficulty - 1) * 35).coerceAtLeast(320)
    }
}
