package com.hadaf.domain.psychometrics.quality

import com.hadaf.domain.psychometrics.model.RawTrialObservation
import kotlin.math.abs

/**
 * Was this run a measurement, or was it someone tapping a phone on a bus?
 *
 * Every laboratory in the app records reaction times. A session where the last third is 40 % slower
 * than the first is not a worse session — it is a *different* session, and scoring it as ability
 * quietly poisons the ladder. The classical treatment of this in sustained-attention work is to
 * separate fatigue (a trend) from lapses (isolated extremes) from a speed–accuracy trade
 * (both moving together), and to flag rather than to delete.
 *
 * Sources
 * - Theil, H. (1950). A rank-invariant method of linear and polynomial regression analysis.
 *   *Proceedings of the Royal Netherlands Academy of Sciences*, 53, 386–392; Sen, P. K. (1968).
 *   Estimates of the regression coefficient based on Kendall's tau. *JASA*, 63(324), 1379–1389.
 *   The robust slope used for the fatigue test.
 * - Ratcliff, R., & Van Dongen, H. P. A. (2011). Diffusion model for one-choice reaction-time
 *   tasks and the cognitive effects of sleep deprivation. *PNAS*, 108(27), 11285–11290.
 *   Lapses as a distinct tail, not as "slow trials".
 * - Robertson, I. H., et al. (1997). "Oops!": performance correlates of everyday attentional
 *   failures. *Neuropsychologia*, 35(6), 747–758. The SART's lapse criterion (RT < 200 ms is a
 *   premature response, not an answer).
 */
object SessionQuality {

    /** One trial as quality analysis needs it: when it happened, how fast, and whether it was right. */
    data class Trial(val index: Int, val reactionTimeMs: Double, val correct: Boolean)

    enum class Flag {
        /** Reaction time drifts upward across the session faster than the noise allows. */
        FATIGUE,

        /** Too many isolated extremes: attention failed rather than slowed. */
        LAPSE_HEAVY,

        /** Answers got faster while accuracy fell — the person traded accuracy for speed. */
        SPEED_ACCURACY_TRADE,

        /** A large share of responses under 200 ms: anticipation, not measurement. */
        ANTICIPATION,

        /** So few usable trials that any score is a guess. */
        TOO_FEW_TRIALS
    }

    data class Report(
        val medianRtMs: Double,
        val robustSlopeMsPerTrial: Double,
        val lapseRate: Double,
        val anticipationRate: Double,
        val accuracyFirstHalf: Double,
        val accuracySecondHalf: Double,
        val flags: Set<Flag>
    ) {
        /** A flagged session may still be shown — but not used to move the ladder. */
        val isUsableForLadder: Boolean
            get() = Flag.TOO_FEW_TRIALS !in flags && Flag.ANTICIPATION !in flags
    }

    private const val MIN_TRIALS = 8
    private const val PREMATURE_MS = 200.0

    /**
     * Gate a session straight from its observation log.
     *
     * A protocol that does not time its trials — reading comprehension, a typing drill with no
     * keystroke clock — has nothing to judge and must not be punished for it. Fewer than
     * [minTimedTrials] timed responses therefore returns a neutral report: no flags, usable for the
     * ladder. Only timed evidence may block a stage.
     */
    fun gate(observations: List<RawTrialObservation>, minTimedTrials: Int = MIN_TRIALS): Report {
        val timed = observations.mapIndexedNotNull { index, observation ->
            observation.reactionTimeMs?.let { Trial(index = index, reactionTimeMs = it, correct = observation.isCorrect) }
        }
        if (timed.size < minTimedTrials) {
            return Report(
                medianRtMs = median(timed.map { it.reactionTimeMs }),
                robustSlopeMsPerTrial = 0.0,
                lapseRate = 0.0,
                anticipationRate = 0.0,
                accuracyFirstHalf = 0.0,
                accuracySecondHalf = 0.0,
                flags = emptySet()
            )
        }
        return analyse(timed)
    }

    fun analyse(trials: List<Trial>): Report {
        if (trials.size < MIN_TRIALS) {
            return Report(
                medianRtMs = trials.map { it.reactionTimeMs }.sorted().let {
                    if (it.isEmpty()) 0.0 else it[it.size / 2]
                },
                robustSlopeMsPerTrial = 0.0,
                lapseRate = 0.0,
                anticipationRate = 0.0,
                accuracyFirstHalf = 0.0,
                accuracySecondHalf = 0.0,
                flags = setOf(Flag.TOO_FEW_TRIALS)
            )
        }

        val rts = trials.map { it.reactionTimeMs }
        val median = median(rts)
        val deviations = rts.map { abs(it - median) }
        val mad = median(deviations).coerceAtLeast(1.0)
        val lapseThreshold = median + 3.0 * 1.4826 * mad

        val lapseRate = rts.count { it > lapseThreshold }.toDouble() / rts.size
        val anticipationRate = rts.count { it < PREMATURE_MS }.toDouble() / rts.size
        val slope = theilSenSlope(trials)

        val half = trials.size / 2
        val firstHalf = trials.take(half)
        val secondHalf = trials.takeLast(half)
        val accuracyFirst = if (firstHalf.isEmpty()) 0.0 else firstHalf.count { it.correct }.toDouble() / firstHalf.size
        val accuracySecond = if (secondHalf.isEmpty()) 0.0 else secondHalf.count { it.correct }.toDouble() / secondHalf.size

        val flags = mutableSetOf<Flag>()
        if (slope > 0.02 * median) flags += Flag.FATIGUE
        if (lapseRate > 0.12) flags += Flag.LAPSE_HEAVY
        if (anticipationRate > 0.20) flags += Flag.ANTICIPATION
        if (accuracySecond + 0.10 < accuracyFirst && median(trials.takeLast(half).map { it.reactionTimeMs }) < median(trials.take(half).map { it.reactionTimeMs })) {
            flags += Flag.SPEED_ACCURACY_TRADE
        }

        return Report(
            medianRtMs = median,
            robustSlopeMsPerTrial = slope,
            lapseRate = lapseRate,
            anticipationRate = anticipationRate,
            accuracyFirstHalf = accuracyFirst,
            accuracySecondHalf = accuracySecond,
            flags = flags
        )
    }

    /**
     * Theil–Sen slope: the median of all pairwise slopes.
     *
     * Chosen over least squares because a single 4-second outlier — a notification, a dropped
     * phone — would otherwise decide whether the session "shows fatigue".
     */
    fun theilSenSlope(trials: List<Trial>): Double {
        if (trials.size < 2) return 0.0
        val slopes = mutableListOf<Double>()
        for (i in trials.indices) {
            for (j in i + 1 until trials.size) {
                val dx = (trials[j].index - trials[i].index).toDouble()
                if (dx != 0.0) slopes += (trials[j].reactionTimeMs - trials[i].reactionTimeMs) / dx
            }
        }
        return if (slopes.isEmpty()) 0.0 else median(slopes)
    }

    fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2.0 else sorted[middle]
    }
}
