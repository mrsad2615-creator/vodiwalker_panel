package ir.hadaf.core.metrics

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Signal detection indices for the VISION laboratory.
 *
 * A visual-search or discrimination trial has four possible outcomes: hit, miss, false alarm,
 * and correct rejection. Accuracy alone cannot separate a person who responds "yes" to
 * everything from a person who discriminates carefully. d-prime separates them, and the
 * criterion shows where the person placed the decision boundary.
 *
 * The log-linear correction of Hautus (1995) is applied. Without it, a hit rate of 1.0 or a
 * false-alarm rate of 0.0 produces an infinite d-prime. The correction adds 0.5 to every cell and
 * 1 to each total, which keeps the value finite and slightly conservative. The consequence is
 * documented for the user in docs/SCIENTIFIC_LIMITATIONS.md.
 */
data class SensitivityResult(
    val dPrime: Double,
    val criterion: Double,
    val hitRate: Double,
    val falseAlarmRate: Double,
    val correctionApplied: Boolean,
) {
    /**
     * A rough verbal band. HADAF shows the number first and this band second, because a band
     * across tasks is not a validated scale.
     */
    val band: String
        get() = when {
            dPrime < 0.5 -> "near chance"
            dPrime < 1.5 -> "weak separation"
            dPrime < 2.5 -> "moderate separation"
            else -> "clear separation"
        }
}

object SignalDetection {

    /**
     * Computes d-prime and criterion from raw counts.
     *
     * @param hits trials where the target was present and the user selected it
     * @param misses trials where the target was present and the user did not select it
     * @param falseAlarms trials where the target was absent and the user selected something
     * @param correctRejections trials where the target was absent and the user selected nothing
     * @return null when either the target or the noise condition has no trials at all
     */
    fun compute(
        hits: Int,
        misses: Int,
        falseAlarms: Int,
        correctRejections: Int,
    ): SensitivityResult? {
        val signalTrials = hits + misses
        val noiseTrials = falseAlarms + correctRejections
        if (signalTrials <= 0 || noiseTrials <= 0) return null
        require(hits >= 0 && misses >= 0 && falseAlarms >= 0 && correctRejections >= 0) {
            "counts must not be negative"
        }

        val rawHitRate = hits.toDouble() / signalTrials
        val rawFalseAlarmRate = falseAlarms.toDouble() / noiseTrials
        val needsCorrection = rawHitRate >= 1.0 || rawFalseAlarmRate <= 0.0

        val (hitRate, falseAlarmRate) = if (needsCorrection) {
            (hits + 0.5) / (signalTrials + 1.0) to (falseAlarms + 0.5) / (noiseTrials + 1.0)
        } else {
            rawHitRate to rawFalseAlarmRate
        }

        val dPrime = inverseNormalCdf(hitRate) - inverseNormalCdf(falseAlarmRate)
        val criterion = -0.5 * (inverseNormalCdf(hitRate) + inverseNormalCdf(falseAlarmRate))

        return SensitivityResult(
            dPrime = dPrime,
            criterion = criterion,
            hitRate = rawHitRate,
            falseAlarmRate = rawFalseAlarmRate,
            correctionApplied = needsCorrection,
        )
    }

    /**
     * Inverse of the standard normal cumulative distribution (Acklam's rational approximation).
     *
     * The approximation has a relative error below 1.15e-9 across (0, 1), which is far more
     * precise than the sampling error of a session with fewer than one hundred trials.
     * [probability] must be strictly inside (0, 1).
     */
    fun inverseNormalCdf(probability: Double): Double {
        require(probability > 0.0 && probability < 1.0) {
            "probability must be inside (0, 1), was $probability"
        }
        val a = doubleArrayOf(
            -3.969683028665376e+01,
            2.209460984245205e+02,
            -2.759285104469687e+02,
            1.383577518672690e+02,
            -3.066479806614716e+01,
            2.506628277459239e+00,
        )
        val b = doubleArrayOf(
            -5.447609879822406e+01,
            1.615858368580409e+02,
            -1.556989798598866e+02,
            6.680131188771972e+01,
            -1.328068155288572e+01,
        )
        val c = doubleArrayOf(
            -7.784894002430293e-03,
            -3.223964580411365e-01,
            -2.400758277161838e+00,
            -2.549732539343734e+00,
            4.374664141464968e+00,
            2.938163982698783e+00,
        )
        val d = doubleArrayOf(
            7.784695709041462e-03,
            3.224671290700398e-01,
            2.445134137142996e+00,
            3.754408661907416e+00,
        )
        val lowerBreak = 0.02425
        val upperBreak = 1.0 - lowerBreak

        return when {
            probability < lowerBreak -> {
                val q = sqrt(-2.0 * ln(probability))
                (((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
                    ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
            }

            probability <= upperBreak -> {
                val q = probability - 0.5
                val r = q * q
                (((((a[0] * r + a[1]) * r + a[2]) * r + a[3]) * r + a[4]) * r + a[5]) * q /
                    (((((b[0] * r + b[1]) * r + b[2]) * r + b[3]) * r + b[4]) * r + 1.0)
            }

            else -> {
                val q = sqrt(-2.0 * ln(1.0 - probability))
                -(((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5]) /
                    ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1.0)
            }
        }
    }
}
