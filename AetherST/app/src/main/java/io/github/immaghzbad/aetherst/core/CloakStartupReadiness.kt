package io.github.immaghzbad.aetherst.core

/** Waits for the JNI worker to report a bound, listening local socket before routing traffic to it. */
internal object CloakStartupReadiness {
    const val IDLE = -2
    const val FAILED = -1
    const val PENDING = 0
    const val READY = 1

    fun awaitReady(
        timeoutMs: Long,
        isCurrent: () -> Boolean,
        startupStatus: () -> Int,
        nowNanos: () -> Long = System::nanoTime,
        sleepMillis: (Long) -> Unit = { Thread.sleep(it) },
    ): Boolean {
        val timeoutNanos = timeoutMs.coerceAtLeast(0L) * NANOS_PER_MILLI
        val startedAt = nowNanos()
        while (isCurrent()) {
            when (startupStatus()) {
                READY -> return true
                PENDING -> Unit
                else -> return false
            }

            val remainingNanos = timeoutNanos - (nowNanos() - startedAt)
            if (remainingNanos <= 0L) return false
            val remainingMs = (remainingNanos / NANOS_PER_MILLI).coerceAtLeast(1L)
            try {
                sleepMillis(minOf(POLL_INTERVAL_MS, remainingMs))
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return false
    }

    private const val POLL_INTERVAL_MS = 25L
    private const val NANOS_PER_MILLI = 1_000_000L
}
