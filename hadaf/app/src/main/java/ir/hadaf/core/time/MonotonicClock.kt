package ir.hadaf.core.time

/**
 * A monotonic time source.
 *
 * HADAF never measures elapsed time with a wall clock. A wall clock can jump backwards when
 * the network time protocol corrects the device, or when the user changes the time zone.
 * A monotonic source cannot. See docs/MEASUREMENT_SPECIFICATION.md, section "Timing sources".
 *
 * The interface lives in the pure-Kotlin core so that every measurement unit test can inject
 * a deterministic implementation. The Android binding is in [AndroidMonotonicClock].
 */
fun interface MonotonicClock {
    /** Nanoseconds since an arbitrary fixed origin. The value never decreases. */
    fun nowNanos(): Long
}

/** A clock for unit tests. It advances only when the test calls [advanceMillis]. */
class ManualClock(private var nanos: Long = 0L) : MonotonicClock {
    override fun nowNanos(): Long = nanos

    fun advanceMillis(millis: Long) {
        require(millis >= 0L) { "A manual clock cannot move backwards. Requested: $millis ms." }
        nanos += millis * 1_000_000L
    }

    fun advanceNanos(amountNanos: Long) {
        require(amountNanos >= 0L) { "A manual clock cannot move backwards. Requested: $amountNanos ns." }
        nanos += amountNanos
    }
}

/**
 * Measures one interval with nanosecond resolution and reports it in milliseconds.
 *
 * The class is intentionally small. An exercise runtime owns one [Stopwatch] per trial, so a
 * dropped trial cannot contaminate the next measurement.
 */
class Stopwatch(private val clock: MonotonicClock) {
    private var startedAtNanos: Long = 0L
    private var stoppedAtNanos: Long = 0L
    private var running: Boolean = false

    fun start() {
        startedAtNanos = clock.nowNanos()
        stoppedAtNanos = 0L
        running = true
    }

    /** Stops the watch and returns the elapsed time in nanoseconds. */
    fun stop(): Long {
        if (!running) return 0L
        stoppedAtNanos = clock.nowNanos()
        running = false
        return elapsedNanos()
    }

    fun elapsedNanos(): Long = when {
        running -> clock.nowNanos() - startedAtNanos
        stoppedAtNanos > 0L -> stoppedAtNanos - startedAtNanos
        else -> 0L
    }

    fun elapsedMillis(): Long = elapsedNanos() / 1_000_000L

    val isRunning: Boolean get() = running
}

/** Converts a nanosecond duration to whole milliseconds without floating-point rounding. */
fun nanosToMillis(nanos: Long): Long = nanos / 1_000_000L

/** Converts a millisecond duration to seconds with three decimals of precision. */
fun millisToSeconds(millis: Long): Double = millis.toDouble() / 1000.0
