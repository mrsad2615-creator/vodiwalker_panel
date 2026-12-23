package io.github.immaghzbad.aetherst.core

/**
 * Pure route-quality helpers used by the Scout and its unit tests. Live quality samples may inform a comparison,
 * but they never authorize one: only the selected 30/60-minute schedule does that.
 */
object LinkJudgement {
    /** Heartbeat waits about three times the last RTT, bounded for high-jitter networks. */
    const val HEARTBEAT_BASE_RTT_MS = 1_500
    const val HEARTBEAT_MAX_RTT_MS = 4_000
    const val HEARTBEAT_MIN_SEC = 4
    const val HEARTBEAT_MAX_SEC = 12
    /** Healthy replies may clear a recovery notice, but never authorize a route search or handoff. */
    const val RECOVERY_GOOD_STREAK_REQUIRED = 2

    /** At or above this RTT, the path is considered too slow for the user's interactive tunnel. */
    const val WEAK_RTT_MS = 1_500
    /** A measured path below this throughput is not useful enough to keep as the primary road. */
    const val WEAK_KBPS = 500
    /** A candidate must deliver at least this much and beat the weak live path by 20%. */
    const val USABLE_KBPS = 400
    const val MIN_REPLACEMENT_SPEED_FACTOR = 1.20f

    /** A clearly better candidate can end the scheduled wave early. */
    const val DECISIVE_RECOVERY_MAX_RTT_MS = 1_000
    const val DECISIVE_RECOVERY_MIN_KBPS = 2_000
    const val DECISIVE_RECOVERY_SCORE = 0.62f

    /**
     * Seconds for a single heartbeat attempt: about three times the last RTT, within the bounds above
     * (1.5 s -> 4 s; 2.7 s -> 8 s; 4 s or more -> 12 s). Its result is diagnostic only.
     */
    fun heartbeatTimeoutSec(lastRttMs: Int): Int =
        (lastRttMs.coerceIn(HEARTBEAT_BASE_RTT_MS, HEARTBEAT_MAX_RTT_MS) * 3 / 1000)
            .coerceIn(HEARTBEAT_MIN_SEC, HEARTBEAT_MAX_SEC)

    /** A live measurement is weak; this value never starts a route search. */
    fun weak(latencyMs: Int, kbps: Int): Boolean =
        latencyMs < 0 || latencyMs >= WEAK_RTT_MS || (kbps > 0 && kbps < WEAK_KBPS)

    /** A pre-connect route at/above the interactive RTT ceiling cannot be promoted. */
    fun hasUsableLatency(latencyMs: Int): Boolean = latencyMs in 0 until WEAK_RTT_MS

    /**
     * A due check may use one independent throughput sample only when its own live measurement positively confirms
     * that the current route is weak. Silence or an incomplete measurement is uncertainty, not proof of weakness.
     */
    fun singleSampleScheduledHandoffAllowed(
        currentMeasurementAnswered: Boolean,
        latencyMs: Int,
        kbps: Int,
    ): Boolean = currentMeasurementAnswered &&
        (latencyMs >= WEAK_RTT_MS || (kbps > 0 && kbps < WEAK_KBPS))

    /** Search is due only when the user enabled the feature and its selected interval elapsed. */
    fun scheduledSearchDue(bestConnectionEnabled: Boolean, elapsedSeconds: Long, intervalMinutes: Int): Boolean =
        bestConnectionEnabled && elapsedSeconds >= intervalMinutes.coerceIn(30, 60) * 60L

    /** No ping, failure, throughput, RTT, or Turbo state is an alternate route-search trigger. */
    fun mayRunSearch(scheduledSearch: Boolean): Boolean = scheduledSearch

    /** Only a scheduled comparison may hand off to a different route. */
    fun replaceable(scheduledSearch: Boolean): Boolean = scheduledSearch

    /**
     * A route is promotable only after a real download measurement clears both the latency and minimum-speed floors.
     */
    fun hasUsableDataPlane(latencyMs: Int, kbps: Int): Boolean =
        hasUsableLatency(latencyMs) && kbps >= USABLE_KBPS

    /** A weak path needs a real, materially faster measured replacement. */
    fun candidateCanReplaceWeakLink(currentKbps: Int, candidateLatencyMs: Int, candidateKbps: Int): Boolean {
        if (!hasUsableDataPlane(candidateLatencyMs, candidateKbps)) return false
        val current = currentKbps.coerceAtLeast(0)
        return candidateKbps.toFloat() >= current * MIN_REPLACEMENT_SPEED_FACTOR
    }

    /** Only an already decisive candidate may end a scheduled comparison wave early. */
    fun decisiveBetterCandidate(latencyMs: Int, kbps: Int, score: Float): Boolean =
        latencyMs in 0 until DECISIVE_RECOVERY_MAX_RTT_MS &&
            kbps >= DECISIVE_RECOVERY_MIN_KBPS &&
            score >= DECISIVE_RECOVERY_SCORE
}
