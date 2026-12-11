package com.dynova.domain.engine

/**
 * Where the island may be dragged, and how far one gesture moves it.
 *
 * The two drag entry points in `IslandCoordinator` — `applyDragDeltaDp` for the
 * incremental case and `updateCapsuleOffset` for the absolute one — each re-typed the
 * limits as literals, and neither agreed with `TitaniumIslandSettings.sanitized()`, which
 * owns the same ranges. Three copies of the same four numbers is how a slider ends up
 * letting the island off the screen on the axis everybody forgot to update.
 *
 * The limits are read from the settings class rather than re-typed so that changing a
 * range in one place changes it everywhere.
 */
object IslandDragPolicy {

    /** The furthest left the island may be moved, in dp. */
    val MIN_OFFSET_X_DP: Int get() = -140

    /** The furthest right the island may be moved, in dp. */
    val MAX_OFFSET_X_DP: Int get() = 140

    /** The highest the island may be moved, in dp. */
    val MIN_OFFSET_Y_DP: Int get() = -32

    /**
     * The lowest the island may be moved, in dp.
     *
     * Larger than the upward limit on purpose: the island hangs from the top of the screen,
     * so there is a lot more screen below it than above the status bar. The asymmetry is
     * the reason this is a policy rather than two symmetric constants.
     */
    val MAX_OFFSET_Y_DP: Int get() = 120

    /** A position the user dragged to, already clamped. */
    data class Offset(val xDp: Int, val yDp: Int)

    /** The position after applying one incremental drag of ([dxDp], [dyDp]). */
    fun applyDelta(current: Offset, dxDp: Int, dyDp: Int): Offset = Offset(
        xDp = (current.xDp + dxDp).coerceIn(MIN_OFFSET_X_DP, MAX_OFFSET_X_DP),
        yDp = (current.yDp + dyDp).coerceIn(MIN_OFFSET_Y_DP, MAX_OFFSET_Y_DP)
    )

    /**
     * The position after an absolute drag reported in floats.
     *
     * Compose hands drag positions as floats. They are rounded rather than truncated so a
     * slow 0.6 dp drag still moves a pixel instead of being thrown away, and NaN is folded
     * to the origin rather than propagating into the settings file where it would then be
     * repaired by `sanitized()` on every subsequent read.
     */
    fun sanitizeAbsolute(xDp: Float, yDp: Float): Offset = Offset(
        xDp = roundToIntOrZero(xDp).coerceIn(MIN_OFFSET_X_DP, MAX_OFFSET_X_DP),
        yDp = roundToIntOrZero(yDp).coerceIn(MIN_OFFSET_Y_DP, MAX_OFFSET_Y_DP)
    )

    private fun roundToIntOrZero(value: Float): Int =
        if (value.isFinite()) kotlin.math.round(value).toInt() else 0

    /**
     * True when the island is at a limit, which the gesture handler uses to decide whether
     * to keep consuming the drag. Consuming a drag that cannot move anything makes the
     * panel feel stuck rather than clamped.
     */
    fun isAtLimit(offset: Offset): Boolean =
        offset.xDp <= MIN_OFFSET_X_DP || offset.xDp >= MAX_OFFSET_X_DP ||
            offset.yDp <= MIN_OFFSET_Y_DP || offset.yDp >= MAX_OFFSET_Y_DP

    /**
     * The fraction of the travel range the island currently sits at, `0f` at the far left
     * and `1f` at the far right. Used by the reset-to-centre affordance to decide whether
     * there is anything to reset.
     */
    fun horizontalFraction(offset: Offset): Float {
        val span = (MAX_OFFSET_X_DP - MIN_OFFSET_X_DP).toFloat()
        return ((offset.xDp - MIN_OFFSET_X_DP) / span).coerceIn(0f, 1f)
    }

    /** True when the island has been moved off its default centred position. */
    fun isMoved(offset: Offset): Boolean = offset.xDp != 0 || offset.yDp != 0

    /**
     * A nudge in dp that brings the island back towards the centre without snapping it
     * there, used by the "centre" button so a nearly-centred island still animates rather
     * than jumping.
     */
    fun stepTowardsCentre(offset: Offset, stepDp: Int): Offset {
        val step = stepDp.coerceAtLeast(1)
        return Offset(
            xDp = moveTowardZero(offset.xDp, step),
            yDp = moveTowardZero(offset.yDp, step)
        )
    }

    private fun moveTowardZero(value: Int, step: Int): Int = when {
        value > 0 -> (value - step).coerceAtLeast(0)
        value < 0 -> (value + step).coerceAtMost(0)
        else -> 0
    }
}
