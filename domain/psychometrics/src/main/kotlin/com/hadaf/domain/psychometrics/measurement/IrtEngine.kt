package com.hadaf.domain.psychometrics.measurement

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Ability scoring for every HADAF battery, on one scale.
 *
 * The app used to answer one question only — did the stage clear its bar — which is enough to
 * unlock the next stage and nothing like enough to say how good the run was. A 74 % clear at
 * stage 4 and a 74 % clear at stage 30 are not the same performance, and the classical score
 * cannot tell them apart because it ignores which items were attempted.
 *
 * Item Response Theory can, because it scores the person and the item on the same latent line.
 *
 * Sources
 * - Embretson, S. E., & Reise, S. P. (2000). *Item Response Theory for Psychologists*. Erlbaum.
 *   The 1PL/2PL/3PL forms and the item information function used in [IrtMath].
 * - Bock, R. D., & Mislevy, R. J. (1982). Adaptive EAP estimation of ability in a
 *   microcomputer environment. *Applied Psychological Measurement*, 6(4), 431–444.
 *   The grid posterior whose mean is [EapAbilityEstimator]'s estimate.
 * - van der Linden, W. J., & Glas, C. A. W. (2010). *Elements of Adaptive Testing*. Springer.
 *   Maximum-information selection, exposure control and the standard-error stopping rule.
 * - Weintraub, S., et al. (2013). Cognition assessment using the NIH Toolbox. *Neurology*,
 *   80(11 Suppl 3), S54–S64. The standard-score (M = 100, SD = 15) and T-score (M = 50,
 *   SD = 10) conventions that [StandardScoreScale] reports in.
 *
 * Everything here is pure Kotlin: no Android, no Room, no Compose. That is deliberate — the
 * scoring can be unit-tested on a JVM without an emulator, which is how
 * `IrtEngineTest` proves it.
 */

/** Which logistic model to evaluate. Rasch fixes a = 1 and c = 0. */
enum class IrtModel {
    /** 1PL. Difficulty only: every item discriminates equally. */
    RASCH,

    /** 2PL. Adds per-item discrimination — the slope of the item characteristic curve. */
    TWO_PL,

    /** 3PL. Adds a lower asymptote, for multiple-choice items that can be guessed. */
    THREE_PL
}

/**
 * One calibrated item.
 *
 * @param difficulty [b] — the ability at which a person has even odds (2PL) or the midpoint
 *   between guessing and certainty (3PL). On the theta scale, so 0.0 is the calibration sample's
 *   mean ability.
 * @param discrimination [a] — how steeply the item separates people just above and just below
 *   [difficulty]. Must be positive; a negative value means the item is mis-keyed.
 * @param guessing [c] — the probability of a correct answer with zero ability. Only used by
 *   [IrtModel.THREE_PL]; four-option items conventionally start at 0.25 minus a small
 *   correction, because a real distractor is rarely pure noise.
 */
data class IrtItem(
    val id: String,
    val difficulty: Double,
    val discrimination: Double = 1.0,
    val guessing: Double = 0.0
) {
    init {
        require(discrimination > 0.0) { "discrimination must be positive, was $discrimination" }
        require(guessing in 0.0..1.0) { "guessing must be a probability, was $guessing" }
    }
}

/** One scored trial, ready to be fed to [EapAbilityEstimator]. */
data class IrtResponse(val itemId: String, val correct: Boolean)

/**
 * The result of an EAP pass.
 *
 * @param theta posterior mean on the latent scale.
 * @param standardError posterior standard deviation — the reciprocal square root of the test
 *   information, and the quantity an adaptive session stops on.
 * @param posterior normalised weights over the estimation grid, for plotting the curve.
 */
data class AbilityEstimate(
    val theta: Double,
    val standardError: Double,
    val posterior: DoubleArray
) {
    /** 95 % interval in theta units (1.96 SE). */
    val interval95: ClosedFloatingPointRange<Double>
        get() = (theta - 1.96 * standardError)..(theta + 1.96 * standardError)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AbilityEstimate) return false
        return theta == other.theta &&
            standardError == other.standardError &&
            posterior.contentEquals(other.posterior)
    }

    override fun hashCode(): Int {
        var result = theta.hashCode()
        result = 31 * result + standardError.hashCode()
        result = 31 * result + posterior.contentHashCode()
        return result
    }
}

/** Item characteristic curve, item information, and the small helpers around them. */
object IrtMath {

    /**
     * P(correct | theta) for [item] under [model].
     *
     * 1PL: `1 / (1 + e^-(theta - b))`
     * 2PL: `1 / (1 + e^-a(theta - b))`
     * 3PL: `c + (1 - c) * 2PL`
     */
    fun probability(item: IrtItem, theta: Double, model: IrtModel): Double {
        val a = if (model == IrtModel.RASCH) 1.0 else item.discrimination
        val logistic = 1.0 / (1.0 + exp(-a * (theta - item.difficulty)))
        return when (model) {
            IrtModel.RASCH, IrtModel.TWO_PL -> logistic
            IrtModel.THREE_PL -> item.guessing + (1.0 - item.guessing) * logistic
        }
    }

    /**
     * Fisher information at [theta].
     *
     * `I(theta) = a^2 * P * (1 - P)` for 1PL/2PL. For 3PL the guessing floor damps it:
     * `I = a^2 * (P - c)^2 * (1 - P) / (P * (1 - c)^2)`.
     *
     * This is the number an adaptive session maximises: an item is most informative where the
     * examinee has roughly even odds on it.
     */
    fun information(item: IrtItem, theta: Double, model: IrtModel): Double {
        val p = probability(item, theta, model)
        val a = if (model == IrtModel.RASCH) 1.0 else item.discrimination
        return when (model) {
            IrtModel.RASCH, IrtModel.TWO_PL -> a * a * p * (1.0 - p)
            IrtModel.THREE_PL -> {
                val c = item.guessing
                if (c >= 1.0) 0.0 else a * a * (p - c) * (p - c) * (1.0 - p) / (p * (1.0 - c) * (1.0 - c))
            }
        }
    }

    /** Sum of item information — the test information function at [theta]. */
    fun testInformation(items: List<IrtItem>, theta: Double, model: IrtModel): Double =
        items.sumOf { information(it, theta, model) }

    /** `SE(theta) = 1 / sqrt(I(theta))`; infinite when nothing is informative. */
    fun standardError(information: Double): Double =
        if (information <= 0.0) Double.POSITIVE_INFINITY else 1.0 / sqrt(information)

    /** The theta at which [item] informs most: its difficulty for 1PL/2PL. */
    fun peakTheta(item: IrtItem, model: IrtModel): Double = when (model) {
        IrtModel.RASCH, IrtModel.TWO_PL -> item.difficulty
        IrtModel.THREE_PL -> {
            // Maximising the 3PL information has a closed form only through the derivative;
            // a coarse scan is exact enough for the millisecond it costs at session start.
            var best = item.difficulty
            var bestInfo = -1.0
            var theta = item.difficulty - 2.0
            while (theta <= item.difficulty + 2.0) {
                val info = information(item, theta, model)
                if (info > bestInfo) {
                    bestInfo = info
                    best = theta
                }
                theta += 0.05
            }
            best
        }
    }
}

/**
 * Expected a posteriori ability estimation over a fixed grid.
 *
 * The grid is what makes this usable offline: a 61-point grid from -3 to +3 evaluates the
 * posterior in microseconds, so it can run after every trial on the main thread if it has to,
 * and it never fails to produce an estimate (unlike maximum likelihood, which is undefined
 * while the response string is all-correct or all-wrong — exactly the pattern a first session
 * produces).
 *
 * @param gridTheta the ability grid; symmetric and centred on the prior mean by default.
 * @param priorSd standard deviation of the normal prior. A tighter prior shrinks a short
 *   session harder toward the mean, which is the right behaviour for five trials and the wrong
 *   one for fifty — hence the parameter.
 */
class EapAbilityEstimator(
    val gridTheta: DoubleArray = defaultGrid(),
    val priorSd: Double = 1.0
) {
    private val priorWeights: DoubleArray = normalise(
        DoubleArray(gridTheta.size) { i ->
            val z = gridTheta[i] / priorSd
            exp(-0.5 * z * z)
        }
    )

    /**
     * Scores [responses] against [items].
     *
     * Items missing from [items] are skipped rather than treated as wrong: an administration
     * log can contain a trial the calibration never saw, and silently scoring it is worse than
     * scoring one fewer trial.
     */
    fun estimate(
        responses: List<IrtResponse>,
        items: Map<String, IrtItem>,
        model: IrtModel = IrtModel.TWO_PL
    ): AbilityEstimate {
        val logLikelihood = DoubleArray(gridTheta.size) { 0.0 }
        for (response in responses) {
            val item = items[response.itemId] ?: continue
            for (k in gridTheta.indices) {
                val p = IrtMath.probability(item, gridTheta[k], model)
                val term = if (response.correct) p else 1.0 - p
                // Floor keeps a single certain item from driving the whole posterior to zero.
                logLikelihood[k] += ln(term.coerceAtLeast(1e-9))
            }
        }

        val posterior = DoubleArray(gridTheta.size)
        var maxLog = Double.NEGATIVE_INFINITY
        for (k in logLikelihood.indices) {
            val value = logLikelihood[k] + ln(priorWeights[k].coerceAtLeast(1e-12))
            posterior[k] = value
            if (value > maxLog) maxLog = value
        }
        for (k in posterior.indices) posterior[k] = exp(posterior[k] - maxLog)
        val normalised = normalise(posterior)

        var mean = 0.0
        for (k in gridTheta.indices) mean += gridTheta[k] * normalised[k]
        var variance = 0.0
        for (k in gridTheta.indices) {
            val d = gridTheta[k] - mean
            variance += d * d * normalised[k]
        }
        return AbilityEstimate(theta = mean, standardError = sqrt(variance), posterior = normalised)
    }

    companion object {
        /** -3.00 .. +3.00 in 0.10 steps — 61 points, the usual EAP grid. */
        fun defaultGrid(): DoubleArray = DoubleArray(61) { -3.0 + 0.1 * it }
    }
}

/**
 * Maximum-information item selection with a simple exposure cap.
 *
 * Sources: van der Linden & Glas (2010) for the criterion; Sympson & Hetter (1985) for the
 * exposure idea, simplified here to a hard ceiling because a solo offline app has no test
 * security to protect — only repetition to avoid.
 *
 * @param maxExposureRate an item already seen in this fraction of sessions stops being selected,
 *   which stops a two-item pool from becoming the whole app.
 */
class MaximumInformationSelector(
    private val items: List<IrtItem>,
    private val exposureCounts: Map<String, Int> = emptyMap(),
    private val sessionsObserved: Int = 0,
    private val maxExposureRate: Double = 0.25
) {
    /**
     * The most informative unused item at [theta], or null when the pool is exhausted.
     *
     * Ties break toward the lower id so a session is reproducible from its log.
     */
    fun select(
        theta: Double,
        used: Set<String>,
        model: IrtModel = IrtModel.TWO_PL
    ): IrtItem? {
        var best: IrtItem? = null
        var bestInfo = -1.0
        for (item in items) {
            if (item.id in used) continue
            if (sessionsObserved > 0 && maxExposureRate < 1.0) {
                val rate = (exposureCounts[item.id] ?: 0).toDouble() / sessionsObserved
                if (rate > maxExposureRate) continue
            }
            val info = IrtMath.information(item, theta, model)
            if (info > bestInfo || (info == bestInfo && best != null && item.id < best.id)) {
                bestInfo = info
                best = item
            }
        }
        return best
    }
}

/**
 * Reporting scales.
 *
 * The app speaks in percentages, but a percentage is not a score: 80 % on a bank of four is
 * noise, while 80 % on a bank of forty is a measurement. These helpers put both on the
 * conventional scales that clinicians, teachers and — more to the point — the person using the
 * app already understand.
 *
 * Sources: Weintraub et al. (2013) for the standards; the percentile mapping is the normal
 * distribution's CDF, so 100 is the 50th percentile and 130 is the 97.7th.
 */
object StandardScoreScale {

    const val MEAN: Double = 100.0
    const val SD: Double = 15.0

    /** Linear conversion from the theta scale onto M = 100, SD = 15. */
    fun fromTheta(theta: Double, thetaMean: Double = 0.0, thetaSd: Double = 1.0): Double {
        require(thetaSd > 0.0) { "thetaSd must be positive" }
        val standard = MEAN + SD * (theta - thetaMean) / thetaSd
        return standard.coerceIn(40.0, 160.0)
    }

    /** T-score: M = 50, SD = 10. */
    fun tScore(standardScore: Double): Double = 50.0 + 10.0 * (standardScore - MEAN) / SD

    /** Percentile rank in 0..100, from the normal CDF. */
    fun percentile(standardScore: Double): Double {
        val z = (standardScore - MEAN) / SD
        return (100.0 * normalCdf(z)).coerceIn(0.1, 99.9)
    }

    /** 95 % confidence interval around a score, given its standard error of measurement. */
    fun interval95(standardScore: Double, standardErrorOfMeasurement: Double): ClosedFloatingPointRange<Double> {
        val half = 1.96 * standardErrorOfMeasurement
        return (standardScore - half)..(standardScore + half)
    }

    /** The qualitative band a clinician would write next to the number. */
    fun band(standardScore: Double): ScoreBand = when {
        standardScore >= 130.0 -> ScoreBand.EXCEPTIONALLY_HIGH
        standardScore >= 120.0 -> ScoreBand.WELL_ABOVE_AVERAGE
        standardScore >= 110.0 -> ScoreBand.ABOVE_AVERAGE
        standardScore >= 90.0 -> ScoreBand.AVERAGE
        standardScore >= 80.0 -> ScoreBand.BELOW_AVERAGE
        standardScore >= 70.0 -> ScoreBand.WELL_BELOW_AVERAGE
        else -> ScoreBand.EXCEPTIONALLY_LOW
    }

    /** Abramowitz & Stegun 7.1.26 — max error 1.5e-7, far below anything a score can carry. */
    fun normalCdf(z: Double): Double {
        val sign = if (z < 0.0) -1.0 else 1.0
        val x = abs(z) / sqrt(2.0)
        val t = 1.0 / (1.0 + 0.3275911 * x)
        val poly = t * (0.254829592 + t * (-0.284496736 + t * (1.421413741 + t * (-1.453152027 + t * 1.061405429))))
        val erf = 1.0 - poly * exp(-x * x)
        return 0.5 * (1.0 + sign * erf)
    }
}

/** Qualitative bands, in the wording the app shows. */
enum class ScoreBand { EXCEPTIONALLY_LOW, WELL_BELOW_AVERAGE, BELOW_AVERAGE, AVERAGE, ABOVE_AVERAGE, WELL_ABOVE_AVERAGE, EXCEPTIONALLY_HIGH }

/**
 * Reliability, the part of measurement that says how much of a change is real.
 *
 * A training app's central claim is "you improved". Without these numbers that claim is a
 * feeling. [reliableChangeIndex] is the one that matters day to day: it converts a difference
 * between two sessions into the smallest difference the instrument could have detected anyway.
 *
 * Sources
 * - Cronbach, L. J. (1951). Coefficient alpha and the internal structure of tests.
 *   *Psychometrika*, 16(3), 297–334.
 * - Jacobson, N. S., & Truax, P. (1991). Clinical significance: a statistical approach to
 *   defining meaningful change. *Journal of Consulting and Clinical Psychology*, 59(1), 12–19.
 */
object Reliability {

    /** Spearman–Brown: the reliability of a test twice as long. */
    fun spearmanBrown(halfReliability: Double, parts: Int = 2): Double {
        require(parts >= 2) { "parts must be at least 2" }
        return parts * halfReliability / (1.0 + (parts - 1) * halfReliability)
    }

    /** Cronbach's alpha from item variances and the total variance. */
    fun cronbachAlpha(itemVariances: List<Double>, totalVariance: Double): Double {
        require(totalVariance > 0.0) { "totalVariance must be positive" }
        val k = itemVariances.size
        require(k >= 2) { "alpha needs at least two items" }
        return (k / (k - 1.0)) * (1.0 - itemVariances.sum() / totalVariance)
    }

    /** SEM = SD * sqrt(1 - reliability). */
    fun standardErrorOfMeasurement(observedSd: Double, reliability: Double): Double {
        require(reliability in 0.0..1.0) { "reliability must be a proportion, was $reliability" }
        return observedSd * sqrt(1.0 - reliability)
    }

    /**
     * Reliable change index: `(post - pre) / (SEM * sqrt(2))`.
     *
     * |RCI| > 1.96 is the conventional 95 % threshold. Anything under it is practice noise,
     * and the app should say so rather than celebrate it.
     */
    fun reliableChangeIndex(pre: Double, post: Double, standardErrorOfMeasurement: Double): Double {
        require(standardErrorOfMeasurement > 0.0) { "SEM must be positive" }
        return (post - pre) / (standardErrorOfMeasurement * sqrt(2.0))
    }

    /** Is this difference larger than the instrument's own noise? */
    fun isReliableChange(pre: Double, post: Double, standardErrorOfMeasurement: Double): Boolean =
        abs(reliableChangeIndex(pre, post, standardErrorOfMeasurement)) > 1.96
}

/** Scales [values] to sum to one, falling back to a uniform distribution on degenerate sums. */
private fun normalise(values: DoubleArray): DoubleArray {
    val total = values.sum()
    if (total <= 0.0 || total.isNaN()) {
        val uniform = 1.0 / values.size
        return DoubleArray(values.size) { uniform }
    }
    return DoubleArray(values.size) { values[it] / total }
}
