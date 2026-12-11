package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ConnectionMode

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

    /** Keep the configured endpoint before startup and after stop; use the allocated core port for a live session. */
    fun sessionSocksPort(configuredPort: Int, activeCorePort: Int, sessionLive: Boolean): Int =
        if (sessionLive && activeCorePort in 1..65_535) activeCorePort else configuredPort
}
