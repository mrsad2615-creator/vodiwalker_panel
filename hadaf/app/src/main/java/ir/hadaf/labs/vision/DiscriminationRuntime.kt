package ir.hadaf.labs.vision

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/**
 * Two orientation patches shown together.
 *
 * [differenceDegrees] is zero for a same pair. For a different pair it is small enough that the
 * decision needs attention: the value falls from 12 degrees at level 1 to 2 degrees at level 10.
 */
data class DiscriminationPair(
    val leftDegrees: Int,
    val rightDegrees: Int,
    val exposureMillis: Int,
)

/** True means "different". */
data class DiscriminationResponse(val different: Boolean)

/**
 * Visual discrimination of orientation.
 *
 * The pair is shown for a fixed exposure, then masked. A short exposure prevents a slow,
 * serial comparison and keeps the task perceptual rather than strategic.
 */
class DiscriminationRuntime : ExerciseRuntime<DiscriminationPair, DiscriminationResponse>() {

    override val exerciseId: String = ExerciseCatalog.VISION_DISCRIMINATION
    override val laboratory: Laboratory = Laboratory.VISION
    override val supportsSignalDetection: Boolean = true

    override fun trialCount(difficulty: Int): Int = 28

    override fun responseDeadlineMillis(difficulty: Int): Int = 3_000

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): DiscriminationPair {
        val half = if (index % 2 == 0) "different" else "same"
        val base = random.nextInt(0, 180)
        val delta = differenceFor(difficulty)
        val left = base
        val right = when (half) {
            "same" -> base
            else -> if (random.nextBoolean()) base + delta else base - delta
        }
        return DiscriminationPair(
            leftDegrees = normalize(left),
            rightDegrees = normalize(right),
            exposureMillis = exposureFor(difficulty),
        )
    }

    override fun score(
        stimulus: DiscriminationPair,
        response: DiscriminationResponse?,
        latencyMicros: Long,
    ): TrialScore {
        val actuallyDifferent = stimulus.leftDegrees != stimulus.rightDegrees
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = if (actuallyDifferent) "different" else "same",
                targetPresent = actuallyDifferent,
                errorType = "deadline",
            )
        }
        val outcome = when {
            actuallyDifferent && response.different -> TrialOutcome.HIT
            !actuallyDifferent && !response.different -> TrialOutcome.CORRECT_REJECTION
            actuallyDifferent -> TrialOutcome.MISS
            else -> TrialOutcome.FALSE_ALARM
        }
        return TrialScore(
            outcome = outcome,
            condition = if (actuallyDifferent) "different" else "same",
            targetPresent = actuallyDifferent,
            selected = response.different,
            errorType = if (outcome.isCorrect) null else "orientation_confusion",
            payload = "left=${stimulus.leftDegrees};right=${stimulus.rightDegrees}",
        )
    }

    override fun describe(stimulus: DiscriminationPair): String =
        "orient(left=${stimulus.leftDegrees},right=${stimulus.rightDegrees})"

    companion object {
        private val differences = intArrayOf(12, 10, 9, 8, 7, 6, 5, 4, 3, 2)
        private val exposures = intArrayOf(400, 360, 320, 290, 260, 230, 200, 180, 160, 140)

        fun differenceFor(difficulty: Int): Int =
            differences[(difficulty - 1).coerceIn(0, differences.lastIndex)]

        fun exposureFor(difficulty: Int): Int =
            exposures[(difficulty - 1).coerceIn(0, exposures.lastIndex)]

        private fun normalize(degrees: Int): Int = ((degrees % 180) + 180) % 180
    }
}
