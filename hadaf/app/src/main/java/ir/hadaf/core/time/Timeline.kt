package ir.hadaf.core.time

/**
 * The ordered list of moments that a session records.
 *
 * Every raw event stores an offset from [sessionStartNanos] instead of an absolute timestamp.
 * Offsets stay valid when a session is exported, and they cannot be reinterpreted as wall-clock
 * dates. See docs/MEASUREMENT_SPECIFICATION.md, section "Raw event schema".
 */
class Timeline(private val clock: MonotonicClock) {
    private var startNanos: Long = clock.nowNanos()
    private var lastSeenNanos: Long = startNanos

    /** Restarts the origin. Call once, when the session enters the running state. */
    fun reset() {
        startNanos = clock.nowNanos()
        lastSeenNanos = startNanos
    }

    /**
     * Returns the offset of the current instant from the session origin, in microseconds.
     *
     * A value that is smaller than the previous value is a clock anomaly. The method clamps the
     * offset to the previous value and reports it through [lastAnomalyDetected] so that the
     * runtime can mark the trial instead of silently producing a negative duration.
     */
    fun markMicros(): Long {
        val now = clock.nowNanos()
        if (now < lastSeenNanos) {
            lastAnomalyDetected = true
            return (lastSeenNanos - startNanos) / 1_000L
        }
        lastSeenNanos = now
        return (now - startNanos) / 1_000L
    }

    /** Elapsed session time in milliseconds, measured from the origin. */
    fun elapsedMillis(): Long = (lastSeenNanos - startNanos) / 1_000_000L

    var lastAnomalyDetected: Boolean = false
        private set
}
