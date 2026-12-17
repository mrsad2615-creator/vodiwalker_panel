package com.hadaf.domain.psychometrics.analytics

import kotlin.math.abs
import kotlin.math.ln

/**
 * Adherence is a measurement problem before it is a motivation problem.
 *
 * A person who trains three days, stops for nine, then returns has not "lost discipline" — they have
 * hit a gap that this app should have seen coming. The model here is deliberately simple and
 * deliberately explicit: a baseline cadence from the person's own history, a gap measured against
 * that baseline, and a return plan that starts easier rather than pretending nothing happened.
 *
 * Sources
 * - Kelders, S. M., Kok, R. N., Ossebaard, H. C., & Van Gemert-Pijnen, J. E. (2012). Persuasive
 *   system design does matter: a systematic review of adherence to web-based interventions.
 *   *Journal of Medical Internet Research*, 14(6), e152.
 * - Eysenbach, G. (2005). The law of attrition. *Journal of Medical Internet Research*, 7(1), e11:
 *   the decay curve this model reads as a risk, not a verdict.
 */
object AdherenceModel {

    data class Session(val epochDay: Long, val completed: Boolean)

    data class Report(
        val cadencePerWeek: Double,
        val currentStreak: Int,
        val longestStreak: Int,
        val daysSinceLast: Long?,
        val riskLevel: Risk,
        val recommendedNextGapDays: Int,
        val noteFa: String,
        val noteEn: String
    )

    enum class Risk { NONE, BUILDING, HIGH, LAPSED }

    /**
     * @param today epoch day.
     * @param windowDays how far back the baseline is computed; four weeks is long enough to be a
     *   habit and short enough to notice a change.
     */
    fun analyse(sessions: List<Session>, today: Long, windowDays: Int = 28): Report {
        val completed = sessions.filter { it.completed }.map { it.epochDay }.distinct().sorted()
        if (completed.isEmpty()) {
            return Report(
                cadencePerWeek = 0.0,
                currentStreak = 0,
                longestStreak = 0,
                daysSinceLast = null,
                riskLevel = Risk.LAPSED,
                recommendedNextGapDays = 1,
                noteFa = "هنوز جلسه‌ای کامل نشده؛ نقطهٔ شروع، یک جلسهٔ کوتاه است نه یک برنامهٔ کامل.",
                noteEn = "No session completed yet; the start is one short session, not a full plan."
            )
        }

        val windowStart = today - windowDays
        val inWindow = completed.filter { it >= windowStart }
        val cadence = inWindow.size * 7.0 / windowDays

        var currentStreak = 0
        var cursor = today
        while (completed.contains(cursor) || completed.contains(cursor - 1)) {
            if (completed.contains(cursor)) currentStreak++
            cursor--
            if (currentStreak > windowDays * 2) break
        }
        var longest = 1
        var run = 1
        for (i in 1 until completed.size) {
            run = if (completed[i] - completed[i - 1] == 1L) run + 1 else 1
            if (run > longest) longest = run
        }

        val daysSinceLast = today - completed.last()
        val expectedGap = if (cadence <= 0.0) 3.0 else (7.0 / cadence).coerceIn(1.0, 7.0)
        val risk = when {
            completed.last() < windowStart -> Risk.LAPSED
            daysSinceLast > expectedGap * 2.5 -> Risk.HIGH
            daysSinceLast > expectedGap * 1.5 -> Risk.BUILDING
            else -> Risk.NONE
        }

        // A returning person starts at a shorter session: the gap is treated as partial forgetting,
        // which is what the spacing literature says it is.
        val recommendedGap = when (risk) {
            Risk.NONE -> 1
            Risk.BUILDING -> 1
            Risk.HIGH -> 1
            Risk.LAPSED -> 1
        }

        val noteFa = when (risk) {
            Risk.NONE -> "ریتم هفتگی ${"%.1f".format(cadence)} جلسه است و فاصلهٔ فعلی در محدودهٔ همان ریتم."
            Risk.BUILDING -> "فاصله از ریتم خودت بیشتر شده؛ جلسهٔ بعد کوتاه‌تر باشد تا برگشتن آسان شود."
            Risk.HIGH -> "فاصله به بیشتر از دو برابر ریتم رسیده؛ انتظار افت موقت داشته باش و از مرحلهٔ قبل شروع کن."
            Risk.LAPSED -> "بیش از چهار هفته گذشته؛ برنامهٔ بازگشت، نه ادامهٔ برنامهٔ قبلی."
        }
        val noteEn = when (risk) {
            Risk.NONE -> "Cadence ${"%.1f".format(cadence)} sessions per week, and the current gap sits inside it."
            Risk.BUILDING -> "The gap has grown past your own cadence; make the next session shorter so returning is cheap."
            Risk.HIGH -> "The gap is more than twice the cadence; expect a temporary dip and resume one stage back."
            Risk.LAPSED -> "More than four weeks have passed: this is a return plan, not a continuation."
        }

        return Report(
            cadencePerWeek = cadence,
            currentStreak = currentStreak,
            longestStreak = longest,
            daysSinceLast = daysSinceLast,
            riskLevel = risk,
            recommendedNextGapDays = recommendedGap,
            noteFa = noteFa,
            noteEn = noteEn
        )
    }

    /** The decay weight a returning session should carry: 1.0 for an unbroken cadence. */
    fun freshness(report: Report): Double {
        val gap = report.daysSinceLast ?: return 0.0
        val cadence = report.cadencePerWeek.coerceAtLeast(0.5)
        val expected = 7.0 / cadence
        return (1.0 / (1.0 + ln(1.0 + gap / expected))).coerceIn(0.0, 1.0)
    }

    /** Whether the person's completion rate is stable enough for the plan to assume it. */
    fun isStable(sessions: List<Session>, windowDays: Int = 28): Boolean {
        if (sessions.size < 6) return false
        val sorted = sessions.sortedBy { it.epochDay }
        val gaps = sorted.zipWithNext { a, b -> b.epochDay - a.epochDay }.filter { it >= 0 }
        if (gaps.size < 4) return false
        val mean = gaps.average()
        if (mean <= 0.0) return false
        val variance = gaps.sumOf { (it - mean) * (it - mean) } / (gaps.size - 1)
        return kotlin.math.sqrt(variance) <= mean * 0.75 && gaps.max() <= windowDays.toLong()
    }

    /** A one-line readout for the library: cadence, streak, and the honest risk word. */
    fun readout(report: Report): String {
        val gap = report.daysSinceLast?.toString() ?: "—"
        return "cadence ${"%.1f".format(report.cadencePerWeek)}/wk · streak ${report.currentStreak} · gap $gap · ${report.riskLevel.name.lowercase()}"
    }

    /** The expected number of sessions over the next [days], given the current cadence. */
    fun projectedSessions(report: Report, days: Int): Int = (report.cadencePerWeek * days / 7.0).toInt()

    /** Whether two cadences differ by more than half a session a week — a real change. */
    fun cadenceChanged(before: Report, after: Report): Boolean =
        abs(after.cadencePerWeek - before.cadencePerWeek) >= 0.5
}
