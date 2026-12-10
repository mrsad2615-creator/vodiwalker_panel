package com.hadaf.domain.psychometrics.calibration

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Fitting item difficulties from the app's own response logs.
 *
 * Every IrtItem in the app starts life with a difficulty copied from the protocol specification.
 * That number is a design intention, not a measurement. Once a person has answered a few hundred
 * trials, the log contains enough information to fit the difficulties properly — and a difficulty
 * fitted from real attempts is the difference between "stage 14 is supposed to be hard" and
 * "stage 14 was answered correctly by 38 % of attempts".
 *
 * The estimator is the Rasch joint maximum likelihood (JMLE) of Wright & Panchapakesan, chosen
 * because it is the only one that can be fitted honestly on data from *one* person plus a
 * specification: it needs no prior on discrimination, and its convergence is a few dozen Newton
 * steps over the whole matrix.
 *
 * Sources
 * - Wright, B. D., & Panchapakesan, N. (1969). A procedure for sample-free item analysis.
 *   *Educational and Psychological Measurement*, 29(1), 23–48.
 * - Linacre, J. M. (2002). What do infit and outfit, mean-square and standardized mean?
 *   *Rasch Measurement Transactions*, 16(2), 878.
 * - Bond, T. G., & Fox, C. M. (2015). *Applying the Rasch Model* (3rd ed.). Routledge.
 *
 * Everything is pure Kotlin, so `ItemCalibratorTest` runs it on a synthetic matrix whose answers
 * are known in advance.
 */
object ItemCalibrator {

    /** One calibrated item: difficulty on the logit scale plus the two mean-square fit statistics. */
    data class CalibratedItem(
        val itemId: String,
        val difficulty: Double,
        val standardError: Double,
        val infitMnSq: Double,
        val outfitMnSq: Double,
        val observedCorrect: Int,
        val observations: Int
    ) {
        /** A misfitting item is one the model cannot explain; 0.5–1.5 is the usual usable band. */
        val fits: Boolean
            get() = infitMnSq in 0.5..1.5 && outfitMnSq in 0.5..1.5

        val pValue: Double get() = if (observations == 0) 0.0 else observedCorrect.toDouble() / observations
    }

    data class Calibration(
        val items: List<CalibratedItem>,
        val iterations: Int,
        val converged: Boolean,
        val maxAbsChange: Double,
        val personReliability: Double
    ) {
        fun item(id: String): CalibratedItem? = items.firstOrNull { it.itemId == id }
    }

    private const val MAX_ITERATIONS = 200
    private const val TOLERANCE = 1e-6

    /**
     * Fits difficulties for [items] from [responses].
     *
     * @param responses rows of (itemId, correct). Person effects are incidental parameters and are
     *   estimated alongside the item effects, then discarded — what the app needs is the items.
     * @param anchorToZero centres the difficulty scale on the items, which makes the fit
     *   identifiable without an external anchor.
     */
    fun fitRasch(
        responses: List<Pair<String, Boolean>>,
        personIds: List<Int>,
        itemIds: List<String>,
        anchorToZero: Boolean = true
    ): Calibration {
        require(responses.size == personIds.size) { "every response needs a person" }
        val itemIndex = itemIds.withIndex().associate { (index, id) -> id to index }
        val persons = personIds.distinct().sorted()
        val personIndex = persons.withIndex().associate { (index, id) -> id to index }

        val observations = Array(persons.size) { IntArray(itemIds.size) { -1 } }
        for (i in responses.indices) {
            val p = personIndex.getValue(personIds[i])
            val item = itemIndex[responses[i].first] ?: continue
            observations[p][item] = if (responses[i].second) 1 else 0
        }

        val theta = DoubleArray(persons.size)
        val b = DoubleArray(itemIds.size)
        // Start from the marginal proportions: the closed-form Rasch starting values.
        for (j in itemIds.indices) {
            var sum = 0.0
            var n = 0
            for (p in persons.indices) {
                val x = observations[p][j]
                if (x >= 0) {
                    sum += x
                    n++
                }
            }
            b[j] = if (n == 0) 0.0 else -ln(((sum + 0.5) / (n + 1.0)) / (1.0 - (sum + 0.5) / (n + 1.0)))
        }
        for (p in persons.indices) {
            var sum = 0.0
            var n = 0
            for (j in itemIds.indices) {
                val x = observations[p][j]
                if (x >= 0) {
                    sum += x
                    n++
                }
            }
            theta[p] = if (n == 0) 0.0 else ln(((sum + 0.5) / (n + 1.0)) / (1.0 - (sum + 0.5) / (n + 1.0)))
        }

        var iterations = 0
        var maxChange = Double.MAX_VALUE
        while (iterations < MAX_ITERATIONS && maxChange > TOLERANCE) {
            // Person pass: each row is a one-parameter logistic regression with b fixed.
            // A perfectly separated row (all right or all wrong) has no finite estimate, so it is
            // left at the bound instead of being pushed to infinity — that divergence is the
            // classic failure of joint maximum likelihood and it is cheaper to bound than to patch.
            for (p in persons.indices) {
                val row = (0 until itemIds.size).mapNotNull { j -> observations[p][j].takeIf { it >= 0 } }
                if (row.isEmpty() || row.all { it == 1 } || row.all { it == 0 }) continue
                repeat(3) {
                    var num = 0.0
                    var den = 0.0
                    for (j in itemIds.indices) {
                        val x = observations[p][j]
                        if (x < 0) continue
                        val prob = logistic(theta[p] - b[j])
                        num += x - prob
                        den += prob * (1.0 - prob)
                    }
                    if (den > 1e-9) theta[p] = (theta[p] + 0.7 * num / den).coerceIn(-6.0, 6.0)
                }
            }
            // Item pass: the same on columns. Each Newton step is applied immediately — summing
            // three steps and applying them at once overshoots by 3x and oscillates, which is how
            // this calibrator spent its first afternoon.
            maxChange = 0.0
            for (j in itemIds.indices) {
                var lastStep = 0.0
                repeat(4) {
                    var num = 0.0
                    var den = 0.0
                    for (p in persons.indices) {
                        val x = observations[p][j]
                        if (x < 0) continue
                        val prob = logistic(theta[p] - b[j])
                        num += x - prob
                        den += prob * (1.0 - prob)
                    }
                    val step = if (den > 1e-9) num / den else 0.0
                    // UCON step: an item answered more often than the model expects gets easier,
                    // so the difficulty moves against the residual.
                    b[j] = (b[j] - 0.8 * step).coerceIn(-6.0, 6.0)
                    lastStep = step
                }
                maxChange = maxOf(maxChange, abs(lastStep))
            }
            if (anchorToZero) {
                val mean = b.average()
                for (j in b.indices) b[j] -= mean
                for (p in theta.indices) theta[p] -= mean
            }
            iterations++
        }

        val calibrated = itemIds.mapIndexed { j, id ->
            var observed = 0
            var n = 0
            var infitNum = 0.0
            var infitDen = 0.0
            var outfitSum = 0.0
            for (p in persons.indices) {
                val x = observations[p][j]
                if (x < 0) continue
                n++
                observed += x
                val prob = logistic(theta[p] - b[j])
                val variance = prob * (1.0 - prob)
                val residual = x - prob
                infitNum += residual * residual
                infitDen += variance
                // A person estimated at the edge of the scale produces a variance near zero, and
                // an unfloored standardized residual would then be dominated by a handful of
                // observations. The usual practice is to cap |z|; the cap is 10 here and is
                // documented rather than hidden inside a silent floor.
                if (variance > 1e-9) {
                    val z = residual / sqrt(variance)
                    outfitSum += (z * z).coerceAtMost(10.0)
                }
            }
            CalibratedItem(
                itemId = id,
                difficulty = b[j],
                standardError = if (infitDen <= 0.0) Double.POSITIVE_INFINITY else 1.0 / sqrt(infitDen),
                infitMnSq = if (infitDen <= 0.0) Double.NaN else infitNum / infitDen,
                outfitMnSq = if (n == 0) Double.NaN else outfitSum / n,
                observedCorrect = observed,
                observations = n
            )
        }

        // Person separation reliability: the ratio of true to observed variance in theta.
        val meanTheta = theta.average()
        val variance = if (theta.size < 2) 0.0 else theta.sumOf { (it - meanTheta) * (it - meanTheta) } / (theta.size - 1)
        val meanSquaredError = if (calibrated.isEmpty()) 0.0 else calibrated.sumOf { it.standardError * it.standardError } / calibrated.size
        val reliability = if (variance <= 0.0) 0.0 else ((variance - meanSquaredError) / variance).coerceIn(0.0, 0.99)

        return Calibration(
            items = calibrated,
            iterations = iterations,
            converged = maxChange <= TOLERANCE || iterations < MAX_ITERATIONS,
            maxAbsChange = maxChange,
            personReliability = reliability
        )
    }

    private fun logistic(x: Double): Double = 1.0 / (1.0 + exp(-x))
}
