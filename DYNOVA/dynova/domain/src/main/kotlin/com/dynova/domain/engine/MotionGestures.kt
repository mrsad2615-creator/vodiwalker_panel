package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Motion driven by a finger, rather than by a clock.
 *
 * Every velocity-driven interaction in the app currently ends with a fixed animation: a
 * sheet dismissed by a flick snaps back with the same curve regardless of how hard the
 * flick was, and a swipe's target is chosen by which side of half the width the finger
 * ended on. Both are wrong in the same way — they discard the velocity that made the
 * gesture a gesture.
 *
 * Two things fix it, and both are arithmetic:
 *
 *  * **Projection.** Where would the content come to rest if it kept moving under the
 *    velocity it has, decaying the way a scroll decelerates? That is the position the user
 *    was aiming at, and it is not where the finger stopped.
 *  * **Velocity thresholds.** A fling is a fling because it has velocity, not because it
 *    travelled a distance, and the two are separable.
 *
 * The deceleration constant here is the one every touch platform converges on — about
 * 0.998 per millisecond — because it is the rate at which a hard fling comes to rest in
 * roughly a second, which is what feels natural.
 */
object MotionGestures {

    /**
     * The rate at which a fling decelerates, per millisecond.
     *
     * `v(t) = v0 · friction^t`. At 0.998, a 6 dp/ms fling travels about 3,000 dp, which is
     * the right magnitude for a hard flick on a phone: enough to cross several screens.
     */
    const val FRICTION_PER_MS = 0.998f

    /** Below this speed, in dp/ms, a movement is not a fling. */
    const val FLING_THRESHOLD_DP_PER_MS = 0.4f

    /** Below this speed a gesture is a tap rather than a drag, when it has not moved far. */
    const val TAP_SLOP_DP = 8f

    /** The maximum speed a gesture is believed to have, in dp/ms. */
    const val MAX_VELOCITY_DP_PER_MS = 12f

    /** Where a fling comes to rest under constant deceleration. */
    fun projectedDistance(velocityDpPerMs: Float): Float {
        val v = velocityDpPerMs.coerceIn(-MAX_VELOCITY_DP_PER_MS, MAX_VELOCITY_DP_PER_MS)
        if (abs(v) < 1e-4f) return 0f
        // the closed form: v / (1 - friction)
        return v / (1f - FRICTION_PER_MS)
    }

    /**
     * Where the content would come to rest from a position and a velocity.
     *
     * The number that decides a pager's page: the finger's own position is irrelevant
     * except as a starting point for the projection.
     */
    fun projectedTarget(positionDp: Float, velocityDpPerMs: Float): Float =
        positionDp + projectedDistance(velocityDpPerMs)

    /**
     * The page a flick should land on, given its projection.
     *
     * Differs from snapping to the nearest page to the *finger*: a short fast flick from the
     * middle of a page must still advance, because the projection carries it past the
     * halfway point even though the finger never did.
     */
    fun projectedPage(
        positionDp: Float,
        velocityDpPerMs: Float,
        pageWidthDp: Float,
        pageCount: Int
    ): Int {
        if (pageWidthDp <= 0f || pageCount <= 0) return 0
        // The page offset convention here is Spacing.snapToPage's, which is *positive*:
        // page n sits at n · width, so advancing means increasing the offset and a forward
        // flick is a positive velocity. The first version negated the projection and sent
        // every forward flick to page zero; the second assumed a negative offset convention
        // that the rest of the domain does not use. This is the one the codebase has.
        val target = projectedTarget(positionDp, velocityDpPerMs)
        return Spacing.snapToPage(target, pageWidthDp, pageCount)
    }

    /**
     * The page a flick should land on, taking direction into account as well as distance.
     *
     * A pager should always advance in the direction of a fling, even if the projection is
     * small, because the user's intent is unambiguous when they flicked. This is the rule
     * that stops a hard short flick from doing nothing.
     */
    fun pageAfterFling(
        currentPage: Int,
        velocityDpPerMs: Float,
        pageCount: Int,
        minimumFling: Float = FLING_THRESHOLD_DP_PER_MS
    ): Int {
        if (pageCount <= 1) return 0
        val page = currentPage.coerceIn(0, pageCount - 1)
        return when {
            velocityDpPerMs <= -minimumFling -> min(pageCount - 1, page + 1)
            velocityDpPerMs >= minimumFling -> max(0, page - 1)
            else -> page
        }
    }

    /**
     * Whether a gesture should be treated as a fling rather than a drag.
     *
     * Both a speed and a distance condition: a slow sustained drag has no velocity but much
     * distance, and a jitter has velocity but no distance. A fling is fast *and* moving.
     */
    fun isFling(
        velocityDpPerMs: Float,
        distanceDp: Float,
        threshold: Float = FLING_THRESHOLD_DP_PER_MS
    ): Boolean = abs(velocityDpPerMs) >= threshold && abs(distanceDp) >= TAP_SLOP_DP

    /**
     * Whether a gesture with this displacement and duration is a tap.
     *
     * A tap is a press that did not move; the duration matters too, because a long held
     * press that barely moves is a long press rather than a tap and must not fire the
     * click on release.
     */
    fun isTap(distanceDp: Float, durationMs: Long, maximumMs: Long = 400): Boolean =
        abs(distanceDp) <= TAP_SLOP_DP && durationMs <= maximumMs

    /** Whether a press that has been held past the long-press threshold should fire it. */
    fun isLongPress(distanceDp: Float, durationMs: Long, thresholdMs: Long = 500): Boolean =
        abs(distanceDp) <= TAP_SLOP_DP && durationMs >= thresholdMs

    /**
     * A velocity estimated from a pointer's recent samples.
     *
     * Uses the last few samples rather than the last two, because a single pair of frames at
     * 60 Hz gives a velocity that jitters by tens of percent — and a fling that is decided
     * from a jittery velocity is a fling that sometimes goes the wrong way.
     */
    fun estimateVelocity(samples: List<Pair<Long, Float>>, windowMs: Long = 60): Float {
        if (samples.size < 2) return 0f
        val last = samples.last()
        val earliest = samples.firstOrNull { last.first - it.first <= windowMs } ?: samples.first()
        val dt = (last.first - earliest.first).toFloat()
        if (dt <= 0f) return 0f
        return ((last.second - earliest.second) / dt)
            .coerceIn(-MAX_VELOCITY_DP_PER_MS, MAX_VELOCITY_DP_PER_MS)
    }

    /**
     * Whether a drag should be interpreted as vertical rather than horizontal.
     *
     * The first few pixels of a diagonal drag decide the axis, and the decision has to be
     * made once and held: a nested horizontal pager inside a vertical list that re-decides
     * every frame fights itself and neither scrolls.
     */
    fun isVerticalDrag(dx: Float, dy: Float, slopDp: Float = TAP_SLOP_DP): Boolean? {
        if (abs(dx) < slopDp && abs(dy) < slopDp) return null
        return abs(dy) > abs(dx)
    }

    /**
     * The progress of a dismiss gesture, `0..1`.
     *
     * A sheet does not dismiss linearly with distance: it resists past the point where it
     * would leave the screen, so that the last of it feels heavier than the first. The
     * resistance is the rubber band from [Spacing], applied past [startDp].
     */
    fun dismissProgress(
        draggedDp: Float,
        heightDp: Float,
        startDp: Float = 0f,
        resistance: Float = 0.55f
    ): Float {
        if (heightDp <= 0f) return 0f
        if (draggedDp <= startDp) return 0f
        val raw = (draggedDp - startDp) / heightDp
        val eased = if (raw <= 1f) raw
        else 1f + Spacing.rubberBand(raw - 1f, 1f, resistance)
        return eased.coerceIn(0f, 1f)
    }

    /**
     * Whether a dismiss gesture should complete.
     *
     * Either the sheet has been dragged most of the way, or it was flicked hard enough that
     * its projection would take it there. The second condition is what makes a quick short
     * flick dismiss, and it is the one every hand-rolled implementation forgets.
     */
    fun shouldDismiss(
        draggedDp: Float,
        heightDp: Float,
        velocityDpPerMs: Float,
        distanceFraction: Float = 0.32f,
        velocityDpPerMsThreshold: Float = 0.7f
    ): Boolean {
        if (heightDp <= 0f) return false
        if (draggedDp / heightDp >= distanceFraction) return true
        if (velocityDpPerMs >= velocityDpPerMsThreshold) return true
        return false
    }

    /**
     * The spring a gesture should hand off to on release.
     *
     * The velocity that the spring starts with is the finger's, which is what makes a
     * release feel continuous rather than like a transition: at zero velocity the spring
     * starts from rest and the object eases; at speed it launches and settles.
     */
    fun handoffVelocity(gestureVelocityDpPerMs: Float, dpPerMsToSpringUnits: Float = 1000f): Float =
        (gestureVelocityDpPerMs * dpPerMsToSpringUnits)
            .coerceIn(-MAX_VELOCITY_DP_PER_MS * dpPerMsToSpringUnits, MAX_VELOCITY_DP_PER_MS * dpPerMsToSpringUnits)

    /**
     * The scale a press should reach, given how hard it was pressed.
     *
     * Pressure is often unavailable and often noisy; what is reliable is duration, so a
     * press that is held deepens slightly rather than jumping to a single value.
     */
    fun pressScale(baseScale: Float, heldMs: Long, deepAtMs: Long = 220, depth: Float = 0.014f): Float {
        if (heldMs <= 0) return baseScale
        val t = (heldMs.toFloat() / deepAtMs).coerceIn(0f, 1f)
        return baseScale - depth * Easing.smoothstep(t)
    }

    /**
     * The offset a pull-to-refresh indicator should take.
     *
     * The indicator tracks the finger only after a dead zone, and then at less than one to
     * one, so that it never feels heavier than the content itself.
     */
    fun refreshIndicatorOffset(
        overscrollDp: Float,
        deadZoneDp: Float = 12f,
        tracking: Float = 0.5f,
        maximumDp: Float = 64f
    ): Float {
        if (overscrollDp <= deadZoneDp) return 0f
        return ((overscrollDp - deadZoneDp) * tracking).coerceIn(0f, maximumDp)
    }

    /** Whether a pull has gone far enough to trigger a refresh on release. */
    fun shouldRefresh(overscrollDp: Float, triggerDp: Float = 64f): Boolean = overscrollDp >= triggerDp

    /**
     * The progress of a swipe-to-delete from the drag distance.
     *
     * A row that has been dragged past its own width has nothing left to reveal, so the
     * progress saturates rather than continuing to climb.
     */
    fun swipeRevealProgress(draggedDp: Float, rowWidthDp: Float): Float {
        if (rowWidthDp <= 0f) return 0f
        return (abs(draggedDp) / rowWidthDp).coerceIn(0f, 1f)
    }

    /** Whether a swipe has gone far enough to commit its action. */
    fun shouldCommitSwipe(
        draggedDp: Float,
        rowWidthDp: Float,
        velocityDpPerMs: Float,
        fraction: Float = 0.5f,
        flingThreshold: Float = FLING_THRESHOLD_DP_PER_MS
    ): Boolean {
        if (rowWidthDp <= 0f) return false
        if (swipeRevealProgress(draggedDp, rowWidthDp) >= fraction) return true
        return abs(velocityDpPerMs) >= flingThreshold
    }

    /**
     * The velocity a settling animation should carry into its first frame.
     *
     * Springs take an initial velocity; handing the finger's velocity over makes the
     * release continuous. Converting from dp per millisecond to dp per second is the unit
     * the spring maths expects.
     */
    fun toSpringVelocity(dpPerMs: Float): Float = dpPerMs * 1000f

    /** The distance a decelerating fling covers in a given time. */
    fun flingDistanceAfter(velocityDpPerMs: Float, elapsedMs: Long): Float {
        val v = velocityDpPerMs.coerceIn(-MAX_VELOCITY_DP_PER_MS, MAX_VELOCITY_DP_PER_MS)
        val friction = FRICTION_PER_MS.pow(elapsedMs.toFloat())
        return v * (1f - friction) / (1f - FRICTION_PER_MS)
    }

    /** The velocity remaining after a given time, for a fling that is still running. */
    fun remainingVelocity(velocityDpPerMs: Float, elapsedMs: Long): Float =
        velocityDpPerMs.coerceIn(-MAX_VELOCITY_DP_PER_MS, MAX_VELOCITY_DP_PER_MS) *
            FRICTION_PER_MS.pow(elapsedMs.toFloat())

    /** How long a fling takes to fall below the rest threshold. */
    fun flingDurationMs(velocityDpPerMs: Float, restThreshold: Float = 0.02f): Long {
        val v = abs(velocityDpPerMs).coerceAtLeast(1e-4f)
        val ratio = (restThreshold / v).coerceAtMost(1f)
        // solve friction^t = ratio
        val t = kotlin.math.ln(ratio) / kotlin.math.ln(FRICTION_PER_MS)
        return t.toLong().coerceIn(0, 4000)
    }

    /**
     * The overscroll that a drag of a given distance produces at the edge.
     *
     * A drag that begins at the edge should move content at less than one to one from the
     * first pixel, unlike a drag in the middle — which is why overscroll needs its own
     * mapping rather than the same one with a clamp.
     */
    fun overscrollFrom(dragDp: Float, dimensionDp: Float, resistance: Float = 0.55f): Float {
        if (dimensionDp <= 0f) return 0f
        val d = abs(dragDp)
        val resisted = dimensionDp * (1f - 1f / (d * resistance / dimensionDp + 1f))
        return resisted * if (dragDp < 0f) -1f else 1f
    }

    /**
     * The velocity below which a fling is finished.
     *
     * A deceleration that never quite ends is an animation that never quite ends, and a
     * frame that keeps being requested is a battery that keeps being drained.
     */
    const val REST_VELOCITY_DP_PER_MS = 0.02f

    /** Whether a fling with this velocity is still running. */
    fun isFlingActive(velocityDpPerMs: Float): Boolean = abs(velocityDpPerMs) > REST_VELOCITY_DP_PER_MS

    /**
     * The speed a scroll should reach after a gesture, capped so that a violent fling does
     * not travel the whole content.
     */
    fun clampVelocity(velocityDpPerMs: Float): Float =
        velocityDpPerMs.coerceIn(-MAX_VELOCITY_DP_PER_MS, MAX_VELOCITY_DP_PER_MS)

    /** The magnitude of a two-axis velocity, for deciding whether a gesture is fast at all. */
    fun speedOf(vxDpPerMs: Float, vyDpPerMs: Float): Float =
        sqrt(vxDpPerMs * vxDpPerMs + vyDpPerMs * vyDpPerMs)
}
