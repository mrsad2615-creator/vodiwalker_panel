package com.dynova.testing

import com.dynova.domain.engine.MotionGestures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Gestures driven by velocity rather than by a clock.
 */
class MotionGesturesTests {

    // ---- projection --------------------------------------------------------------------

    @Test
    fun aFlingProjectsForward() {
        assertTrue(MotionGestures.projectedDistance(2f) > 0f)
        assertTrue(MotionGestures.projectedDistance(-2f) < 0f)
    }

    @Test
    fun aHarderFlingTravelsFurther() {
        val soft = MotionGestures.projectedDistance(0.5f)
        val hard = MotionGestures.projectedDistance(4f)
        assertTrue("a harder fling must travel further: $hard vs $soft", hard > soft * 4f)
    }

    @Test
    fun aStationaryPointerProjectsNothing() {
        assertEquals(0f, MotionGestures.projectedDistance(0f), 0.001f)
    }

    @Test
    fun projectionIsSymmetric() {
        val forward = MotionGestures.projectedDistance(3f)
        val back = MotionGestures.projectedDistance(-3f)
        assertEquals(forward, -back, 0.01f)
    }

    @Test
    fun projectionIsClampedToAPlausibleSpeed() {
        // a violent flick must not send the content to the end of the world
        val absurd = MotionGestures.projectedDistance(500f)
        val maximum = MotionGestures.projectedDistance(MotionGestures.MAX_VELOCITY_DP_PER_MS)
        assertEquals(maximum, absurd, 0.01f)
    }

    @Test
    fun aProjectedTargetIsPositionPlusProjection() {
        val position = 100f
        val velocity = 1.5f
        assertEquals(
            position + MotionGestures.projectedDistance(velocity),
            MotionGestures.projectedTarget(position, velocity),
            0.01f
        )
    }

    // ---- paging ------------------------------------------------------------------------

    @Test
    fun aFlickChoosesTheDirectionItWasFlicked() {
        assertEquals(1, MotionGestures.pageAfterFling(0, velocityDpPerMs = -2f, pageCount = 3))
        assertEquals(0, MotionGestures.pageAfterFling(1, velocityDpPerMs = 2f, pageCount = 3))
        assertEquals(0, MotionGestures.pageAfterFling(0, velocityDpPerMs = 2f, pageCount = 3))
    }

    @Test
    fun aFlickAtTheLastPageStaysOnIt() {
        assertEquals(2, MotionGestures.pageAfterFling(2, velocityDpPerMs = -5f, pageCount = 3))
        assertEquals(0, MotionGestures.pageAfterFling(0, velocityDpPerMs = 5f, pageCount = 3))
    }

    @Test
    fun aSlowDragDoesNotChangeThePage() {
        assertEquals(1, MotionGestures.pageAfterFling(1, velocityDpPerMs = 0.05f, pageCount = 3))
    }

    @Test
    fun aSinglePagePagerNeverMoves() {
        assertEquals(0, MotionGestures.pageAfterFling(0, velocityDpPerMs = 9f, pageCount = 1))
        assertEquals(0, MotionGestures.pageAfterFling(0, velocityDpPerMs = 9f, pageCount = 0))
    }

    @Test
    fun aProjectionCanAdvanceFurtherThanTheFinger() {
        // The case a nearest-page rule misses: a short fast flick from the very start of a
        // page. Written with the wrong sign the first time — a positive velocity moves the
        // content forward, which in a pager's coordinate system (content offset is negative
        // as you advance) means a *negative* offset, not a positive one.
        val forward = MotionGestures.projectedPage(
            positionDp = 40f,      // only 40 dp into a 300 dp page
            velocityDpPerMs = 3f,  // a firm flick forward
            pageWidthDp = 300f,
            pageCount = 4
        )
        assertTrue("a forward flick must advance the page, got $forward", forward >= 1)
        // and the same flick backwards from page 2 must go back, not forward
        val back = MotionGestures.projectedPage(
            positionDp = 540f,      // most of the way to page 2
            velocityDpPerMs = -3f,  // flicked back
            pageWidthDp = 300f,
            pageCount = 4
        )
        assertTrue("a backward flick must retreat, got $back", back <= 1)
    }

    @Test
    fun thePagerUsesTheDomainsPositiveOffsetConvention() {
        // stated explicitly because getting it wrong is silent, and it was got wrong twice:
        // page n sits at n · width, so page 2 at rest is offset 600 and a forward flick is a
        // positive velocity
        assertEquals(0, MotionGestures.projectedPage(0f, 0f, 300f, 4))
        assertEquals(2, MotionGestures.projectedPage(600f, 0f, 300f, 4))
    }

    // ---- gesture classification --------------------------------------------------------

    @Test
    fun aFastShortMoveIsAFling() {
        assertTrue(MotionGestures.isFling(velocityDpPerMs = 2f, distanceDp = 40f))
    }

    @Test
    fun aSlowLongMoveIsADrag() {
        assertTrue(!MotionGestures.isFling(velocityDpPerMs = 0.1f, distanceDp = 200f))
    }

    @Test
    fun aJitterIsNotAFling() {
        // high velocity, no distance: a trembling finger
        assertTrue(!MotionGestures.isFling(velocityDpPerMs = 3f, distanceDp = 2f))
    }

    @Test
    fun aTapIsAPressThatDidNotMove() {
        assertTrue(MotionGestures.isTap(distanceDp = 3f, durationMs = 120))
        assertTrue(!MotionGestures.isTap(distanceDp = 30f, durationMs = 120))
        assertTrue(!MotionGestures.isTap(distanceDp = 3f, durationMs = 900))
    }

    @Test
    fun aLongPressIsNotATap() {
        // otherwise a long press fires a click on release as well
        assertTrue(MotionGestures.isLongPress(2f, 700))
        assertTrue(!MotionGestures.isTap(2f, 700))
    }

    @Test
    fun aLongPressThatMovedIsADrag() {
        assertTrue(!MotionGestures.isLongPress(40f, 700))
    }

    @Test
    fun theAxisIsDecidedOnce() {
        assertTrue(MotionGestures.isVerticalDrag(3f, 30f) == true)
        assertTrue(MotionGestures.isVerticalDrag(30f, 3f) == false)
        assertTrue("inside the slop it is undecided", MotionGestures.isVerticalDrag(2f, 2f) == null)
    }

    @Test
    fun aFortyFiveDegreeDragIsNotVertical() {
        // at exactly equal the horizontal wins, so a diagonal never oscillates
        assertEquals(false, MotionGestures.isVerticalDrag(20f, 20f))
    }

    // ---- velocity ----------------------------------------------------------------------

    @Test
    fun velocityIsEstimatedOverAWindow() {
        val samples = listOf(
            0L to 0f,
            16L to 16f,
            32L to 32f,
            48L to 48f
        )
        // 48 dp over 48 ms
        assertEquals(1f, MotionGestures.estimateVelocity(samples), 0.05f)
    }

    @Test
    fun aSingleSampleHasNoVelocity() {
        assertEquals(0f, MotionGestures.estimateVelocity(listOf(0L to 10f)), 0.001f)
        assertEquals(0f, MotionGestures.estimateVelocity(emptyList()), 0.001f)
    }

    @Test
    fun duplicateTimestampsDoNotDivideByZero() {
        assertEquals(0f, MotionGestures.estimateVelocity(listOf(100L to 0f, 100L to 50f)), 0.001f)
    }

    @Test
    fun velocityIsClampedToAPlausibleSpeed() {
        val absurd = listOf(0L to 0f, 1L to 1000f)
        assertTrue(abs(MotionGestures.estimateVelocity(absurd)) <= MotionGestures.MAX_VELOCITY_DP_PER_MS)
    }

    @Test
    fun aStopIsRecognised() {
        val samples = listOf(0L to 0f, 50L to 100f, 100L to 100f, 110L to 100f)
        val v = MotionGestures.estimateVelocity(samples)
        assertTrue("the tail is stationary, so the velocity must be low, was $v", abs(v) < 0.5f)
    }

    // ---- dismissal ---------------------------------------------------------------------

    @Test
    fun aSheetResistsTowardTheEdge() {
        val early = MotionGestures.dismissProgress(40f, 400f)
        val deep = MotionGestures.dismissProgress(360f, 400f)
        assertTrue(deep > early)
        assertTrue("it must never exceed one", MotionGestures.dismissProgress(4000f, 400f) <= 1f)
    }

    @Test
    fun aSheetWithNoMovementHasNoProgress() {
        assertEquals(0f, MotionGestures.dismissProgress(0f, 400f), 0.001f)
        assertEquals(0f, MotionGestures.dismissProgress(-50f, 400f), 0.001f)
        assertEquals(0f, MotionGestures.dismissProgress(100f, 0f), 0.001f)
    }

    @Test
    fun aLongDragDismisses() {
        assertTrue(MotionGestures.shouldDismiss(300f, 400f, velocityDpPerMs = 0f))
    }

    @Test
    fun aShortFastFlickDismisses() {
        // the rule every hand-rolled implementation forgets: intent is expressed by speed
        assertTrue(MotionGestures.shouldDismiss(80f, 400f, velocityDpPerMs = 2f))
    }

    @Test
    fun aShortSlowDragReturns() {
        assertTrue(!MotionGestures.shouldDismiss(40f, 400f, velocityDpPerMs = 0.1f))
    }

    @Test
    fun anUpwardFlickNeverDismisses() {
        // a sheet dragged *up* is being expanded, not dismissed
        assertTrue(!MotionGestures.shouldDismiss(10f, 400f, velocityDpPerMs = -4f))
    }

    @Test
    fun aZeroHeightSheetCannotBeDismissed() {
        assertTrue(!MotionGestures.shouldDismiss(100f, 0f, 5f))
    }

    // ---- release -----------------------------------------------------------------------

    @Test
    fun theFingerVelocityIsHandedToTheSpring() {
        // 2 dp/ms is 2000 dp/s in the spring's units
        assertEquals(2000f, MotionGestures.toSpringVelocity(2f), 0.01f)
        assertEquals(0f, MotionGestures.toSpringVelocity(0f), 0.001f)
    }

    @Test
    fun theHandoffIsClamped() {
        assertTrue(abs(MotionGestures.handoffVelocity(100f)) <= MotionGestures.MAX_VELOCITY_DP_PER_MS * 1000f)
    }

    @Test
    fun aPressDeepensTheLongerItIsHeld() {
        val start = MotionGestures.pressScale(0.96f, heldMs = 0)
        val middle = MotionGestures.pressScale(0.96f, heldMs = 110)
        val deep = MotionGestures.pressScale(0.96f, heldMs = 400)
        assertEquals(0.96f, start, 0.001f)
        assertTrue("it must deepen", middle < start)
        assertTrue("and saturate", abs(deep - MotionGestures.pressScale(0.96f, 1000)) < 0.001f)
    }

    @Test
    fun aPressScaleStaysBelowOne() {
        for (ms in listOf(0L, 50L, 500L, 5000L)) {
            assertTrue(MotionGestures.pressScale(1f, ms) <= 1f)
        }
    }

    // ---- fling decay -------------------------------------------------------------------

    @Test
    fun aFlingCoversItsFullProjectionEventually() {
        val velocity = 3f
        val total = MotionGestures.flingDistanceAfter(velocity, 10_000)
        assertEquals(
            MotionGestures.projectedDistance(velocity).toDouble(),
            total.toDouble(),
            2.0
        )
    }

    @Test
    fun aFlingTravelsFurtherTheLongerItRuns() {
        val short = MotionGestures.flingDistanceAfter(3f, 100)
        val long = MotionGestures.flingDistanceAfter(3f, 500)
        assertTrue(long > short)
        assertTrue("but it must decelerate", (long - short) < short * 4f)
    }

    @Test
    fun aFlingStartsAtItsFullVelocity() {
        assertEquals(3f, MotionGestures.remainingVelocity(3f, 0), 0.001f)
    }

    @Test
    fun aFlingDecaysToRest() {
        assertTrue(!MotionGestures.isFlingActive(MotionGestures.remainingVelocity(3f, 4000)))
    }

    @Test
    fun aFlingHasAFiniteDuration() {
        val duration = MotionGestures.flingDurationMs(4f)
        assertTrue("a hard fling must stop, was ${duration}ms", duration in 1..4000)
        assertTrue("a harder fling lasts longer", duration > MotionGestures.flingDurationMs(1f))
    }

    @Test
    fun aZeroVelocityFlingHasNoDuration() {
        assertTrue(MotionGestures.flingDurationMs(0f) <= 1)
    }

    @Test
    fun aFastFlingIsActiveAndASlowOneIsNot() {
        assertTrue(MotionGestures.isFlingActive(1f))
        assertTrue(!MotionGestures.isFlingActive(0.001f))
    }

    @Test
    fun theRestThresholdIsSane() {
        assertTrue(MotionGestures.REST_VELOCITY_DP_PER_MS > 0f)
        assertTrue(MotionGestures.REST_VELOCITY_DP_PER_MS < MotionGestures.FLING_THRESHOLD_DP_PER_MS)
    }

    // ---- overscroll --------------------------------------------------------------------

    @Test
    fun overscrollResistsFromTheFirstPixel() {
        // unlike a drag in the middle, which tracks one to one
        val small = MotionGestures.overscrollFrom(20f, 600f)
        assertTrue("must move, was $small", small > 0f)
        assertTrue("but less than the drag", small < 20f)
    }

    @Test
    fun overscrollIsSymmetricAndBounded() {
        val up = MotionGestures.overscrollFrom(-100f, 600f)
        val down = MotionGestures.overscrollFrom(100f, 600f)
        assertEquals(down, -up, 0.01f)
        assertTrue(abs(MotionGestures.overscrollFrom(1e6f, 600f)) < 600f)
        assertEquals(0f, MotionGestures.overscrollFrom(50f, 0f), 0.001f)
    }

    @Test
    fun aRefreshIndicatorTracksAfterADeadZone() {
        assertEquals(0f, MotionGestures.refreshIndicatorOffset(8f), 0.001f)
        val tracking = MotionGestures.refreshIndicatorOffset(60f)
        assertTrue(tracking > 0f)
        assertTrue("it must trail the finger", tracking < 60f)
    }

    @Test
    fun aRefreshIsBounded() {
        assertEquals(64f, MotionGestures.refreshIndicatorOffset(1000f), 0.01f)
    }

    @Test
    fun refreshTriggersAtItsThreshold() {
        assertTrue(MotionGestures.shouldRefresh(70f))
        assertTrue(!MotionGestures.shouldRefresh(40f))
    }

    // ---- swipes ------------------------------------------------------------------------

    @Test
    fun swipeProgressSaturates() {
        assertEquals(0.5f, MotionGestures.swipeRevealProgress(150f, 300f), 0.01f)
        assertEquals(1f, MotionGestures.swipeRevealProgress(900f, 300f), 0.01f)
        assertEquals(0f, MotionGestures.swipeRevealProgress(0f, 300f), 0.001f)
        assertEquals(0f, MotionGestures.swipeRevealProgress(100f, 0f), 0.001f)
    }

    @Test
    fun aLongSwipeCommits() {
        assertTrue(MotionGestures.shouldCommitSwipe(200f, 300f, velocityDpPerMs = 0f))
    }

    @Test
    fun aFastShortSwipeAlsoCommits() {
        assertTrue(MotionGestures.shouldCommitSwipe(30f, 300f, velocityDpPerMs = 1.5f))
    }

    @Test
    fun aSlowShortSwipeReturns() {
        assertTrue(!MotionGestures.shouldCommitSwipe(30f, 300f, velocityDpPerMs = 0.1f))
    }

    @Test
    fun theSpeedOfTwoAxesIsPythagorean() {
        assertEquals(5f, MotionGestures.speedOf(3f, 4f), 0.001f)
        assertEquals(0f, MotionGestures.speedOf(0f, 0f), 0.001f)
    }

    @Test
    fun theFrictionConstantIsTheStandardOne() {
        // every touch platform converges on this because it is the rate at which a hard
        // fling settles in about a second, which is what feels natural
        assertEquals(0.998f, MotionGestures.FRICTION_PER_MS, 1e-6f)
    }

    @Test
    fun aFlingAtTheThresholdIsStillAFling() {
        assertTrue(MotionGestures.isFling(MotionGestures.FLING_THRESHOLD_DP_PER_MS, 100f))
        assertTrue(!MotionGestures.isFling(MotionGestures.FLING_THRESHOLD_DP_PER_MS * 0.5f, 100f))
    }
}
