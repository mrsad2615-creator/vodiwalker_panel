package io.github.immaghzbad.aetherst.core

/**
 * Decisions for a slow or faded live link. Kept as pure functions so the edge cases from the device log can be
 * exercised in local unit tests without a VPN, Android service, or network.
 *
 * In the 1.18.10 device log the live path alternated between no response and 996-2739 ms; one measured chain sample
 * was only 358 kbit/s. A small request that eventually answers is not evidence that the path is useful: a sustained
 * slow reply or a measured sub-500-kbit/s path starts a bounded search, but it is replaced only by a measured,
 * materially faster candidate.
 */
object LinkJudgement {
    /** The heartbeat waits about three times the last RTT, bounded so it tolerates Iranian mobile jitter. */
    const val HEARTBEAT_BASE_RTT_MS = 1_500
    const val HEARTBEAT_MAX_RTT_MS = 4_000
    const val HEARTBEAT_MIN_SEC = 4
    const val HEARTBEAT_MAX_SEC = 12

    /** Search only after two consecutive slow replies; a single burst is not enough to move the tunnel. */
    const val SLOW_RTT_STREAK_REQUIRED = 2
    const val SLOW_RECHECK_COOLDOWN_MS = 60_000L
    const val RECOVERY_GOOD_STREAK_REQUIRED = 2
    /** A rising RTT trend is only actionable after several fresh samples and a material baseline-relative increase. */
    const val RTT_TREND_MIN_SAMPLES = 5
    const val RTT_TREND_MIN_RISE_MS = 250
    const val RTT_TREND_MIN_RISE_FACTOR = 1.5f
    const val RTT_TREND_MIN_SLOPE_MS_PER_TICK = 50f
    const val RTT_TREND_RECHECK_COOLDOWN_MS = 90_000L
    /** Passive app-throughput sampling: trigger only on sustained real user traffic, never on an idle session. */
    const val LOW_TRAFFIC_ACTIVE_BPS = 20_000L
    const val LOW_TRAFFIC_MAX_BPS = 62_500L // 500 kbit/s
    const val LOW_TRAFFIC_STREAK_REQUIRED = 2
    const val LOW_TRAFFIC_RECHECK_COOLDOWN_MS = 5 * 60_000L

    /** Retry a failed degraded-link search soon, then back off gently without waiting more than a minute. */
    const val FADED_RETRY_BASE_SEC = 20
    const val FADED_RETRY_CAP_SEC = 60

    /** At or above this RTT, the path is considered too slow for the user's interactive tunnel. */
    const val WEAK_RTT_MS = 1_500
    /** A measured path below this throughput is not useful enough to keep as the primary road. */
    const val WEAK_KBPS = 500
    /** A candidate must itself deliver at least this much, and beat the weak live path by 20%. */
    const val USABLE_KBPS = 400
    const val MIN_REPLACEMENT_SPEED_FACTOR = 1.20f

    /** A recovery probe this strong is decisive enough to end a concurrent wave early. */
    const val DECISIVE_RECOVERY_MAX_RTT_MS = 1_000
    const val DECISIVE_RECOVERY_MIN_KBPS = 2_000
    const val DECISIVE_RECOVERY_SCORE = 0.62f

    /**
     * Seconds the heartbeat waits for one answer: three times the last RTT, within the bounds above
     * (1.5 s -> 4 s; 2.7 s -> 8 s; 4 s or more -> 12 s). A reply inside that window is slow, not silent.
     */
    fun heartbeatTimeoutSec(lastRttMs: Int): Int =
        (lastRttMs.coerceIn(HEARTBEAT_BASE_RTT_MS, HEARTBEAT_MAX_RTT_MS) * 3 / 1000)
            .coerceIn(HEARTBEAT_MIN_SEC, HEARTBEAT_MAX_SEC)

    /** A live link that misses the 1.5 s / 500 kbit/s floor is weak; -1 throughput alone means unmeasured. */
    fun weak(latencyMs: Int, kbps: Int): Boolean =
        latencyMs < 0 || latencyMs >= WEAK_RTT_MS || (kbps > 0 && kbps < WEAK_KBPS)

    /** A pre-connect route at/above the interactive RTT ceiling cannot be promoted, so don't pay for its download. */
    fun hasUsableLatency(latencyMs: Int): Boolean = latencyMs in 0 until WEAK_RTT_MS

    /**
     * One independent download may recover a route only when there is positive evidence the current path is unusable:
     * it has gone silent, or its own successful measurement violates the existing RTT / throughput floor. A failed
     * or incomplete current measurement is unknown, not proof of degradation, and keeps the normal two-sample bar.
     */
    fun singleSampleRecoveryAllowed(
        silent: Boolean,
        currentMeasurementAnswered: Boolean,
        latencyMs: Int,
        kbps: Int,
    ): Boolean = silent || (
        currentMeasurementAnswered &&
            (latencyMs >= WEAK_RTT_MS || (kbps > 0 && kbps < WEAK_KBPS))
        )

    /**
     * May the agent move off the current link? A truly silent link may be left immediately; an answering one only
     * when a heartbeat, measured user-throughput drop, enabled scheduled check, or sustained RTT trend authorized a
     * search and its own measured path confirms it is weak.
     */
    fun replaceable(silent: Boolean, searchAuthorized: Boolean, linkMeasuredWeak: Boolean): Boolean =
        silent || (searchAuthorized && linkMeasuredWeak)

    /**
     * A Psiphon bridge is a last-resort route change, not an automatic consequence of every weak measurement.
     * It requires the explicitly selected Psiphon chain, dual-layer recovery, and last-resort permission; a
     * still-answering weak core additionally needs smart-chain egress. The controller rechecks the selected provider and recovery toggles.
     */
    fun shouldAttemptConfiguredPsiphonFallback(
        silent: Boolean,
        replaceable: Boolean,
        selectedPsiphonChain: Boolean,
        dualLayerEnabled: Boolean,
        smartChainEgress: Boolean,
        lastResortFallback: Boolean,
    ): Boolean = selectedPsiphonChain && dualLayerEnabled && lastResortFallback && replaceable && (silent || smartChainEgress)

    fun slowRttRequiresSearch(consecutiveSlowReplies: Int): Boolean =
        consecutiveSlowReplies >= SLOW_RTT_STREAK_REQUIRED

    /**
     * A sustained, material RTT rise can authorize a light route comparison before the absolute slow-RTT alarm
     * fires. The scout still switches only if a measured candidate clears its utility and throughput margins.
     */
    fun risingRttRequiresSearch(
        baselineRttMs: Int,
        currentRttMs: Int,
        slopeMsPerTick: Float,
        samples: Int,
        elapsedSinceLastSearchMs: Long = Long.MAX_VALUE,
    ): Boolean {
        if (baselineRttMs <= 0 || currentRttMs <= 0 || samples < RTT_TREND_MIN_SAMPLES ||
            elapsedSinceLastSearchMs < RTT_TREND_RECHECK_COOLDOWN_MS
        ) return false
        val riseMs = currentRttMs - baselineRttMs
        return riseMs >= RTT_TREND_MIN_RISE_MS &&
            currentRttMs.toFloat() >= baselineRttMs * RTT_TREND_MIN_RISE_FACTOR &&
            slopeMsPerTick >= RTT_TREND_MIN_SLOPE_MS_PER_TICK
    }

    fun userDownloadIsSlow(bps: Long): Boolean =
        bps >= LOW_TRAFFIC_ACTIVE_BPS && bps < LOW_TRAFFIC_MAX_BPS

    fun slowUserDownloadRequiresSearch(consecutiveSlowSamples: Int): Boolean =
        consecutiveSlowSamples >= LOW_TRAFFIC_STREAK_REQUIRED

    /** 20, 40, then at most 60 seconds: quicker recovery retries without an aggressive retry storm. */
    fun fadedRetrySeconds(retries: Int): Int =
        (FADED_RETRY_BASE_SEC shl (retries - 1).coerceIn(0, 4)).coerceAtMost(FADED_RETRY_CAP_SEC)

    /**
     * A route is promotable only after a real download measurement clears the interactive-latency and minimum-speed
     * floors. A latency-only response (including a probe deliberately gated before downloading) is not switch evidence.
     */
    fun hasUsableDataPlane(latencyMs: Int, kbps: Int): Boolean =
        hasUsableLatency(latencyMs) && kbps >= USABLE_KBPS

    /**
     * A weak link is replaced only by a measured path under the weak-RTT ceiling with a real speed gain. The
     * score/reliability judgement in LinkIntelligence applies an additional confidence and stability margin.
     */
    fun candidateCanReplaceWeakLink(currentKbps: Int, candidateLatencyMs: Int, candidateKbps: Int): Boolean {
        if (!hasUsableDataPlane(candidateLatencyMs, candidateKbps)) return false
        val current = currentKbps.coerceAtLeast(0)
        return candidateKbps.toFloat() >= current * MIN_REPLACEMENT_SPEED_FACTOR
    }

    /**
     * Degraded recovery compares the whole small wave unless a route is already clearly strong; this keeps a merely
     * passable first responder from winning over a faster route that finishes moments later.
     */
    fun decisiveRecoveryCandidate(latencyMs: Int, kbps: Int, score: Float): Boolean =
        latencyMs in 0 until DECISIVE_RECOVERY_MAX_RTT_MS &&
            kbps >= DECISIVE_RECOVERY_MIN_KBPS &&
            score >= DECISIVE_RECOVERY_SCORE
}
