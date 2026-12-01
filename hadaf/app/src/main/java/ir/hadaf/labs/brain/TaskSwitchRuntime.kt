package ir.hadaf.labs.brain

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/** The two rules of the switching task. */
enum class SwitchRule(val cue: String) {
    /** Respond to the object colour. */
    COLOUR("colour"),

    /** Respond to the object shape. */
    SHAPE("shape"),
}

/**
 * One switching trial.
 *
 * [isSwitch] is what makes the cost measurable: only a trial that repeats the previous rule can
 * serve as the baseline for a trial that changes it.
 */
data class SwitchTrial(
    val rule: SwitchRule,
    val isSwitch: Boolean,
    val colour: Int,
    val shape: Int,
)

/** [value] is the colour index or the shape index, depending on the rule. */
data class SwitchResponse(val value: Int)

/**
 * Task switching with an explicit cue.
 *
 * The cue is shown before the stimulus, so the user can prepare. Switch cost therefore measures
 * the residue of the previous task set, which is the standard interpretation and the reason the
 * cost is not reported as "mental flexibility".
 */
class TaskSwitchRuntime : ExerciseRuntime<SwitchTrial, SwitchResponse>() {

    override val exerciseId: String = ExerciseCatalog.BRAIN_SWITCH
    override val laboratory: Laboratory = Laboratory.BRAIN

    override fun trialCount(difficulty: Int): Int = 40

    override fun responseDeadlineMillis(difficulty: Int): Int = 2_500

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): SwitchTrial {
        // The first trial has no previous rule and is never a switch trial.
        val isSwitch = index > 0 && index % 2 == 1
        val previousRule = if (isSwitch) ruleFor(index - 1) else ruleFor(index)
        val rule = if (isSwitch) opposite(previousRule) else previousRule
        return SwitchTrial(
            rule = rule,
            isSwitch = isSwitch,
            colour = random.nextInt(0, colourOptions(difficulty)),
            shape = random.nextInt(0, shapeOptions(difficulty)),
        )
    }

    private fun ruleFor(index: Int): SwitchRule = if (index % 4 < 2) SwitchRule.COLOUR else SwitchRule.SHAPE

    private fun opposite(rule: SwitchRule): SwitchRule =
        if (rule == SwitchRule.COLOUR) SwitchRule.SHAPE else SwitchRule.COLOUR

    override fun score(
        stimulus: SwitchTrial,
        response: SwitchResponse?,
        latencyMicros: Long,
    ): TrialScore {
        val condition = if (stimulus.isSwitch) "switch" else "repeat"
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = condition,
                targetPresent = null,
                errorType = "deadline",
            )
        }
        val expected = if (stimulus.rule == SwitchRule.COLOUR) stimulus.colour else stimulus.shape
        val correct = response.value == expected
        return TrialScore(
            outcome = if (correct) TrialOutcome.CORRECT else TrialOutcome.INCORRECT,
            condition = condition,
            errorType = if (correct) null else "rule_confusion",
            payload = "rule=${stimulus.rule.cue};switch=${stimulus.isSwitch};expected=$expected",
        )
    }

    override fun describe(stimulus: SwitchTrial): String =
        "switch(rule=${stimulus.rule.cue},switch=${stimulus.isSwitch})"

    companion object {
        fun colourOptions(difficulty: Int): Int = (2 + (difficulty - 1) / 4).coerceIn(2, 3)

        fun shapeOptions(difficulty: Int): Int = (2 + (difficulty - 1) / 4).coerceIn(2, 3)
    }
}
