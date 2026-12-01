package ir.hadaf.labs.brain

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/** A flanker array. [congruent] is true when every arrow points the same way. */
data class FlankerTrial(
    val centreDirection: Int,
    val congruent: Boolean,
    val flankerCount: Int,
)

/** The direction the user chose: -1 for left, +1 for right. */
data class FlankerResponse(val direction: Int)

/**
 * Eriksen flanker task.
 *
 * The conflict cost (incongruent median time minus congruent median time) is the primary measure.
 * Accuracy alone hides the effort of resolving conflict, and speed alone hides the errors that
 * conflict causes.
 */
class FlankerRuntime : ExerciseRuntime<FlankerTrial, FlankerResponse>() {

    override val exerciseId: String = ExerciseCatalog.BRAIN_FLANKER
    override val laboratory: Laboratory = Laboratory.BRAIN

    override fun trialCount(difficulty: Int): Int = 32

    override fun responseDeadlineMillis(difficulty: Int): Int = 2_200

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): FlankerTrial {
        val centre = if (random.nextBoolean()) -1 else 1
        val congruent = index % 2 == 0
        return FlankerTrial(
            centreDirection = centre,
            congruent = congruent,
            flankerCount = flankerCount(difficulty),
        )
    }

    override fun score(
        stimulus: FlankerTrial,
        response: FlankerResponse?,
        latencyMicros: Long,
    ): TrialScore {
        val condition = if (stimulus.congruent) "congruent" else "incongruent"
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = condition,
                errorType = "deadline",
            )
        }
        val correct = response.direction == stimulus.centreDirection
        return TrialScore(
            outcome = if (correct) TrialOutcome.CORRECT else TrialOutcome.INCORRECT,
            condition = condition,
            errorType = if (correct) null else "wrong_direction",
            payload = "centre=${stimulus.centreDirection};answer=${response.direction}",
        )
    }

    override fun describe(stimulus: FlankerTrial): String =
        "flanker(centre=${stimulus.centreDirection},congruent=${stimulus.congruent})"

    companion object {
        fun flankerCount(difficulty: Int): Int = (2 + (difficulty - 1) / 3).coerceIn(2, 4)
    }
}
