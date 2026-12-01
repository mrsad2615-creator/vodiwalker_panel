package ir.hadaf.labs.brain

import ir.hadaf.core.rng.DeterministicRandom
import ir.hadaf.domain.model.Laboratory
import ir.hadaf.exercise.runtime.ExerciseRuntime
import ir.hadaf.exercise.runtime.TrialOutcome
import ir.hadaf.exercise.runtime.TrialScore
import ir.hadaf.science.ExerciseCatalog

/** One arithmetic item with four options. */
data class ArithmeticTrial(
    val leftOperand: Int,
    val rightOperand: Int,
    val operator: String,
    val options: List<Int>,
)

/** The option the user chose. */
data class ArithmeticResponse(val chosen: Int)

/**
 * Mental calculation with a forced-choice answer.
 *
 * A forced choice is used instead of free typing so that a slip of a digit cannot be confused with
 * an arithmetic error. Distractors are generated from the real answer by a small offset, which
 * forces the calculation instead of an estimate of magnitude.
 */
class ArithmeticRuntime : ExerciseRuntime<ArithmeticTrial, ArithmeticResponse>() {

    override val exerciseId: String = ExerciseCatalog.BRAIN_ARITHMETIC
    override val laboratory: Laboratory = Laboratory.BRAIN

    override fun trialCount(difficulty: Int): Int = 24

    override fun responseDeadlineMillis(difficulty: Int): Int = 6_000

    override fun generate(
        index: Int,
        difficulty: Int,
        random: DeterministicRandom,
    ): ArithmeticTrial {
        val ceiling = operandCeiling(difficulty)
        val left = random.nextInt(2, ceiling + 1)
        val right = random.nextInt(2, ceiling + 1)
        val operator = OPERATORS[(difficulty - 1).coerceIn(0, OPERATORS.lastIndex)]
        val answer = when (operator) {
            "+" -> left + right
            "-" -> {
                // Keep the result positive: a negative result confuses the option layout and is not
                // the ability this exercise targets.
                if (left >= right) left - right else right - left
            }
            "×" -> left * right
            else -> left + right
        }
        val first = if (operator == "-") maxOf(left, right) else left
        val second = if (operator == "-") minOf(left, right) else right
        val options = buildOptions(answer, random)
        return ArithmeticTrial(
            leftOperand = first,
            rightOperand = second,
            operator = operator,
            options = options,
        )
    }

    private fun buildOptions(answer: Int, random: DeterministicRandom): List<Int> {
        val options = mutableSetOf(answer)
        var guard = 0
        while (options.size < 4 && guard < 64) {
            val offset = random.nextInt(1, 6) * (if (random.nextBoolean()) 1 else -1)
            val candidate = answer + offset
            if (candidate > 0) options += candidate
            guard += 1
        }
        // Deterministic completion: a missing option must not make the item unsolvable.
        var filler = answer + 1
        while (options.size < 4) {
            if (filler > 0) options += filler
            filler += 1
        }
        return random.shuffled(options.toList())
    }

    override fun score(
        stimulus: ArithmeticTrial,
        response: ArithmeticResponse?,
        latencyMicros: Long,
    ): TrialScore {
        val answer = when (stimulus.operator) {
            "+" -> stimulus.leftOperand + stimulus.rightOperand
            "-" -> stimulus.leftOperand - stimulus.rightOperand
            "×" -> stimulus.leftOperand * stimulus.rightOperand
            else -> stimulus.leftOperand + stimulus.rightOperand
        }
        if (response == null) {
            return TrialScore(
                outcome = TrialOutcome.NO_RESPONSE,
                condition = if (stimulus.operator == "×") "multiply" else "add_subtract",
                errorType = "deadline",
                payload = "answer=$answer",
            )
        }
        val correct = response.chosen == answer
        return TrialScore(
            outcome = if (correct) TrialOutcome.CORRECT else TrialOutcome.INCORRECT,
            condition = if (stimulus.operator == "×") "multiply" else "add_subtract",
            errorType = if (correct) null else "wrong_answer",
            payload = "answer=$answer;chosen=${response.chosen}",
        )
    }

    override fun describe(stimulus: ArithmeticTrial): String =
        "arith(${stimulus.leftOperand}${stimulus.operator}${stimulus.rightOperand})"

    companion object {
        private val OPERATORS = listOf("+", "-", "+", "-", "×", "×", "+", "×", "×", "×")

        fun operandCeiling(difficulty: Int): Int = (9 + (difficulty - 1) * 4).coerceIn(9, 49)
    }
}
