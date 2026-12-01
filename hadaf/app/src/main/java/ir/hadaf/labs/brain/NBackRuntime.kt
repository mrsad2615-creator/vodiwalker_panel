package ir.hadaf.labs.brain

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/**
 * One n-back trial.
 *
 * [item] is a letter. [isMatch] is true when the item equals the item n steps back.
 */
data class NBackTrial(
    val item: String,
    val n: Int,
    val isMatch: Boolean,
    val stimulusMillis: Int,
    val responseMillis: Int,
    val history: List<String>,
)

/** True means "this item matches the item n steps back". */
data class NBackResponse(val match: Boolean)

/**
 * Working memory updating (n-back).
 *
 * Design decisions that matter for measurement:
 *  - [n] comes from the level, not from performance inside one session. Changing n mid-session
 *    would make the session's d-prime meaningless.
 *  - No lure appears: every non-match trial differs from the item n steps back. Without this
 *    control, a "match" answer to a lure would be an item-recognition success and a working-memory
 *    failure at the same time, and the score would mix two abilities.
 *  - The match rate is one trial in three, which keeps the response bias inside the range where
 *    d-prime is informative.
 *
 * The runtime keeps the item list, because a match decision depends on what was shown before. The
 * engine calls [generate] once per index in ascending order, so the list is always consistent with
 * the trials that were actually presented. If a caller restarts at index 0, the list resets.
 *
 * Evidence: n-back performance improves strongly with practice. Transfer to other tasks is small.
 * See EVIDENCE_REGISTER.md, REF-JAUŠOVEC-2017 and REF-MELBY-2016.
 */
class NBackRuntime : ExerciseRuntime<NBackTrial, NBackResponse>() {

    override val exerciseId: String = ExerciseCatalog.BRAIN_NBACK
    override val laboratory: Laboratory = Laboratory.BRAIN
    override val supportsSignalDetection: Boolean = true

    private val shown = mutableListOf<String>()

    override fun trialCount(difficulty: Int): Int = 30

    override fun responseDeadlineMillis(difficulty: Int): Int = 3_000

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): NBackTrial {
        if (index == 0) shown.clear()
        check(shown.size == index) {
            "NBackRuntime.generate() must be called in ascending order. " +
                "Expected index $index, had ${shown.size} items."
        }
        val n = depthFor(difficulty)
        val previous = shown.getOrNull(index - n)
        val wantMatch = index >= n && index % 3 == 2

        val item = if (wantMatch && previous != null) {
            previous
        } else {
            var candidate = LETTERS[random.nextInt(LETTERS.size)]
            var guard = 0
            while (previous != null && candidate == previous && guard < 32) {
                candidate = LETTERS[random.nextInt(LETTERS.size)]
                guard += 1
            }
            // The pool is larger than the guard, but keep the fallback so that a "no match" trial
            // can never be presented as an accidental match.
            if (previous != null && candidate == previous) {
                candidate = LETTERS[(LETTERS.indexOf(candidate) + 1) % LETTERS.size]
            }
            candidate
        }

        shown += item
        return NBackTrial(
            item = item,
            n = n,
            isMatch = previous != null && item == previous,
            stimulusMillis = stimulusFor(difficulty),
            responseMillis = responseFor(difficulty),
            history = shown.toList(),
        )
    }

    override fun score(
        stimulus: NBackTrial,
        response: NBackResponse?,
        latencyMicros: Long,
    ): TrialScore {
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = if (stimulus.isMatch) "match" else "non_match",
                targetPresent = stimulus.isMatch,
                errorType = "deadline",
            )
        }
        val outcome = when {
            stimulus.isMatch && response.match -> TrialOutcome.HIT
            stimulus.isMatch -> TrialOutcome.MISS
            response.match -> TrialOutcome.FALSE_ALARM
            else -> TrialOutcome.CORRECT_REJECTION
        }
        return TrialScore(
            outcome = outcome,
            condition = if (stimulus.isMatch) "match" else "non_match",
            targetPresent = stimulus.isMatch,
            selected = response.match,
            errorType = if (outcome.isCorrect) null else "match_confusion",
            payload = "item=${stimulus.item};n=${stimulus.n};match=${stimulus.isMatch}",
        )
    }

    override fun describe(stimulus: NBackTrial): String = "nback(n=${stimulus.n},item=${stimulus.item})"

    companion object {
        private val LETTERS = listOf("A", "B", "C", "D", "E", "F", "G", "H")

        /** Level 1 and 2 use 1-back, levels 3 to 6 use 2-back, levels 7 to 10 use 3-back. */
        fun depthFor(difficulty: Int): Int = when {
            difficulty <= 2 -> 1
            difficulty <= 6 -> 2
            else -> 3
        }

        fun stimulusFor(difficulty: Int): Int = 500

        fun responseFor(difficulty: Int): Int = 2_800
    }
}
