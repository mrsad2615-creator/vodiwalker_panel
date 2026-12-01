package ir.hadaf.core.time

import android.os.SystemClock

/**
 * The production time source.
 *
 * [SystemClock.elapsedRealtimeNanos] is monotonic and counts time in deep sleep, which is what a
 * training session needs. [SystemClock.uptimeMillis] stops in deep sleep and would under-report a
 * session that spans a screen lock. [System.currentTimeMillis] can jump when the network corrects
 * the clock, so it is never used for measurement.
 */
class AndroidMonotonicClock : MonotonicClock {
    override fun nowNanos(): Long = SystemClock.elapsedRealtimeNanos()
}

/** Wall-clock time, used only for display and for record ordering. Never for a duration. */
object WallClock {
    fun nowEpochMillis(): Long = System.currentTimeMillis()
}
