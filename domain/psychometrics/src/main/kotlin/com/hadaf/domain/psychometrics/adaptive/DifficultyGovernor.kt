package com.hadaf.domain.psychometrics.adaptive

import com.hadaf.domain.psychometrics.measurement.AbilityEstimate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The dial that decides how hard the next run should be.
 *
 * The ladder already moves in fixed steps: clear the bar, take one step up. That is a *path*, and a
 * path is what keeps people honest. It is not a *tuning rule* — a run at 96 % on stage 9 and a run
 * at 71 % on stage 9 both advance the same amount, and a person who is two stages ahead of their
 * own ability grinds against a wall for weeks.
 *
 * The governor is what the practice dial and the *recommendation* use. It never overrides the
 * ladder: it proposes a load, and it says why.
 *
 * Rule
 * 1. Target accuracy is 80 % — above the 70–94 % stage bars, because a training item should be
 *    demanding without being a coin flip (the classic "85 % rule" of difficulty-matched training,
 *    Wilson et al. 2019).
 * 2. The proposed dial moves at most one level per run. A two-level jump is a different task, not a
 *    harder one.
 * 3. A session flagged by `SessionQuality` is ignored as evidence — it was not a measurement.
 *
 * Sources
 * - Wilson, R. C., Shenhav, A., Straccia, M., & Cohen, J. D. (2019). The eighty five percent rule
 *   for optimal learning. *Nature Communications*, 10, 4646.
 * - Embretson & Reise (2000) for the information argument behind targeting ~80 % success.
 */
object DifficultyGovernor {

    const val MIN_DIAL = 1
    const val MAX_DIAL = 10
    const val TARGET_ACCURACY = 0.80

    /** One recent run, as the governor sees it. */
    data class Attempt(
        val dial: Int,
        val accuracy: Double,
        val usable: Boolean = true,
        val stage: Int = 1
    )

    data class Decision(
        val dial: Int,
        val changed: Boolean,
        val reasonFa: String,
        val reasonEn: String
    )

    /**
     * @param currentDial the load the person is about to play at.
     * @param history most recent first; only [LOOKBACK] usable runs are read.
     */
    fun decide(currentDial: Int, history: List<Attempt>): Decision {
        val current = currentDial.coerceIn(MIN_DIAL, MAX_DIAL)
        val usable = history.filter { it.usable }.take(LOOKBACK)
        if (usable.isEmpty()) {
            return Decision(
                dial = current,
                changed = false,
                reasonFa = "اجرای قابل‌اندازه‌گیری در تاریخچه نیست؛ سطح فعلی حفظ می‌شود.",
                reasonEn = "No measurable run in the history: the current load stands."
            )
        }

        val mean = usable.map { it.accuracy }.average()
        val delta = mean - TARGET_ACCURACY

        return when {
            delta >= 0.10 -> Decision(
                dial = (current + 1).coerceAtMost(MAX_DIAL),
                changed = true,
                reasonFa = "دقت میانگین ${pct(mean)}٪ بالاتر از هدف ۸۰٪ است؛ یک پله سخت‌تر.",
                reasonEn = "Mean accuracy ${pct(mean)}% is above the 80% target: one step harder."
            )
            delta <= -0.10 -> Decision(
                dial = (current - 1).coerceAtLeast(MIN_DIAL),
                changed = true,
                reasonFa = "دقت میانگین ${pct(mean)}٪ زیر هدف است؛ یک پله آسان‌تر تا تکلیف دوباره اندازه‌گیری شود.",
                reasonEn = "Mean accuracy ${pct(mean)}% is below target: one step easier so the task measures again."
            )
            else -> Decision(
                dial = current,
                changed = false,
                reasonFa = "دقت میانگین ${pct(mean)}٪ نزدیک هدف است؛ همین سطح، دشواریِ آموزنده دارد.",
                reasonEn = "Mean accuracy ${pct(mean)}% sits near target: this load is the informative one."
            )
        }
    }

    /**
     * Suggested dial from an ability estimate instead of from accuracy, for a fresh protocol where
     * no history exists yet. Each unit of theta is roughly one dial step, centred on 5.
     */
    fun fromEstimate(estimate: AbilityEstimate, centredAt: Int = 5): Int {
        val proposed = centredAt + (estimate.theta * 1.5).roundToInt()
        // The posterior's own precision sets how far the proposal may run from the centre.
        val reach = (2.0 / estimate.standardError.coerceAtLeast(0.2)).toInt().coerceIn(1, 4)
        return proposed.coerceIn(centredAt - reach, centredAt + reach).coerceIn(MIN_DIAL, MAX_DIAL)
    }

    /** A protocol is "in the channel" when its recent accuracy is inside the informative band. */
    fun isInChannel(history: List<Attempt>): Boolean {
        val usable = history.filter { it.usable }.take(LOOKBACK)
        if (usable.isEmpty()) return false
        return abs(usable.map { it.accuracy }.average() - TARGET_ACCURACY) <= 0.10
    }

    private fun pct(value: Double): Int = (value * 100).roundToInt()

    private const val LOOKBACK = 3
}
