package ir.hadaf.domain.assessment

import ir.hadaf.core.metrics.DescriptiveStats
import ir.hadaf.domain.model.SessionKind

/**
 * One measurement that can be compared with another.
 *
 * The engine never compares a baseline with a training session as if they were the same thing.
 * [kind] decides which comparisons are legal.
 */
data class AssessmentPoint(
    val exerciseId: String,
    val kind: SessionKind,
    val metricId: String,
    val value: Double,
    val sampleCount: Int,
    val difficulty: Int,
    val recordedAtEpochMillis: Long,
    /** True when the stimuli came from an alternate set. Practice effects are lower then. */
    val alternateSet: Boolean,
)

/** The direction that a change represents. */
enum class ChangeDirection { IMPROVED, DECLINED, UNCHANGED, NOT_COMPARABLE }

/**
 * The result of comparing two measurements.
 *
 * [meaningful] is false when the difference is smaller than the noise floor of the measure, when
 * the sample is too small, or when the difficulty changed between the two points. A screen must show
 * [explanationEn] next to the number, not the number alone.
 */
data class ComparisonResult(
    val direction: ChangeDirection,
    val absoluteChange: Double,
    val percentChange: Double?,
    val meaningful: Boolean,
    val baselineValue: Double?,
    val currentValue: Double?,
    val explanationEn: String,
    val explanationFa: String,
)

/**
 * The measurement logic for baseline, independent assessment, and retention.
 *
 * Scientific position, stated once and implemented here:
 *  - HADAF has no normative sample. It cannot say "you are in the 70th percentile". Any screen that
 *    suggests such a claim is a defect.
 *  - A change is only called meaningful when it is larger than the measurement noise of the same
 *    task for the same person, and when the difficulty did not change.
 *  - Retention is judged with an alternate stimulus set where one exists, because a repeated set
 *    measures memory for the items, not the ability.
 */
object AssessmentEngine {

    /** Minimum valid trials before a comparison is allowed at all. */
    const val MIN_SAMPLES = 10

    /** The relative change below which HADAF reports "unchanged". */
    const val NOISE_FLOOR_PERCENT = 5.0

    /** Metrics where a larger value is better. Everything else is treated as neutral. */
    private val higherIsBetter = setOf(
        "accuracy", "d_prime", "net_wpm", "gross_wpm", "cpm", "char_accuracy",
        "comprehension_accuracy", "recall_accuracy", "reading_wpm", "aligned_reading_index",
        "calculation_accuracy", "wm_span", "sequence_length", "valid_trials",
    )

    private val lowerIsBetter = setOf(
        "median_rt", "rt_consistency", "switch_cost", "flanker_cost", "missed_targets",
        "false_alarms", "uncorrected_errors", "corrected_errors", "rhythm_consistency",
        "excluded_trials", "search_slope",
    )

    /**
     * Compares [current] against [reference].
     *
     * Returns [ChangeDirection.NOT_COMPARABLE] when the metric differs, the difficulty differs, or
     * a sample is too small. That is a normal answer, not an error.
     */
    fun compare(reference: AssessmentPoint, current: AssessmentPoint): ComparisonResult {
        if (reference.metricId != current.metricId) {
            return notComparable("The two values measure different things.", "این دو مقدار چیزهای متفاوتی را می‌سنجند.")
        }
        if (reference.difficulty != current.difficulty) {
            return notComparable(
                "The difficulty level changed, so the two values are not on the same scale. " +
                    "HADAF does not report a change across levels.",
                "سطح دشواری تغییر کرده است، پس دو مقدار در یک مقیاس نیستند. هدف تغییر میان سطوح را گزارش نمی‌کند.",
            )
        }
        if (reference.sampleCount < MIN_SAMPLES || current.sampleCount < MIN_SAMPLES) {
            return notComparable(
                "At least $MIN_SAMPLES valid trials are needed in both measurements.",
                "در هر دو سنجش دست‌کم $MIN_SAMPLES تلاش معتبر لازم است.",
            )
        }

        val delta = current.value - reference.value
        val percent = if (reference.value == 0.0) null else delta / reference.value * 100.0
        val threshold = if (reference.value == 0.0) {
            NOISE_FLOOR_PERCENT / 100.0
        } else {
            kotlin.math.abs(reference.value) * NOISE_FLOOR_PERCENT / 100.0
        }

        if (kotlin.math.abs(delta) < threshold) {
            return ComparisonResult(
                direction = ChangeDirection.UNCHANGED,
                absoluteChange = DescriptiveStats.round(delta, 2),
                percentChange = percent?.let { DescriptiveStats.round(it, 1) },
                meaningful = false,
                baselineValue = reference.value,
                currentValue = current.value,
                explanationEn = "The change is smaller than the $NOISE_FLOOR_PERCENT percent noise " +
                    "floor of this measure. HADAF reports it as unchanged.",
                explanationFa = "تغییر کوچک‌تر از کف نوفهٔ $NOISE_FLOOR_PERCENT درصدی این سنجه است. " +
                    "هدف آن را بدون تغییر گزارش می‌کند.",
            )
        }

        val better = when (current.metricId) {
            in higherIsBetter -> delta > 0
            in lowerIsBetter -> delta < 0
            else -> return notComparable(
                "This value has no better or worse direction on its own.",
                "این مقدار به‌تنهایی جهت بهتر یا بدتر ندارد.",
            )
        }

        return ComparisonResult(
            direction = if (better) ChangeDirection.IMPROVED else ChangeDirection.DECLINED,
            absoluteChange = DescriptiveStats.round(delta, 2),
            percentChange = percent?.let { DescriptiveStats.round(it, 1) },
            meaningful = true,
            baselineValue = reference.value,
            currentValue = current.value,
            explanationEn = if (better) {
                "The change is larger than the noise floor of this measure at the same difficulty."
            } else {
                "The change is larger than the noise floor of this measure at the same difficulty, " +
                    "and it is in the worse direction."
            },
            explanationFa = if (better) {
                "تغییر بزرگ‌تر از کف نوفهٔ این سنجه در همان سطح دشواری است."
            } else {
                "تغییر بزرگ‌تر از کف نوفهٔ این سنجه در همان سطح دشواری است و در جهت بدتر است."
            },
        )
    }

    /**
     * How much of a baseline change is explained by practice on the same stimuli.
     *
     * This is a warning, not a correction. HADAF shows it when a retention check reuses the
     * baseline stimulus set, because a repeated set inflates the change.
     */
    fun practiceEffectWarning(reference: AssessmentPoint, current: AssessmentPoint): String? {
        if (reference.alternateSet || current.alternateSet) return null
        if (current.kind != SessionKind.RETENTION && current.kind != SessionKind.INDEPENDENT_ASSESSMENT) {
            return null
        }
        return "The same stimulus set was used in both measurements. Part of any change can be " +
            "memory for the items rather than an ability change."
    }

    private fun notComparable(en: String, fa: String) = ComparisonResult(
        direction = ChangeDirection.NOT_COMPARABLE,
        absoluteChange = 0.0,
        percentChange = null,
        meaningful = false,
        baselineValue = null,
        currentValue = null,
        explanationEn = en,
        explanationFa = fa,
    )
}
