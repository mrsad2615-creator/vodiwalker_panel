package ir.hadaf.labs.vision

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/**
 * One item of a search display.
 *
 * Coordinates are normalized to [0, 1] inside the display area. The user interface multiplies
 * them by the measured area, so the geometry is identical on every screen size and the trial can
 * be replayed from the stored payload.
 */
data class SearchItem(
    val x: Float,
    val y: Float,
    val rotationDegrees: Int,
    val isTargetFeature: Boolean,
)

/** A whole search display. [targetIndex] is the index of the single target, or -1 when absent. */
data class SearchDisplay(
    val items: List<SearchItem>,
    val targetIndex: Int,
) {
    val setSize: Int get() = items.size
    val targetPresent: Boolean get() = targetIndex >= 0
}

/** The user response: the index of the touched item, or null for "no target present". */
data class SearchResponse(val selectedIndex: Int?)

/**
 * Visual search with a feature-conjunction distractor set.
 *
 * Design, and why:
 *  - The target is the only item with a vertical orientation and the accent colour. Every
 *    distractor shares one feature with the target, which produces a genuine conjunction search
 *    instead of a pop-out that any user would find in one fixation.
 *  - Set size grows with the level: 6, 9, 12, 16, 20, 24, 28, 32, 36, 40.
 *  - The target is absent on one trial in five, which is what makes a false alarm possible and
 *    therefore what makes d-prime meaningful.
 *
 * The absent trials are what separate careful search from "touch something quickly".
 */
class VisualSearchRuntime : ExerciseRuntime<SearchDisplay, SearchResponse>() {

    override val exerciseId: String = ExerciseCatalog.VISION_SEARCH
    override val laboratory: Laboratory = Laboratory.VISION
    override val supportsSignalDetection: Boolean = true

    override fun trialCount(difficulty: Int): Int = 24

    override fun responseDeadlineMillis(difficulty: Int): Int = 6_000

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): SearchDisplay {
        val setSize = setSizeFor(difficulty)
        val targetPresent = index % 5 != 4
        val positions = scatteredPositions(setSize, random)
        val items = positions.mapIndexed { itemIndex, point ->
            SearchItem(
                x = point.first,
                y = point.second,
                rotationDegrees = random.nextInt(0, 180),
                isTargetFeature = false,
            )
        }.toMutableList()

        val targetIndex = if (targetPresent) {
            val slot = random.nextInt(setSize)
            items[slot] = items[slot].copy(rotationDegrees = 90, isTargetFeature = true)
            slot
        } else {
            -1
        }
        return SearchDisplay(items = items.toList(), targetIndex = targetIndex)
    }

    override fun score(
        stimulus: SearchDisplay,
        response: SearchResponse?,
        latencyMicros: Long,
    ): TrialScore {
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = conditionOf(stimulus),
                targetPresent = stimulus.targetPresent,
                setSize = stimulus.setSize,
                errorType = "deadline",
            )
        }
        val selectedSomething = response.selectedIndex != null
        val outcome = when {
            stimulus.targetPresent && response.selectedIndex == stimulus.targetIndex -> TrialOutcome.HIT
            stimulus.targetPresent -> TrialOutcome.MISS
            selectedSomething -> TrialOutcome.FALSE_ALARM
            else -> TrialOutcome.CORRECT_REJECTION
        }
        val errorType = when (outcome) {
            TrialOutcome.MISS -> if (response.selectedIndex != null) "wrong_item" else "nothing_selected"
            TrialOutcome.FALSE_ALARM -> "selected_without_target"
            else -> null
        }
        return TrialScore(
            outcome = outcome,
            condition = conditionOf(stimulus),
            targetPresent = stimulus.targetPresent,
            selected = selectedSomething,
            setSize = stimulus.setSize,
            errorType = errorType,
            payload = "target=${stimulus.targetIndex};size=${stimulus.setSize};" +
                "selected=${response.selectedIndex ?: "none"}",
        )
    }

    override fun describe(stimulus: SearchDisplay): String =
        "search(size=${stimulus.setSize},target=${stimulus.targetIndex})"

    private fun conditionOf(stimulus: SearchDisplay): String =
        if (stimulus.targetPresent) "target_present" else "target_absent"

    companion object {
        private val setSizes = intArrayOf(6, 9, 12, 16, 20, 24, 28, 32, 36, 40)

        fun setSizeFor(difficulty: Int): Int = setSizes[(difficulty - 1).coerceIn(0, setSizes.lastIndex)]

        /**
         * Least-distance sampling of item positions.
         *
         * Two items that overlap would make the display impossible instead of hard. The method
         * rejects a candidate that is closer than [minimumDistance] to an accepted point, and
         * falls back to the last candidate after a bounded number of attempts so that the call
         * cannot loop forever on a very large set size.
         */
        fun scatteredPositions(
            count: Int,
            random: DeterministicRandom,
            minimumDistance: Float = 0.11f,
        ): List<Pair<Float, Float>> {
            require(count > 0) { "count must be positive" }
            val accepted = mutableListOf<Pair<Float, Float>>()
            var attempts = 0
            while (accepted.size < count) {
                val candidate = 0.06f + random.nextDouble().toFloat() * 0.88f to
                    0.06f + random.nextDouble().toFloat() * 0.88f
                val farEnough = accepted.none { point ->
                    val dx = point.first - candidate.first
                    val dy = point.second - candidate.second
                    dx * dx + dy * dy < minimumDistance * minimumDistance
                }
                attempts += 1
                if (farEnough || attempts > count * 60) {
                    accepted += candidate
                    attempts = 0
                }
            }
            return accepted
        }
    }
}
