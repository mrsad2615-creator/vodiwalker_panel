package com.hadaf.domain.psychometrics.adaptive

import com.hadaf.domain.psychometrics.model.AdaptationUserAction
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.CircadianWindow
import com.hadaf.domain.psychometrics.model.ExerciseId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Staircase paradigm mode per Levitt (1971) Transformed Up-Down Psychophysics.
 */
enum class StaircaseRule(val consecutiveCorrectToAdvance: Int, val targetThresholdAccuracy: Double) {
    TWO_DOWN_ONE_UP(consecutiveCorrectToAdvance = 2, targetThresholdAccuracy = 0.7071),
    THREE_DOWN_ONE_UP(consecutiveCorrectToAdvance = 3, targetThresholdAccuracy = 0.7937)
}

/**
 * Multi-variable telemetry vector fed into the local deterministic Adaptive Engine.
 */
data class AdaptiveInputVector(
    val exerciseId: ExerciseId,
    val currentDifficultyLevel: Int,
    val trialOutcomes: List<Boolean>,
    val trialReactionTimesMs: List<Double>,
    val sessionAccuracy: Double,
    val rtCoefficientOfVariation: Double,
    val circadianWindow: CircadianWindow,
    val circadianHistoricalDelta: Double = 0.0,
    val daysSinceLastSession: Double = 0.0,
    val priorPosteriorMean: Double? = null,
    val priorPosteriorSd: Double? = null,
    val staircaseRule: StaircaseRule = StaircaseRule.THREE_DOWN_ONE_UP
)

/**
 * Immutable Glass-Box Adaptation Decision output persisted to Room (`AdaptationDecisionEntity`)
 * and inspectable/overridable by the user in 1 tap.
 */
data class AdaptationDecisionSpec(
    val exerciseId: ExerciseId,
    val previousDifficulty: Int,
    val recommendedDifficulty: Int,
    val effectiveDifficulty: Int,
    val staircaseEstimate: Double,
    val questPosteriorMean: Double,
    val questPosteriorSd: Double,
    val errorBurstinessIndex: Double,
    val fatigueDetected: Boolean,
    val retentionDecayPenalty: Double,
    val circadianAdjustment: Double,
    val confidenceScore: Double,
    val userAction: AdaptationUserAction,
    val rationale: BilingualText,
    val factorBreakdown: List<BilingualText>
) {
    fun applyUserGovernance(
        action: AdaptationUserAction,
        manualOverrideDifficulty: Int? = null
    ): AdaptationDecisionSpec {
        val resolvedDifficulty = when (action) {
            AdaptationUserAction.OVERRIDDEN -> {
                (manualOverrideDifficulty ?: previousDifficulty)
                    .coerceIn(exerciseId.minDifficulty, exerciseId.maxDifficulty)
            }
            AdaptationUserAction.ACCEPTED,
            AdaptationUserAction.INSPECTED,
            AdaptationUserAction.PENDING -> recommendedDifficulty
        }
        return copy(
            userAction = action,
            effectiveDifficulty = resolvedDifficulty
        )
    }
}

/**
 * Deterministic, Glass-Box Hybrid Psychophysical Adaptive Engine.
 *
 * Synthesizes:
 * 1. Levitt (1971) Transformed Up-Down Staircase (2-down/1-up 70.7% or 3-down/1-up 79.4%)
 *    DOI: 10.1121/1.1912375
 * 2. Watson & Pelli (1983) Bayesian QUEST Weibull posterior threshold estimator
 *    DOI: 10.3758/BF03202828
 * 3. Multi-variable physiological/temporal dampers: RT CV stability, error-burstiness fatigue
 *    detector, circadian window delta, and inter-session retention decay.
 */
object BayesianAdaptiveEngine {

    private const val GRID_POINTS = 91 // 1.0 to 10.0 in steps of 0.1
    private const val MIN_DIFF = 1.0
    private const val MAX_DIFF = 10.0
    private const val WEIBULL_SLOPE_BETA = 1.65
    private const val GUESS_RATE_GAMMA = 0.15
    private const val LAPSE_RATE_DELTA = 0.03

    /**
     * Evaluates a completed session and returns a fully explainable adaptation recommendation.
     */
    fun computeAdaptation(input: AdaptiveInputVector): AdaptationDecisionSpec {
        val minLevel = input.exerciseId.minDifficulty
        val maxLevel = input.exerciseId.maxDifficulty
        val currentLevel = input.currentDifficultyLevel.coerceIn(minLevel, maxLevel)

        // 1. Transformed Up-Down Staircase Trajectory & Reversal Average (Levitt, 1971)
        val staircaseEstimate = runTransformedStaircase(
            startDifficulty = currentLevel.toDouble(),
            outcomes = input.trialOutcomes,
            rule = input.staircaseRule,
            minDiff = minLevel.toDouble(),
            maxDiff = maxLevel.toDouble()
        )

        // 2. Bayesian QUEST Posterior Estimation over [1.0 .. 10.0] (Watson & Pelli, 1983)
        val priorMean = (input.priorPosteriorMean ?: currentLevel.toDouble())
            .coerceIn(minLevel.toDouble(), maxLevel.toDouble())
        val priorSd = (input.priorPosteriorSd ?: 1.8).coerceIn(0.35, 3.0)
        val (questMean, questSd) = runQuestPosteriorUpdate(
            testedDifficulty = currentLevel.toDouble(),
            outcomes = input.trialOutcomes,
             sessionAccuracy = input.sessionAccuracy,
            targetThreshold = input.staircaseRule.targetThresholdAccuracy,
            priorMean = priorMean,
            priorSd = priorSd
        )

        // 3. Error Burstiness & Late-Session Fatigue Detection
        val (burstIndex, fatigueDetected) = detectErrorBurstinessAndFatigue(
            outcomes = input.trialOutcomes,
            rtsMs = input.trialReactionTimesMs
        )

        // 4. Multi-Variable Modifiers (RT Stability, Retention Decay, Circadian Alignment)
        val stabilityModifier = when {
            input.rtCoefficientOfVariation in 0.01..0.18 && input.sessionAccuracy >= input.staircaseRule.targetThresholdAccuracy -> +0.20
            input.rtCoefficientOfVariation > 0.42 -> -0.25
            else -> 0.0
        }

        val retentionPenalty = if (input.daysSinceLastSession > 3.0) {
            val rawDecay = 0.18 * kotlin.math.ln(1.0 + (input.daysSinceLastSession - 3.0))
            min(0.85, rawDecay)
        } else {
            0.0
        }

        val circadianAdj = input.circadianHistoricalDelta.coerceIn(-0.30, 0.30)
        val fatiguePenalty = if (fatigueDetected) -0.45 else 0.0

        // Fuse QUEST posterior (60%) + Staircase reversal threshold (40%) + multi-variable dampers
        val fusedContinuous = (0.60 * questMean + 0.40 * staircaseEstimate) +
            stabilityModifier - retentionPenalty + circadianAdj + fatiguePenalty

        // Step-size guardrail: maximum +/- 2 difficulty steps per session to preserve psychophysical stability
        val unclampedLevel = fusedContinuous.roundToInt()
        val recommendedLevel = unclampedLevel
            .coerceIn(currentLevel - 2, currentLevel + 2)
            .coerceIn(minLevel, maxLevel)

        val confidence = (1.0 - (questSd / 3.0)).coerceIn(0.25, 0.98)

        val shiftFa = when {
            recommendedLevel > currentLevel -> "افزایش سطح دشواری از $currentLevel به $recommendedLevel"
            recommendedLevel < currentLevel -> "کاهش کالیبره‌شده سطح دشواری از $currentLevel به $recommendedLevel"
            else -> "تثبیت سطح دشواری در تراز $currentLevel"
        }
        val shiftEn = when {
            recommendedLevel > currentLevel -> "Escalated difficulty from Level $currentLevel to Level $recommendedLevel"
            recommendedLevel < currentLevel -> "Calibrated step-down from Level $currentLevel to Level $recommendedLevel"
            else -> "Stabilized difficulty at Level $currentLevel"
        }

        val accPct = (input.sessionAccuracy * 100.0).roundToInt()
        val targetPct = (input.staircaseRule.targetThresholdAccuracy * 100.0).roundToInt()
        val qMeanStr = String.format(Locale.US, "%.2f", questMean)
        val qSdStr = String.format(Locale.US, "%.2f", questSd)
        val cvStr = String.format(Locale.US, "%.2f", input.rtCoefficientOfVariation)

        val rationale = BilingualText(
            fa = "$shiftFa بر پایه ترکیب الگوریتم پلکانی Levitt (هدف $targetPct٪، دقت شما: $accPct٪) و تخمینگر بیزی QUEST (میانگین پسین $qMeanStr ± $qSdStr)." +
                if (fatigueDetected) " الگوی خستگی/خوشه خطا در نیمه پایانی شناسایی و تعدیل ایمن اعمال شد." else "",
            en = "$shiftEn via hybrid Levitt staircase (${targetPct}% threshold target vs ${accPct}% observed) and Bayesian QUEST posterior ($qMeanStr ± $qSdStr)." +
                if (fatigueDetected) " Late-session error burst/RT fatigue detected; protective damping applied." else ""
        )

        val factors = buildList {
            add(
                BilingualText(
                    fa = "آستانه سایکوفیزیکی پلکانی (${input.staircaseRule.consecutiveCorrectToAdvance}-پایین/۱-بالا): ${String.format(Locale.US, "%.2f", staircaseEstimate)}",
                    en = "Psychophysical Staircase (${input.staircaseRule.consecutiveCorrectToAdvance}-down/1-up): ${String.format(Locale.US, "%.2f", staircaseEstimate)}"
                )
            )
            add(
                BilingualText(
                    fa = "تخمین پسین بیزی QUEST: $qMeanStr (عدم قطعیت ±$qSdStr)",
                    en = "Bayesian QUEST Posterior: $qMeanStr (uncertainty ±$qSdStr)"
                )
            )
            add(
                BilingualText(
                    fa = "ضریب تغییرات زمان واکنش (RT CV): $cvStr (تعدیل پایداری: ${String.format(Locale.US, "%+.2f", stabilityModifier)})",
                    en = "Reaction-Time Stability (RT CV): $cvStr (modifier: ${String.format(Locale.US, "%+.2f", stabilityModifier)})"
                )
            )
            add(
                BilingualText(
                    fa = "شاخص خوشه‌ای خطا و خستگی: ${String.format(Locale.US, "%.2f", burstIndex)} (${if (fatigueDetected) "خستگی تشخیص داده شد" else "پایدار"})",
                    en = "Error Burstiness & Fatigue Index: ${String.format(Locale.US, "%.2f", burstIndex)} (${if (fatigueDetected) "Fatigue damped" else "Nominal"})"
                )
            )
            add(
                BilingualText(
                    fa = "پنجره شبانه‌روزی (${input.circadianWindow.label.fa}) و افت فاصله جلسات: ${String.format(Locale.US, "%+.2f", circadianAdj - retentionPenalty)}",
                    en = "Circadian Window (${input.circadianWindow.label.en}) & Retention Decay: ${String.format(Locale.US, "%+.2f", circadianAdj - retentionPenalty)}"
                )
            )
        }

        return AdaptationDecisionSpec(
            exerciseId = input.exerciseId,
            previousDifficulty = currentLevel,
            recommendedDifficulty = recommendedLevel,
            effectiveDifficulty = recommendedLevel,
            staircaseEstimate = staircaseEstimate,
            questPosteriorMean = questMean,
            questPosteriorSd = questSd,
            errorBurstinessIndex = burstIndex,
            fatigueDetected = fatigueDetected,
            retentionDecayPenalty = retentionPenalty,
            circadianAdjustment = circadianAdj,
            confidenceScore = confidence,
            userAction = AdaptationUserAction.PENDING,
            rationale = rationale,
            factorBreakdown = factors
        )
    }

    internal fun runTransformedStaircase(
        startDifficulty: Double,
        outcomes: List<Boolean>,
        rule: StaircaseRule,
        minDiff: Double,
        maxDiff: Double
    ): Double {
        if (outcomes.isEmpty()) return startDifficulty
        var level = startDifficulty
        var consecutiveCorrect = 0
        var lastDirection = 0 // +1 up (harder), -1 down (easier)
        val reversals = mutableListOf<Double>()
        val stepUp = 0.45
        val stepDown = 0.55

        for (correct in outcomes) {
            if (correct) {
                consecutiveCorrect++
                if (consecutiveCorrect >= rule.consecutiveCorrectToAdvance) {
                    if (lastDirection == -1) reversals.add(level)
                    level = (level + stepUp).coerceIn(minDiff, maxDiff)
                    lastDirection = +1
                    consecutiveCorrect = 0
                }
            } else {
                consecutiveCorrect = 0
                if (lastDirection == +1) reversals.add(level)
                level = (level - stepDown).coerceIn(minDiff, maxDiff)
                lastDirection = -1
            }
        }
        return if (reversals.size >= 2) {
            reversals.takeLast(min(6, reversals.size)).average()
        } else {
            level
        }
    }

    /**
     * Psychometric Weibull function predicting P(correct | stimulusDifficulty x, userAbility theta).
     * Note: As stimulus difficulty x exceeds user ability theta, P(correct) monotonically decreases.
     */
    internal fun weibullSuccessProbability(
        stimulusDifficulty: Double,
        abilityTheta: Double,
        targetThreshold: Double
    ): Double {
        // Calibrate offset so that at x == theta, P(correct) equals targetThreshold (~0.707 or ~0.794)
        val normalizedRatio = ((targetThreshold - GUESS_RATE_GAMMA) / (1.0 - GUESS_RATE_GAMMA - LAPSE_RATE_DELTA))
            .coerceIn(0.05, 0.95)
        val alphaOffset = kotlin.math.log10(-kotlin.math.ln(normalizedRatio)) / WEIBULL_SLOPE_BETA
        val exponent = 10.0.pow(WEIBULL_SLOPE_BETA * ((stimulusDifficulty - abilityTheta) + alphaOffset))
        val p = GUESS_RATE_GAMMA + (1.0 - GUESS_RATE_GAMMA - LAPSE_RATE_DELTA) * exp(-exponent)
        return p.coerceIn(0.01, 0.99)
    }

    private fun runQuestPosteriorUpdate(
        testedDifficulty: Double,
        outcomes: List<Boolean>,
        sessionAccuracy: Double,
        targetThreshold: Double,
        priorMean: Double,
        priorSd: Double
    ): Pair<Double, Double> {
        val thetas = DoubleArray(GRID_POINTS) { idx -> MIN_DIFF + idx * 0.1 }
        val logPost = DoubleArray(GRID_POINTS) { idx ->
            val z = (thetas[idx] - priorMean) / priorSd
            -0.5 * z * z
        }

        val effectiveOutcomes = if (outcomes.isNotEmpty()) {
            outcomes
        } else {
            // Synthesize 20 pseudo-trials matching observed sessionAccuracy when summary-driven
            val syntheticCount = 20
            val hits = (sessionAccuracy.coerceIn(0.0, 1.0) * syntheticCount).roundToInt()
            List(syntheticCount) { it < hits }
        }

        for (isCorrect in effectiveOutcomes) {
            for (i in thetas.indices) {
                val pCorrect = weibullSuccessProbability(
                    stimulusDifficulty = testedDifficulty,
                    abilityTheta = thetas[i],
                    targetThreshold = targetThreshold
                )
                val likelihood = if (isCorrect) pCorrect else (1.0 - pCorrect)
                logPost[i] += kotlin.math.ln(likelihood)
            }
        }

        val maxLog = logPost.maxOrNull() ?: 0.0
        val weights = DoubleArray(GRID_POINTS) { i -> exp(logPost[i] - maxLog) }
        val sumWeights = weights.sum().coerceAtLeast(1e-12)
        for (i in weights.indices) {
            weights[i] /= sumWeights
        }

        var postMean = 0.0
        for (i in thetas.indices) {
            postMean += thetas[i] * weights[i]
        }
        var postVar = 0.0
        for (i in thetas.indices) {
            val d = thetas[i] - postMean
            postVar += d * d * weights[i]
        }
        val postSd = sqrt(max(0.04, postVar))
        return postMean.coerceIn(MIN_DIFF, MAX_DIFF) to postSd
    }

    internal fun detectErrorBurstinessAndFatigue(
        outcomes: List<Boolean>,
        rtsMs: List<Double>
    ): Pair<Double, Boolean> {
        if (outcomes.isEmpty()) return 0.0 to false

        var maxErrorRun = 0
        var currentRun = 0
        for (ok in outcomes) {
            if (!ok) {
                currentRun++
                if (currentRun > maxErrorRun) maxErrorRun = currentRun
            } else {
                currentRun = 0
            }
        }

        val errorCount = outcomes.count { !it }
        val burstRatio = if (errorCount > 0) {
            maxErrorRun.toDouble() / outcomes.size.toDouble()
        } else {
            0.0
        }

        var lateSlowing = false
        if (rtsMs.size >= 8) {
            val half = rtsMs.size / 2
            val firstHalfAvg = rtsMs.subList(0, half).average()
            val secondHalfAvg = rtsMs.subList(half, rtsMs.size).average()
            if (firstHalfAvg > 50.0 && (secondHalfAvg / firstHalfAvg) > 1.24) {
                lateSlowing = true
            }
        }

        val secondHalfAccuracyDrop = if (outcomes.size >= 8) {
            val half = outcomes.size / 2
            val acc1 = outcomes.subList(0, half).count { it }.toDouble() / half
            val acc2 = outcomes.subList(half, outcomes.size).count { it }.toDouble() / (outcomes.size - half)
            (acc1 - acc2) > 0.22
        } else {
            false
        }

        val fatigue = (maxErrorRun >= 4) || (maxErrorRun >= 3 && (lateSlowing || secondHalfAccuracyDrop))
        val compositeIndex = (burstRatio * 2.5 + if (lateSlowing) 0.35 else 0.0).coerceIn(0.0, 1.0)
        return compositeIndex to fatigue
    }
}
