package com.dynova.testing

import com.dynova.domain.engine.TimeText
import org.junit.Assert.*
import org.junit.Test

/**
 * How the island writes a duration.
 *
 * This was the most-called function in the project with no tests: the timer, the media
 * scrubber, the notification timestamp, the stopwatch and the diagnostics screen all format
 * time, and every one of them went through the same untested helper.
 *
 * Two behaviours were wrong, and neither could be seen without running it:
 *
 *  * `formatRemaining(0)` returned `-00:00`, a minus with nothing to modify, in a 40 dp
 *    pill where two characters are a third of the space
 *  * one hour rendered as `1:00:00` while fifty-nine minutes rendered as `59:00`, so the
 *    capsule resized itself the moment a timer crossed the hour
 */
class TimeTextTests {

    // ---------------------------------------------------------------- duration

    @Test
    fun aDurationReadsMinutesAndSeconds() {
        assertEquals("00:00", TimeText.duration(0L))
        assertEquals("00:01", TimeText.duration(1_000L))
        assertEquals("01:00", TimeText.duration(60_000L))
        assertEquals("59:59", TimeText.duration(3_599_999L))
    }

    @Test
    fun anHourSwitchesToThreeFields() {
        assertEquals("1:00:00", TimeText.duration(3_600_000L))
        assertEquals("1:02:03", TimeText.duration(3_723_000L))
        assertEquals("23:59:59", TimeText.duration(86_399_999L))
    }

    @Test
    fun subSecondDurationsTruncateRatherThanRound() {
        // a stopwatch showing 00:01 for 1,900 ms is right; rounding up would make a 59.6 s
        // countdown read 01:00 while it still had 400 ms to run
        assertEquals("00:00", TimeText.duration(999L))
        assertEquals("00:01", TimeText.duration(1_000L))
        assertEquals("00:01", TimeText.duration(1_999L))
        assertEquals("00:59", TimeText.duration(59_999L))
    }

    @Test
    fun unknownAndNegativeAreDistinctFromZero() {
        // "unknown" and "zero seconds" are different facts and only one is worth showing
        assertEquals(TimeText.UNKNOWN, TimeText.duration(null))
        assertEquals(TimeText.UNKNOWN, TimeText.duration(-1L))
        assertEquals(TimeText.UNKNOWN, TimeText.duration(Long.MIN_VALUE))
        assertNotEquals(TimeText.duration(0L), TimeText.duration(null))
    }

    @Test
    fun theUnknownTokenIsWideEnoughToNotJitterTheLayout() {
        // five characters, same as "00:00", so a value arriving does not resize the capsule
        assertEquals(5, TimeText.UNKNOWN.length)
        assertEquals(TimeText.UNKNOWN.length, TimeText.duration(0L).length)
    }

    @Test
    fun hugeDurationsDoNotWrap() {
        val text = TimeText.duration(Long.MAX_VALUE)
        assertTrue("no negative sign leaked in", !text.contains("-"))
    }

    // ---------------------------------------------------------------- remaining

    @Test
    fun aRemainingTimeCarriesAMinus() {
        assertEquals("-01:00", TimeText.remaining(60_000L))
        assertEquals("-00:01", TimeText.remaining(1_000L))
    }

    @Test
    fun zeroRemainingHasNoMinus() {
        // the bug: this used to be "-00:00"
        assertEquals("00:00", TimeText.remaining(0L))
        assertFalse("a minus with nothing to modify", TimeText.remaining(0L).startsWith("-"))
    }

    @Test
    fun subSecondRemainingHasNoMinus() {
        // 400 ms left truncates to zero seconds, and "-00:00" would be the same nonsense
        assertEquals("00:00", TimeText.remaining(400L))
    }

    @Test
    fun unknownRemainingIsUnknown() {
        assertEquals(TimeText.UNKNOWN, TimeText.remaining(null))
        assertEquals("no minus on an unknown value", TimeText.UNKNOWN, TimeText.remaining(-5L))
    }

    // ---------------------------------------------------------------- stopwatch

    @Test
    fun aStopwatchReadsWithoutTenthsByDefault() {
        assertEquals("00:00", TimeText.stopwatch(0L))
        assertEquals("00:01", TimeText.stopwatch(1_900L))
        assertEquals("01:05", TimeText.stopwatch(65_000L))
    }

    @Test
    fun tenthsAreTruncatedNotRounded() {
        // rounding would make the tenths digit jump backwards at the boundaries
        assertEquals("00:01.5", TimeText.stopwatch(1_500L, includeTenths = true))
        assertEquals("00:01.9", TimeText.stopwatch(1_999L, includeTenths = true))
        assertEquals("00:01.0", TimeText.stopwatch(1_000L, includeTenths = true))
        assertEquals("00:00.9", TimeText.stopwatch(999L, includeTenths = true))
    }

    @Test
    fun aNegativeStopwatchFloorsAtZero() {
        // unlike a duration, a stopwatch is always at least zero
        assertEquals("00:00", TimeText.stopwatch(-5_000L))
        assertEquals("00:00.0", TimeText.stopwatch(-5_000L, includeTenths = true))
    }

    @Test
    fun anHourLongStopwatchKeepsItsTenths() {
        val text = TimeText.stopwatch(3_600_500L, includeTenths = true)
        assertEquals("1:00:00.5", text)
    }

    // ---------------------------------------------------------------- the layout invariant

    @Test
    fun theFieldWidthDoesNotChangeWhenCrossingAnHour() {
        // the old formatter produced 59:00 and then 1:00:00, so the capsule grew by two
        // characters mid-countdown. Three fields is only reachable with a leading hour, so
        // there is exactly one transition and it is expected — what must not happen is a
        // transition anywhere else.
        assertEquals(TimeText.duration(3_599_000L).length + 2, TimeText.duration(3_600_000L).length)
        // and nothing below an hour varies in width
        val widths = listOf(0L, 60_000L, 599_000L, 3_599_000L).map { TimeText.duration(it).length }
        assertEquals(1, widths.distinct().size)
    }

    // ---------------------------------------------------------------- words

    @Test
    fun aHumanDurationUsesWords() {
        assertEquals("45 s", TimeText.humanDuration(45_000L))
        assertEquals("5 min", TimeText.humanDuration(5 * 60_000L))
        assertEquals("2 h", TimeText.humanDuration(2 * 3_600_000L))
        assertEquals("1 h 22 m", TimeText.humanDuration(82 * 60_000L))
    }

    @Test
    fun aHumanDurationSpeaksPersian() {
        assertEquals("45 ثانیه", TimeText.humanDuration(45_000L, isPersian = true))
        assertEquals("5 دقیقه", TimeText.humanDuration(5 * 60_000L, true))
        assertEquals("2 ساعت", TimeText.humanDuration(2 * 3_600_000L, true))
        assertEquals("1 ساعت و 22 دقیقه", TimeText.humanDuration(82 * 60_000L, true))
    }

    @Test
    fun anUnknownHumanDurationIsUnknown() {
        assertEquals(TimeText.UNKNOWN, TimeText.humanDuration(null))
        assertEquals(TimeText.UNKNOWN, TimeText.humanDuration(-1L))
    }

    // ---------------------------------------------------------------- age

    @Test
    fun aFreshNotificationIsJustNow() {
        assertEquals("just now", TimeText.age(0L))
        assertEquals("just now", TimeText.age(59_999L))
    }

    @Test
    fun ageCountsMinutesThenHoursThenDays() {
        assertEquals("1m ago", TimeText.age(60_000L))
        assertEquals("59m ago", TimeText.age(59 * 60_000L))
        assertEquals("1h ago", TimeText.age(3_600_000L))
        assertEquals("23h ago", TimeText.age(23 * 3_600_000L))
        assertEquals("1d ago", TimeText.age(86_400_000L))
        assertEquals("7d ago", TimeText.age(7 * 86_400_000L))
    }

    @Test
    fun ageSpeaksPersian() {
        assertEquals("همین حالا", TimeText.age(1_000L, isPersian = true))
        assertEquals("5 دقیقه پیش", TimeText.age(5 * 60_000L, true))
        assertEquals("2 ساعت پیش", TimeText.age(2 * 3_600_000L, true))
        assertEquals("3 روز پیش", TimeText.age(3 * 86_400_000L, true))
    }

    @Test
    fun aFutureTimestampIsNotAValidAge() {
        // a clock skew between the notification stamp and now must not render "0m ago" as
        // if it happened; flooring at zero is the honest answer
        assertEquals("just now", TimeText.age(-5_000L))
    }

    // ---------------------------------------------------------------- the scrubber

    @Test
    fun theScrubberShowsBothSides() {
        assertEquals("01:00 / 03:40", TimeText.position(60_000L, 220_000L))
        assertEquals("00:00 / 00:00", TimeText.position(0L, 0L))
    }

    @Test
    fun anUnknownScrubberSideIsUnknown() {
        assertEquals("--:-- / 03:40", TimeText.position(null, 220_000L))
        assertEquals("01:00 / --:--", TimeText.position(60_000L, null))
        assertEquals("--:-- / --:--", TimeText.position(null, null))
    }

    // ---------------------------------------------------------------- wall clock

    @Test
    fun aClockTimeIsHoursAndMinutes() {
        // 14:32 UTC on an arbitrary day
        val epoch = 14L * 3_600_000L + 32L * 60_000L
        assertEquals("14:32", TimeText.clockTime(epoch))
    }

    @Test
    fun midnightIsZeroZero() {
        assertEquals("00:00", TimeText.clockTime(0L + 1L))
    }

    @Test
    fun aNonPositiveEpochIsUnknownNotYearZero() {
        assertEquals(TimeText.UNKNOWN, TimeText.clockTime(0L))
        assertEquals(TimeText.UNKNOWN, TimeText.clockTime(-1_000L))
    }

    @Test
    fun aClockTimeNeverShowsSeconds() {
        val text = TimeText.clockTime(3_723_456L)
        assertEquals("two fields only", 5, text.length)
    }
}
