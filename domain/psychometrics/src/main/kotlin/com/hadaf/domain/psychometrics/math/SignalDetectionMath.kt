package com.hadaf.domain.psychometrics.math

import com.hadaf.domain.psychometrics.model.OutlierFlag
import com.hadaf.domain.psychometrics.model.RawTrialObservation
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Immutable Signal Detection Theory & Chronometric Summary computed from raw trial observations.
 */
data class PsychometricSessionSummary(
    val totalTrials: Int,
    val validTrials: Int,
    val anticipatoryCount: Int,
    val lapseCount: Int,
    val timeoutCount: Int,
    val accuracy: Double,
    val hitRate: Double,
    val falseAlarmRate: Double,
    val dPrime: Double,
    val responseBiasBeta: Double,
    val criterionC: Double,
    val medianRtMs: Double,
    val iqrRtMs: Double,
    val meanRtMs: Double,
    val sdRtMs: Double,
    val rtCoefficientOfVariation: Double,
    val inverseEfficiencyScoreMs: Double,
    val cowanCapacityK: Double,
    val switchCostMs: Double?,
    val mixingCostMs: Double?,
    val congruenceEffectMs: Double?,
    val commissionErrors: Int,
    val omissionErrors: Int,
    val eccentricityAccuracy: Map<Int, Double>,
    val trialFlags: Map<Int, OutlierFlag>
)

/**
 * Pure, deterministic Signal Detection Theory and Chronometric Statistics Engine.
 *
 * Implements:
 * - Hautus (1995) log-linear correction for extreme hit/false-alarm rates (DOI: 10.3758/BF03203619)
 * - Acklam's rational approximation for the inverse standard normal CDF (error < 1.15e-9)
 * - Cowan (2001) working memory capacity K = S * (H - FA) (DOI: 10.1017/S0140525X01003922)
 * - Townsend & Ashby Inverse Efficiency Score IES = MedianCorrectRT / (1 - PE)
 * - Monsell (2003) Switch Cost & Mixing Cost and Eriksen (1974) Congruence Effect
 */
object SignalDetectionMath {

    private const val ANTICIPATORY_THRESHOLD_MS = 100.0
    private const val LAPSE_Z_MULTIPLIER = 3.0

    /**
     * Acklam's full-precision rational approximation to the standard normal inverse CDF Phi^-1(p).
     * Maximum relative error < 1.15e-9 across (0, 1).
     */
    fun inverseStandardNormal(pInput: Double): Double {
        val p = pInput.coerceIn(1e-9, 1.0 - 1e-9)

        val a1 = -3.969683028665376e+01
        val a2 = 2.209460984245205e+02
        val a3 = -2.759285104469687e+02
        val a4 = 1.383577518672690e+02
        val a5 = -3.066479806614716e+01
        val a6 = 2.506628277459239e+00

        val b1 = -5.447609879822406e+01
        val b2 = 1.615858368580409e+02
        val b3 = -1.556989798598866e+02
        val b4 = 6.680131188771972e+01
        val b5 = -1.328068155288572e+01

        val c1 = -7.784894002430293e-03
        val c2 = -3.223964580411365e-01
        val c3 = -2.400758277161838e+00
        val c4 = -2.549732539343734e+00
        val c5 = 4.374664141464968e+00
        val c6 = 2.938163982698783e+00

        val d1 = 7.784695709041462e-03
        val d2 = 3.224671290700398e-01
        val d3 = 2.445134137142996e+00
        val d4 = 3.754408661907416e+00

        val pLow = 0.02425
        val pHigh = 1.0 - pLow

        return when {
            p < pLow -> {
                val q = sqrt(-2.0 * ln(p))
                (((((c1 * q + c2) * q + c3) * q + c4) * q + c5) * q + c6) /
                    ((((d1 * q + d2) * q + d3) * q + d4) * q + 1.0)
            }
            p <= pHigh -> {
                val q = p - 0.5
                val r = q * q
                (((((a1 * r + a2) * r + a3) * r + a4) * r + a5) * r + a6) * q /
                    (((((b1 * r + b2) * r + b3) * r + b4) * r + b5) * r + 1.0)
            }
            else -> {
                val q = sqrt(-2.0 * ln(1.0 - p))
                -(((((c1 * q + c2) * q + c3) * q + c4) * q + c5) * q + c6) /
                    ((((d1 * q + d2) * q + d3) * q + d4) * q + 1.0)
            }
        }
    }

    /**
     * Computes Signal Detection Theory sensitivity (d'), likelihood-ratio response bias (beta),
     * and decision criterion (c) using Hautus (1995) log-linear correction:
     * H_adj = (hits + 0.5) / (signalTrials + 1.0)
     * FA_adj = (falseAlarms + 0.5) / (noiseTrials + 1.0)
     */
    fun computeSdtMetrics(
        hits: Int,
        signalTrials: Int,
        falseAlarms: Int,
        noiseTrials: Int
    ): Triple<Double, Double, Double> {
        val adjHitRate = if (signalTrials > 0) {
            (hits + 0.5) / (signalTrials + 1.0)
        } else {
            0.5
        }
        val adjFaRate = if (noiseTrials > 0) {
            (falseAlarms + 0.5) / (noiseTrials + 1.0)
        } else {
            0.5
        }
        val zH = inverseStandardNormal(adjHitRate)
        val zFa = inverseStandardNormal(adjFaRate)
        val dPrime = zH - zFa
        val beta = exp((zFa * zFa - zH * zH) / 2.0)
        val criterionC = -0.5 * (zH + zFa)
        return Triple(dPrime, beta, criterionC)
    }

    /**
     * Computes Cowan's Working Memory Capacity K = S * (H - FA), clamped to [0.0, setSize].
     */
    fun computeCowanK(setSize: Int, hitRate: Double, falseAlarmRate: Double): Double {
        if (setSize <= 0) return 0.0
        val rawK = setSize.toDouble() * (hitRate - falseAlarmRate)
        return rawK.coerceIn(0.0, setSize.toDouble())
    }

    /**
     * Exact linear-interpolated percentile over a non-empty sorted list of Double values.
     */
    fun percentile(sortedValues: List<Double>, fraction: Double): Double {
        if (sortedValues.isEmpty()) return 0.0
        if (sortedValues.size == 1) return sortedValues[0]
        val clamped = fraction.coerceIn(0.0, 1.0)
        val position = clamped * (sortedValues.size - 1)
        val lower = position.toInt()
        val upper = min(sortedValues.size - 1, lower + 1)
        val weight = position - lower
        return sortedValues[lower] * (1.0 - weight) + sortedValues[upper] * weight
    }

    /**
     * Classifies raw trials for anticipatory responses (<100ms), attentional lapses (> mean + 3 SD),
     * and timeouts without mutating raw trial records.
     */
    fun classifyTrialOutliers(trials: List<RawTrialObservation>): Map<Int, OutlierFlag> {
        if (trials.isEmpty()) return emptyMap()

        val nonAnticipatoryRts = trials.mapNotNull { t ->
            val rt = t.reactionTimeMs
            if (rt != null && rt >= ANTICIPATORY_THRESHOLD_MS) rt else null
        }

        val sortedNonAnticipatory = nonAnticipatoryRts.sorted()
        val centerRt = if (sortedNonAnticipatory.isNotEmpty()) {
            percentile(sortedNonAnticipatory, 0.50)
        } else {
            0.0
        }
        val absDeviations = sortedNonAnticipatory.map { abs(it - centerRt) }.sorted()
        val mad = if (absDeviations.isNotEmpty()) percentile(absDeviations, 0.50) else 0.0
        // Consistent normal-equivalent scale estimator: sigma_robust = 1.4826 * MAD (Leys et al., 2013)
        val robustSd = if (mad > 1e-6) {
            1.4826 * mad
        } else if (sortedNonAnticipatory.size > 1) {
            val meanRt = sortedNonAnticipatory.average()
            sqrt(
                sortedNonAnticipatory.sumOf { (it - meanRt) * (it - meanRt) } /
                    (sortedNonAnticipatory.size - 1).toDouble()
            )
        } else {
            0.0
        }
        val lapseUpperBound = if (robustSd > 0.0 && sortedNonAnticipatory.size >= 5) {
            centerRt + LAPSE_Z_MULTIPLIER * robustSd
        } else {
            Double.POSITIVE_INFINITY
        }

        val flags = LinkedHashMap<Int, OutlierFlag>(trials.size)
        for (trial in trials) {
            val rt = trial.reactionTimeMs
            flags[trial.trialIndex] = when {
                rt == null -> OutlierFlag.TIMEOUT
                rt < ANTICIPATORY_THRESHOLD_MS -> OutlierFlag.ANTICIPATORY_SUB_100MS
                rt > lapseUpperBound -> OutlierFlag.LAPSE_OVER_3SD
                else -> OutlierFlag.VALID
            }
        }
        return flags
    }

    /**
     * Full session psychometric evaluation across VISION and BRAIN paradigms.
     */
    fun analyzeTrials(trials: List<RawTrialObservation>): PsychometricSessionSummary {
        if (trials.isEmpty()) {
            return PsychometricSessionSummary(
                totalTrials = 0,
                validTrials = 0,
                anticipatoryCount = 0,
                lapseCount = 0,
                timeoutCount = 0,
                accuracy = 0.0,
                hitRate = 0.0,
                falseAlarmRate = 0.0,
                dPrime = 0.0,
                responseBiasBeta = 1.0,
                criterionC = 0.0,
                medianRtMs = 0.0,
                iqrRtMs = 0.0,
                meanRtMs = 0.0,
                sdRtMs = 0.0,
                rtCoefficientOfVariation = 0.0,
                inverseEfficiencyScoreMs = 0.0,
                cowanCapacityK = 0.0,
                switchCostMs = null,
                mixingCostMs = null,
                congruenceEffectMs = null,
                commissionErrors = 0,
                omissionErrors = 0,
                eccentricityAccuracy = emptyMap(),
                trialFlags = emptyMap()
            )
        }

        val flags = classifyTrialOutliers(trials)
        val anticipatoryCount = flags.values.count { it == OutlierFlag.ANTICIPATORY_SUB_100MS }
        val lapseCount = flags.values.count { it == OutlierFlag.LAPSE_OVER_3SD }
        val timeoutCount = flags.values.count { it == OutlierFlag.TIMEOUT }

        val validObservations = trials.filter { flags[it.trialIndex] == OutlierFlag.VALID }
        val evaluationPool = validObservations.ifEmpty { trials }

        val signalTrials = trials.count { it.isSignalTrial }
        val noiseTrials = trials.count { !it.isSignalTrial }
        val hits = trials.count { it.isSignalTrial && it.userRespondedSignal && flags[it.trialIndex] != OutlierFlag.ANTICIPATORY_SUB_100MS }
        val falseAlarms = trials.count { !it.isSignalTrial && it.userRespondedSignal }
        val omissionErrors = trials.count { it.isSignalTrial && !it.userRespondedSignal }
        val commissionErrors = falseAlarms

        val rawHitRate = if (signalTrials > 0) hits.toDouble() / signalTrials else 0.0
        val rawFaRate = if (noiseTrials > 0) falseAlarms.toDouble() / noiseTrials else 0.0
        val (dPrime, beta, criterionC) = computeSdtMetrics(
            hits = hits,
            signalTrials = signalTrials,
            falseAlarms = falseAlarms,
            noiseTrials = noiseTrials
        )

        val correctTrials = trials.count {
            it.isCorrect && flags[it.trialIndex] != OutlierFlag.ANTICIPATORY_SUB_100MS
        }
        val accuracy = correctTrials.toDouble() / trials.size.toDouble()

        val validCorrectRts = evaluationPool
            .filter { it.isCorrect }
            .mapNotNull { it.reactionTimeMs }
            .sorted()

        val fallbackRts = evaluationPool.mapNotNull { it.reactionTimeMs }.sorted()
        val rtsForDistribution = validCorrectRts.ifEmpty { fallbackRts }

        val medianRt = percentile(rtsForDistribution, 0.50)
        val q1Rt = percentile(rtsForDistribution, 0.25)
        val q3Rt = percentile(rtsForDistribution, 0.75)
        val iqrRt = max(0.0, q3Rt - q1Rt)
        val meanRt = if (rtsForDistribution.isNotEmpty()) rtsForDistribution.average() else 0.0
        val sdRt = if (rtsForDistribution.size > 1) {
            sqrt(
                rtsForDistribution.sumOf { (it - meanRt) * (it - meanRt) } /
                    (rtsForDistribution.size - 1).toDouble()
            )
        } else {
            0.0
        }
        val rtCv = if (meanRt > 1e-6) sdRt / meanRt else 0.0

        val clampedAccuracy = max(0.05, accuracy)
        val ies = if (medianRt > 0.0) medianRt / clampedAccuracy else 0.0

        val meanSetSize = trials.map { it.setSize }.average().toInt().coerceAtLeast(1)
        val cowanK = computeCowanK(
            setSize = meanSetSize,
            hitRate = if (signalTrials > 0) rawHitRate else accuracy,
            falseAlarmRate = if (noiseTrials > 0) rawFaRate else (1.0 - accuracy) * 0.5
        )

        // Executive Condition Contrasts: Switch Cost, Mixing Cost, Congruence Effect
        val switchRts = evaluationPool.filter { it.isCorrect && it.conditionTag == "SWITCH" }.mapNotNull { it.reactionTimeMs }.sorted()
        val repeatRts = evaluationPool.filter { it.isCorrect && it.conditionTag == "REPEAT" }.mapNotNull { it.reactionTimeMs }.sorted()
        val singleRts = evaluationPool.filter { it.isCorrect && it.conditionTag == "SINGLE" }.mapNotNull { it.reactionTimeMs }.sorted()

        val switchCost = if (switchRts.isNotEmpty() && repeatRts.isNotEmpty()) {
            percentile(switchRts, 0.50) - percentile(repeatRts, 0.50)
        } else {
            null
        }

        val mixingCost = if (repeatRts.isNotEmpty() && singleRts.isNotEmpty()) {
            percentile(repeatRts, 0.50) - percentile(singleRts, 0.50)
        } else {
            null
        }

        val incongruentRts = evaluationPool.filter { it.isCorrect && it.conditionTag == "INCONGRUENT" }.mapNotNull { it.reactionTimeMs }.sorted()
        val congruentRts = evaluationPool.filter { it.isCorrect && it.conditionTag == "CONGRUENT" }.mapNotNull { it.reactionTimeMs }.sorted()
        val congruenceEffect = if (incongruentRts.isNotEmpty() && congruentRts.isNotEmpty()) {
            percentile(incongruentRts, 0.50) - percentile(congruentRts, 0.50)
        } else {
            null
        }

        val eccentricityBuckets = trials
            .filter { abs(it.eccentricityDegrees) > 0.01 }
            .groupBy { it.eccentricityDegrees.toInt() }
            .mapValues { (_, list) ->
                list.count { it.isCorrect }.toDouble() / list.size.toDouble()
            }

        return PsychometricSessionSummary(
            totalTrials = trials.size,
            validTrials = validObservations.size,
            anticipatoryCount = anticipatoryCount,
            lapseCount = lapseCount,
            timeoutCount = timeoutCount,
            accuracy = accuracy,
            hitRate = rawHitRate,
            falseAlarmRate = rawFaRate,
            dPrime = dPrime,
            responseBiasBeta = beta,
            criterionC = criterionC,
            medianRtMs = medianRt,
            iqrRtMs = iqrRt,
            meanRtMs = meanRt,
            sdRtMs = sdRt,
            rtCoefficientOfVariation = rtCv,
            inverseEfficiencyScoreMs = ies,
            cowanCapacityK = cowanK,
            switchCostMs = switchCost,
            mixingCostMs = mixingCost,
            congruenceEffectMs = congruenceEffect,
            commissionErrors = commissionErrors,
            omissionErrors = omissionErrors,
            eccentricityAccuracy = eccentricityBuckets,
            trialFlags = flags
        )
    }
}
