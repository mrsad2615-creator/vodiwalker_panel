package com.hadaf.domain.psychometrics.math

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Reaction times are not normal, and pretending they are hides the most interesting part.
 *
 * A median and a standard deviation reduce a reaction-time distribution to two numbers and throw
 * away its shape: a long right tail (attention lapses) and a tight body (efficient processing) can
 * share both. The ex-Gaussian — a normal convolved with an exponential — separates them into three
 * parameters that mean something concrete:
 *
 * - **mu** — the leading edge: how fast the process runs when nothing goes wrong;
 * - **sigma** — the width of the fast body: trial-to-trial variability of the process;
 * - **tau** — the tail: the weight of occasional slow trials, the lapse signature.
 *
 * This is a method-of-moments fit, not a maximum-likelihood one. It is less precise and far more
 * explainable, and it cannot diverge on a short log — which is the right trade for a training app
 * that must never show a user a number a fit invented.
 *
 * Sources
 * - Ratcliff, R. (1978). A theory of memory retrieval. *Psychological Review*, 85(2), 59–108.
 * - Lacouture, Y., & Cousineau, D. (2008). How to use MATLAB to fit the ex-Gaussian and other
 *   probability functions to a distribution of response times. *Tutorials in Quantitative Methods
 *   for Psychology*, 4(1), 35–45.
 * - Balota, D. A., & Yap, M. J. (2011). Moving beyond the mean in studies of mental chronometry.
 *   *Current Directions in Psychological Science*, 20(3), 160–166.
 */
object ExGaussianFit {

    const val MIN_TRIALS = 12

    data class Fit(
        val mu: Double,
        val sigma: Double,
        val tau: Double,
        val mean: Double,
        val sd: Double,
        val trials: Int,
        val usable: Boolean,
        val reasonFa: String?,
        val reasonEn: String?
    ) {
        /** Share of the total variance that belongs to the tail. */
        val tailShare: Double
            get() = if (tau * tau + sigma * sigma <= 0.0) 0.0 else (tau * tau) / (tau * tau + sigma * sigma)
    }

    /**
     * Fits from raw latencies (ms). Trimmed at the 2nd and 98th percentile first: a fit that chases
     * one 9-second trial is not describing the person, it is describing their phone.
     */
    fun fit(latenciesMs: List<Double>, trim: Boolean = true): Fit {
        val cleaned = latenciesMs.filter { it > 0.0 && it.isFinite() }.sorted()
        if (cleaned.size < MIN_TRIALS) {
            return unusable(
                cleaned, "برای برازش توزیع حداقل $MIN_TRIALS کوشش لازم است (${cleaned.size} موجود).",
                "A distribution fit needs at least $MIN_TRIALS trials (${cleaned.size} available)."
            )
        }
        val trimmed = if (!trim) cleaned else {
            val low = cleaned[(cleaned.size * 0.02).toInt()]
            val high = cleaned[(cleaned.size * 0.98).toInt().coerceAtMost(cleaned.size - 1)]
            cleaned.filter { it in low..high }.ifEmpty { cleaned }
        }
        if (trimmed.size < MIN_TRIALS) {
            return unusable(trimmed, "پس از حذف پرت‌ها کوشش کافی نماند.", "Too few trials remained after trimming.")
        }

        val n = trimmed.size.toDouble()
        val mean = trimmed.average()
        val variance = trimmed.sumOf { (it - mean) * (it - mean) } / (n - 1)
        if (variance <= 0.0) {
            return unusable(trimmed, "واریانس صفر است؛ توزیعی برای برازش نیست.", "Zero variance: there is no distribution to fit.")
        }

        // Skewness decides how much of the variance belongs to the exponential tail.
        val sd = sqrt(variance)
        val skew = trimmed.sumOf { val z = (it - mean) / sd; z * z * z } * n / ((n - 1) * (n - 2))
        val tau = if (skew <= 0.0) {
            0.0
        } else {
            // Solve tau^3 / (sigma^2 + tau^2)^1.5 = skew (the ex-Gaussian moment identity).
            var low = 1e-3
            var high = sd * 3.0
            var solution = high
            repeat(60) {
                val mid = (low + high) / 2.0
                val value = (mid * mid * mid) / Math.pow(mid * mid + (variance - mid * mid), 1.5)
                if (value < skew) low = mid else high = mid
                solution = mid
            }
            solution.coerceIn(0.0, sd)
        }
        val varianceTail = tau * tau
        val sigmaSquared = (variance - varianceTail).coerceAtLeast(1e-6 * variance)
        val sigma = sqrt(sigmaSquared)
        val mu = (mean - tau).coerceAtLeast(0.0)

        return Fit(mu, sigma, tau, mean, sd, trimmed.size, usable = true, reasonFa = null, reasonEn = null)
    }

    /** A short bilingual reading of the tail, for the telemetry panel. */
    fun describe(fit: Fit): Pair<String, String> {
        if (!fit.usable) {
            return (fit.reasonFa ?: "برازش ممکن نشد.") to (fit.reasonEn ?: "The fit was not possible.")
        }
        val share = (fit.tailShare * 100).toInt()
        return when {
            share >= 35 -> "دنبالهٔ کند سنگین است (${share}٪ واریانس): لغزش‌های پراکنده، نه کندی عمومی." to
                "Heavy slow tail (${share}% of variance): occasional lapses rather than general slowness."
            share <= 10 -> "دنبالهٔ کند سبک است (${share}٪): سرعت پایدار و کم‌نوسان." to
                "Light slow tail (${share}%): stable, low-variance speed."
            else -> "یالِ کند متوسط است (${share}٪ واریانس)." to
                "Moderate slow tail (${share}% of variance)."
        }
    }

    /** Lapse estimate: the probability that a trial comes from the tail rather than the body. */
    fun lapseProbability(fit: Fit): Double {
        if (!fit.usable || fit.tau <= 0.0) return 0.0
        return (fit.tau / (fit.tau + fit.sigma)).coerceIn(0.0, 1.0)
    }

    /** Log-likelihood of a latency under the fitted density — used for trial-level outlier flags. */
    fun logDensity(fit: Fit, latencyMs: Double): Double {
        if (!fit.usable || fit.sigma <= 0.0) return Double.NEGATIVE_INFINITY
        if (fit.tau <= 1e-6) {
            val z = (latencyMs - fit.mu) / fit.sigma
            return -0.5 * z * z - ln(fit.sigma) - 0.9189385332
        }
        // Convolution integral, approximated by a fine grid over the normal term.
        var total = 0.0
        val steps = 40
        val step = (fit.tau * 4.0) / steps
        for (i in 0..steps) {
            val s = i * step
            val z = (latencyMs - fit.mu - s) / fit.sigma
            val normal = kotlin.math.exp(-0.5 * z * z) / (fit.sigma * 2.5066282746)
            val exponential = kotlin.math.exp(-s / fit.tau) / fit.tau
            total += normal * exponential * step
        }
        return if (total <= 0.0) Double.NEGATIVE_INFINITY else ln(total)
    }

    private fun unusable(values: List<Double>, fa: String, en: String) = Fit(
        mu = values.average().takeIf { it.isFinite() } ?: 0.0,
        sigma = 0.0,
        tau = 0.0,
        mean = values.average().takeIf { it.isFinite() } ?: 0.0,
        sd = 0.0,
        trials = values.size,
        usable = false,
        reasonFa = fa,
        reasonEn = en
    )
}
