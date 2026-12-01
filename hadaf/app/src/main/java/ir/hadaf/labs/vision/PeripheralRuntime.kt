package ir.hadaf.labs.vision

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/**
 * A peripheral trial.
 *
 * [angleDegrees] places the stimulus around the fixation marker. [eccentricity] is the normalized
 * distance from the fixation point, from 0.2 (close) to 0.48 (near the edge).
 */
data class PeripheralTrial(
    val present: Boolean,
    val angleDegrees: Int,
    val eccentricity: Float,
    val sizePx: Int,
    val exposureMillis: Int,
)

/** True means "I saw something". */
data class PeripheralResponse(val seen: Boolean)

/**
 * Peripheral detection.
 *
 * A target appears away from the centre for a short exposure, then the screen is masked. The user
 * answers yes or no.
 *
 * Honest limitation: the device cannot verify that the eyes stayed on the fixation marker. The
 * instruction asks for fixation, and the mask limits the chance to look around, but HADAF does not
 * claim to measure eye position. This is stated on the exercise screen and in the scientific
 * library.
 */
class PeripheralRuntime : ExerciseRuntime<PeripheralTrial, PeripheralResponse>() {

    override val exerciseId: String = ExerciseCatalog.VISION_PERIPHERAL
    override val laboratory: Laboratory = Laboratory.VISION
    override val supportsSignalDetection: Boolean = true

    override fun trialCount(difficulty: Int): Int = 30

    override fun responseDeadlineMillis(difficulty: Int): Int = 2_500

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): PeripheralTrial {
        val present = index % 4 != 3
        return PeripheralTrial(
            present = present,
            angleDegrees = random.nextInt(0, 360),
            eccentricity = eccentricityFor(difficulty),
            sizePx = sizeFor(difficulty),
            exposureMillis = exposureFor(difficulty),
        )
    }

    override fun score(
        stimulus: PeripheralTrial,
        response: PeripheralResponse?,
        latencyMicros: Long,
    ): TrialScore {
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = if (stimulus.present) "present" else "absent",
                targetPresent = stimulus.present,
                errorType = "deadline",
            )
        }
        val outcome = when {
            stimulus.present && response.seen -> TrialOutcome.HIT
            stimulus.present -> TrialOutcome.MISS
            response.seen -> TrialOutcome.FALSE_ALARM
            else -> TrialOutcome.CORRECT_REJECTION
        }
        return TrialScore(
            outcome = outcome,
            condition = if (stimulus.present) "present" else "absent",
            targetPresent = stimulus.present,
            selected = response.seen,
            errorType = if (outcome.isCorrect) null else "detection",
            payload = "angle=${stimulus.angleDegrees};ecc=${stimulus.eccentricity}",
        )
    }

    override fun describe(stimulus: PeripheralTrial): String =
        "peripheral(present=${stimulus.present},angle=${stimulus.angleDegrees})"

    companion object {
        fun eccentricityFor(difficulty: Int): Float =
            (0.20f + (difficulty - 1) * 0.029f).coerceAtMost(0.48f)

        fun sizeFor(difficulty: Int): Int = (28 - (difficulty - 1) * 1.4f).toInt().coerceAtLeast(12)

        fun exposureFor(difficulty: Int): Int = (180 - (difficulty - 1) * 12).coerceAtLeast(60)
    }
}
