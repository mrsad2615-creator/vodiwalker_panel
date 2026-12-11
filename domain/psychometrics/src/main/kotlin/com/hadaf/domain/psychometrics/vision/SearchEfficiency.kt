package com.hadaf.domain.psychometrics.vision

import kotlin.math.abs

/**
 * Visual search is measured by its slope, not its average.
 *
 * A single mean reaction time mixes two things: how long it takes to start looking (the intercept)
 * and how much each additional distractor costs (the slope). The slope is the psychological quantity:
 * near zero means the target pops out, a few milliseconds per item means a serial scan. Reporting
 * the mean hides the difference between a fast- starter who scans slowly and a slow starter who
 * finds the target immediately.
 *
 * This computes the slope by least squares over set sizes, trims invalid trials first, and states
 * its own limitation: two set sizes cannot separate a slope from noise.
 *
 * Sources
 * - Treisman, A., & Gelade, G. (1980). A feature-integration theory of attention. *Cognitive
 *   Psychology*, 12(1), 97–136: pop-out versus serial search.
 * - Wolfe, J. M. (2021). Guided Search 6.0. *Psychonomic Bulletin & Review*, 28, 1060–1094.
 */
object SearchEfficiency {

    data class Observation(val setSize: Int, val reactionTimeMs: Double, val correct: Boolean)

    data class Slope(
        val interceptMs: Double,
        val slopeMsPerItem: Double,
        val r2: Double,
        val setSizes: List<Int>,
        val trials: Int,
        val verdictFa: String,
        val verdictEn: String
    ) {
        val isPopOut: Boolean get() = abs(slopeMsPerItem) <= 2.0
    }

    /**
     * @param minPerSetSize how many correct trials a set size needs before it enters the regression;
     *   one trial per size gives a slope that is mostly noise.
     */
    fun slope(observations: List<Observation>, minPerSetSize: Int = 3, trimMs: Double = 4000.0): Slope {
        val valid = observations.filter { it.correct && it.reactionTimeMs in 150.0..trimMs && it.setSize > 0 }
        val grouped = valid.groupBy { it.setSize }
            .filterValues { it.size >= minPerSetSize }
            .toSortedMap()

        if (grouped.size < 2) {
            return Slope(
                interceptMs = grouped.values.flatten().map { it.reactionTimeMs }.average().takeIf { it.isFinite() } ?: 0.0,
                slopeMsPerItem = 0.0,
                r2 = 0.0,
                setSizes = grouped.keys.toList(),
                trials = valid.size,
                verdictFa = "برای برآورد شیب حداقل دو اندازهٔ مجموعه با $minPerSetSize کوشش لازم است.",
                verdictEn = "A slope needs at least two set sizes with $minPerSetSize trials each."
            )
        }

        val points = grouped.map { (size, trials) -> size.toDouble() to trials.map { it.reactionTimeMs }.average() }
        val n = points.size.toDouble()
        val meanX = points.map { it.first }.average()
        val meanY = points.map { it.second }.average()
        val covariance = points.sumOf { (it.first - meanX) * (it.second - meanY) }
        val varianceX = points.sumOf { (it.first - meanX) * (it.first - meanX) }
        val slope = if (varianceX <= 0.0) 0.0 else covariance / varianceX
        val intercept = meanY - slope * meanX

        val totalVariance = points.sumOf { (it.second - meanY) * (it.second - meanY) }
        val residual = points.sumOf { (it.second - (intercept + slope * it.first)).let { r -> r * r } }
        val r2 = if (totalVariance <= 0.0) 0.0 else (1.0 - residual / totalVariance).coerceIn(0.0, 1.0)

        val (fa, en) = when {
            slope <= 2.0 -> "شیب ${"%.2f".format(slope)} ms بر آیتم: برجستگی (پاپ‌اوت)." to
                "Slope ${"%.2f".format(slope)} ms/item: pop-out."
            slope <= 12.0 -> "شیب ${"%.2f".format(slope)} ms بر آیتم: جستجوی هدایت‌شده، بین برجستگی و پویش سری." to
                "Slope ${"%.2f".format(slope)} ms/item: guided search, between pop-out and serial scanning."
            else -> "شیب ${"%.2f".format(slope)} ms بر آیتم: پویش سری/توجهی." to
                "Slope ${"%.2f".format(slope)} ms/item: serial/attentional scanning."
        }
        return Slope(intercept, slope, r2, grouped.keys.toList(), valid.size, fa, en)
    }

    /**
     * Search efficiency: the inverse of the slope, normalised so 1.0 is a perfect pop-out and 0.0 is
     * a slope of 25 ms/item. Used for the stage bar rather than the raw slope, because it is a
     * bounded number a person can read.
     */
    fun efficiency(slope: Slope): Double =
        (1.0 - slope.slopeMsPerItem.coerceIn(0.0, 25.0) / 25.0).coerceIn(0.0, 1.0)

    /** The set sizes a level should use, so a session actually contains a slope. */
    fun setSizesFor(level: Int): List<Int> = when {
        level <= 3 -> listOf(4, 8)
        level <= 6 -> listOf(4, 8, 12)
        else -> listOf(6, 12, 18)
    }
}
