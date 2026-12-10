package io.github.immaghzbad.aetherst.core

/**
 * Psiphon readiness derived from the Psiphon Tunnel Core 2.x HostService notices.
 *
 * The core reports a `Tunnels` notice with count 0 through `onConnecting` when there are no established
 * tunnels, including an unexpected disconnect. The SOCKS listener is reported separately, so a connected
 * notice without a confirmed listener is not enough to route app traffic through a local port.
 */
internal class PsiphonTunnelState(private val probeTtlMs: Long) {
    @Volatile private var running = false
    @Volatile private var tunnelConnected = false
    @Volatile private var socksPort = 0
    @Volatile private var socksListenerReady = false
    @Volatile private var socksPortConflict = false
    @Volatile private var probeOkAt = 0L
    @Volatile private var readySince = 0L
    @Volatile private var connectionEpoch = 0L

    @Synchronized
    fun beginRun() {
        connectionEpoch++
        running = true
        tunnelConnected = false
        socksPort = 0
        socksListenerReady = false
        socksPortConflict = false
        probeOkAt = 0L
        readySince = 0L
    }

    @Synchronized
    fun onSocksListener(port: Int, now: Long = System.currentTimeMillis()): Boolean {
        if (!running || port !in 1..65_535) return false
        socksPort = port
        socksListenerReady = true
        socksPortConflict = false
        if (tunnelConnected || hasFreshProbe(now)) markReady(now)
        return true
    }

    @Synchronized
    fun onSocksPortConflict() {
        if (!running) return
        connectionEpoch++
        tunnelConnected = false
        socksPort = 0
        socksListenerReady = false
        socksPortConflict = true
        probeOkAt = 0L
        readySince = 0L
    }

    /** `Tunnels(count = 0)` is the SDK's documented disconnected/reconnecting signal. */
    @Synchronized
    fun onConnecting() {
        if (!running) return
        connectionEpoch++
        tunnelConnected = false
        probeOkAt = 0L
        readySince = 0L
    }

    @Synchronized
    fun onConnected(now: Long = System.currentTimeMillis()) {
        if (!running) return
        tunnelConnected = true
        if (socksListenerReady) markReady(now)
    }

    /** `Exiting` means tunnel-core is about to stop, not merely that it is reconnecting. */
    @Synchronized
    fun onExiting() {
        connectionEpoch++
        running = false
        tunnelConnected = false
        socksPort = 0
        socksListenerReady = false
        socksPortConflict = false
        probeOkAt = 0L
        readySince = 0L
    }

    @Synchronized
    fun stop() {
        onExiting()
    }

    @Synchronized
    fun probeEpoch(): Long = connectionEpoch

    @Synchronized
    fun onProbeSucceeded(expectedEpoch: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (!running || !socksListenerReady || expectedEpoch != connectionEpoch) return false
        probeOkAt = now
        markReady(now)
        return true
    }

    @Synchronized
    fun isRunning(): Boolean = running

    @Synchronized
    fun hasSocksListener(): Boolean = running && socksListenerReady && socksPort in 1..65_535

    @Synchronized
    fun hasSocksPortConflict(): Boolean = socksPortConflict

    @Synchronized
    fun socksPort(): Int = socksPort.takeIf { hasSocksListener() } ?: 0

    @Synchronized
    fun isConnected(now: Long = System.currentTimeMillis()): Boolean =
        running && socksListenerReady && socksPort in 1..65_535 &&
            (tunnelConnected || hasFreshProbe(now))

    @Synchronized
    fun stableFor(graceMs: Long, now: Long = System.currentTimeMillis()): Boolean =
        isConnected(now) && readySince != 0L && now >= readySince && now - readySince >= graceMs

    private fun hasFreshProbe(now: Long): Boolean =
        probeOkAt > 0L && now >= probeOkAt && now - probeOkAt < probeTtlMs

    private fun markReady(now: Long) {
        if (readySince == 0L) readySince = now.takeIf { it > 0L } ?: 1L
    }
}
