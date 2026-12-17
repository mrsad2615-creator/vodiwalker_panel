package com.hadaf.domain.psychometrics.norms

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * A percentile from this person's own history — and the conditions under which it means anything.
 *
 * A percentile computed from twelve sessions is not a norm. This object computes it anyway, because
 * people ask for it, but it shrinks the estimate toward the published reference in proportion to how
 * little data there is, refuses when there is no reference and too little history, and always states
 * which of the two numbers the reading is based on.
 *
 * Shrinkage here is the same empirical-Bayes idea as calibration: a local estimate with `n` points
 * and a published prior with an effective sample size `n0`; the weight on the local data is
 * `n / (n + n0)`.
 *
 * Sources
 * - Efron & Morris (1975) for the shrinkage weight.
 * - Crawford, J. R., & Howell, D. C. (1998). Comparing an individual's test score against norms
 *   derived from small samples. *The Clinical Neuropsychologist*, 12(4), 482–486: the small-sample
 *   caution this object writes into every output.
 */
object LocalPercentiles {

    /**
     * @param n0 the effective sample size of the published reference; 25 is deliberately generous,
     *   so local data has to be substantial before it dominates.
     */
    data class Result(
        val percentile: Double,
        val localWeight: Double,
        val sessions: Int,
        val basisFa: String,
        val basisEn: String,
        val warningFa: String?,
        val warningEn: String?
    )

    fun of(
        score: Double,
        history: List<Double>,
        publishedMean: Double? = null,
        publishedSd: Double? = null,
        n0: Double = 25.0
    ): Result {
        val clean = history.filter { it.isFinite() }
        val n = clean.size
        val localWeight = if (n == 0) 0.0 else n / (n + n0)

        if (n < 5) {
            val published = if (publishedMean != null && publishedSd != null && publishedSd > 0.0) {
                normalPercentile((score - publishedMean) / publishedSd)
            } else {
                null
            }
            return if (published != null) {
                Result(
                    percentile = published,
                    localWeight = 0.0,
                    sessions = n,
                    basisFa = "مبنا: مرجع منتشرشده، چون تاریخچهٔ محلی ($n جلسه) کافی نیست.",
                    basisEn = "Basis: the published reference, because $n local sessions are not enough.",
                    warningFa = "این صدک نرم محلی نیست.",
                    warningEn = "This percentile is not a local norm."
                )
            } else {
                Result(
                    percentile = Double.NaN,
                    localWeight = 0.0,
                    sessions = n,
                    basisFa = "بدون تاریخچهٔ کافی و بدون مرجع، صدکی ساخته نمی‌شود.",
                    basisEn = "Without enough history and without a reference, no percentile is produced.",
                    warningFa = "عدد ساخته‌نشده بهتر از عدد بی‌معناست.",
                    warningEn = "An unproduced number beats a meaningless one."
                )
            }
        }

        // Kernel-smoothed empirical percentile: Gaussian kernel, bandwidth Silverman's rule.
        val mean = clean.average()
        val sd = sqrt(clean.sumOf { (it - mean) * (it - mean) } / (n - 1).coerceAtLeast(1))
        val sorted = clean.sorted()
        val iqr = sorted[(sorted.size * 3) / 4] - sorted[sorted.size / 4]
        val spreadSd = if (sd > 0.0) sd else iqr / 1.34
        val spreadIqr = if (iqr > 0.0) iqr / 1.34 else sd
        val bandwidth = (0.9 * minOf(spreadSd, spreadIqr)).coerceAtLeast(1e-6)
        val below = clean.count { it < score }.toDouble()
        val ties = clean.count { abs(it - score) < 1e-9 }.toDouble()
        val smoothed = clean.sumOf { value ->
            val z = (score - value) / bandwidth
            // Logistic approximation of the normal CDF, stable in the tails.
            1.0 / (1.0 + exp(-1.702 * z))
        }
        val empirical = ((below + 0.5 * ties + (smoothed - below - ties).coerceAtLeast(0.0)) / n * 100)
            .coerceIn(0.5, 99.5)

        val published = if (publishedMean != null && publishedSd != null && publishedSd > 0.0) {
            normalPercentile((score - publishedMean) / publishedSd)
        } else {
            null
        }

        val combined = if (published == null) {
            empirical
        } else {
            empirical * localWeight + published * (1.0 - localWeight)
        }

        return Result(
            percentile = combined,
            localWeight = localWeight,
            sessions = n,
            basisFa = if (published == null) {
                "مبنا: تاریخچهٔ محلی ($n جلسه)، بدون مرجع منتشرشده."
            } else {
                "مبنا: ترکیب تاریخچهٔ محلی ($n جلسه، وزن ${(localWeight * 100).toInt()}٪) و مرجع منتشرشده."
            },
            basisEn = if (published == null) {
                "Basis: local history ($n sessions), no published reference."
            } else {
                "Basis: local history ($n sessions, weight ${(localWeight * 100).toInt()}%) and the published reference."
            },
            warningFa = if (n < 30) "تاریخچهٔ محلی کم است؛ این صدک با احتیاط خوانده شود." else null,
            warningEn = if (n < 30) "Local history is thin; read this percentile with care." else null
        )
    }

    /** Standard-normal percentile from a z score, clamped away from 0 and 100. */
    fun normalPercentile(z: Double): Double {
        val cdf = 1.0 / (1.0 + exp(-1.702 * z))
        return (cdf * 100).coerceIn(0.5, 99.5)
    }

    /**
     * Whether two local distributions differ enough to support "you improved relative to yourself".
     * Uses the overlap of the two 95% intervals rather than a p-value, because the claim is about a
     * person, not about a population.
     */
    fun distributionsDiffer(first: List<Double>, second: List<Double>): Boolean {
        if (first.size < 8 || second.size < 8) return false
        val firstMean = first.average()
        val secondMean = second.average()
        val firstSe = sqrt(first.sumOf { (it - firstMean) * (it - firstMean) } / (first.size - 1) / first.size)
        val secondSe = sqrt(second.sumOf { (it - secondMean) * (it - secondMean) } / (second.size - 1) / second.size)
        return abs(firstMean - secondMean) > 1.96 * sqrt(firstSe * firstSe + secondSe * secondSe)
    }
}
