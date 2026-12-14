package com.dynova.testing

import com.dynova.domain.engine.DuetAtlas
import com.dynova.domain.engine.DuetLayout
import com.dynova.domain.engine.GuestDanceClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The duet stage engine: atlas integrity, the preview's `gr()`/`go()`/`br()` arithmetic, and the
 * bar-synced guest dance clock.
 */
class DuetStageTests {

    // ---------------------------------------------------------------- atlas

    @Test
    fun theAtlasCarriesTheRealShigureFrameCounts() {
        // The real Shigure Ui source: 418 drawings at 12 fps, played on the preview's 40 ms slots.
        assertEquals(418, DuetAtlas.FRAMES.size)
        assertEquals(871, DuetAtlas.FRAME_ORDER.size)
        assertEquals(871 * DuetAtlas.SLOT_MS, DuetAtlas.CLIP_MS)
        assertEquals(DuetAtlas.CLIP_MS, 34_840)
        assertEquals(112, Math.round(60_000.0 / 535.7)) // 112 BPM default → preview's 535.7 ms beat
    }

    @Test
    fun everyFrameOrderEntryIsAValidAtlasRowAndEveryRowFitsItsSheet() {
        for (frame in DuetAtlas.FRAME_ORDER) {
            assertTrue("frame $frame", frame in 0 until DuetAtlas.FRAMES.size)
        }
        for ((i, row) in DuetAtlas.FRAMES.withIndex()) {
            val sheet = row[0]
            assertTrue("row $i sheet $sheet", sheet in 0 until DuetAtlas.SHEET_COUNT)
            assertTrue("row $i sx", row[1] >= 0 && row[1] + row[3] <= DuetAtlas.SHEET_WIDTH)
            assertTrue("row $i sy", row[2] >= 0 && row[2] + row[4] <= DuetAtlas.SHEET_HEIGHTS[sheet])
            assertTrue("row $i size", row[3] > 0 && row[4] > 0)
        }
    }

    @Test
    fun frameAtWrapsTheClipAndFallsBackToTheIdleFrame() {
        assertEquals(DuetAtlas.FRAME_ORDER[0], DuetAtlas.frameAt(0.0))
        assertEquals(DuetAtlas.FRAME_ORDER[0], DuetAtlas.frameAt(DuetAtlas.CLIP_MS.toDouble()))
        assertEquals(DuetAtlas.IDLE_FRAME, DuetAtlas.frameAt(Double.NaN))
        // slot boundaries: 40 ms each, so t = 40 is slot 1
        assertEquals(DuetAtlas.FRAME_ORDER[1], DuetAtlas.frameAt(40.0))
        assertEquals(DuetAtlas.FRAME_ORDER[870], DuetAtlas.frameAt(870 * 40.0))
        // negative time must not index out of bounds
        assertTrue(DuetAtlas.frameAt(-40.0) in 0 until DuetAtlas.FRAMES.size)
    }

    // ---------------------------------------------------------------- layout split (gr)

    @Test
    fun theDuetSplitReservesTheRightLaneAndFitsBothFigures() {
        val s = DuetLayout.split(stageW = 360.0, stageH = 204.0)
        // r = h - 33 - 5 = 166; djScale = r/1200 (floor .04)
        assertEquals(166.0 / 1200.0, s.djScale, 1e-9)
        assertEquals(126.0 * s.djScale + 4.0, s.djHalf, 1e-9)
        // available height: usableW - 4 - 2*djHalf - 3
        val usableW = 360.0 - 4.0 - 360.0 * 0.32
        assertEquals(usableW - 4.0 - 2.0 * s.djHalf - 3.0, s.availH, 1e-9)
        // guest scale is min(byHeight, byWidth), floored at 0.1, then boosted so the real Shigure
        // partner draws about half of LUNA's height and a bit smaller, clamped at 0.5
        val byHeight = 166.0 * 0.58 / 543.0
        val byWidth = s.availH / (313.0 + 378.0)
        assertEquals(
            (maxOf(0.1, minOf(byHeight, byWidth)) * DuetLayout.GUEST_SIZE_BOOST).coerceAtMost(0.5),
            s.guestScale, 1e-9
        )
        // the pair stays inside the stage, with matching reserved lane edges
        assertTrue(s.guestAnchorX > 0.0)
        assertTrue(s.djAnchorX <= s.pairRight)
        assertTrue(s.reserveLeft <= s.reserveRight)
        assertEquals(360.0 - 4.0, s.reserveRight, 1e-9)
        // the shared light sits between the two figures, biased right by 3.5% of width
        assertEquals((s.guestAnchorX + s.djAnchorX) * 0.5 + 360.0 * 0.035, s.teamLightX, 1e-9)
        // floor is 7 px above the bottom edge
        assertEquals(197.0, s.floorY, 1e-9)
    }

    @Test
    fun theSplitReserveFracWidensOnTabletStages() {
        assertEquals(0.22, DuetLayout.split(299.0, 204.0).reserveFrac, 1e-9)
        assertEquals(0.32, DuetLayout.split(300.0, 204.0).reserveFrac, 1e-9)
    }

    @Test
    fun theSplitNeverProducesNegativeOrNonFiniteRoom() {
        listOf(120.0 to 90.0, 360.0 to 204.0, 800.0 to 400.0).forEach { (w, h) ->
            val s = DuetLayout.split(w, h)
            assertTrue("availH >= 69 for ${w}x$h", s.availH >= 69.0 - 1e-9)
            assertTrue("guestScale >= 0.1", s.guestScale >= 0.1 - 1e-9)
            assertTrue(s.teamLightX.isFinite() && s.djScale.isFinite())
        }
    }

    // ---------------------------------------------------------------- placement (go)

    @Test
    fun placementUsesTheFrameBesOwnCropAndBaseline() {
        // Row 0 of the real Shigure atlas: [0, 21, 17, 98, 167, 417, 510, 0] — the figure is used at
        // its natural resolution (cropW = sw, cropH = sh), centred on the anchor with feet on the floor.
        val p = DuetLayout.placement(0, anchorX = 100.0, scale = 0.2)
        val cropW = 98.0
        val cropH = 167.0
        assertEquals(100.0 + (417.0 - 466.0) * 0.2, p.left, 1e-9)
        assertEquals(cropW * 0.2, p.width, 1e-9)
        assertEquals(p.left + p.width * 0.5, p.footX, 1e-9)
        val airPx = maxOf(0.0, 677.0 - (510.0 + cropH)) * 0.2
        assertEquals(airPx, p.airPx, 1e-9)
        assertEquals((airPx / 95.0).coerceIn(0.0, 1.0), p.airN, 1e-9)
    }

    @Test
    fun anUnknownFrameFallsBackToTheIdleFrameRow() {
        val fallback = DuetLayout.placement(DuetAtlas.IDLE_FRAME, 50.0, 0.2)
        val outOfRange = DuetLayout.placement(9_999, 50.0, 0.2)
        assertEquals(fallback, outOfRange)
    }

    // ---------------------------------------------------------------- shared ground (br)

    @Test
    fun theSharedGroundSitsBetweenTheTwoFiguresAndTightensAtTheReservedEdge() {
        val roomy = DuetLayout.sharedGround(
            guestFootX = 90.0, guestWidth = 40.0, lunaX = 200.0,
            pairRight = 500.0
        )
        assertEquals(90.0 * 0.47 + 200.0 * 0.53, roomy.cx, 1e-9)
        assertTrue(roomy.rx >= 28.0)
        assertTrue(roomy.glowR == roomy.rx * 1.3)

        // A pair pushed toward the reserved edge gets a tightened ellipse: the preview clamps rx
        // to what fits before pairRight + 6, with a floor of 26 so the shadow never vanishes.
        val tight = DuetLayout.sharedGround(
            guestFootX = 90.0, guestWidth = 40.0, lunaX = 400.0,
            pairRight = 200.0
        )
        assertTrue(tight.rx < roomy.rx)
        assertEquals(26.0, tight.rx, 1e-9)
    }

    @Test
    fun jumpingLowersTheShadowAlpha() {
        val still = DuetLayout.sharedGround(guestFootX = 90.0, lunaX = 200.0, lunaAirN = 0.0)
        val air = DuetLayout.sharedGround(guestFootX = 90.0, lunaX = 200.0, lunaAirN = 1.0)
        assertTrue(air.alpha < still.alpha)
        assertTrue(air.atten < still.atten)
    }

    // ---------------------------------------------------------------- dance clock (fn)

    private fun clockAt(
        clock: GuestDanceClock,
        posMs: Double,
        nowMs: Double,
        playing: Boolean = true,
        beatMs: Double = 500.0
    ) = clock.update(playing = playing, animate = true, posMs = posMs, beatMs = beatMs, nowMs = nowMs)

    @Test
    fun theGuestWaitsForTheDownbeatThenDances() {
        val clock = GuestDanceClock()
        // Playing, position moves, but we are mid-bar (beat 2 of bar 0) → waiting on idle frame.
        var st = clockAt(clock, posMs = 750.0, nowMs = 0.0)
        assertFalse(st.active)
        assertTrue(st.waiting)
        assertEquals(DuetAtlas.IDLE_FRAME, st.frameIndex)

        // Next sample lands on the downbeat of bar 1 (beat 4, frac 0.1).
        st = clockAt(clock, posMs = 2050.0, nowMs = 50.0)
        assertTrue(st.active)
        assertFalse(st.waiting)
        assertTrue(st.frameIndex != DuetAtlas.IDLE_FRAME)

        // Subsequent samples advance the clip by the playback delta.
        val before = st.clipMs
        st = clockAt(clock, posMs = 2100.0, nowMs = 100.0)
        assertEquals(before + 50.0, st.clipMs, 1e-6)
    }

    @Test
    fun pausingReturnsTheGuestToTheIdleFrameAndResetsTheClip() {
        val clock = GuestDanceClock()
        clockAt(clock, posMs = 2000.0, nowMs = 0.0)
        clockAt(clock, posMs = 2060.0, nowMs = 50.0)
        val paused = clock.update(playing = false, animate = true, posMs = 2060.0, beatMs = 500.0, nowMs = 100.0)
        assertFalse(paused.active)
        assertEquals(DuetAtlas.IDLE_FRAME, paused.frameIndex)
        assertEquals(0.0, paused.clipMs, 1e-9)
    }

    @Test
    fun aSeekBackwardsRestartsOnTheNextDownbeatInsteadOfJumpingMidClip() {
        val clock = GuestDanceClock()
        clockAt(clock, posMs = 2000.0, nowMs = 0.0) // start on downbeat
        var st = clockAt(clock, posMs = 2060.0, nowMs = 50.0)
        assertTrue(st.active)

        // Backward seek: discontinuity → waiting on idle frame.
        st = clockAt(clock, posMs = 500.0, nowMs = 100.0)
        assertFalse(st.active)
        assertTrue(st.waiting)
        assertEquals(DuetAtlas.IDLE_FRAME, st.frameIndex)

        // Next downbeat after the seek (bar 2 starts at 4000 ms) restarts the clip at frame 0.
        clockAt(clock, posMs = 3900.0, nowMs = 150.0) // still mid-bar, waiting
        st = clockAt(clock, posMs = 4040.0, nowMs = 200.0)
        assertTrue(st.active)
        assertEquals(DuetAtlas.FRAME_ORDER[0], st.frameIndex)
        assertEquals(40.0, st.clipMs, 1e-6)
    }

    @Test
    fun aTrackChangeClearsTheRunningClip() {
        val clock = GuestDanceClock()
        clock.update(playing = true, animate = true, posMs = 2000.0, beatMs = 500.0, trackKey = "A", nowMs = 0.0)
        // 2300 ms is beat 4.6 — past the 45% downbeat window — so the new track must wait.
        val st = clock.update(playing = true, animate = true, posMs = 2300.0, beatMs = 500.0, trackKey = "B", nowMs = 50.0)
        assertFalse(st.active)
        assertTrue(st.waiting)
    }

    @Test
    fun whenAnimationIsSuppressedTheClockIsIdleAndStateless() {
        val clock = GuestDanceClock()
        clockAt(clock, posMs = 2000.0, nowMs = 0.0)
        val st = clock.update(playing = true, animate = false, posMs = 2060.0, beatMs = 500.0, nowMs = 50.0)
        assertFalse(st.active)
        assertEquals(DuetAtlas.IDLE_FRAME, st.frameIndex)
        // After animation is allowed again, it starts fresh at a downbeat, not from stale state.
        val again = clockAt(clock, posMs = 2050.0, nowMs = 100.0)
        assertTrue(again.active)
    }
}
