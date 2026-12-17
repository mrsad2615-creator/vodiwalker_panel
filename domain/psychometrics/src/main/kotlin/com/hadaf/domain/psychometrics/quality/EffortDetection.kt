package com.hadaf.domain.psychometrics.quality

import kotlin.math.abs

/**
 * Was the person trying?
 *
 * Session quality already asks whether a run had a clock, a lapse pattern and a speed–accuracy
 * trade. It does not ask the prior question: whether the responses were made at all, or whether they
 * were a finger held on one button. Three indices, all standard in careless-responding research:
 *
 * - **long-string**: the longest run of identical answers. Six identical in a row in a two-choice
 *   task is a coin that has stopped flipping;
 * - **even-odd consistency**: on a multi-item measure, the split-half correlation of subscales; near
 *   zero means answers were not tracking content;
 * - **response-time effort**: proportion of trials answered faster than a floor that makes the task
 *   possible, which the item's own difficulty can justify.
 *
 * Nothing here deletes a score. It produces a verdict that the report prints above the score, because
 * "this run was not a measurement" is information the person needs before the number.
 *
 * Sources
 * - Meade, A. W., & Craig, S. B. (2012). Identifying careless responses in survey data.
 *   *Psychological Methods*, 17(3), 437–455.
 * - Huang, J. L., Curran, P. G., Keeney, J., Poposki, E. M., & DeShon, R. P. (2012). Detecting and
 *   deterring insufficient effort responding. *Journal of Business and Psychology*, 27(1), 99–114.
 * - Wise, S. L., & Kong, X. (2005). Response time effort: a new measure of examinee motivation in
 *   computer-based tests. *Applied Measurement in Education*, 18(2), 163–183.
 */
object EffortDetection {

    data class Trial(val correct: Boolean, val reactionTimeMs: Double?, val chosenIndex: Int?)

    data class Verdict(
        val longString: Int,
        val longStringShare: Double,
        val fastGuessShare: Double,
        val splitHalfReliability: Double?,
        val sufficientEffort: Boolean,
        val flagsFa: List<String>,
        val flagsEn: List<String>
    ) {
        fun summaryFa(): String =
            if (sufficientEffort) "کوشش کافی است: پاسخ‌ها پراکنده و با زمان‌بندی سازگارند."
            else "کوشش کافی نیست؛ نمره گزارش می‌شود اما نردبان حرکت نمی‌کند."
        fun summaryEn(): String =
            if (sufficientEffort) "Sufficient effort: responses are distributed and timed plausibly."
            else "Insufficient effort: the score is shown, but the path does not move."
    }

    /**
     * @param fastFloorMs below this, a response is treated as a guess; the floor should come from the
     *   protocol (200 ms is anticipation, 300 ms is a guess on a two-choice task).
     */
    fun evaluate(
        trials: List<Trial>,
        optionCount: Int = 2,
        fastFloorMs: Double = 300.0,
        splitHalf: Pair<List<Boolean>, List<Boolean>>? = null
    ): Verdict {
        val flagsFa = mutableListOf<String>()
        val flagsEn = mutableListOf<String>()

        val choices = trials.mapNotNull { it.chosenIndex }
        val longest = longestRepeatedRun(choices)
        val share = if (choices.isEmpty()) 0.0 else longest.toDouble() / choices.size
        val expectedRunFloor = if (optionCount <= 1) 0.0 else (0.5 + 2.0 / kotlin.math.sqrt(trials.size.coerceAtLeast(1).toDouble())).coerceAtMost(0.85)
        if (share > expectedRunFloor && choices.size >= 8) {
            flagsFa += "رشتهٔ یکنواخت: $longest پاسخ پشت سر هم با یک گزینه."
            flagsEn += "Long string: $longest identical answers in a row."
        }

        val timed = trials.mapNotNull { it.reactionTimeMs }
        val fastShare = if (timed.isEmpty()) 0.0 else timed.count { it < fastFloorMs }.toDouble() / timed.size
        if (fastShare > 0.10) {
            flagsFa += "${(fastShare * 100).toInt()}٪ پاسخ‌ها زیر ${fastFloorMs.toInt()} میلی‌ثانیه: حدس سریع."
            flagsEn += "${(fastShare * 100).toInt()}% of answers under ${fastFloorMs.toInt()} ms: fast guessing."
        }

        val reliability = splitHalf?.let { (first, second) ->
            if (first.size < 4 || first.size != second.size) null else splitHalfCorrelation(first, second)
        }
        if (reliability != null && reliability < 0.20) {
            flagsFa += "همسانی نیمه‌ها ${"%.2f".format(reliability)}: پاسخ‌ها محتوا را دنبال نمی‌کنند."
            flagsEn += "Even-odd consistency ${"%.2f".format(reliability)}: answers do not track content."
        }

        return Verdict(
            longString = longest,
            longStringShare = share,
            fastGuessShare = fastShare,
            splitHalfReliability = reliability,
            sufficientEffort = flagsFa.isEmpty(),
            flagsFa = flagsFa,
            flagsEn = flagsEn
        )
    }

    fun longestRepeatedRun(choices: List<Int>): Int {
        if (choices.isEmpty()) return 0
        var best = 1
        var current = 1
        for (i in 1 until choices.size) {
            current = if (choices[i] == choices[i - 1]) current + 1 else 1
            if (current > best) best = current
        }
        return best
    }

    /** Phi coefficient between two halves of a measure; null when a half has no variance. */
    fun splitHalfCorrelation(first: List<Boolean>, second: List<Boolean>): Double? {
        if (first.size != second.size || first.isEmpty()) return null
        for (values in listOf(first, second)) {
            val ones = values.count { it }
            if (ones == 0 || ones == values.size) return null
        }
        var both = 0.0
        var firstOnly = 0.0
        var secondOnly = 0.0
        var neither = 0.0
        for (i in first.indices) {
            when {
                first[i] && second[i] -> both++
                first[i] && !second[i] -> firstOnly++
                !first[i] && second[i] -> secondOnly++
                else -> neither++
            }
        }
        val numerator = both * neither - firstOnly * secondOnly
        val denominator = kotlin.math.sqrt((both + firstOnly) * (both + secondOnly) * (neither + firstOnly) * (neither + secondOnly))
        return if (denominator <= 0.0) null else numerator / denominator
    }

    /**
     * Glasgow-style effort score: correct answers weighted by how much slower than the guess floor
     * they were, normalised to 0..1. A run of perfect answers at 350 ms cannot reach the top.
     */
    fun effortScore(trials: List<Trial>, fastFloorMs: Double = 300.0, referenceMs: Double = 1500.0): Double {
        if (trials.isEmpty()) return 0.0
        val span = (referenceMs - fastFloorMs).coerceAtLeast(1.0)
        val earned = trials.sumOf { trial ->
            if (!trial.correct) {
                0.0
            } else {
                val rt = trial.reactionTimeMs ?: referenceMs
                ((rt - fastFloorMs) / span).coerceIn(0.0, 1.0)
            }
        }
        return (earned / trials.size).coerceIn(0.0, 1.0)
    }

    /** Whether the run's own pattern is too regular to be a person thinking. */
    fun isTooRegular(trials: List<Trial>): Boolean {
        if (trials.size < 8) return false
        val accuracies = trials.map { it.correct }
        val correctShare = accuracies.count { it }.toDouble() / accuracies.size
        val alternating = accuracies.zipWithNext().count { (a, b) -> a != b }
        val expected = (accuracies.size - 1) * 2 * correctShare * (1 - correctShare)
        // 2.5 sigma keeps a genuinely random run from being flagged while catching an alternating one.
        return abs(alternating - expected) > 2.5 * kotlin.math.sqrt(expected.coerceAtLeast(0.5)) + 0.5
    }
}
