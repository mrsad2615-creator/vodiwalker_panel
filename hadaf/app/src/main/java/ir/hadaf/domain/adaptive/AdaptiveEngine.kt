package ir.hadaf.domain.adaptive

import ir.hadaf.core.metrics.DescriptiveStats

/** What the engine is allowed to see about one past session. */
data class SessionEvidence(
    val exerciseId: String,
    val difficulty: Int,
    val accuracyPercent: Double?,
    val medianResponseTimeMillis: Double?,
    val validTrials: Int,
    val excludedTrials: Int,
    val completionRatio: Double,
    val startedAtEpochMillis: Long,
) {
    val totalTrials: Int get() = validTrials + excludedTrials
    val exclusionRate: Double
        get() = if (totalTrials == 0) 0.0 else excludedTrials.toDouble() / totalTrials
}

/** The complete, serializable explanation of one decision. */
data class AdaptationDecision(
    val exerciseId: String,
    val fromLevel: Int,
    val toLevel: Int,
    val reason: AdaptationReason,
    val ruleId: String,
    val evidenceSummaryEn: String,
    val evidenceSummaryFa: String,
    val confidence: DecisionConfidence,
    val restSuggested: Boolean,
) {
    val changed: Boolean get() = fromLevel != toLevel
}

/** The closed set of reasons. A decision that does not map to one of these is not allowed. */
enum class AdaptationReason {
    RAISE_MASTERY,
    RAISE_CONSISTENT,
    HOLD_LEARNING,
    HOLD_INSUFFICIENT_DATA,
    HOLD_UNSTABLE,
    LOWER_STRUGGLE,
    LOWER_FATIGUE,
}

enum class DecisionConfidence { LOW, MEDIUM, HIGH }

/** Everything else the engine needs to decide, separate from the history. */
data class AdaptiveContext(
    val currentLevel: Int,
    val minLevel: Int = 1,
    val maxLevel: Int = 10,
    val sessionsToday: Int = 0,
    val minutesToday: Int = 0,
    val userGoalPerWeek: Int = 4,
)

/**
 * The HADAF adaptive engine.
 *
 * Design rules, all of them testable and all of them in the source:
 *
 *  1. Deterministic. The same evidence always produces the same decision. There is no model, no
 *     randomness, and no server call.
 *  2. Explainable. Every decision names the rule that fired and the numbers that fired it, in both
 *     languages. The user can read the reason and reject the recommendation.
 *  3. Never raises on speed alone. [DataQuality] requires accuracy above [RAISE_ACCURACY],
 *     a low exclusion rate, and a completed session. Speed is checked only as an additional
 *     condition, never as a sufficient one.
 *  4. Conservative. Raising needs two consecutive qualifying sessions. Lowering needs one clear
 *     failure. This asymmetry keeps the level stable and prevents oscillation.
 *  5. Bounded. The level cannot leave [AdaptiveContext.minLevel]..[AdaptiveContext.maxLevel], and it
 *     cannot move by more than one step per decision.
 */
object AdaptiveEngine {

    /** Accuracy at or above this value opens the door to a raise. */
    const val RAISE_ACCURACY = 85.0

    /** Accuracy below this value triggers a lower. */
    const val LOWER_ACCURACY = 60.0

    /** Exclusion rate above this value suggests fatigue or interruption, not difficulty. */
    const val FATIGUE_EXCLUSION_RATE = 0.25

    /** A session must complete this share of its plan to count as evidence. */
    const val MIN_COMPLETION = 0.80

    /** Minimum valid trials before any decision other than "hold". */
    const val MIN_VALID_TRIALS = 10

    /** Rest suggestion thresholds. */
    const val REST_MINUTES = 45
    const val REST_SESSIONS = 5

    fun decide(
        evidence: List<SessionEvidence>,
        context: AdaptiveContext,
    ): AdaptationDecision {
        val relevant = evidence
            .filter { it.difficulty == context.currentLevel }
            .sortedByDescending { it.startedAtEpochMillis }

        val bounded = { level: Int -> level.coerceIn(context.minLevel, context.maxLevel) }

        // Rule 5 is evaluated first, and before the insufficient-data gate. A session that collapsed
        // after a handful of trials carries no accuracy estimate, so the gate below would swallow it;
        // the pattern of high exclusion plus low completion is exactly what rule 5 exists to catch.
        val newest = relevant.firstOrNull()
        if (newest != null &&
            newest.exclusionRate > FATIGUE_EXCLUSION_RATE &&
            newest.completionRatio < MIN_COMPLETION
        ) {
            return fatigueDecision(newest, context, bounded)
        }

        if (relevant.size < 2 || relevant.any { it.validTrials < MIN_VALID_TRIALS }) {
            return hold(
                context = context,
                reason = AdaptationReason.HOLD_INSUFFICIENT_DATA,
                ruleId = "R0-insufficient-data",
                en = "HADAF needs at least two sessions with $MIN_VALID_TRIALS valid trials at " +
                    "level ${context.currentLevel} before it changes the level.",
                fa = "هدف برای تغییر سطح، دست‌کم دو جلسه با $MIN_VALID_TRIALS تلاش معتبر در " +
                    "سطح ${context.currentLevel} لازم دارد.",
                confidence = DecisionConfidence.LOW,
            )
        }

        val latest = relevant[0]
        val previous = relevant[1]
        val restSuggested = context.minutesToday >= REST_MINUTES || context.sessionsToday >= REST_SESSIONS

        // Rule 2: clear struggle.
        val latestAccuracy = latest.accuracyPercent
        if (latestAccuracy != null && latestAccuracy < LOWER_ACCURACY) {
            val target = bounded(context.currentLevel - 1)
            return AdaptationDecision(
                exerciseId = latest.exerciseId,
                fromLevel = context.currentLevel,
                toLevel = target,
                reason = AdaptationReason.LOWER_STRUGGLE,
                ruleId = "R4-lower-struggle",
                evidenceSummaryEn = "Your accuracy was ${format(latestAccuracy)} percent, below the " +
                    "$LOWER_ACCURACY percent threshold. HADAF lowers the level by one step so that " +
                    "you can rebuild accuracy before speed.",
                evidenceSummaryFa = "دقت شما ${format(latestAccuracy)} درصد بود، پایین‌تر از آستانهٔ " +
                    "$LOWER_ACCURACY درصد. هدف سطح را یک پله پایین می‌آورد تا دقت را پیش از سرعت " +
                    "بازسازی کنید.",
                confidence = DecisionConfidence.HIGH,
                restSuggested = restSuggested,
            )
        }

        // Rule 3: raise. Two consecutive sessions must qualify. Speed is never sufficient.
        val latestQualifies = qualifies(latest)
        val previousQualifies = qualifies(previous)
        if (latestQualifies && previousQualifies) {
            val target = bounded(context.currentLevel + 1)
            if (target == context.currentLevel) {
                return hold(
                    context = context,
                    reason = AdaptationReason.HOLD_LEARNING,
                    ruleId = "R3-max-level",
                    en = "You are at the highest level of this exercise. HADAF keeps the level and " +
                        "keeps measuring.",
                    fa = "شما در بالاترین سطح این تمرین هستید. هدف سطح را نگه می‌دارد و سنجش را ادامه می‌دهد.",
                    confidence = DecisionConfidence.HIGH,
                )
            }
            return AdaptationDecision(
                exerciseId = latest.exerciseId,
                fromLevel = context.currentLevel,
                toLevel = target,
                reason = AdaptationReason.RAISE_MASTERY,
                ruleId = "R2-raise-mastery",
                evidenceSummaryEn = "Two sessions in a row reached at least $RAISE_ACCURACY percent " +
                    "accuracy with ${(MIN_COMPLETION * 100).toInt()} percent of the plan complete. " +
                    "Your last accuracy was ${format(latest.accuracyPercent)} percent with a median " +
                    "response time of ${format(latest.medianResponseTimeMillis)} ms. HADAF raises the " +
                    "level by one step.",
                evidenceSummaryFa = "دو جلسهٔ پیاپی دست‌کم $RAISE_ACCURACY درصد دقت با " +
                    "${(MIN_COMPLETION * 100).toInt()} درصد تکمیل برنامه داشتند. دقت آخرین جلسه " +
                    "${format(latest.accuracyPercent)} درصد و میانهٔ زمان پاسخ " +
                    "${format(latest.medianResponseTimeMillis)} میلی‌ثانیه بود. هدف سطح را یک پله بالا می‌برد.",
                confidence = DecisionConfidence.HIGH,
                restSuggested = restSuggested,
            )
        }

        // Rule 4: one good session, or instability between sessions.
        if (latestQualifies != previousQualifies) {
            return hold(
                context = context,
                reason = AdaptationReason.HOLD_UNSTABLE,
                ruleId = "R6-hold-unstable",
                en = "Only one of your last two sessions reached the raise criteria. HADAF keeps the " +
                    "level until the result repeats.",
                fa = "فقط یکی از دو جلسهٔ آخر به معیار ارتقا رسید. هدف سطح را تا تکرار نتیجه نگه می‌دارد.",
                confidence = DecisionConfidence.MEDIUM,
                restSuggested = restSuggested,
            )
        }

        return hold(
            context = context,
            reason = AdaptationReason.HOLD_LEARNING,
            ruleId = "R1-hold-learning",
            en = "Your accuracy was ${format(latest.accuracyPercent)} percent. That is inside the " +
                "learning band of $LOWER_ACCURACY to $RAISE_ACCURACY percent, so the level stays.",
            fa = "دقت شما ${format(latest.accuracyPercent)} درصد بود. این مقدار در باند یادگیری " +
                "$LOWER_ACCURACY تا $RAISE_ACCURACY درصد است، پس سطح تغییر نمی‌کند.",
            confidence = DecisionConfidence.MEDIUM,
            restSuggested = restSuggested,
        )
    }

    /** True when one session satisfies every raise condition. */
    fun qualifies(evidence: SessionEvidence): Boolean {
        val accuracy = evidence.accuracyPercent ?: return false
        return accuracy >= RAISE_ACCURACY &&
            evidence.exclusionRate <= FATIGUE_EXCLUSION_RATE &&
            evidence.completionRatio >= MIN_COMPLETION &&
            evidence.validTrials >= MIN_VALID_TRIALS
    }


    /** Builds the rule-5 decision; used by the pre-gate and by any later evaluation of the same rule. */
    private fun fatigueDecision(
        latest: SessionEvidence,
        context: AdaptiveContext,
        bounded: (Int) -> Int,
    ): AdaptationDecision = AdaptationDecision(
        exerciseId = latest.exerciseId,
        fromLevel = context.currentLevel,
        toLevel = bounded(context.currentLevel - 1),
        reason = AdaptationReason.LOWER_FATIGUE,
        ruleId = "R5-fatigue",
        evidenceSummaryEn = "The last session excluded " +
            "${(latest.exclusionRate * 100).toInt()} percent of its trials and completed " +
            "${(latest.completionRatio * 100).toInt()} percent of the plan. " +
            "HADAF lowers the level so the next session is a fair restart. " +
            "A short break is recommended.",
        evidenceSummaryFa = "جلسهٔ آخر ${(latest.exclusionRate * 100).toInt()} درصد از " +
            "تلاش‌ها را کنار گذاشت و ${(latest.completionRatio * 100).toInt()} درصد از " +
            "برنامه را کامل کرد. هدف سطح را پایین می‌آورد تا جلسهٔ بعد شروعی منصفانه باشد. " +
            "یک استراحت کوتاه پیشنهاد می‌شود.",
        confidence = DecisionConfidence.MEDIUM,
        restSuggested = true,
    )

    private fun hold(
        context: AdaptiveContext,
        reason: AdaptationReason,
        ruleId: String,
        en: String,
        fa: String,
        confidence: DecisionConfidence,
        restSuggested: Boolean = false,
    ) = AdaptationDecision(
        exerciseId = "",
        fromLevel = context.currentLevel,
        toLevel = context.currentLevel,
        reason = reason,
        ruleId = ruleId,
        evidenceSummaryEn = en,
        evidenceSummaryFa = fa,
        confidence = confidence,
        restSuggested = restSuggested,
    )

    private fun format(value: Double?): String =
        if (value == null) "—" else DescriptiveStats.round(value, 1).toString()
}
