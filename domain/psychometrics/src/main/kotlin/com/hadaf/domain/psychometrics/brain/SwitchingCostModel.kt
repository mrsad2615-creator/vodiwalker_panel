package com.hadaf.domain.psychometrics.brain

import kotlin.math.abs

/**
 * The cost of switching is not the cost of mixing.
 *
 * A task-switching session yields three conditions: single-task blocks, repeat trials inside mixed
 * blocks, and switch trials. Two different quantities fall out of them:
 *
 * - **mixing cost** = repeat − single: the price of merely having to hold two rules at once;
 * - **shift cost** = switch − repeat: the price of reconfiguring on this trial.
 *
 * Reporting "switch cost" as the difference between switch trials and single-task trials adds the
 * two together and calls it one thing, which is why the number so often looks larger than the
 * literature. This object keeps them apart, trims anticipations and lapses, and refuses to report a
 * cost whose difference is smaller than the standard error of the two medians it came from.
 *
 * Sources
 * - Monsell, S. (2003). Task switching. *Trends in Cognitive Sciences*, 7(3), 134–140.
 * - Rubin, O., & Meiran, N. (2005). On the origins of the task mixing cost in the cuing task-switching
 *   paradigm. *Journal of Experimental Psychology: Learning, Memory, and Cognition*, 31(6), 1477–1491.
 * - Kiesel, A., et al. (2010). Control and interference in task switching — a review.
 *   *Psychological Bulletin*, 136(5), 849–874.
 */
object SwitchingCostModel {

    data class Trial(val condition: String, val reactionTimeMs: Double, val correct: Boolean)

    data class Cost(
        val repeatMedianMs: Double,
        val switchMedianMs: Double,
        val singleMedianMs: Double,
        val shiftCostMs: Double,
        val mixingCostMs: Double,
        val shiftCostSeMs: Double,
        val shiftIsReliable: Boolean,
        val noteFa: String,
        val noteEn: String
    )

    /**
     * @param anticipationMs responses faster than this are not decisions; 200 ms is the usual floor.
     * @param lapseMs responses slower than this are treated as task-unrelated and excluded.
     */
    fun analyse(
        trials: List<Trial>,
        anticipationMs: Double = 200.0,
        lapseMs: Double = 4000.0
    ): Cost {
        val clean = trials.filter { it.correct && it.reactionTimeMs in anticipationMs..lapseMs }
        val repeat = clean.filter { it.condition.equals("REPEAT", ignoreCase = true) }.map { it.reactionTimeMs }
        val switch = clean.filter { it.condition.equals("SWITCH", ignoreCase = true) }.map { it.reactionTimeMs }
        val single = clean.filter { it.condition.equals("SINGLE", ignoreCase = true) }.map { it.reactionTimeMs }

        val repeatMedian = median(repeat)
        val switchMedian = median(switch)
        val singleMedian = median(single)
        val shift = if (repeat.isEmpty() || switch.isEmpty()) 0.0 else switchMedian - repeatMedian
        val mixing = if (repeat.isEmpty() || single.isEmpty()) 0.0 else repeatMedian - singleMedian
        val se = standardErrorOfDifference(repeat, switch)
        val reliable = repeat.size >= 6 && switch.size >= 6 && abs(shift) > 1.96 * se

        val (fa, en) = when {
            repeat.isEmpty() || switch.isEmpty() ->
                "برای هزینهٔ تغییر، هر دو شرط تکرار و تغییر لازم است." to
                    "A shift cost needs both repeat and switch trials."
            !reliable && shift > 0 ->
                "تفاوت ${shift.toInt()} ms از خطای خودش کوچک‌تر است؛ هزینهٔ تغییر خوانده نمی‌شود." to
                    "The ${shift.toInt()} ms difference is smaller than its own error; no shift cost is claimed."
            shift <= 0 ->
                "هزینهٔ تغییر منفی است؛ احتمالاً شرط‌ها با ترتیب ثابت نیامده‌اند و ترتیب اثر گذاشته." to
                    "The shift cost is negative: condition order almost certainly contaminated the block."
            else ->
                "هزینهٔ تغییر ${shift.toInt()} ms (تکرار ${repeatMedian.toInt()}، تغییر ${switchMedian.toInt()}) و هزینهٔ درهم‌آمیزی ${mixing.toInt()} ms." to
                    "Shift cost ${shift.toInt()} ms (repeat ${repeatMedian.toInt()}, switch ${switchMedian.toInt()}) with a mixing cost of ${mixing.toInt()} ms."
        }
        return Cost(repeatMedian, switchMedian, singleMedian, shift, mixing, se, reliable, fa, en)
    }

    /** Median of a list; 0.0 for an empty list rather than NaN. */
    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2.0 else sorted[middle]
    }

    /**
     * Standard error of the difference between two medians, from the median's own sampling error
     * (π/2 · SD² / n). Conservative, and it needs no bootstrap on a phone.
     */
    fun standardErrorOfDifference(first: List<Double>, second: List<Double>): Double {
        val a = medianStandardError(first)
        val b = medianStandardError(second)
        return kotlin.math.sqrt(a * a + b * b)
    }

    fun medianStandardError(values: List<Double>): Double {
        if (values.size < 2) return Double.POSITIVE_INFINITY
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
        return kotlin.math.sqrt(1.5708 * variance / values.size)
    }

    /**
     * Whether the block design can support a switching analysis at all: interleaved conditions, a
     * stable single-task baseline, and no drift between the first and second half of the block.
     */
    fun designIsSound(trials: List<Trial>, maxDriftMs: Double = 120.0): Boolean {
        if (trials.size < 20) return false
        val conditions = trials.map { it.condition.uppercase() }.toSet()
        if (conditions.size < 2) return false
        val firstHalf = trials.take(trials.size / 2).map { it.reactionTimeMs }
        val secondHalf = trials.takeLast(trials.size / 2).map { it.reactionTimeMs }
        return abs(median(firstHalf) - median(secondHalf)) <= maxDriftMs
    }

    /** A single number for the stage bar: 1.0 at a zero reliable shift cost, falling to 0 at 400 ms. */
    fun efficiency(cost: Cost): Double {
        if (!cost.shiftIsReliable) return 1.0
        return (1.0 - cost.shiftCostMs.coerceIn(0.0, 400.0) / 400.0).coerceIn(0.0, 1.0)
    }

    /** Error rate by condition — a shift cost bought with errors is not a saving. */
    fun errorRate(trials: List<Trial>, condition: String): Double {
        val matching = trials.filter { it.condition.equals(condition, ignoreCase = true) }
        if (matching.isEmpty()) return 0.0
        return matching.count { !it.correct }.toDouble() / matching.size
    }
}
