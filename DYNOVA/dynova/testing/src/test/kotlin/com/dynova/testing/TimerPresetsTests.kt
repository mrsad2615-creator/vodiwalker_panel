package com.dynova.testing

import com.dynova.domain.engine.*
import com.dynova.domain.model.TimerMode
import org.junit.Assert.*
import org.junit.Test

/**
 * Presets and the repeat rule.
 *
 * Both are new capabilities rather than extracted ones, so the tests double as the
 * specification: there was no prior behaviour to preserve, and every choice below is a
 * product decision that would otherwise live only in the head of whoever wrote it.
 */
class TimerPresetsTests {

    private val T0 = 5_000L

    private fun preset(label: String, ms: Long) = TimerPreset("id_$label", label, ms)

    // ---------------------------------------------------------------- the preset value

    @Test
    fun aDurationReadsTheWayAPersonWouldSayIt() {
        assertEquals("5 min", preset("Tea", 5 * 60_000L).durationText)
        assertEquals("1 h", preset("Nap", 3_600_000L).durationText)
        assertEquals("45 s", preset("Plank", 45_000L).durationText)
        assertEquals("1:30", preset("Bread", 90_000L).durationText)
        assertEquals("2 h", preset("Roast", 7_200_000L).durationText)
        assertEquals("1:05:00", preset("Slow", 3_900_000L).durationText)
    }

    @Test
    fun presetsAreValuesSoTwoEqualOnesCompareEqual() {
        assertEquals(preset("Tea", 300_000L), preset("Tea", 300_000L))
        assertNotEquals(preset("Tea", 300_000L), preset("Tea", 301_000L))
    }

    // ---------------------------------------------------------------- creating from input

    @Test
    fun aPresetFromInputClampsItsDuration() {
        assertEquals(TimerPresets.MIN_PRESET_DURATION_MS,
            TimerPresets.fromInput("Blink", 1L)!!.durationMs)
        assertEquals(TimerPresets.MAX_PRESET_DURATION_MS,
            TimerPresets.fromInput("Forever", Long.MAX_VALUE)!!.durationMs)
    }

    @Test
    fun aPresetNeedsALabel() {
        assertNull(TimerPresets.fromInput(null, 60_000L))
        assertNull(TimerPresets.fromInput("", 60_000L))
        assertNull(TimerPresets.fromInput("   ", 60_000L))
    }

    @Test
    fun theLabelIsTrimmedAndCapped() {
        assertEquals("Tea", TimerPresets.fromInput("  Tea  ", 300_000L)!!.label)
        assertEquals(24, TimerPresets.fromInput("x".repeat(100), 300_000L)!!.label.length)
    }

    @Test
    fun theSameInputGivesTheSameId() {
        // the id is how "re-save tea" updates rather than duplicates; it must be stable
        assertEquals(
            TimerPresets.fromInput("Tea", 300_000L)!!.id,
            TimerPresets.fromInput("Tea", 300_000L)!!.id
        )
        assertNotEquals(
            TimerPresets.fromInput("Tea", 300_000L)!!.id,
            TimerPresets.fromInput("Tea", 600_000L)!!.id
        )
    }

    @Test
    fun anExplicitIdIsKept() {
        assertEquals("mine", TimerPresets.fromInput("Tea", 300_000L, "mine")!!.id)
    }

    // ---------------------------------------------------------------- the list

    @Test
    fun insertingPutsTheNewPresetFirst() {
        val list = TimerPresets.insert(TimerPresets.defaults(), preset("Bread", 600_000L))
        assertEquals("Bread", list.first().label)
        assertEquals(5, list.size)
    }

    @Test
    fun insertingTheSameIdUpdatesRatherThanDuplicates() {
        val existing = listOf(preset("Tea", 300_000L))
        val updated = TimerPresets.insert(existing, TimerPreset("id_Tea", "Tea", 420_000L))
        assertEquals(1, updated.size)
        assertEquals(420_000L, updated.first().durationMs)
    }

    @Test
    fun aSecondPresetWithTheSameNameIsReplaced() {
        val existing = listOf(TimerPreset("a", "Tea", 300_000L))
        val updated = TimerPresets.insert(existing, TimerPreset("b", "tea", 420_000L))
        assertEquals("two tiles called Tea is unexplainable", 1, updated.size)
        assertEquals(420_000L, updated.first().durationMs)
    }

    @Test
    fun theListIsCapped() {
        var list = emptyList<TimerPreset>()
        repeat(TimerPresets.MAX_PRESETS + 10) { list = TimerPresets.insert(list, preset("p$it", 60_000L)) }
        assertEquals(TimerPresets.MAX_PRESETS, list.size)
        assertEquals("the newest survives", "p${TimerPresets.MAX_PRESETS + 9}", list.first().label)
    }

    @Test
    fun promotingMovesAPresetToTheFront() {
        val list = listOf(preset("A", 1_000L), preset("B", 2_000L), preset("C", 3_000L))
        val promoted = TimerPresets.promote(list, "id_C")
        assertEquals("C", promoted.first().label)
        assertEquals("A", promoted[1].label)
        assertEquals("B", promoted[2].label)
    }

    @Test
    fun promotingSomethingAbsentChangesNothing() {
        val list = listOf(preset("A", 1_000L))
        assertEquals(list, TimerPresets.promote(list, "nope"))
    }

    @Test
    fun removingByID() {
        val list = listOf(preset("A", 1_000L), preset("B", 2_000L))
        assertEquals(listOf("B"), TimerPresets.remove(list, "id_A").map { it.label })
        assertEquals(2, TimerPresets.remove(list, "nope").size)
    }

    @Test
    fun duplicateLabelDetectionIgnoresCaseAndTrims() {
        val list = listOf(preset("Tea", 300_000L))
        assertTrue(TimerPresets.isDuplicateLabel(list, "tea"))
        assertTrue(TimerPresets.isDuplicateLabel(list, "  TEA  "))
        assertFalse(TimerPresets.isDuplicateLabel(list, "Coffee"))
        assertFalse("a preset may keep its own name when edited",
            TimerPresets.isDuplicateLabel(list, "tea", exceptId = "id_Tea"))
    }

    // ---------------------------------------------------------------- the visible row

    @Test
    fun theRowIsAlwaysFull() {
        assertEquals(TimerPresets.VISIBLE_PRESETS, TimerPresets.forDisplay(emptyList()).size)
        assertEquals(TimerPresets.VISIBLE_PRESETS, TimerPresets.forDisplay(listOf(preset("A", 1_000L))).size)
        assertEquals(TimerPresets.VISIBLE_PRESETS,
            TimerPresets.forDisplay(List(10) { preset("p$it", 60_000L) }).size)
    }

    @Test
    fun paddingComesFromTheDefaultsWithoutRepeatingARealPreset() {
        val row = TimerPresets.forDisplay(listOf(TimerPreset("x", "Tea", 300_000L)))
        assertEquals("Tea", row.first().label)
        assertEquals("a padded row must not show Tea twice",
            1, row.count { it.label.equals("Tea", true) })
    }

    @Test
    fun aWiderRowIsHonoured() {
        assertEquals(6, TimerPresets.forDisplay(emptyList(), count = 6).size)
        assertEquals(1, TimerPresets.forDisplay(emptyList(), count = 1).size)
        assertEquals("a zero count still draws something", 1, TimerPresets.forDisplay(emptyList(), count = 0).size)
    }

    @Test
    fun startingAPresetNamesTheTimerAfterIt() {
        val timer = TimerPresets.start(preset("Pasta", 480_000L), T0)
        assertEquals("Pasta", timer.label)
        assertEquals(480_000L, timer.totalDurationMs)
        assertEquals(T0 + 480_000L, timer.targetElapsedMs)
        assertTrue(timer.isRunning)
    }

    // ---------------------------------------------------------------- repeating

    private fun finished(durationMs: Long = 300_000L, id: String = "cd_1000") =
        TimerStateMachine.complete(TimerStateMachine.startCountdown(1_000L, durationMs, "Tea"), 1_000L + durationMs)
            .copy(timerId = id)

    @Test
    fun aOneTimeTimerDoesNotRestart() {
        assertNull(TimerRepeatPolicy.nextAfter(finished(), TimerRepeat.NONE, T0))
    }

    @Test
    fun aRepeatingTimerStartsAgainWithTheSameDuration() {
        val next = TimerRepeatPolicy.nextAfter(finished(300_000L), TimerRepeat.AUTO_RESTART, T0)!!
        assertEquals(300_000L, next.totalDurationMs)
        assertEquals("Tea", next.label)
        assertTrue("the next run is running", next.isRunning)
        assertFalse(next.isFinished)
        assertEquals(T0 + 300_000L, next.targetElapsedMs)
    }

    @Test
    fun theRestartIsMeasuredFromTheRestartInstant() {
        // a restart that copied the old target would inherit however late the loop noticed
        val late = 9_999_999L
        val next = TimerRepeatPolicy.nextAfter(finished(300_000L), TimerRepeat.AUTO_RESTART, late)!!
        assertEquals(late + 300_000L, next.targetElapsedMs)
    }

    @Test
    fun eachRestartIncrementsTheGeneration() {
        var timer = finished()
        repeat(3) {
            timer = TimerRepeatPolicy.nextAfter(timer, TimerRepeat.AUTO_RESTART, T0)!!
            timer = TimerStateMachine.complete(timer, T0 + timer.totalDurationMs)
                .copy(timerId = timer.timerId)
        }
        assertEquals(3, TimerRepeatPolicy.generationOf(timer))
    }

    @Test
    fun aFreshTimerIsGenerationZero() {
        assertEquals(0, TimerRepeatPolicy.generationOf(finished(id = "cd_1")))
    }

    @Test
    fun theGenerationSurvivesACopyAndTheTimerIdParse() {
        val t = finished(id = "cd_42#7")
        assertEquals(7, TimerRepeatPolicy.generationOf(t))
        assertEquals(7, TimerRepeatPolicy.generationOf(t.copy(label = "Other")))
        assertEquals("a malformed suffix reads as zero", 0,
            TimerRepeatPolicy.generationOf(t.copy(timerId = "cd_42#abc")))
    }

    @Test
    fun theRestartBudgetIsFinite() {
        var timer = finished(id = "cd_1#${TimerRepeatPolicy.MAX_AUTO_RESTARTS}")
        assertTrue(TimerRepeatPolicy.isBudgetSpent(timer))
        assertNull("a spent budget stops the session",
            TimerRepeatPolicy.nextAfter(timer, TimerRepeat.AUTO_RESTART, T0))
    }

    @Test
    fun justBelowTheBudgetStillRestarts() {
        val timer = finished(id = "cd_1#${TimerRepeatPolicy.MAX_AUTO_RESTARTS - 1}")
        assertFalse(TimerRepeatPolicy.isBudgetSpent(timer))
        assertNotNull(TimerRepeatPolicy.nextAfter(timer, TimerRepeat.AUTO_RESTART, T0))
    }

    @Test
    fun aRunningTimerDoesNotRestart() {
        val running = TimerStateMachine.startCountdown(T0, 300_000L, "Tea")
        assertNull("only a finished timer continues", TimerRepeatPolicy.nextAfter(running, TimerRepeat.AUTO_RESTART, T0))
    }

    @Test
    fun aStopwatchNeverRestarts() {
        val sw = TimerStateMachine.complete(TimerStateMachine.startStopwatch(T0, "Run"), T0 + 5_000L)
        assertNull("a stopwatch has no cycle", TimerRepeatPolicy.nextAfter(sw, TimerRepeat.AUTO_RESTART, T0))
    }

    @Test
    fun aZeroLengthTimerDoesNotRestart() {
        val broken = finished().copy(totalDurationMs = 0L)
        assertNull("restarting a zero timer would loop forever",
            TimerRepeatPolicy.nextAfter(broken, TimerRepeat.AUTO_RESTART, T0))
    }

    @Test
    fun theRepeatStateIsExplainable() {
        assertEquals("One time", TimerRepeatPolicy.describe(TimerRepeat.NONE, 0))
        assertEquals("Repeats automatically", TimerRepeatPolicy.describe(TimerRepeat.AUTO_RESTART, 0))
        assertTrue("the user can see which cycle they are on",
            TimerRepeatPolicy.describe(TimerRepeat.AUTO_RESTART, 3).contains("4"))
    }

    @Test
    fun aPomodoroChainRunsThroughTheStateMachine() {
        // 25 minutes of work, four cycles, the way the feature is meant to be used
        var timer = TimerStateMachine.startCountdown(T0, 1_500_000L, "Focus")
        var now = T0
        var cycles = 0
        while (cycles < 4) {
            now += timer.totalDurationMs
            assertTrue(TimerStateMachine.hasElapsed(timer, now))
            timer = TimerStateMachine.complete(timer, now)
            assertEquals("the verdict is on screen before it restarts", 0L,
                TimerStateMachine.displayMillis(timer, now))
            timer = TimerRepeatPolicy.nextAfter(timer, TimerRepeat.AUTO_RESTART, now)!!
            cycles++
            assertEquals("each cycle is 25 minutes", 1_500_000L, timer.totalDurationMs)
            assertTrue(timer.isRunning)
        }
        assertEquals(4, TimerRepeatPolicy.generationOf(timer))
        assertEquals("four 25-minute cycles are 100 minutes", 6_000_000L, now - T0)
    }
}
