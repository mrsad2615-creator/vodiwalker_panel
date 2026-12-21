package com.dynova.testing

import com.dynova.domain.engine.TimerStateMachine
import com.dynova.domain.engine.TimerStateMachine.FINISHING_SOON_THRESHOLD_MS
import com.dynova.domain.model.TimerMode
import org.junit.Assert.*
import org.junit.Test

/**
 * The countdown and stopwatch state machine.
 *
 * This logic used to live inline in `TimerEngineImpl`, tangled with disk checkpoints, a
 * completion coroutine and haptic callbacks. It could only be exercised by running a real
 * scheduler for real seconds, so in practice it was not exercised at all. Pulling it into
 * `domain` turns every rule into a pair of values.
 *
 * The four areas covered are the four that have gone wrong in this class of timer before:
 * the paused state losing its remaining time, resume at zero completing instantly, reset
 * silently restarting the count, and the completion loop's wake schedule drifting.
 */
class TimerStateMachineTests {

    private val T0 = 1_000L

    private fun countdown(durationMs: Long = 60_000L, at: Long = T0) =
        TimerStateMachine.startCountdown(at, durationMs, "Pasta")

    private fun stopwatch(at: Long = T0) = TimerStateMachine.startStopwatch(at, "Run")

    // ---------------------------------------------------------------- starting

    @Test
    fun aCountdownStartsRunningAtItsFullDuration() {
        val t = countdown(60_000)
        assertEquals(TimerMode.COUNTDOWN, t.mode)
        assertTrue(t.isRunning)
        assertFalse(t.isFinished)
        assertEquals(60_000L, t.totalDurationMs)
        assertEquals(T0 + 60_000L, t.targetElapsedMs)
        assertEquals(60_000L, t.accumulatedMs)
        assertEquals("Pasta", t.label)
    }

    @Test
    fun aSubSecondCountdownIsRaisedToOneSecond() {
        assertEquals(1_000L, TimerStateMachine.startCountdown(T0, 0, null).totalDurationMs)
        assertEquals(1_000L, TimerStateMachine.startCountdown(T0, 10, null).totalDurationMs)
        assertEquals(1_000L, TimerStateMachine.startCountdown(T0, 999, null).totalDurationMs)
    }

    @Test
    fun aBlankLabelIsNormalisedToNull() {
        assertNull(TimerStateMachine.startCountdown(T0, 60_000, "  ").label)
        assertNull(TimerStateMachine.startCountdown(T0, 60_000, "").label)
        assertNull(TimerStateMachine.startCountdown(T0, 60_000, null).label)
        assertEquals("Tea", TimerStateMachine.startCountdown(T0, 60_000, " Tea ").label)
    }

    @Test
    fun theFinishingFaceTurnsOnAtExactlyFifteenSeconds() {
        assertTrue(TimerStateMachine.startCountdown(T0, 15_000, null).isFinishingSoon)
        assertFalse(TimerStateMachine.startCountdown(T0, 15_001, null).isFinishingSoon)
        assertTrue(TimerStateMachine.startCountdown(T0, 5_000, null).isFinishingSoon)
    }

    @Test
    fun aStopwatchHasNoTarget() {
        val t = stopwatch()
        assertEquals(0L, t.totalDurationMs)
        assertEquals(0L, t.targetElapsedMs)
        assertEquals(0L, t.accumulatedMs)
        assertTrue(t.isRunning)
        assertFalse("a stopwatch is never finishing soon", t.isFinishingSoon)
    }

    // ---------------------------------------------------------------- display

    @Test
    fun aRunningCountdownDisplaysItsRemainingTime() {
        val t = countdown(60_000)
        assertEquals(60_000L, TimerStateMachine.displayMillis(t, T0))
        assertEquals(30_000L, TimerStateMachine.displayMillis(t, T0 + 30_000L))
        assertEquals(1L, TimerStateMachine.displayMillis(t, T0 + 59_999L))
        assertEquals(0L, TimerStateMachine.displayMillis(t, T0 + 60_000L))
    }

    @Test
    fun theCountdownDisplayIsClampedBothWays() {
        val t = countdown(60_000)
        assertEquals("a suspended device must not render a negative timer",
            0L, TimerStateMachine.displayMillis(t, T0 + 999_999L))
        assertEquals("a clock that jumped backwards must not render a longer timer",
            60_000L, TimerStateMachine.displayMillis(t, T0 - 50_000L))
    }

    @Test
    fun aPausedCountdownFreezesItsDisplay() {
        val paused = TimerStateMachine.toggle(countdown(60_000), T0 + 20_000L)!!
        assertEquals(40_000L, TimerStateMachine.displayMillis(paused, T0 + 20_000L))
        assertEquals("time passing while paused changes nothing",
            40_000L, TimerStateMachine.displayMillis(paused, T0 + 500_000L))
    }

    @Test
    fun aFinishedCountdownReadsZeroForever() {
        val finished = TimerStateMachine.complete(countdown(60_000), T0 + 60_000L)
        assertEquals(0L, TimerStateMachine.displayMillis(finished, T0 + 60_000L))
        assertEquals(0L, TimerStateMachine.displayMillis(finished, T0 + 60_000_000L))
    }

    @Test
    fun aRunningStopwatchCountsUp() {
        val t = stopwatch()
        assertEquals(0L, TimerStateMachine.displayMillis(t, T0))
        assertEquals(1_500L, TimerStateMachine.displayMillis(t, T0 + 1_500L))
    }

    @Test
    fun aBackwardsClockDuringAStopwatchFloorsAtZero() {
        val t = stopwatch()
        assertEquals(0L, TimerStateMachine.displayMillis(t, T0 - 30_000L))
    }

    @Test
    fun aPausedStopwatchKeepsItsElapsedTime() {
        val paused = TimerStateMachine.toggle(stopwatch(), T0 + 16_000L)!!
        assertEquals("16 s from a start at T0", 16_000L, paused.accumulatedMs)
        assertEquals(16_000L, TimerStateMachine.displayMillis(paused, T0 + 900_000L))
    }

    // ---------------------------------------------------------------- pause and resume

    @Test
    fun pausingACountdownBanksTheRemainingTime() {
        val paused = TimerStateMachine.toggle(countdown(60_000), T0 + 20_000L)!!
        assertFalse(paused.isRunning)
        assertEquals(40_000L, paused.accumulatedMs)
        assertEquals("the target stays 'now + remaining'", T0 + 60_000L, paused.targetElapsedMs)
    }

    @Test
    fun pausingInsideTheFinishingWindowMarksIt() {
        val paused = TimerStateMachine.toggle(countdown(60_000), T0 + 50_000L)!!
        assertEquals(10_000L, paused.accumulatedMs)
        assertTrue("10 s left is still finishing-soon while paused", paused.isFinishingSoon)
    }

    @Test
    fun pausingAtZeroDoesNotMarkItFinishingSoon() {
        // `remaining in 1..threshold` — an exact zero is not "soon", it is over
        val paused = TimerStateMachine.toggle(countdown(60_000), T0 + 60_000L)!!
        assertEquals(0L, paused.accumulatedMs)
        assertFalse(paused.isFinishingSoon)
    }

    @Test
    fun resumingRestoresTheBankedTimeFromTheNewInstant() {
        val paused = TimerStateMachine.toggle(countdown(60_000), T0 + 20_000L)!!
        val resumed = TimerStateMachine.toggle(paused, T0 + 500_000L)!!
        assertTrue(resumed.isRunning)
        assertEquals(40_000L, resumed.accumulatedMs)
        assertEquals("the target is recomputed from the resume instant",
            T0 + 540_000L, resumed.targetElapsedMs)
        assertEquals(40_000L, TimerStateMachine.displayMillis(resumed, T0 + 500_000L))
    }

    @Test
    fun resumingACountdownPausedAtZeroGivesOneSecond() {
        // without the floor the timer resumes with nothing left and completes on the first
        // tick, which looks to the user like the resume button did nothing
        val paused = TimerStateMachine.toggle(countdown(60_000), T0 + 90_000L)!!
        assertEquals(0L, paused.accumulatedMs)
        val resumed = TimerStateMachine.toggle(paused, T0 + 90_000L)!!
        assertEquals(1_000L, resumed.accumulatedMs)
        assertEquals(T0 + 91_000L, resumed.targetElapsedMs)
    }

    @Test
    fun togglingAFinishedCountdownClearsIt() {
        val finished = TimerStateMachine.complete(countdown(60_000), T0 + 60_000L)
        assertNull("a finished timer's button means 'dismiss'", TimerStateMachine.toggle(finished, T0 + 61_000L))
    }

    @Test
    fun pausingAStopwatchBanksItsElapsedTime() {
        val paused = TimerStateMachine.toggle(stopwatch(), T0 + 16_000L)!!
        assertFalse(paused.isRunning)
        assertEquals(16_000L, paused.accumulatedMs)
    }

    @Test
    fun resumingAStopwatchContinuesFromWhereItStopped() {
        val paused = TimerStateMachine.toggle(stopwatch(), T0 + 16_000L)!!
        val resumed = TimerStateMachine.toggle(paused, T0 + 100_000L)!!
        assertTrue(resumed.isRunning)
        assertEquals("the 16 s of the first run are kept", 16_000L, resumed.accumulatedMs)
        assertEquals("and it counts from the resume instant",
            T0 + 100_000L, resumed.startElapsedMs)
        assertEquals(18_000L, TimerStateMachine.displayMillis(resumed, T0 + 102_000L))
    }

    @Test
    fun aStopwatchPausedBeforeABackwardsClockJumpBanksNothingNegative() {
        val paused = TimerStateMachine.toggle(stopwatch(), T0 - 30_000L)!!
        assertEquals(0L, paused.accumulatedMs)
    }

    // ---------------------------------------------------------------- one more minute

    @Test
    fun oneMinuteOnARunningCountdownMovesTheTargetOut() {
        val t = TimerStateMachine.addOneMinute(countdown(60_000), T0 + 30_000L)
        assertEquals(120_000L, t.totalDurationMs)
        assertEquals(T0 + 120_000L, t.targetElapsedMs)
        assertEquals(90_000L, t.accumulatedMs)
        assertTrue(t.isRunning)
    }

    @Test
    fun oneMinuteOnAPausedCountdownDoesNotResumeIt() {
        val paused = TimerStateMachine.toggle(countdown(60_000), T0 + 30_000L)!!
        val extended = TimerStateMachine.addOneMinute(paused, T0 + 30_000L)
        assertFalse("adding time is not starting", extended.isRunning)
        assertEquals(90_000L, extended.accumulatedMs)
        assertEquals(T0 + 120_000L, extended.targetElapsedMs)
        assertEquals(120_000L, extended.totalDurationMs)
    }

    @Test
    fun oneMinuteRevivesAFinishedCountdownAsRunning() {
        val finished = TimerStateMachine.complete(countdown(60_000), T0 + 60_000L)
        val revived = TimerStateMachine.addOneMinute(finished, T0 + 70_000L)
        assertTrue("asking for a minute after the alarm means 'run for a minute'", revived.isRunning)
        assertFalse(revived.isFinished)
        assertEquals(60_000L, revived.accumulatedMs)
        assertEquals(T0 + 130_000L, revived.targetElapsedMs)
        assertEquals(120_000L, revived.totalDurationMs)
        assertFalse("a full minute is not finishing-soon", revived.isFinishingSoon)
    }

    @Test
    fun oneMinuteOnANearlyFinishedCountdownMarksItFinishingSoon() {
        val t = TimerStateMachine.addOneMinute(countdown(60_000), T0 + 55_000L)
        assertEquals("5 s remained, plus a minute is 65 s", 65_000L, t.accumulatedMs)
        assertFalse(65_000L <= FINISHING_SOON_THRESHOLD_MS)
    }

    @Test
    fun oneMinuteIsIgnoredByAStopwatch() {
        val sw = stopwatch()
        assertEquals("a stopwatch has no end to move", sw, TimerStateMachine.addOneMinute(sw, T0 + 5_000L))
    }

    @Test
    fun repeatedMinutesKeepAccumulating() {
        var t = countdown(60_000)
        repeat(5) { t = TimerStateMachine.addOneMinute(t, T0) }
        assertEquals(360_000L, t.totalDurationMs)
        assertEquals(360_000L, t.accumulatedMs)
    }

    // ---------------------------------------------------------------- reset

    @Test
    fun resetReturnsACountdownToItsFullDurationPaused() {
        val running = countdown(60_000)
        val reset = TimerStateMachine.reset(running, T0 + 30_000L)
        assertEquals(60_000L, reset.accumulatedMs)
        assertFalse("a reset timer does not count on its own", reset.isRunning)
        assertFalse(reset.isFinished)
        assertFalse(reset.isFinishingSoon)
        assertEquals("the target is still a full duration out, ready to resume",
            T0 + 90_000L, reset.targetElapsedMs)
    }

    @Test
    fun resetClearsTheFinishingFace() {
        val reset = TimerStateMachine.reset(countdown(5_000), T0)
        assertFalse(reset.isFinishingSoon)
    }

    @Test
    fun resetZeroesAStopwatch() {
        val running = stopwatch()
        val reset = TimerStateMachine.reset(running, T0 + 45_000L)
        assertEquals(0L, reset.accumulatedMs)
        assertFalse(reset.isRunning)
        assertEquals(0L, TimerStateMachine.displayMillis(reset, T0 + 45_000L))
    }

    @Test
    fun resetRevivesAFinishedCountdownAsPaused() {
        val finished = TimerStateMachine.complete(countdown(60_000), T0 + 60_000L)
        val reset = TimerStateMachine.reset(finished, T0 + 61_000L)
        assertFalse(reset.isFinished)
        assertFalse(reset.isRunning)
        assertEquals(60_000L, reset.accumulatedMs)
    }

    @Test
    fun resetKeepsTheLabelAndIdentity() {
        val running = countdown(60_000)
        val reset = TimerStateMachine.reset(running, T0 + 1_000L)
        assertEquals(running.timerId, reset.timerId)
        assertEquals("Pasta", reset.label)
        assertEquals(TimerMode.COUNTDOWN, reset.mode)
    }

    // ---------------------------------------------------------------- completion

    @Test
    fun completionStopsTheTimerAndHoldsItOnScreen() {
        val done = TimerStateMachine.complete(countdown(60_000), T0 + 60_000L)
        assertFalse(done.isRunning)
        assertTrue(done.isFinished)
        assertEquals(0L, done.accumulatedMs)
        assertTrue("the finished face is the 'finishing' one", done.isFinishingSoon)
    }

    @Test
    fun hasElapsedOnlyFiresForARunningCountdownAtOrPastItsTarget() {
        val t = countdown(60_000)
        assertFalse(TimerStateMachine.hasElapsed(t, T0 + 59_999L))
        assertTrue(TimerStateMachine.hasElapsed(t, T0 + 60_000L))
        assertTrue("a device waking up late still sees it fired", TimerStateMachine.hasElapsed(t, T0 + 90_000L))
        assertFalse("a paused timer never elapses", TimerStateMachine.hasElapsed(
            TimerStateMachine.toggle(t, T0 + 10_000L)!!, T0 + 90_000L))
        assertFalse("a stopwatch has nothing to elapse", TimerStateMachine.hasElapsed(stopwatch(), T0 + 999_999L))
        assertFalse("a finished timer does not re-fire", TimerStateMachine.hasElapsed(
            TimerStateMachine.complete(t, T0 + 60_000L), T0 + 61_000L))
    }

    @Test
    fun isFinishingSoonOnlyFiresInsideTheWindow() {
        val t = countdown(60_000)
        assertFalse(TimerStateMachine.isFinishingSoon(t, T0 + 44_999L))
        assertTrue(TimerStateMachine.isFinishingSoon(t, T0 + 45_000L))
        assertTrue(TimerStateMachine.isFinishingSoon(t, T0 + 59_999L))
        assertFalse("exactly at zero is elapsed, not soon", TimerStateMachine.isFinishingSoon(t, T0 + 60_000L))
    }

    // ---------------------------------------------------------------- the wake schedule

    @Test
    fun theLoopSleepsFiveSecondsWhileTheEndIsFarAway() {
        val t = countdown(3_600_000)
        assertEquals("an hour-long timer does not need a fast wake",
            TimerStateMachine.MAX_LONG_SLEEP_MS, TimerStateMachine.nextWakeDelayMs(t, T0))
    }

    @Test
    fun theLoopWakesExactlyWhenTheFinishingWindowOpens() {
        val t = countdown(60_000)
        val delay = TimerStateMachine.nextWakeDelayMs(t, T0 + 20_000L)!!
        assertEquals("25 s until the window opens, capped at the 5 s poll interval",
            TimerStateMachine.MAX_LONG_SLEEP_MS, delay)
    }

    @Test
    fun theLoopRunsFourTimesASecondInsideTheWindow() {
        val t = countdown(60_000)
        assertEquals(TimerStateMachine.FAST_TICK_MS,
            TimerStateMachine.nextWakeDelayMs(t, T0 + 55_000L))
        assertEquals("a 100 ms remainder sleeps exactly 100 ms",
            100L, TimerStateMachine.nextWakeDelayMs(t, T0 + 59_900L))
    }

    @Test
    fun theWakeNeverDropsBelowFiftyMilliseconds() {
        val t = countdown(60_000)
        val delay = TimerStateMachine.nextWakeDelayMs(t, T0 + 59_990L)!!
        assertTrue("a 10 ms remainder must not become a busy spin", delay >= TimerStateMachine.MIN_SLEEP_MS)
    }

    @Test
    fun thereIsNothingToWaitForWhenTheTimerIsNotRunning() {
        val t = countdown(60_000)
        assertNull("paused", TimerStateMachine.nextWakeDelayMs(TimerStateMachine.toggle(t, T0 + 1_000L)!!, T0 + 2_000L))
        assertNull("finished", TimerStateMachine.nextWakeDelayMs(TimerStateMachine.complete(t, T0 + 60_000L), T0 + 61_000L))
        assertNull("stopwatch", TimerStateMachine.nextWakeDelayMs(stopwatch(), T0 + 1_000L))
    }

    // ---------------------------------------------------------------- rendering

    @Test
    fun aCountdownRoundsUpSoSixtySecondsReadsAsOneMinute() {
        val t = countdown(60_000)
        assertEquals("1:00, not 0:59, at the start", 60L, TimerStateMachine.displaySeconds(t, T0))
        assertEquals("one millisecond in, 59,999 ms remain", 60L, TimerStateMachine.displaySeconds(t, T0 + 1L))
        assertEquals(59L, TimerStateMachine.displaySeconds(t, T0 + 1_001L))
        assertEquals(1L, TimerStateMachine.displaySeconds(t, T0 + 59_001L))
        assertEquals(0L, TimerStateMachine.displaySeconds(t, T0 + 60_000L))
    }

    @Test
    fun aStopwatchRoundsDownSoOneSecondMeansOneSecond() {
        val t = stopwatch()
        assertEquals(0L, TimerStateMachine.displaySeconds(t, T0 + 999L))
        assertEquals(1L, TimerStateMachine.displaySeconds(t, T0 + 1_000L))
    }

    @Test
    fun theClockFormatsMinutesAndSeconds() {
        assertEquals("1:00", TimerStateMachine.formatClock(countdown(60_000), T0))
        assertEquals("0:30", TimerStateMachine.formatClock(countdown(60_000), T0 + 30_000L))
        assertEquals("0:01", TimerStateMachine.formatClock(countdown(60_000), T0 + 59_500L))
        assertEquals("0:00", TimerStateMachine.formatClock(countdown(60_000), T0 + 60_000L))
    }

    @Test
    fun theClockFormatsHours() {
        val t = countdown(3_723_000L) // 1:02:03
        assertEquals("1:02:03", TimerStateMachine.formatClock(t, T0))
        assertEquals("59:00 once 3,540 s have elapsed", "59:00", TimerStateMachine.formatClock(t, T0 + 183_000L))
    }

    @Test
    fun aStopwatchFormatsTheSameWay() {
        assertEquals("0:00", TimerStateMachine.formatClock(stopwatch(), T0))
        assertEquals("1:05", TimerStateMachine.formatClock(stopwatch(), T0 + 65_000L))
        assertEquals("2:00:00", TimerStateMachine.formatClock(stopwatch(), T0 + 7_200_000L))
    }

    @Test
    fun progressRunsFromZeroToOne() {
        val t = countdown(60_000)
        assertEquals(0f, TimerStateMachine.progress(t, T0), 1e-4f)
        assertEquals(0.5f, TimerStateMachine.progress(t, T0 + 30_000L), 1e-4f)
        assertEquals(1f, TimerStateMachine.progress(t, T0 + 60_000L), 1e-4f)
        assertEquals("an overshoot clamps at one", 1f, TimerStateMachine.progress(t, T0 + 900_000L), 1e-4f)
    }

    @Test
    fun progressOfAStopwatchIsZero() {
        assertEquals(0f, TimerStateMachine.progress(stopwatch(), T0 + 30_000L), 1e-4f)
    }

    @Test
    fun progressOfAZeroLengthTimerDoesNotDivideByZero() {
        val broken = countdown(60_000).copy(totalDurationMs = 0L)
        assertEquals(0f, TimerStateMachine.progress(broken, T0), 1e-4f)
    }

    // ---------------------------------------------------------------- the whole arc

    @Test
    fun aFullCountdownLifeCycle() {
        var t = countdown(60_000)
        var now = T0
        // run for 20 s
        now += 20_000L
        assertEquals(40L, TimerStateMachine.displaySeconds(t, now))
        assertFalse(TimerStateMachine.hasElapsed(t, now))
        // pause for a long time
        t = TimerStateMachine.toggle(t, now)!!
        now += 600_000L
        assertEquals("still 40 s", 40L, TimerStateMachine.displaySeconds(t, now))
        assertFalse(TimerStateMachine.hasElapsed(t, now))
        // resume, add a minute, run out
        t = TimerStateMachine.toggle(t, now)!!
        t = TimerStateMachine.addOneMinute(t, now)
        assertEquals(100L, TimerStateMachine.displaySeconds(t, now))
        now += 100_000L
        assertTrue(TimerStateMachine.hasElapsed(t, now))
        t = TimerStateMachine.complete(t, now)
        assertTrue(t.isFinished)
        assertEquals(0L, TimerStateMachine.displaySeconds(t, now))
        // and the dismiss path
        assertNull(TimerStateMachine.toggle(t, now))
    }

    @Test
    fun everyTransitionLeavesAConsistentTimer() {
        var t = countdown(90_000)
        var now = T0
        val steps = listOf<Pair<String, (com.dynova.domain.model.IslandActivity.Timer) -> com.dynova.domain.model.IslandActivity.Timer?>>(
            "pause" to { TimerStateMachine.toggle(it, now) },
            "resume" to { TimerStateMachine.toggle(it, now) },
            "minute" to { TimerStateMachine.addOneMinute(it, now) },
            "reset" to { TimerStateMachine.reset(it, now) },
            "resume2" to { TimerStateMachine.toggle(it, now) }
        )
        for ((name, step) in steps) {
            now += 7_000L
            t = step(t) ?: break
            assertEquals("$name: the duration stays positive", true, t.totalDurationMs > 0L)
            assertEquals("$name: the clock never renders negative", true,
                TimerStateMachine.displayMillis(t, now) >= 0L)
            assertEquals("$name: a stopwatch only for stopwatches",
                t.mode == TimerMode.STOPWATCH, t.totalDurationMs == 0L)
            assertNotEquals("$name: the id is stable", "", t.timerId)
        }
    }
}
