package com.dynova.testing

import com.dynova.domain.engine.PlaybackPositionCalculator
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.MediaCapabilities
import com.dynova.domain.model.PlaybackStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The seven guarantees `PlaybackPositionCalculator` documents, tested.
 *
 * This runs on the requestAnimationFrame loop of a playing track — it is the number behind
 * the playhead, the remaining time and the progress fraction. It had no tests at all, and
 * the doc block makes seven specific promises that nothing verified.
 */
class PlaybackPositionCalculatorTests {

    private fun music(
        status: PlaybackStatus = PlaybackStatus.PLAYING,
        basePositionMs: Long = 0L,
        positionUpdateElapsedMs: Long = 1_000L,
        durationMs: Long? = 180_000L,
        speed: Float = 1f
    ) = IslandActivity.Music(
        sessionKey = "s", trackSignature = "t", packageName = "p", appName = "P",
        title = "T", artist = null, album = null, artworkCacheKey = null,
        durationMs = durationMs, basePositionMs = basePositionMs,
        positionUpdateElapsedMs = positionUpdateElapsedMs, playbackSpeed = speed,
        status = status, capabilities = MediaCapabilities(),
        availableSessions = emptyList(), pausedSinceElapsedMs = null
    )

    // ---------------------------------------------------------------- promise 1: never negative

    @Test
    fun aClockThatRunsBackwardsDoesNotProduceNegativeTime() {
        // the anchor is in the future — a player reported a bad timestamp
        val snap = PlaybackPositionCalculator.compute(music(), nowElapsedMs = 500L)
        assertEquals("position must not go negative", 0L, snap.currentPositionMs)
        assertEquals("remaining must not go negative", 180_000L, snap.remainingMs)
    }

    @Test
    fun aNegativeBasePositionIsClamped() {
        val snap = PlaybackPositionCalculator.compute(
            music(basePositionMs = -5_000L), nowElapsedMs = 1_000L
        )
        assertEquals(0L, snap.currentPositionMs)
    }

    // ---------------------------------------------------------------- promise 2: never past the end

    @Test
    fun thePositionNeverPassesTheEndOfTheTrack() {
        val snap = PlaybackPositionCalculator.compute(
            music(durationMs = 10_000L), nowElapsedMs = 60_000L // a minute into a 10s track
        )
        assertEquals("clamped at the end", 10_000L, snap.currentPositionMs)
        assertEquals("nothing remaining", 0L, snap.remainingMs)
        assertEquals("fraction saturates at 1", 1f, snap.fraction, 0.0001f)
    }

    // ---------------------------------------------------------------- promise 3: freezes

    @Test
    fun aPausedTrackDoesNotAdvance() {
        val snap = PlaybackPositionCalculator.compute(
            music(status = PlaybackStatus.PAUSED, basePositionMs = 42_000L),
            nowElapsedMs = 99_999L
        )
        assertEquals("a paused track holds its position", 42_000L, snap.currentPositionMs)
        assertFalse(snap.isPlaying)
    }

    @Test
    fun bufferingAndErrorsAndStopsAllFreeze() {
        for (status in listOf(PlaybackStatus.BUFFERING, PlaybackStatus.STOPPED, PlaybackStatus.ERROR)) {
            val snap = PlaybackPositionCalculator.compute(
                music(status = status, basePositionMs = 7_000L), nowElapsedMs = 50_000L
            )
            assertEquals("$status must not advance the playhead", 7_000L, snap.currentPositionMs)
        }
    }

    // ---------------------------------------------------------------- promise 4: speed

    @Test
    fun playbackSpeedScalesTheDelta() {
        val normal = PlaybackPositionCalculator.compute(music(speed = 1f), nowElapsedMs = 3_000L)
        val double = PlaybackPositionCalculator.compute(music(speed = 2f), nowElapsedMs = 3_000L)
        val half = PlaybackPositionCalculator.compute(music(speed = 0.5f), nowElapsedMs = 3_000L)
        assertEquals("1s of 1x is 1s", 2_000L, normal.currentPositionMs)
        assertEquals("1s of 2x is 2s", 4_000L, double.currentPositionMs)
        assertEquals("1s of 0.5x is 0.5s", 1_000L, half.currentPositionMs)
    }

    @Test
    fun nonsenseSpeedsFallBackToOne() {
        for (speed in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val snap = PlaybackPositionCalculator.compute(music(speed = speed), nowElapsedMs = 3_000L)
            assertEquals(
                "speed $speed must be treated as 1x",
                2_000L, snap.currentPositionMs
            )
        }
    }

    @Test
    fun anAbsurdSpeedIsCapped() {
        val snap = PlaybackPositionCalculator.compute(music(speed = 900f), nowElapsedMs = 3_000L)
        // capped at 8x: 2000ms of wall clock advances at most 16000ms
        assertEquals("speed is capped at 8x", 16_000L, snap.currentPositionMs)
    }

    // ---------------------------------------------------------------- promise 5: unknown duration

    @Test
    fun aLiveStreamReportsNoInventedNumbers() {
        val snap = PlaybackPositionCalculator.compute(
            music(durationMs = null), nowElapsedMs = 5_000L
        )
        assertNull("a stream has no duration", snap.durationMs)
        assertNull("and therefore no remaining time", snap.remainingMs)
        assertEquals("nor a fraction", 0f, snap.fraction, 0.0001f)
        assertFalse("and says so", snap.isDurationKnown)
        assertEquals("but it still advances", 4_000L, snap.currentPositionMs)
    }

    @Test
    fun aZeroOrNegativeDurationIsTreatedAsUnknown() {
        for (d in listOf(0L, -1_000L)) {
            val snap = PlaybackPositionCalculator.compute(music(durationMs = d), nowElapsedMs = 5_000L)
            assertFalse("duration $d is not a real duration", snap.isDurationKnown)
            assertNull(snap.remainingMs)
        }
    }

    // ---------------------------------------------------------------- promise 6: seek reconcile

    @Test
    fun anOptimisticSeekIsHonouredBeforeTheCallbackArrives() {
        // user dragged to 90s at t=2000; the player has not reported the new position yet
        val snap = PlaybackPositionCalculator.compute(
            music(basePositionMs = 10_000L, positionUpdateElapsedMs = 1_000L),
            nowElapsedMs = 2_000L,
            pendingSeekTargetMs = 90_000L,
            pendingSeekIssuedElapsedMs = 2_000L
        )
        assertEquals("the playhead jumps to the requested spot immediately", 90_000L, snap.currentPositionMs)
    }

    @Test
    fun aStaleSeekIsIgnoredOnceTheWindowPasses() {
        // same seek, but two seconds later: the player's own reading must win again
        val snap = PlaybackPositionCalculator.compute(
            music(basePositionMs = 10_000L, positionUpdateElapsedMs = 1_000L),
            nowElapsedMs = 4_000L,
            pendingSeekTargetMs = 90_000L,
            pendingSeekIssuedElapsedMs = 2_000L
        )
        assertEquals(
            "after the 1.5s reconcile window the player is authoritative",
            13_000L, snap.currentPositionMs
        )
    }

    @Test
    fun aSeekIsDroppedOnceThePlayerHasReportedPastIt() {
        val snap = PlaybackPositionCalculator.compute(
            music(basePositionMs = 90_000L, positionUpdateElapsedMs = 2_500L),
            nowElapsedMs = 3_000L,
            pendingSeekTargetMs = 90_000L,
            pendingSeekIssuedElapsedMs = 2_000L
        )
        assertEquals(
            "a newer player update at/after the seek issue time ends the optimistic hold",
            90_500L, snap.currentPositionMs
        )
    }

    // ---------------------------------------------------------------- promise 7: sanitising

    @Test
    fun aZeroTimestampIsReplacedByNow() {
        assertEquals(
            "players that report 0 get anchored to now",
            5_000L,
            PlaybackPositionCalculator.sanitizeUpdateElapsedTime(0L, 5_000L)
        )
        assertEquals(5_000L, PlaybackPositionCalculator.sanitizeUpdateElapsedTime(-1L, 5_000L))
    }

    @Test
    fun aFutureTimestampIsRejected() {
        assertEquals(
            "a timestamp more than 500ms in the future is a wall-clock misreport",
            5_000L,
            PlaybackPositionCalculator.sanitizeUpdateElapsedTime(60_000L, 5_000L)
        )
        assertEquals(
            "exactly 500ms of skew is tolerated",
            5_500L,
            PlaybackPositionCalculator.sanitizeUpdateElapsedTime(5_500L, 5_000L)
        )
    }

    @Test
    fun aSaneTimestampIsKept() {
        assertEquals(4_000L, PlaybackPositionCalculator.sanitizeUpdateElapsedTime(4_000L, 5_000L))
    }

    // ---------------------------------------------------------------- seek clamping

    @Test
    fun seekTargetsAreClampedToTheTrack() {
        assertEquals(90_000L, PlaybackPositionCalculator.clampSeekTarget(90_000L, 180_000L))
        assertEquals(
            "cannot seek past the end",
            180_000L, PlaybackPositionCalculator.clampSeekTarget(999_000L, 180_000L)
        )
        assertEquals(
            "cannot seek before the start",
            0L, PlaybackPositionCalculator.clampSeekTarget(-500L, 180_000L)
        )
    }

    @Test
    fun aStreamAllowsAnyNonNegativeSeek() {
        assertEquals(42_000L, PlaybackPositionCalculator.clampSeekTarget(42_000L, null))
        assertEquals(0L, PlaybackPositionCalculator.clampSeekTarget(-1L, null))
    }
}
