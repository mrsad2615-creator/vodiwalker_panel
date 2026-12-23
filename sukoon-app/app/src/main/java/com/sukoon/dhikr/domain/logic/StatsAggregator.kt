package com.sukoon.dhikr.domain.logic

import com.sukoon.dhikr.domain.model.DayTotal
import com.sukoon.dhikr.domain.model.DhikrStat
import com.sukoon.dhikr.domain.model.SessionRecord

/**
 * Time bucketing and aggregation. Pure Kotlin; time zones are expressed as a
 * fixed offset in minutes (the app passes the device offset) so every function
 * stays deterministic and testable.
 */
object DateMath {
    const val DAY_MS = 86_400_000L

    /** Epoch day (days since 1970-01-01) for [millis] in the given offset. */
    fun epochDay(millis: Long, offsetMinutes: Int): Long {
        val shifted = millis + offsetMinutes * 60_000L
        return Math.floorDiv(shifted, DAY_MS)
    }

    /** Start of the local day containing [millis], as epoch millis (UTC-based). */
    fun startOfDay(millis: Long, offsetMinutes: Int): Long {
        val day = epochDay(millis, offsetMinutes)
        return day * DAY_MS - offsetMinutes * 60_000L
    }

    /** 0 = Sunday … 6 = Saturday. 1970-01-01 (epochDay 0) was a Thursday. */
    fun weekday(epochDay: Long): Int {
        return Math.floorMod(epochDay + 4, 7L).toInt()
    }

    /** ISO-ish weekday: 1 = Monday … 7 = Sunday. */
    fun isoWeekday(epochDay: Long): Int {
        val w = weekday(epochDay)
        return if (w == 0) 7 else w
    }
}

/** Aggregates sessions into the numbers shown in History. Pure functions only. */
object StatsAggregator {

    fun dailyTotals(sessions: List<SessionRecord>, offsetMinutes: Int): Map<Long, DayTotal> {
        val byDay = LinkedHashMap<Long, DayTotal>()
        for (s in sessions) {
            val day = DateMath.epochDay(s.startedAtMs, offsetMinutes)
            val prev = byDay[day]
            val seconds = ((s.endedAtMs - s.startedAtMs).coerceAtLeast(0) / 1000).toInt().coerceAtMost(24 * 3600)
            byDay[day] = DayTotal(
                epochDay = day,
                count = (prev?.count ?: 0) + s.count,
                seconds = (prev?.seconds ?: 0) + seconds,
                sessions = (prev?.sessions ?: 0) + 1,
            )
        }
        return byDay
    }

    /** Totals for the last [days] local days including today, oldest first. */
    fun series(
        sessions: List<SessionRecord>,
        offsetMinutes: Int,
        todayMillis: Long,
        days: Int,
    ): List<DayTotal> {
        val totals = dailyTotals(sessions, offsetMinutes)
        val today = DateMath.epochDay(todayMillis, offsetMinutes)
        return (days - 1 downTo 0).map { back ->
            val day = today - back
            totals[day] ?: DayTotal(day, 0, 0, 0)
        }
    }

    fun total(sessions: List<SessionRecord>): Int = sessions.sumOf { it.count }

    fun perDhikr(sessions: List<SessionRecord>): List<DhikrStat> {
        val map = LinkedHashMap<String, DhikrStat>()
        for (s in sessions.sortedBy { it.startedAtMs }) {
            val prev = map[s.dhikrId]
            map[s.dhikrId] = DhikrStat(
                dhikrId = s.dhikrId,
                totalCount = (prev?.totalCount ?: 0) + s.count,
                sessionCount = (prev?.sessionCount ?: 0) + 1,
                lastAtMs = s.endedAtMs,
            )
        }
        return map.values.sortedByDescending { it.totalCount }
    }

    /**
     * Streak of consecutive days with at least one count, ending today or
     * yesterday. Returns 0 when today has activity only after a gap.
     */
    fun currentStreak(sessions: List<SessionRecord>, offsetMinutes: Int, todayMillis: Long): Int {
        if (sessions.isEmpty()) return 0
        val days = dailyTotals(sessions, offsetMinutes).filterValues { it.count > 0 }.keys
        if (days.isEmpty()) return 0
        val today = DateMath.epochDay(todayMillis, offsetMinutes)
        var cursor = if (today in days) today else today - 1
        if (cursor !in days) return 0
        var streak = 0
        while (cursor in days) {
            streak++
            cursor--
        }
        return streak
    }

    /** Sum of counts for the local week (Monday-based) containing [todayMillis]. */
    fun weekTotal(sessions: List<SessionRecord>, offsetMinutes: Int, todayMillis: Long): Int {
        val today = DateMath.epochDay(todayMillis, offsetMinutes)
        val monday = today - (DateMath.isoWeekday(today) - 1)
        val sunday = monday + 6
        return sessions
            .filter { DateMath.epochDay(it.startedAtMs, offsetMinutes) in monday..sunday }
            .sumOf { it.count }
    }

    /** Sum of counts for the local month containing [todayMillis]. */
    fun monthTotal(sessions: List<SessionRecord>, offsetMinutes: Int, todayMillis: Long): Int {
        val totals = dailyTotals(sessions, offsetMinutes)
        val today = DateMath.epochDay(todayMillis, offsetMinutes)
        var first = today
        while (first > today - 31 && sameMonth(first - 1, today, offsetMinutes)) {
            first--
        }
        return totals.filterKeys { it in first..today }
            .values.sumOf { it.count }
    }

    private fun sameMonth(dayA: Long, dayB: Long, offsetMinutes: Int): Boolean {
        val (yA, mA) = yearMonth(dayA, offsetMinutes)
        val (yB, mB) = yearMonth(dayB, offsetMinutes)
        return yA == yB && mA == mB
    }

    /** Year and month (1-12) of an epoch day in the given offset. Pure arithmetic. */
    fun yearMonth(epochDay: Long, offsetMinutes: Int): Pair<Int, Int> {
        // Convert epoch day to civil date using Howard Hinnant's algorithm.
        var z = epochDay + 719_468
        val era = Math.floorDiv(z, 146_097)
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365
        val y = yoe + era * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val year = if (m <= 2) y + 1 else y
        return year.toInt() to m.toInt().also { }
    }
}
