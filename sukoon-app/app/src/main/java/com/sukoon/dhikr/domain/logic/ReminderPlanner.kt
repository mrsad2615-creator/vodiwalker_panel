package com.sukoon.dhikr.domain.logic

import com.sukoon.dhikr.domain.model.Reminder

/**
 * Scheduling math for reminders. The Android layer feeds the result to
 * AlarmManager; this module keeps the policy pure and testable.
 */
object ReminderPlanner {

    const val ALL_DAYS = 0x7F // bits 0..6 → Sun..Sat

    /**
     * Next trigger time (epoch millis, UTC) strictly after [nowMs] for [reminder],
     * or null when the reminder is disabled or has no valid days.
     *
     * [offsetMinutes] is the local UTC offset used to map wall-clock hour/minute.
     * Quiet hours: if [quietFromHour]:[quietFromMinute] … [quietToHour]:[quietToMinute]
     * (local, may cross midnight) contains the candidate trigger, the trigger is
     * moved past the quiet window.
     */
    fun nextTriggerMs(
        nowMs: Long,
        reminder: Reminder,
        offsetMinutes: Int,
        quietFromHour: Int = -1,
        quietFromMinute: Int = 0,
        quietToHour: Int = -1,
        quietToMinute: Int = 0,
    ): Long? {
        if (!reminder.isEnabled || reminder.daysMask == 0) return null
        val offMs = offsetMinutes * 60_000L
        val localNow = nowMs + offMs
        val today = Math.floorDiv(localNow, DateMath.DAY_MS)

        for (dayOffset in 0..14) {
            val day = today + dayOffset
            val weekday = DateMath.weekday(day)
            if ((reminder.daysMask and (1 shl weekday)) == 0) continue
            val triggerLocal = day * DateMath.DAY_MS + reminder.hour * 3_600_000L + reminder.minute * 60_000L
            if (triggerLocal <= localNow) continue
            val shiftedLocal = skipQuiet(
                triggerLocal, day, reminder,
                quietFromHour, quietFromMinute, quietToHour, quietToMinute,
            )
            // A quiet-hour shift can move the trigger to another day; keep the
            // day-mask contract by re-checking the shifted day's weekday.
            val shiftedDay = Math.floorDiv(shiftedLocal, DateMath.DAY_MS)
            if (reminder.daysMask and (1 shl DateMath.weekday(shiftedDay)) == 0) continue
            val trigger = shiftedLocal - offMs
            if (trigger > nowMs) return trigger
        }
        return null
    }

    private fun skipQuiet(
        triggerLocal: Long,
        day: Long,
        reminder: Reminder,
        quietFromHour: Int,
        quietFromMinute: Int,
        quietToHour: Int,
        quietToMinute: Int,
    ): Long {
        if (quietFromHour < 0 || quietToHour < 0) return triggerLocal
        val quietFrom = quietFromHour * 3_600_000L + quietFromMinute * 60_000L
        val quietTo = quietToHour * 3_600_000L + quietToMinute * 60_000L
        val t = triggerLocal - day * DateMath.DAY_MS
        val crossesMidnight = quietFrom > quietTo
        val inQuiet = if (!crossesMidnight) {
            t in quietFrom until quietTo
        } else {
            t >= quietFrom || t < quietTo
        }
        return if (!inQuiet) {
            triggerLocal
        } else if (!crossesMidnight) {
            day * DateMath.DAY_MS + quietTo
        } else if (t >= quietFrom) {
            // Late-evening trigger inside a window that ends tomorrow morning.
            (day + 1) * DateMath.DAY_MS + quietTo
        } else {
            // Early-morning trigger inside the tail of a crossing window.
            day * DateMath.DAY_MS + quietTo
        }
    }

    fun isValid(reminder: Reminder): Boolean =
        reminder.hour in 0..23 && reminder.minute in 0..59 &&
            reminder.daysMask in 0..ALL_DAYS
}
