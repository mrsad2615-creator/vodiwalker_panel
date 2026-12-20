package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ChainProvider
import io.github.immaghzbad.aetherst.shared.model.ConnectionMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus

/** Small, pure decisions shared by the connection lifecycle and its regression tests. */
internal object ConnectionStartPolicy {
    /** App-open discovery is disconnected-only; transient startup/reconnect states are never eligible. */
    fun isDisconnectedForAppOpenScan(status: ConnectionStatus): Boolean =
        status == ConnectionStatus.STOPPED || status == ConnectionStatus.ERROR || status == ConnectionStatus.FAILED

    /** A STOPPED status can still conceal a cancelled, partially-started attempt whose resources need teardown. */
    fun maySkipStopTeardown(status: ConnectionStatus, hasOwnedAttempt: Boolean): Boolean =
        status == ConnectionStatus.STOPPED && !hasOwnedAttempt

    /** Keep a same-config warm core or an already queued start; don't cancel/relaunch while its port check is pending. */
    fun keepPreWarm(sameConfig: Boolean, coreAlive: Boolean, startPending: Boolean): Boolean =
        sameConfig && (coreAlive || startPending)

    /** A private Android tunnel can be atomically retargeted to a measured core or an alternate local mux port. */
    fun canRetargetTunnelEngine(connectionMode: ConnectionMode): Boolean =
        connectionMode == ConnectionMode.TUNNEL

    /** Without a SOCKS mux only tunnel mode can retarget its private engine to the measured core's allocated port. */
    fun canAdoptMeasuredCoreWithoutMux(connectionMode: ConnectionMode): Boolean =
        canRetargetTunnelEngine(connectionMode)

    /** A selected Psiphon chain may move its enforcement mux only when a private tunnel can be confirmed on it. */
    fun mayRebindSelectedPsiphonMux(selectedPsiphonChain: Boolean, connectionMode: ConnectionMode): Boolean =
        selectedPsiphonChain && canRetargetTunnelEngine(connectionMode)

    /** While a required chain is active, the TUN may target only the local socket owned by that mux. */
    fun isSafeRequiredMuxTarget(requiredMuxPort: Int, targetPort: Int, targetHostIsLocal: Boolean): Boolean =
        requiredMuxPort in 1..65_535 && targetPort == requiredMuxPort && targetHostIsLocal

    /** A mux is always a process-local listener; do not carry a configured remote SOCKS host onto its port. */
    fun sessionSocksHost(configuredHost: String, muxActive: Boolean): String =
        if (muxActive) "127.0.0.1" else configuredHost.takeIf { it.isNotBlank() } ?: "127.0.0.1"

    /**
     * A live route change without the SOCKS mux must not break an active chain unless a stable HTTP mux keeps
     * Psiphon's upstream attached; a direct TUNNEL can instead be atomically retargeted to the new core.
     */
    fun canSwitchWithoutSocksMux(
        connectionMode: ConnectionMode,
        chainActive: Boolean,
        stableHttpMux: Boolean,
    ): Boolean = connectionMode == ConnectionMode.TUNNEL && (!chainActive || stableHttpMux)

    /** A selected-chain retry survives temporary reconnect/validation states, but not a stopped or failed session. */
    fun shouldKeepSelectedChainRetry(status: ConnectionStatus): Boolean =
        when (status) {
            ConnectionStatus.STOPPED,
            ConnectionStatus.STOPPING,
            ConnectionStatus.ERROR,
            ConnectionStatus.FAILED -> false
            else -> true
        }

    /** Do not attempt to raise the chain until the controller has the live session back in RUNNING. */
    fun canAttemptSelectedChainRetry(status: ConnectionStatus): Boolean = status == ConnectionStatus.RUNNING

    /** SOCKS_READY follows DATAPLANE_VALIDATED when the listener log arrives later; both prove validation this run. */
    fun isDataPlaneValidated(status: ConnectionStatus): Boolean =
        status == ConnectionStatus.DATAPLANE_VALIDATED || status == ConnectionStatus.SOCKS_READY

    /** The short settle applies to either ready state; SOCKS_READY does not mean validation was skipped. */
    fun coreConnectSettleMs(status: ConnectionStatus): Long =
        if (isDataPlaneValidated(status)) 300L else 1_500L

    /** A direct core is a usable Psiphon underlay only after its data plane or SOCKS listener is ready. */
    fun isSelectedChainUnderlayReady(status: ConnectionStatus): Boolean =
        isDataPlaneValidated(status) || status == ConnectionStatus.RUNNING

    /** A scheduled route handoff may commit only while the existing session is live, not failed/reconnecting. */
    fun maySwitchScheduledRoute(status: ConnectionStatus): Boolean =
        status == ConnectionStatus.RUNNING || status == ConnectionStatus.TUN_ACTIVE

    /** A Psiphon toggle alone is not a selection when another provider owns the configured chain. */
    fun isPsiphonExplicitlySelected(psiphonEnabled: Boolean, chainProvider: ChainProvider): Boolean =
        psiphonEnabled && chainProvider == ChainProvider.PSIPHON

    /** Startup last-resort fallback is permitted only when the user selected Psiphon and enabled the fallback. */
    fun mayStartPsiphonLastResort(
        selectedPsiphonChain: Boolean,
        lastResortFallbackEnabled: Boolean,
    ): Boolean = selectedPsiphonChain && lastResortFallbackEnabled

    /** Disconnected app-open discovery retries on the same user-selected 30/60-minute cadence. */
    fun appOpenScanRetryDelayMs(intervalMinutes: Int): Long = intervalMinutes.coerceIn(30, 60) * 60_000L

    /** Remaining delay is always measured from the original failed scan, so a selection change updates its deadline. */
    fun appOpenScanRetryRemainingMs(intervalMinutes: Int, scheduledAtNanos: Long, nowNanos: Long): Long {
        val intervalNanos = appOpenScanRetryDelayMs(intervalMinutes) * 1_000_000L
        val elapsedNanos = (nowNanos - scheduledAtNanos).coerceAtLeast(0L)
        val remainingNanos = (intervalNanos - elapsedNanos).coerceAtLeast(0L)
        return (remainingNanos + 999_999L) / 1_000_000L
    }

    /** A network loss matters to the session only while reconnect is enabled and a live TUN session owns it. */
    fun shouldMarkReconnectingOnNetworkLoss(
        status: ConnectionStatus,
        smartReconnect: Boolean,
        userInitiatedStop: Boolean,
    ): Boolean = smartReconnect && !userInitiatedStop &&
        (status == ConnectionStatus.RUNNING || status == ConnectionStatus.TUN_ACTIVE)

    /** Use a fresh RTT hint when available; an unknown/failed hint must not delay Psiphon's initial start. */
    fun psiphonChainWaitSeconds(
        observedRttMs: Int,
        slowRttThresholdMs: Int,
        normalWaitSeconds: Int,
        slowWaitSeconds: Int,
    ): Int = if (observedRttMs >= slowRttThresholdMs) slowWaitSeconds else normalWaitSeconds

    /** Keep the configured endpoint before startup and after stop; use the allocated core port for a live session. */
    fun sessionSocksPort(configuredPort: Int, activeCorePort: Int, sessionLive: Boolean): Int =
        if (sessionLive && activeCorePort in 1..65_535) activeCorePort else configuredPort
}
