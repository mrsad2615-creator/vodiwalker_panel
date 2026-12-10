package com.hadaf.domain.psychometrics.calibration

import com.hadaf.domain.psychometrics.measurement.IrtItem
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * When a fit is worth trusting, and how to move the shipped difficulties toward it without
 * throwing the specification away.
 *
 * `ItemCalibrator` will happily fit five items from twelve responses. That fit is noise with
 * decimal places, and shipping it would make the ladder move for reasons that have nothing to do
 * with the person. This policy answers two questions:
 *
 * 1. **Is there enough data?** Minimum responses, minimum per item, minimum spread across the
 *    difficulty range. Without spread, a person who only ever saw easy stages produces a fit where
 *    every hard item is unconstrained.
 * 2. **How far may the fit move a shipped difficulty?** Empirical-Bayes shrinkage: the shipped
 *    value is a prior with a stated variance, the fit is a likelihood with its own; the posterior
 *    is between them, weighted by how certain each one is. A single session moves a difficulty by a
 *    fraction of a logit; two hundred responses move it most of the way.
 *
 * Sources
 * - Efron, B., & Morris, C. (1975). Data analysis using Stein's estimator and its generalizations.
 *   *JASA*, 70(350), 311–319. The shrinkage idea.
 * - Linacre, J. M. (2012). *A User's Guide to Winsteps/Ministeps Rasch-Model Programs*. Winsteps.
 *   The practical minimum sample sizes for stable Rasch item estimates (done in this policy as
 *   responses-per-item, because a single-user app has one person and many answers).
 */
object CalibrationPolicy {

    /** What the shipped specification claims about an item before anyone has answered it. */
    const val PRIOR_SD_LOGITS = 0.60

    data class Thresholds(
        val minResponses: Int = 120,
        val minPerItem: Int = 12,
        val minSpreadLogits: Double = 1.0
    )

    data class Verdict(
        val shouldCalibrate: Boolean,
        val reasonsFa: List<String>,
        val reasonsEn: List<String>,
        val responses: Int,
        val itemsCovered: Int,
        val spreadLogits: Double
    )

    fun evaluate(
        responses: List<Pair<String, Boolean>>,
        shipped: List<IrtItem>,
        thresholds: Thresholds = Thresholds()
    ): Verdict {
        val reasonsFa = mutableListOf<String>()
        val reasonsEn = mutableListOf<String>()

        val perItem = responses.groupingBy { it.first }.eachCount()
        val covered = perItem.filter { it.value >= thresholds.minPerItem }.keys

        if (responses.size < thresholds.minResponses) {
            reasonsFa += "پاسخ‌های ثبت‌شده (${responses.size}) کمتر از حداقلِ ${thresholds.minResponses} است."
            reasonsEn += "${responses.size} responses is below the ${thresholds.minResponses} minimum."
        }
        if (covered.size < 3) {
            reasonsFa += "کمتر از سه آیتم دادهٔ کافی دارند."
            reasonsEn += "Fewer than three items have enough data."
        }

        val coveredDifficulties = shipped.filter { it.id in covered }.map { it.difficulty }
        val spread = if (coveredDifficulties.size < 2) 0.0 else coveredDifficulties.max() - coveredDifficulties.min()
        if (spread < thresholds.minSpreadLogits) {
            reasonsFa += "دامنهٔ دشواریِ آیتم‌های پوشش‌داده‌شده (${"%.2f".format(spread)}) برای برازش کافی نیست."
            reasonsEn += "The covered difficulty spread (${"%.2f".format(spread)}) is too narrow to fit."
        }

        return Verdict(
            shouldCalibrate = reasonsFa.isEmpty(),
            reasonsFa = reasonsFa,
            reasonsEn = reasonsEn,
            responses = responses.size,
            itemsCovered = covered.size,
            spreadLogits = spread
        )
    }

    /** One item after shrinkage: the fitted value pulled toward the shipped prior. */
    data class ShrunkItem(
        val itemId: String,
        val shipped: Double,
        val fitted: Double,
        val posterior: Double,
        val weightOnFit: Double
    )

    /**
     * Empirical-Bayes combination of [shipped] difficulty and [fitted] difficulty.
     *
     * Posterior mean = (prior/σ_p² + fit/σ_f²) / (1/σ_p² + 1/σ_f²), with the fit's σ taken from the
     * calibrator. A fit with a large standard error barely moves the item.
     */
    fun shrink(
        shipped: IrtItem,
        fitted: ItemCalibrator.CalibratedItem,
        priorSd: Double = PRIOR_SD_LOGITS
    ): ShrunkItem {
        val priorVariance = priorSd * priorSd
        val fitVariance = if (fitted.standardError.isFinite() && fitted.standardError > 0.0) {
            fitted.standardError * fitted.standardError
        } else {
            Double.POSITIVE_INFINITY
        }
        if (!fitVariance.isFinite()) {
            return ShrunkItem(shipped.id, shipped.difficulty, fitted.difficulty, shipped.difficulty, 0.0)
        }
        val priorPrecision = 1.0 / priorVariance
        val fitPrecision = 1.0 / fitVariance
        val posterior = (shipped.difficulty * priorPrecision + fitted.difficulty * fitPrecision) /
            (priorPrecision + fitPrecision)
        val weight = fitPrecision / (priorPrecision + fitPrecision)
        return ShrunkItem(shipped.id, shipped.difficulty, fitted.difficulty, posterior, weight)
    }

    /** Applies [shrink] across a calibration, skipping items the fit did not really cover. */
    fun merge(
        shipped: List<IrtItem>,
        calibration: ItemCalibrator.Calibration,
        minWeight: Double = 0.25
    ): List<ShrunkItem> = shipped.mapNotNull { item ->
        val fitted = calibration.item(item.id) ?: return@mapNotNull null
        val shrunk = shrink(item, fitted)
        if (shrunk.weightOnFit < minWeight) null else shrunk
    }

    /** A one-line description of how much moved, for the report. */
    fun describe(changes: List<ShrunkItem>): String {
        if (changes.isEmpty()) return "no item moved enough to be rewritten"
        val moved = changes.count { abs(it.posterior - it.shipped) >= 0.10 }
        val largest = changes.maxByOrNull { abs(it.posterior - it.shipped) }!!
        return "$moved of ${changes.size} items moved by at least 0.10 logits; " +
            "largest: ${largest.itemId} ${"%.2f".format(largest.shipped)} → ${"%.2f".format(largest.posterior)}"
    }

    /** Standard deviation helper kept here so the policy has no hidden numpy-shaped dependency. */
    fun sd(values: List<Double>): Double {
        if (values.size < 2) return 0.0
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
    }
}
