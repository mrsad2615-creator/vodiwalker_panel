package ir.hadaf.labs.vision

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/** One moving object. Positions are normalized to [0, 1] for every keyframe. */
data class TrackedObject(
    val path: List<Pair<Float, Float>>,
    val isTarget: Boolean,
)

/**
 * A tracking trial.
 *
 * [path] has one entry per animation frame group. The user interface advances the index with the
 * display clock; the runtime does not own animation. If the display drops frames, the object still
 * arrives at the stored position, so a slow device cannot change where the trial ends.
 */
data class TrackingTrial(
    val objects: List<TrackedObject>,
    val highlightMillis: Int,
    val movementMillis: Int,
) {
    val targetIndices: Set<Int>
        get() = objects.indices.filter { objects[it].isTarget }.toSet()

    val objectCount: Int get() = objects.size
}

/** The set of object indices the user selected. */
data class TrackingResponse(val selected: Set<Int>)

/**
 * Multiple object tracking.
 *
 * Targets are highlighted, then every object moves on a deterministic path. The user selects the
 * objects that were targets. A trial counts as correct only when the selection is exactly the
 * target set: selecting a distractor is an error even if every target was found.
 *
 * The runtime does not claim to measure attention capacity. It measures this tracking task.
 */
class TrackingRuntime : ExerciseRuntime<TrackingTrial, TrackingResponse>() {

    override val exerciseId: String = ExerciseCatalog.VISION_TRACKING
    override val laboratory: Laboratory = Laboratory.VISION
    override val supportsSignalDetection: Boolean = false

    override fun trialCount(difficulty: Int): Int = 16

    override fun responseDeadlineMillis(difficulty: Int): Int = 10_000

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): TrackingTrial {
        val targets = targetCount(difficulty)
        val objects = objectCount(difficulty)
        val speed = speedFor(difficulty)
        val paths = (0 until objects).map { randomPath(speed, random) }
        val targetIndices = random.sample((0 until objects).toList(), targets).toSet()
        val tracked = paths.mapIndexed { objectIndex, path ->
            TrackedObject(path = path, isTarget = objectIndex in targetIndices)
        }
        return TrackingTrial(
            objects = tracked,
            highlightMillis = 1_200,
            movementMillis = movementFor(difficulty),
        )
    }

    override fun score(
        stimulus: TrackingTrial,
        response: TrackingResponse?,
        latencyMicros: Long,
    ): TrialScore {
        val targets = stimulus.targetIndices
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = "tracking",
                setSize = stimulus.objectCount,
                errorType = "deadline",
            )
        }
        val hits = response.selected.count { it in targets }
        val wrong = response.selected.count { it !in targets }
        val missed = targets.size - hits
        val exact = wrong == 0 && missed == 0
        val outcome = if (exact) TrialOutcome.CORRECT else TrialOutcome.INCORRECT
        val errorType = when {
            exact -> null
            missed > 0 && wrong == 0 -> "missed_targets"
            missed == 0 && wrong > 0 -> "selected_distractor"
            else -> "mixed"
        }
        return TrialScore(
            outcome = outcome,
            condition = "tracking",
            setSize = stimulus.objectCount,
            selected = response.selected.isNotEmpty(),
            errorType = errorType,
            payload = "targets=${targets.sorted()};selected=${response.selected.sorted()};" +
                "hits=$hits;wrong=$wrong;missed=$missed",
        )
    }

    override fun describe(stimulus: TrackingTrial): String =
        "track(objects=${stimulus.objectCount},targets=${stimulus.targetIndices.size})"

    private fun randomPath(speed: Float, random: DeterministicRandom): List<Pair<Float, Float>> {
        var x = 0.15f + random.nextDouble().toFloat() * 0.7f
        var y = 0.15f + random.nextDouble().toFloat() * 0.7f
        var dx = (random.nextDouble().toFloat() - 0.5f) * 2f
        var dy = (random.nextDouble().toFloat() - 0.5f) * 2f
        val path = mutableListOf<Pair<Float, Float>>()
        // 120 keyframes is about 4 seconds at 30 frames per second, which the interface slows or
        // speeds to match the level.
        repeat(120) {
            x += dx * speed
            y += dy * speed
            if (x < 0.08f || x > 0.92f) {
                dx = -dx
                x = x.coerceIn(0.08f, 0.92f)
            }
            if (y < 0.08f || y > 0.92f) {
                dy = -dy
                y = y.coerceIn(0.08f, 0.92f)
            }
            path += x to y
        }
        return path
    }

    companion object {
        fun targetCount(difficulty: Int): Int = (2 + (difficulty - 1) / 3).coerceIn(2, 5)

        fun objectCount(difficulty: Int): Int = (6 + (difficulty - 1)).coerceIn(6, 14)

        fun speedFor(difficulty: Int): Float = 0.004f + (difficulty - 1) * 0.0009f

        fun movementFor(difficulty: Int): Int = 4_000 + (difficulty - 1) * 150
    }
}
