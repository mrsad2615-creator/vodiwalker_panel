package com.sukoon.dhikr.testing

import com.sukoon.dhikr.domain.logic.BackupCodec
import com.sukoon.dhikr.domain.logic.CounterEngine
import com.sukoon.dhikr.domain.logic.CounterEvent
import com.sukoon.dhikr.domain.logic.DateMath
import com.sukoon.dhikr.domain.model.CounterConfig
import com.sukoon.dhikr.domain.logic.GoalsEngine
import com.sukoon.dhikr.domain.logic.Json
import com.sukoon.dhikr.domain.logic.JsonValue
import com.sukoon.dhikr.domain.logic.ReminderPlanner
import com.sukoon.dhikr.domain.logic.SeedContent
import com.sukoon.dhikr.domain.logic.StatsAggregator
import com.sukoon.dhikr.domain.model.CountEntry
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.domain.model.Goal
import com.sukoon.dhikr.domain.model.GoalProgressEntry
import com.sukoon.dhikr.domain.model.Reminder
import com.sukoon.dhikr.domain.model.SessionRecord

/** All pure-domain test suites. Shared by the local runner and JUnit wrapper. */
object DomainTests {

    fun runAll() {
        counterSuite()
        jsonSuite()
        backupSuite()
        statsSuite()
        goalsSuite()
        reminderSuite()
        dateSuite()
        seedSuite()
    }

    // ————————————————————————— Counter —————————————————————————

    private fun counterSuite() = MiniTest.suite("CounterEngine") {
        run {
            val e = CounterEngine(CounterConfig(target = 33, roundsPlanned = 1))
            repeat(32) { e.increment() }
            MiniTest.eq("count reaches target-1 without event", 32, e.state.count)
            val r = e.increment()
            MiniTest.check("target event on final tap", r.event is CounterEvent.TargetReached)
            MiniTest.eq("count pinned at target", 33, e.state.count)
        }
        run {
            val e = CounterEngine(CounterConfig(target = 10, roundsPlanned = 3))
            repeat(10) { e.increment() }
            MiniTest.check("first lap completes", e.state.roundsCompleted == 1)
            val r = e.increment()
            MiniTest.check("next tap starts lap 2 at 1", r.event is CounterEvent.None && e.state.count == 1)
            // Lap 2 starts at 1: 8 taps reach 9, the next tap completes the lap.
            repeat(8) { e.increment() }
            val r2 = e.increment()
            MiniTest.check("second lap completes", r2.event is CounterEvent.RoundCompleted && e.state.roundsCompleted == 2)
            // Lap 3: restart tap, then 8 + 1 to the target → TargetReached.
            e.increment()
            repeat(8) { e.increment() }
            val r3 = e.increment()
            MiniTest.check(
                "final lap reaches target",
                r3.event is CounterEvent.TargetReached && e.state.isComplete && e.state.roundsCompleted == 3,
            )
        }
        run {
            val e = CounterEngine(CounterConfig(target = 5, roundsPlanned = 1))
            repeat(5) { e.increment() }
            e.increment()
            MiniTest.eq("fresh cycle restarts at 1", 1, e.state.count)
            MiniTest.eq("rounds reset in new cycle", 0, e.state.roundsCompleted)
        }
        run {
            val e = CounterEngine()
            repeat(7) { e.increment() }
            e.decrement()
            MiniTest.eq("decrement lowers count", 6, e.state.count)
            repeat(10) { e.decrement() }
            MiniTest.eq("decrement floored at zero", 0, e.state.count)
        }
        run {
            val e = CounterEngine(CounterConfig(target = 10, roundsPlanned = 2))
            repeat(11) { e.increment() } // 10 → lap 1 done, then 1 on lap 2
            MiniTest.eq("pre-undo state count", 1, e.state.count)
            val r = e.undo()
            MiniTest.check("undo emits Undone", r.event is CounterEvent.Undone)
            MiniTest.eq("undo restores completed-lap state", 10, e.state.count)
            MiniTest.eq("undo restores rounds", 1, e.state.roundsCompleted)
            e.undo()
            MiniTest.eq("second undo goes further back", 9, e.state.count)
        }
        run {
            val e = CounterEngine()
            e.increment(); e.increment()
            e.reset()
            MiniTest.eq("reset clears count", 0, e.state.count)
            val r = e.undo()
            MiniTest.check("undo after reset restores", r.event is CounterEvent.Undone && e.state.count == 2)
        }
        run {
            val e = CounterEngine(CounterConfig(target = 3, roundsPlanned = 1))
            e.increment(); e.increment()
            e.configure(CounterConfig(target = 5, roundsPlanned = 2))
            MiniTest.eq("configure keeps count", 2, e.state.count)
            MiniTest.eq("configure applies new target", 5, e.state.target)
            MiniTest.throws<IllegalArgumentException>("invalid target rejected") {
                CounterEngine(CounterConfig(target = 0))
            }
            MiniTest.throws<IllegalArgumentException>("invalid rounds rejected") {
                CounterEngine(CounterConfig(target = 3, roundsPlanned = 0))
            }
        }
        run {
            val e = CounterEngine()
            repeat(100) { e.increment() }
            repeat(70) { e.undo() }
            MiniTest.eq("undo stack capped but effective", 100 - CounterEngine.UNDO_LIMIT, e.state.count)
            MiniTest.eq("large count works", 100, CounterEngine().also { repeat(100) { x -> it.increment() } }.state.count)
        }
        run {
            val e = CounterEngine(CounterConfig(target = 100, roundsPlanned = 4))
            MiniTest.eq("overall progress starts at 0", 0f, e.state.overallProgress)
            repeat(50) { e.increment() }
            MiniTest.eq("round progress half", 0.5f, e.state.roundProgress)
            MiniTest.eq("overall progress eighth", 0.125f, e.state.overallProgress)
        }
        run {
            val e = CounterEngine(CounterConfig(target = 10, roundsPlanned = 3))
            repeat(10) { e.increment() }
            val snap = e.snapshot()
            val hist = e.undoHistory()
            val e2 = CounterEngine()
            e2.restore(snap, hist)
            MiniTest.eq("snapshot/restore state", snap, e2.snapshot())
            MiniTest.check("snapshot/restore history", e2.undoHistory() == hist)
        }
    }

    // ————————————————————————— JSON —————————————————————————

    private fun jsonSuite() = MiniTest.suite("Json") {
        run {
            val v = Json.obj(
                "name" to Json.str("sukoon \u0633\u064f\u06a9\u064f\u0648\u0646"),
                "n" to Json.num(42),
                "f" to Json.num(3.5),
                "b" to Json.bool(true),
                "z" to Json.nul,
                "arr" to Json.arr(listOf(Json.num(1), Json.str("two\nlines\"q\"\\t")))
            )
            val text = v.write()
            val back = JsonValue.parse(text)
            MiniTest.eq("json roundtrip", v, back)
        }
        run {
            val tricky = "line1\nline2\ttab \"quote\" \\back\\ \u0001\u001f"
            val v = Json.str(tricky)
            MiniTest.eq("string escape roundtrip", v, JsonValue.parse(v.write()))
        }
        run {
            MiniTest.eq("unicode escape parse", Json.str("AB"), JsonValue.parse("\"\\u0041\\u0042\""))
            MiniTest.eq("number forms", JsonValue.Num(1234.0), JsonValue.parse("1234"))
            MiniTest.eq("negative exponent", JsonValue.Num(-1.5e2), JsonValue.parse("-1.5e2"))
        }
        run {
            MiniTest.throws<IllegalArgumentException>("trailing garbage rejected") { JsonValue.parse("{}x") }
            MiniTest.throws<IllegalArgumentException>("unterminated string rejected") { JsonValue.parse("\"abc") }
            MiniTest.throws<IllegalArgumentException>("bad object rejected") { JsonValue.parse("{\"a\" 1}") }
            MiniTest.throws<IllegalArgumentException>("empty input rejected") { JsonValue.parse("") }
        }
    }

    // ————————————————————————— Backup —————————————————————————

    private fun sampleDhikr() = Dhikr(
        id = "u.1", arabic = "ذِکْر", transliteration = "dhikr",
        translationFa = "یاد", meaningEn = "remembrance", categoryId = "tasbih",
        recommendedCount = 7, sourceNoteFa = "یادداشت", sourceNoteEn = "note",
        isBuiltIn = false, isFavorite = false,
        createdAtMs = 1000L, updatedAtMs = 2000L,
    )

    private fun backupSuite() = MiniTest.suite("BackupCodec") {
        run {
            val payload = BackupCodec.BackupPayload(
                exportedAtMs = 1_700_000_000_000,
                userDhikrs = listOf(sampleDhikr()),
                builtInFavorites = listOf("builtin.subhanallah", "builtin.salawat"),
                sessions = listOf(
                    SessionRecord("s1", "u.1", 100, 200, 12, 33, 1, 0),
                    SessionRecord("s2", "builtin.subhanallah", 300, 900, 33, 33, 3, 1),
                ),
                goals = listOf(
                    Goal("g1", "روزانه", null, 500, 1, true, 5, 6, 30),
                    Goal("g2", "تسبیح", "u.1", 100, 7, false, 6, null, null),
                ),
                goalProgress = listOf(GoalProgressEntry("g1", 20_000, 250)),
                reminders = listOf(Reminder("r1", "بامداد", 6, 30, 0x7F, true)),
                settings = mapOf("language" to "fa", "haptics" to "true"),
            )
            val text = BackupCodec.encode(payload)
            val back = BackupCodec.decode(text)
            MiniTest.eq("backup roundtrip", payload, back)
        }
        run {
            MiniTest.throws<IllegalArgumentException>("non-sukoon backup rejected") {
                BackupCodec.decode("{\"app\":\"other\",\"schema\":1}")
            }
            MiniTest.throws<IllegalArgumentException>("bad schema rejected") {
                BackupCodec.decode("{\"app\":\"sukoon\",\"schema\":99}")
            }
            MiniTest.throws<IllegalArgumentException>("corrupt json rejected") {
                BackupCodec.decode("{not json")
            }
        }
        run {
            // Nulls and sparse optional fields survive.
            val d = sampleDhikr().copy(recommendedCount = null, sourceNoteFa = "", sourceNoteEn = "")
            val payload = BackupCodec.BackupPayload(
                exportedAtMs = 0, userDhikrs = listOf(d), builtInFavorites = emptyList(),
                sessions = emptyList(),
                goals = listOf(Goal("g", "t", null, 1, 1, true, 0, null, null)),
                goalProgress = emptyList(),
                reminders = listOf(Reminder("r", "", 0, 0, 0, false)),
                settings = emptyMap(),
            )
            MiniTest.eq("sparse fields roundtrip", payload, BackupCodec.decode(BackupCodec.encode(payload)))
        }
    }

    // ————————————————————————— Stats —————————————————————————

    private fun session(id: String, dhikr: String, start: Long, end: Long, count: Int) =
        SessionRecord(id, dhikr, start, end, count, null, 1, 0)

    private fun statsSuite() = MiniTest.suite("StatsAggregator") {
        run {
            val day = DateMath.DAY_MS
            val ss = listOf(
                session("a", "d1", 1000, 60_000, 10),
                session("b", "d1", day + 5_000, day + 125_000, 20),
                session("c", "d2", day + 200_000, day + 260_000, 5),
            )
            val totals = StatsAggregator.dailyTotals(ss, offsetMinutes = 0)
            MiniTest.eq("two days aggregated", 2, totals.size)
            MiniTest.eq("day0 count", 10, totals.getValue(0).count)
            MiniTest.eq("day1 count", 25, totals.getValue(1).count)
            MiniTest.eq("day1 sessions", 2, totals.getValue(1).sessions)
            MiniTest.eq("day1 seconds", 180, totals.getValue(1).seconds)
        }
        run {
            // Offset shifts the bucket: 23:30 UTC is 01:30 at +120 min (next local day).
            val t = 23L * 3_600_000 + 30 * 60_000
            MiniTest.eq("utc day", 0L, DateMath.epochDay(t, 0))
            MiniTest.eq("offset day", 1L, DateMath.epochDay(t, 120))
            MiniTest.eq("negative offset day", 0L, DateMath.epochDay(t, -120))
        }
        run {
            val day = DateMath.DAY_MS
            val ss = listOf(session("x", "d", day * 3, day * 3 + 1, 7))
            MiniTest.eq("empty streak", 0, StatsAggregator.currentStreak(emptyList(), 0, day * 5))
            MiniTest.eq("streak today", 1, StatsAggregator.currentStreak(ss, 0, day * 3))
            MiniTest.eq("streak counts yesterday", 1, StatsAggregator.currentStreak(ss, 0, day * 4))
            MiniTest.eq("gap breaks streak", 0, StatsAggregator.currentStreak(ss, 0, day * 5))
            val ss2 = ss + session("y", "d", day * 4, day * 4 + 1, 3) + session("z", "d", day * 5, day * 5 + 1, 1)
            MiniTest.eq("multi-day streak", 3, StatsAggregator.currentStreak(ss2, 0, day * 5))
        }
        run {
            // 2024-01-01 was a Monday → epochDay 19723.
            val monday = 19_723L
            MiniTest.eq("weekday of 2024-01-01", 1, DateMath.isoWeekday(monday))
            MiniTest.eq("weekday sunday", 7, DateMath.isoWeekday(monday + 6))
            val ss = listOf(
                session("a", "d", monday * DateMath.DAY_MS, monday * DateMath.DAY_MS + 1, 11),
                session("b", "d", (monday + 8) * DateMath.DAY_MS, (monday + 8) * DateMath.DAY_MS + 1, 99),
            )
            MiniTest.eq("week total", 11, StatsAggregator.weekTotal(ss, 0, (monday + 2) * DateMath.DAY_MS))
        }
        run {
            val ss = listOf(
                session("a", "d1", 1_000, 2_000, 5),
                session("b", "d2", 3_000, 4_000, 8),
                session("c", "d1", 5_000, 6_000, 2),
            )
            val per = StatsAggregator.perDhikr(ss)
            MiniTest.eq("per-dhikr ordering", listOf("d2", "d1"), per.map { it.dhikrId })
            MiniTest.eq("per-dhikr total", 7, per.first { it.dhikrId == "d1" }.totalCount)
            MiniTest.eq("per-dhikr sessions", 2, per.first { it.dhikrId == "d1" }.sessionCount)
        }
        run {
            MiniTest.eq("yearMonth 2024-01", 2024 to 1, StatsAggregator.yearMonth(19_723, 0))
            MiniTest.eq("yearMonth 1970-01", 1970 to 1, StatsAggregator.yearMonth(0, 0))
            MiniTest.eq("yearMonth 2024-02 leap", 2024 to 2, StatsAggregator.yearMonth(19_723 + 31, 0))
            MiniTest.eq("yearMonth 2024-12", 2024 to 12, StatsAggregator.yearMonth(20_088, 0))
        }
        run {
            // monthTotal across a month boundary.
            val jan31 = 19_753L // 2024-01-31
            val ss = listOf(
                session("a", "d", jan31 * DateMath.DAY_MS, jan31 * DateMath.DAY_MS + 1, 10),
                session("b", "d", (jan31 + 1) * DateMath.DAY_MS, (jan31 + 1) * DateMath.DAY_MS + 1, 4),
            )
            MiniTest.eq("month excludes other month", 4, StatsAggregator.monthTotal(ss, 0, (jan31 + 1) * DateMath.DAY_MS))
            MiniTest.eq("month includes all its days", 10, StatsAggregator.monthTotal(ss, 0, jan31 * DateMath.DAY_MS))
        }
        run {
            val ss = listOf(session("a", "d", 0, 500, 3), session("b", "d", 10, 20, 4))
            val series = StatsAggregator.series(ss, 0, DateMath.DAY_MS * 2, 3)
            MiniTest.eq("series length", 3, series.size)
            MiniTest.eq("series day0", 7, series[0].count)
            MiniTest.eq("series empty days", 0, series[2].count)
        }
    }

    // ————————————————————————— Goals —————————————————————————

    private fun goalsSuite() = MiniTest.suite("GoalsEngine") {
        run {
            val g = Goal("g1", "روزانه", null, 100, 1, true, 0, null, null)
            val entries = listOf(CountEntry("d1", 50, 60), CountEntry("d2", 50, 30), CountEntry("d1", 49, 200))
            val states = GoalsEngine.evaluate(listOf(g), entries, todayEpochDay = 50)
            val s = states.single()
            MiniTest.eq("daily goal counts only today", 90, s.currentCount)
            MiniTest.check("daily goal incomplete", !s.isCompleted)
            MiniTest.eq("progress", 0.9f, s.progress)
        }
        run {
            val g = Goal("g1", "هفتگی", "d1", 250, 7, true, 0, null, null)
            val entries = listOf(CountEntry("d1", 44, 150), CountEntry("d1", 49, 150), CountEntry("d2", 49, 999))
            val s = GoalsEngine.evaluate(listOf(g), entries, todayEpochDay = 50).single()
            MiniTest.eq("weekly goal window filters dhikr", 300, s.currentCount)
            MiniTest.check("weekly goal complete", s.isCompleted)
        }
        run {
            val g = Goal("g1", "غیرفعال", null, 1, 1, false, 0, null, null)
            MiniTest.check("inactive filtered", GoalsEngine.activeStates(listOf(g), emptyList(), 0).isEmpty())
        }
        run {
            val before = GoalsEngine.GoalState(
                Goal("g", "t", null, 10, 1, true, 0, null, null), 9, false)
            val after = GoalsEngine.GoalState(
                before.goal, 10, true)
            MiniTest.check("justCompleted flip", GoalsEngine.justCompleted(before, after))
            MiniTest.check("not justCompleted when already done", !GoalsEngine.justCompleted(after, after))
        }
    }

    // ————————————————————————— Reminders —————————————————————————

    private fun reminderSuite() = MiniTest.suite("ReminderPlanner") {
        // 2024-01-01T00:00:00Z = epochDay 19723 (Monday).
        val mondayMidnight = 19_723L * DateMath.DAY_MS
        run {
            val r = Reminder("r", "صبح", 6, 0, ReminderPlanner.ALL_DAYS, true)
            val next = ReminderPlanner.nextTriggerMs(mondayMidnight, r, offsetMinutes = 0)!!
            MiniTest.eq("same-day trigger", mondayMidnight + 6 * 3_600_000L, next)
        }
        run {
            val r = Reminder("r", "صبح", 6, 0, ReminderPlanner.ALL_DAYS, true)
            val now = mondayMidnight + 7 * 3_600_000L
            val next = ReminderPlanner.nextTriggerMs(now, r, 0)!!
            MiniTest.eq("rolls to tomorrow", mondayMidnight + DateMath.DAY_MS + 6 * 3_600_000L, next)
        }
        run {
            val r = Reminder("r", "شنبه", 8, 30, 1 shl 6, true) // Saturday only
            val next = ReminderPlanner.nextTriggerMs(mondayMidnight, r, 0)!!
            MiniTest.eq("day mask picks Saturday", mondayMidnight + 5 * DateMath.DAY_MS + 8 * 3_600_000L + 30 * 60_000L, next)
        }
        run {
            val disabled = Reminder("r", "x", 6, 0, ReminderPlanner.ALL_DAYS, false)
            MiniTest.check("disabled → null", ReminderPlanner.nextTriggerMs(mondayMidnight, disabled, 0) == null)
            val noDays = Reminder("r", "x", 6, 0, 0, true)
            MiniTest.check("no days → null", ReminderPlanner.nextTriggerMs(mondayMidnight, noDays, 0) == null)
        }
        run {
            // Quiet hours 22:00–06:00; a 23:00 reminder moves to 06:00 next day.
            val r = Reminder("r", "شب", 23, 0, ReminderPlanner.ALL_DAYS, true)
            val next = ReminderPlanner.nextTriggerMs(mondayMidnight, r, 0,
                quietFromHour = 22, quietFromMinute = 0, quietToHour = 6, quietToMinute = 0)!!
            MiniTest.eq("quiet hours shift past window", mondayMidnight + DateMath.DAY_MS + 6 * 3_600_000L, next)
            // A 12:00 reminder is untouched.
            val r2 = Reminder("r2", "ظهر", 12, 0, ReminderPlanner.ALL_DAYS, true)
            val next2 = ReminderPlanner.nextTriggerMs(mondayMidnight, r2, 0,
                quietFromHour = 22, quietFromMinute = 0, quietToHour = 6, quietToMinute = 0)!!
            MiniTest.eq("quiet hours leave noon alone", mondayMidnight + 12 * 3_600_000L, next2)
        }
        run {
            // Offset: 06:00 local at +330 min (UTC+5:30) is 00:30 UTC.
            val r = Reminder("r", "صبح", 6, 0, ReminderPlanner.ALL_DAYS, true)
            val next = ReminderPlanner.nextTriggerMs(mondayMidnight - 330 * 60_000L, r, 330)!!
            MiniTest.eq("offset maps wall clock", mondayMidnight + 30 * 60_000L, next)
        }
        run {
            MiniTest.check("valid reminder", ReminderPlanner.isValid(Reminder("r", "x", 23, 59, 0x7F, true)))
            MiniTest.check("bad hour", !ReminderPlanner.isValid(Reminder("r", "x", 24, 0, 0x7F, true)))
            MiniTest.check("bad minute", !ReminderPlanner.isValid(Reminder("r", "x", 0, 60, 0x7F, true)))
            MiniTest.check("bad mask", !ReminderPlanner.isValid(Reminder("r", "x", 0, 0, 0x80, true)))
        }
    }

    // ————————————————————————— DateMath —————————————————————————

    private fun dateSuite() = MiniTest.suite("DateMath") {
        run {
            MiniTest.eq("epoch day zero", 0L, DateMath.epochDay(0, 0))
            MiniTest.eq("start of day", 0L, DateMath.startOfDay(86_399_999, 0))
            MiniTest.eq("start of day offset", -3_600_000L, DateMath.startOfDay(0, 60))
        }
        run {
            MiniTest.eq("1970-01-01 = Thursday", 4, DateMath.weekday(0))
            MiniTest.eq("2000-01-01 = Saturday", 6, DateMath.weekday(10_957))
            MiniTest.eq("iso sunday", 7, DateMath.isoWeekday(3)) // 1970-01-04 was a Sunday
        }
    }

    // ————————————————————————— Seed —————————————————————————

    private fun seedSuite() = MiniTest.suite("SeedContent") {
        run {
            val ids = SeedContent.dhikrs.map { it.id }
            MiniTest.check("unique ids", ids.toSet().size == ids.size)
            MiniTest.check("has entries", ids.isNotEmpty())
            for (d in SeedContent.dhikrs) {
                val ok = d.arabic.isNotBlank() && d.translationFa.isNotBlank() &&
                    d.meaningEn.isNotBlank() && d.sourceNoteEn.isNotBlank() &&
                    d.categoryId in SeedContent.categories.map { c -> c.id } &&
                    (d.recommendedCount == null || d.recommendedCount!! > 0)
                MiniTest.check("seed valid: ${d.id}", ok)
            }
        }
        run {
            val catIds = SeedContent.categories.map { it.id }
            MiniTest.check("category ids unique", catIds.toSet().size == catIds.size)
        }
    }
}
