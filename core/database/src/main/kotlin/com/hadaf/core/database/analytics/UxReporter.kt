package com.hadaf.core.database.analytics

import com.hadaf.core.database.HadafDatabase
import com.hadaf.domain.psychometrics.goal.GoalEngine
import com.hadaf.domain.psychometrics.goal.UxInstrumentation
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the local measurement log back as one number per section.
 *
 * The reading rules come from `docs/UX_INSTRUMENTATION.md` and are enforced here rather than on the
 * screen, because a screen that is free to draw a trend from three observations will eventually draw
 * one:
 *
 * - **n is always printed**, even when n is large.
 * - **a claim needs [GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND] observations.** Below that the
 *   reading is returned with `claimable = false` and the screen must show the count only.
 * - **a missing value is `null`, not zero.** A section nobody touched has no number, and 0 % would be
 *   a fabricated one.
 */
@Singleton
class UxReporter @Inject constructor(
    private val database: HadafDatabase
) {

    /** One section's number, with everything needed to print it honestly. */
    data class Reading(
        val section: UxInstrumentation.Section,
        /** What the number is, so the screen never has to invent a label. */
        val measure: Measure,
        val value: Double?,
        val n: Int,
        val claimable: Boolean
    ) {
        enum class Measure {
            /** Milliseconds from home visible to the first trial — lower is better. */
            TIME_TO_FIRST_TRIAL_MEDIAN_MS,

            /** Finished ÷ started, in 0..1. */
            SESSION_COMPLETION_RATIO,

            /** Sessions begun inside the window. */
            SESSIONS_STARTED,

            /** Times the surface was opened. */
            OPENS,

            /** Reminders actually delivered. */
            REMINDERS_FIRED,

            /**
             * Sessions begun per day after a reminder, divided by sessions begun per day without one.
             *
             * 1.0 means the reminder changed nothing; above 1.0 it coincided with more starting. This
             * is a coincidence measure over a self-chosen window, not a causal claim, and it needs
             * both arms to clear the gate before the screen is allowed to print it as a verdict.
             */
            REMINDER_LIFT_RATIO,

            /** Median milliseconds before a run was abandoned. */
            EARLY_STOP_MEDIAN_MS
        }
    }

    /**
     * One reading per section over the last [days] days.
     *
     * Median rather than mean for the home number: one slow morning should not redefine what "quick"
     * means, and home's promise is about the typical case.
     */
    suspend fun report(
        nowEpochMs: Long = System.currentTimeMillis(),
        days: Long = 28
    ): List<Reading> {
        val fromEpochMs = nowEpochMs - days * 86_400_000L
        val events = database.assessmentAndPlannerDao().getAllUxEventsRaw()
            .filter { it.createdAtEpochMs >= fromEpochMs }

        fun count(event: UxInstrumentation.Event): Int = events.count { it.eventName == event.wireName }
        fun values(event: UxInstrumentation.Event): List<Double> =
            events.filter { it.eventName == event.wireName }.mapNotNull { it.numericValue }

        val firstTrial = values(UxInstrumentation.Event.TIME_TO_FIRST_TRIAL).sorted()
        val started = count(UxInstrumentation.Event.SESSION_STARTED)
        val finished = count(UxInstrumentation.Event.SESSION_FINISHED) +
            count(UxInstrumentation.Event.SESSION_AS_PRACTICE)

        return listOf(
            Reading(
                section = UxInstrumentation.Section.HOME,
                measure = Reading.Measure.TIME_TO_FIRST_TRIAL_MEDIAN_MS,
                value = median(firstTrial),
                n = firstTrial.size,
                claimable = firstTrial.size >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            Reading(
                section = UxInstrumentation.Section.ARENA,
                measure = Reading.Measure.EARLY_STOP_MEDIAN_MS,
                value = median(values(UxInstrumentation.Event.SESSION_STOPPED_EARLY).sorted()),
                n = count(UxInstrumentation.Event.SESSION_STOPPED_EARLY),
                claimable = count(UxInstrumentation.Event.SESSION_STOPPED_EARLY) >=
                    GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            Reading(
                section = UxInstrumentation.Section.ARENA,
                measure = Reading.Measure.SESSION_COMPLETION_RATIO,
                value = if (started == 0) null else finished.toDouble() / started,
                n = started,
                claimable = started >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            Reading(
                section = UxInstrumentation.Section.JOURNEY,
                measure = Reading.Measure.OPENS,
                value = count(UxInstrumentation.Event.JOURNEY_OPENED).toDouble().takeIf { it > 0 },
                n = count(UxInstrumentation.Event.JOURNEY_OPENED),
                claimable = count(UxInstrumentation.Event.JOURNEY_OPENED) >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            Reading(
                section = UxInstrumentation.Section.ANALYTICS,
                measure = Reading.Measure.OPENS,
                value = count(UxInstrumentation.Event.ANALYTICS_OPENED).toDouble().takeIf { it > 0 },
                n = count(UxInstrumentation.Event.ANALYTICS_OPENED),
                claimable = count(UxInstrumentation.Event.ANALYTICS_OPENED) >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            Reading(
                section = UxInstrumentation.Section.ASSESSMENT,
                measure = Reading.Measure.OPENS,
                value = count(UxInstrumentation.Event.ASSESSMENT_FINISHED).toDouble().takeIf { it > 0 },
                n = count(UxInstrumentation.Event.ASSESSMENT_FINISHED),
                claimable = count(UxInstrumentation.Event.ASSESSMENT_FINISHED) >=
                    GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            Reading(
                section = UxInstrumentation.Section.LIBRARY,
                measure = Reading.Measure.OPENS,
                value = count(UxInstrumentation.Event.LIBRARY_SEARCHED).toDouble().takeIf { it > 0 },
                n = count(UxInstrumentation.Event.LIBRARY_SEARCHED),
                claimable = count(UxInstrumentation.Event.LIBRARY_SEARCHED) >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            Reading(
                section = UxInstrumentation.Section.SETTINGS,
                measure = Reading.Measure.OPENS,
                value = count(UxInstrumentation.Event.SETTINGS_OPENED).toDouble().takeIf { it > 0 },
                n = count(UxInstrumentation.Event.SETTINGS_OPENED),
                claimable = count(UxInstrumentation.Event.SETTINGS_OPENED) >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            Reading(
                section = UxInstrumentation.Section.HOME,
                measure = Reading.Measure.REMINDERS_FIRED,
                value = count(UxInstrumentation.Event.REMINDER_FIRED).toDouble().takeIf { it > 0 },
                n = count(UxInstrumentation.Event.REMINDER_FIRED),
                claimable = count(UxInstrumentation.Event.REMINDER_FIRED) >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
            ),
            reminderLift(events)
        )
    }

    /**
     * The two-arm comparison, computed from the log itself.
     *
     * Days are the unit: a day with a delivered reminder against a day without one, counting sessions
     * begun on each. A window the person chose means the reminder and the session are not independent,
     * so the result is reported as an association and the screen is told not to dress it as proof.
     */
    private fun reminderLift(events: List<com.hadaf.core.database.entity.UxEvent>): Reading {
        val fireDays = events
            .filter { it.eventName == UxInstrumentation.Event.REMINDER_FIRED.wireName }
            .map { it.epochDay }
            .toSet()
        val startedByDay = events
            .filter { it.eventName == UxInstrumentation.Event.SESSION_STARTED.wireName }
            .groupingBy { it.epochDay }
            .eachCount()

        val remindedDays = fireDays
        // Every day the app has any record of, minus the reminded ones. A day with neither a reminder
        // nor a session still counts as a quiet day, otherwise the comparison would silently drop
        // exactly the days the app was ignored — the days that make the denominator honest.
        val quietDays = events.map { it.epochDay }.toSet() - fireDays

        fun meanPerDay(days: Set<Long>): Double? {
            if (days.isEmpty()) return null
            return days.sumOf { (startedByDay[it] ?: 0).toDouble() } / days.size
        }

        val remindedMean = meanPerDay(remindedDays)
        val quietMean = meanPerDay(quietDays)
        val enough = remindedDays.size >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND &&
            quietDays.size >= GoalEngine.MIN_SCORED_SESSIONS_FOR_WEEK_TREND
        val ratio = if (remindedMean == null || quietMean == null || quietMean <= 0.0) null
        else remindedMean / quietMean

        return Reading(
            section = UxInstrumentation.Section.HOME,
            measure = Reading.Measure.REMINDER_LIFT_RATIO,
            value = ratio,
            n = remindedDays.size + quietDays.size,
            claimable = enough && ratio != null
        )
    }

    companion object {
        /** Median of an already-sorted list; null for an empty one, because zero would be a lie. */
        fun median(sorted: List<Double>): Double? {
            if (sorted.isEmpty()) return null
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
        }
    }
}
