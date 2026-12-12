package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ConnectionMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus

/** Small, pure decisions shared by the connection lifecycle and its regression tests. */
internal object ConnectionStartPolicy {
    /** Keep a same-config warm core or an already queued start; don't cancel/relaunch while its port check is pending. */
    fun keepPreWarm(sameConfig: Boolean, coreAlive: Boolean, startPending: Boolean): Boolean =
        sameConfig && (coreAlive || startPending)

    /** Without a SOCKS mux only tunnel mode can retarget its private engine to the measured core's allocated port. */
    fun canAdoptMeasuredCoreWithoutMux(connectionMode: ConnectionMode): Boolean =
        connectionMode == ConnectionMode.TUNNEL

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

    /** A direct core is a usable Psiphon underlay only after its data plane or SOCKS listener is ready. */
    fun isSelectedChainUnderlayReady(status: ConnectionStatus): Boolean =
        status == ConnectionStatus.DATAPLANE_VALIDATED ||
            status == ConnectionStatus.SOCKS_READY ||
            status == ConnectionStatus.RUNNING

    /** A live recovery bridge requires the selected provider, enabled dual-layer recovery, and last-resort permission. */
    fun mayStartSelectedPsiphonBridge(
        selectedPsiphonChain: Boolean,
        dualLayerEnabled: Boolean,
        lastResortFallbackEnabled: Boolean,
    ): Boolean = selectedPsiphonChain && dualLayerEnabled && lastResortFallbackEnabled

    /** Keep the configured endpoint before startup and after stop; use the allocated core port for a live session. */
    fun sessionSocksPort(configuredPort: Int, activeCorePort: Int, sessionLive: Boolean): Int =
        if (sessionLive && activeCorePort in 1..65_535) activeCorePort else configuredPort
}
