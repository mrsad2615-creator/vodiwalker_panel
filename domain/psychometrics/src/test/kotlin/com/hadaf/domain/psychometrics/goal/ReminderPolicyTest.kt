package com.hadaf.domain.psychometrics.goal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderPolicyTest {

    private val tuesday: Long = 20_788L
    private val evening = ReminderPolicy.Window(startHour = 19, endHour = 21)

    private fun context(
        day: Long = tuesday,
        hour: Int = 9,
        trainedToday: Boolean = false,
        sessionsThisWeek: Int = 1,
        target: Int = 4,
        sent: Int = 0,
        measurementRunning: Boolean = false,
        restDays: Set<Int> = setOf(5),
        chosenWeekdays: Set<Int> = emptySet()
    ) = ReminderPolicy.Context(
        todayEpochDay = day,
        currentHour = hour,
        window = evening,
        restDays = restDays,
        reminderWeekdays = chosenWeekdays,
        trainedToday = trainedToday,
        sessionsThisWeek = sessionsThisWeek,
        targetThisWeek = target,
        remindersSentThisWeek = sent,
        measurementRunning = measurementRunning
    )

    @Test
    fun aQuietTuesdayRemindsTonight() {
        val next = ReminderPolicy.next(context())
        assertNotNull(next)
        assertEquals(tuesday, next.epochDay)
        assertEquals(19, next.hour)
    }

    @Test
    fun aFinishedWeekIsSilent() {
        assertNull(ReminderPolicy.next(context(sessionsThisWeek = 4, target = 4)))
    }

    @Test
    fun aTrialOnScreenIsSilent() {
        assertNull(ReminderPolicy.next(context(measurementRunning = true)))
    }

    @Test
    fun fridayIsSkippedBecauseItIsRest() {
        val thursday = tuesday + 2
        val next = ReminderPolicy.next(context(day = thursday, trainedToday = true))
        assertNotNull(next)
        // Thursday already trained, Friday is rest, so the next chance is Saturday.
        assertEquals(thursday + 2, next.epochDay)
    }

    @Test
    fun aWindowAlreadyPastTodayWaitsForTomorrow() {
        val next = ReminderPolicy.next(context(hour = 22))
        assertNotNull(next)
        assertEquals(tuesday + 1, next.epochDay)
    }

    @Test
    fun theWeeklyCapIsRespected() {
        assertNull(ReminderPolicy.next(context(sent = ReminderPolicy.MAX_PER_WEEK)))
    }

    @Test
    fun aWindowThatWrapsMidnightIsAllowed() {
        assertTrue(ReminderPolicy.Window(startHour = 22, endHour = 2).wrapsMidnight)
        assertEquals(22, ReminderPolicy.Window(startHour = 22, endHour = 2).fireHour)
    }

    @Test
    fun onlyTheChosenWeekdaysAreEligible() {
        // Tuesday is 2; the person chose Monday and Thursday only.
        val next = ReminderPolicy.next(context(chosenWeekdays = setOf(1, 4)))
        assertNotNull(next)
        assertEquals(4, GoalEngine.isoDayOfWeek(next.epochDay))
    }

    @Test
    fun aDayThatIsBothChosenAndRestIsNotEligible() {
        // Friday is chosen for reminders and also declared rest. Rest wins: the plan is the stronger
        // statement of intent, so the reminder moves to the next chosen day that is not rest.
        val next = ReminderPolicy.next(context(chosenWeekdays = setOf(1, 5), restDays = setOf(5)))
        assertNotNull(next)
        assertEquals(1, GoalEngine.isoDayOfWeek(next.epochDay))
        assertEquals(tuesday + 6, next.epochDay)
    }

    @Test
    fun theEligibleListIsWhatASettingsCaptionCanPrint() {
        val days = ReminderPolicy.eligibleWeekdays(
            context(restDays = setOf(5), chosenWeekdays = setOf(1, 2, 3, 4, 6))
        )
        assertEquals(listOf(1, 2, 3, 4, 6), days.distinct().sorted())
    }
}
