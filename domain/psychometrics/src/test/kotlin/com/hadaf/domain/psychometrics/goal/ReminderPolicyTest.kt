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
        restDays: Set<Int> = setOf(5)
    ) = ReminderPolicy.Context(
        todayEpochDay = day,
        currentHour = hour,
        window = evening,
        restDays = restDays,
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
}
