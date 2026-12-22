package com.dynova.testing

import com.dynova.domain.engine.IslandDragPolicy
import com.dynova.domain.engine.IslandDragPolicy.Offset
import com.dynova.domain.model.TitaniumIslandSettings
import org.junit.Assert.*
import org.junit.Test

/**
 * Where the island can be dragged.
 *
 * The rules here were typed out twice in the coordinator and a third time in the settings
 * sanitiser, as literals. Three copies of four numbers is how a slider lets the island off
 * the screen on whichever axis somebody forgot.
 *
 * The most important test in this file is the agreement test: a dragged position must
 * survive `sanitized()` unchanged. If the policy clamps to a wider range than the
 * sanitiser, every drag is quietly undone the next time settings are written, and it looks
 * like the drag is broken rather than like the ranges disagree.
 */
class IslandDragPolicyTests {

    private val origin = Offset(0, 0)

    @Test
    fun aSmallDragMovesTheIslandByThatMuch() {
        assertEquals(Offset(10, 5), IslandDragPolicy.applyDelta(origin, 10, 5))
    }

    @Test
    fun dragsAccumulate() {
        var o = origin
        repeat(10) { o = IslandDragPolicy.applyDelta(o, 5, 2) }
        assertEquals(Offset(50, 20), o)
    }

    @Test
    fun theHorizontalRangeIsClamped() {
        assertEquals(IslandDragPolicy.MAX_OFFSET_X_DP, IslandDragPolicy.applyDelta(origin, 9_999, 0).xDp)
        assertEquals(IslandDragPolicy.MIN_OFFSET_X_DP, IslandDragPolicy.applyDelta(origin, -9_999, 0).xDp)
    }

    @Test
    fun theVerticalRangeIsAsymmetric() {
        // the island hangs from the top, so there is more room below it than above
        assertTrue(IslandDragPolicy.MAX_OFFSET_Y_DP > -IslandDragPolicy.MIN_OFFSET_Y_DP)
        assertEquals(IslandDragPolicy.MAX_OFFSET_Y_DP, IslandDragPolicy.applyDelta(origin, 0, 9_999).yDp)
        assertEquals(IslandDragPolicy.MIN_OFFSET_Y_DP, IslandDragPolicy.applyDelta(origin, 0, -9_999).yDp)
    }

    @Test
    fun anAxesClampDoesNotAffectTheOtherAxis() {
        val pushed = IslandDragPolicy.applyDelta(origin, 9_999, 5)
        assertEquals("x is pinned at the limit", IslandDragPolicy.MAX_OFFSET_X_DP, pushed.xDp)
        assertEquals("y still moved", 5, pushed.yDp)
    }

    @Test
    fun anAbsoluteDragRoundsRatherThanTruncates() {
        // a slow 0.6 dp drag must still move a pixel
        assertEquals(1, IslandDragPolicy.sanitizeAbsolute(0.6f, 0.6f).xDp)
        assertEquals(-1, IslandDragPolicy.sanitizeAbsolute(-0.6f, -0.6f).xDp)
        assertEquals(2, IslandDragPolicy.sanitizeAbsolute(1.5f, 1.5f).xDp)
    }

    @Test
    fun anAbsoluteDragIsClamped() {
        assertEquals(IslandDragPolicy.MAX_OFFSET_X_DP, IslandDragPolicy.sanitizeAbsolute(1e9f, 0f).xDp)
        assertEquals(IslandDragPolicy.MIN_OFFSET_Y_DP, IslandDragPolicy.sanitizeAbsolute(0f, -1e9f).yDp)
    }

    @Test
    fun anInfiniteOrNaNDragFoldsToTheOrigin() {
        // NaN in the settings file would be repaired on every read forever, which is a
        // permanent cost for a one-frame gesture bug
        assertEquals(origin, IslandDragPolicy.sanitizeAbsolute(Float.NaN, Float.NaN))
        assertEquals(origin, IslandDragPolicy.sanitizeAbsolute(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY))
    }

    @Test
    fun theLimitIsReported() {
        assertTrue(IslandDragPolicy.isAtLimit(Offset(IslandDragPolicy.MAX_OFFSET_X_DP, 0)))
        assertTrue(IslandDragPolicy.isAtLimit(Offset(IslandDragPolicy.MIN_OFFSET_X_DP, 0)))
        assertTrue(IslandDragPolicy.isAtLimit(Offset(0, IslandDragPolicy.MAX_OFFSET_Y_DP)))
        assertFalse(IslandDragPolicy.isAtLimit(origin))
        assertFalse(IslandDragPolicy.isAtLimit(Offset(50, 20)))
    }

    @Test
    fun theHorizontalFractionRunsZeroToOne() {
        assertEquals(0f, IslandDragPolicy.horizontalFraction(Offset(IslandDragPolicy.MIN_OFFSET_X_DP, 0)), 1e-4f)
        assertEquals(1f, IslandDragPolicy.horizontalFraction(Offset(IslandDragPolicy.MAX_OFFSET_X_DP, 0)), 1e-4f)
        assertEquals(0.5f, IslandDragPolicy.horizontalFraction(origin), 1e-4f)
    }

    @Test
    fun aFractionOfAnOutOfRangeOffsetIsStillInRange() {
        assertEquals(1f, IslandDragPolicy.horizontalFraction(Offset(9_000, 0)), 1e-4f)
        assertEquals(0f, IslandDragPolicy.horizontalFraction(Offset(-9_000, 0)), 1e-4f)
    }

    @Test
    fun movedMeansNotAtTheOrigin() {
        assertFalse(IslandDragPolicy.isMoved(origin))
        assertTrue(IslandDragPolicy.isMoved(Offset(1, 0)))
        assertTrue(IslandDragPolicy.isMoved(Offset(0, -1)))
    }

    @Test
    fun steppingTowardsTheCentreNudgesWithoutSnapping() {
        assertEquals(Offset(40, 0), IslandDragPolicy.stepTowardsCentre(Offset(50, 0), 10))
        assertEquals(Offset(-40, 0), IslandDragPolicy.stepTowardsCentre(Offset(-50, 0), 10))
    }

    @Test
    fun aStepPastTheCentreStopsAtTheCentre() {
        assertEquals(origin, IslandDragPolicy.stepTowardsCentre(Offset(3, -2), 10))
    }

    @Test
    fun aZeroStepStillMoves() {
        // the button must never appear to do nothing
        assertEquals(Offset(39, 0), IslandDragPolicy.stepTowardsCentre(Offset(40, 0), 0))
    }

    @Test
    fun anAlreadyCentredIslandDoesNotMove() {
        assertEquals(origin, IslandDragPolicy.stepTowardsCentre(origin, 10))
    }

    // ---------------------------------------------------------------- the agreement test

    @Test
    fun anyDraggedPositionSurvivesTheSettingsSanitiser() {
        // If these disagree, every drag is silently undone on the next write and the drag
        // reads as broken. This is the test that makes the other ones worth having.
        val corners = listOf(
            Offset(IslandDragPolicy.MIN_OFFSET_X_DP, IslandDragPolicy.MIN_OFFSET_Y_DP),
            Offset(IslandDragPolicy.MAX_OFFSET_X_DP, IslandDragPolicy.MAX_OFFSET_Y_DP),
            Offset(IslandDragPolicy.MIN_OFFSET_X_DP, IslandDragPolicy.MAX_OFFSET_Y_DP),
            Offset(IslandDragPolicy.MAX_OFFSET_X_DP, IslandDragPolicy.MIN_OFFSET_Y_DP),
            origin,
            Offset(37, -12)
        )
        for (corner in corners) {
            val settings = TitaniumIslandSettings(offsetXDp = corner.xDp, offsetYDp = corner.yDp)
            val repaired = settings.sanitized()
            assertEquals("x at $corner", corner.xDp, repaired.offsetXDp)
            assertEquals("y at $corner", corner.yDp, repaired.offsetYDp)
        }
    }

    @Test
    fun everyReachablePositionIsValid() {
        // no drag, however violent, can produce a position the sanitiser would change
        val wild = listOf(
            IslandDragPolicy.applyDelta(origin, 10_000, 10_000),
            IslandDragPolicy.applyDelta(origin, -10_000, -10_000),
            IslandDragPolicy.applyDelta(origin, Int.MAX_VALUE, Int.MIN_VALUE)
        )
        for (o in wild) {
            val repaired = TitaniumIslandSettings(offsetXDp = o.xDp, offsetYDp = o.yDp).sanitized()
            assertEquals(o.xDp, repaired.offsetXDp)
            assertEquals(o.yDp, repaired.offsetYDp)
        }
    }

    @Test
    fun anIntegerOverflowingDragStillLandsInRange() {
        // x + dx can overflow when a gesture delta is computed from a wrapped pointer
        val huge = IslandDragPolicy.applyDelta(Offset(100, 100), Int.MAX_VALUE, Int.MAX_VALUE)
        assertTrue("must stay inside the sanitiser's range",
            huge.xDp in IslandDragPolicy.MIN_OFFSET_X_DP..IslandDragPolicy.MAX_OFFSET_X_DP)
        assertTrue(huge.yDp in IslandDragPolicy.MIN_OFFSET_Y_DP..IslandDragPolicy.MAX_OFFSET_Y_DP)
    }
}
