package com.dynova.testing

import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.scheduledFocusActiveAtHour
import com.dynova.domain.model.scheduledFocusActiveAt
import org.junit.Assert.*
import org.junit.Test

class ScheduledFocusTests {
    @Test fun overnightScheduleHandlesMidnightAndEndBoundary() {
        val s = DynovaSettings(scheduledFocusEnabled = true, scheduledFocusStartHour = 22, scheduledFocusEndHour = 7)
        assertFalse(s.scheduledFocusActiveAtHour(21)); assertTrue(s.scheduledFocusActiveAtHour(22))
        assertTrue(s.scheduledFocusActiveAtHour(0)); assertTrue(s.scheduledFocusActiveAtHour(6)); assertFalse(s.scheduledFocusActiveAtHour(7))
    }
    @Test fun daytimeAndEqualAndDisabledSchedules() {
        val s = DynovaSettings(scheduledFocusEnabled = true, scheduledFocusStartHour = 9, scheduledFocusEndHour = 17)
        assertFalse(s.scheduledFocusActiveAtHour(8)); assertTrue(s.scheduledFocusActiveAtHour(9)); assertFalse(s.scheduledFocusActiveAtHour(17))
        assertFalse(s.copy(scheduledFocusEndHour = 9).scheduledFocusActiveAtHour(9))
        assertFalse(s.copy(scheduledFocusEnabled = false).scheduledFocusActiveAtHour(10))
        assertFalse(s.scheduledFocusActiveAtHour(24))
    }
    @Test fun selectedDayOvernightCarriesIntoFollowingDayOnlyUntilExactMinute() {
        val monday = java.util.Calendar.MONDAY
        val tuesday = java.util.Calendar.TUESDAY
        val s = DynovaSettings(scheduledFocusEnabled = true, scheduledFocusStartHour = 22, scheduledFocusStartMinute = 30,
            scheduledFocusEndHour = 7, scheduledFocusEndMinute = 15, scheduledFocusDaysMask = 1 shl (monday - 1))
        assertFalse(s.scheduledFocusActiveAt(monday, 22 * 60 + 29))
        assertTrue(s.scheduledFocusActiveAt(monday, 22 * 60 + 30))
        assertTrue(s.scheduledFocusActiveAt(tuesday, 7 * 60 + 14))
        assertFalse(s.scheduledFocusActiveAt(tuesday, 7 * 60 + 15))
        assertFalse(s.scheduledFocusActiveAt(tuesday, 23 * 60))
    }
    @Test fun saturdayOvernightWrapsWeekAndEmptyDaysNeverApplies() {
        val s = DynovaSettings(scheduledFocusEnabled = true, scheduledFocusStartHour = 23,
            scheduledFocusEndHour = 6, scheduledFocusDaysMask = 1 shl (java.util.Calendar.SATURDAY - 1))
        assertTrue(s.scheduledFocusActiveAt(java.util.Calendar.SUNDAY, 0))
        assertFalse(s.copy(scheduledFocusDaysMask = 0).scheduledFocusActiveAt(java.util.Calendar.SUNDAY, 0))
    }

}
