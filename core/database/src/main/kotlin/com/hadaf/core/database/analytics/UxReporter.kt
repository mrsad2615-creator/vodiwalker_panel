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
            REMINDERS_FIRED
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
        val events = database.profileDao().getAllUxEventsRaw()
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
            )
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
