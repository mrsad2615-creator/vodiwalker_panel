package io.github.immaghzbad.aetherst.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.ServerSocket

/** TCP port checks based on whether a listener can actually bind, not only whether a connect succeeds. */
internal object LocalPortAvailability {
    fun canBind(host: String, port: Int): Boolean {
        if (port !in 1..65_535) return false
        return runCatching {
            ServerSocket().use { server ->
                // SO_REUSEADDR must match the cores and SocksMux, which bind with it. Without it, a port whose
                // previous connections are still in TIME_WAIT (no listener left) looks occupied for ~60 s, so every
                // scout probe slot and the core's own preflight report "still occupied" even though the core could
                // bind. On Linux/Android a live listener still blocks a reuse-enabled bind, so this check stays strict.
                server.reuseAddress = true
                val normalizedHost = host.removeSurrounding("[", "]")
                val address = if (normalizedHost.isBlank() || normalizedHost == "0.0.0.0") {
                    InetSocketAddress(port)
                } else {
                    InetSocketAddress(normalizedHost, port)
                }
                server.bind(address, 1)
            }
            true
        }.getOrDefault(false)
    }

    /** Every local listener a session core needs before it can start accepting traffic. */
    fun requiredCoreListenerPorts(socksPort: Int, httpProxyEnabled: Boolean, httpProxyPort: Int): List<Int> =
        buildList {
            add(socksPort)
            if (httpProxyEnabled) add(httpProxyPort)
        }.distinct()

    suspend fun awaitBindable(
        host: String,
        ports: Collection<Int>,
        timeoutMs: Long,
        pollMs: Long = 100L,
    ): Boolean {
        if (ports.any { it !in 1..65_535 }) return false
        val distinctPorts = ports.distinct()
        if (distinctPorts.isEmpty()) return true
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(0L)
        while (true) {
            val available = withContext(Dispatchers.IO) {
                distinctPorts.all { canBind(host, it) }
            }
            if (available) return true
            if (System.currentTimeMillis() >= deadline) return false
            delay(pollMs.coerceAtLeast(1L))
        }
    }

    suspend fun unavailablePorts(host: String, ports: Collection<Int>): List<Int> = withContext(Dispatchers.IO) {
        ports.distinct().filterNot { canBind(host, it) }
    }

    suspend fun bindablePorts(host: String, ports: Collection<Int>): List<Int> = withContext(Dispatchers.IO) {
        ports.distinct().filter { canBind(host, it) }
    }

    /** Keep a probe SOCKS port only when both it and its paired HTTP listener can bind. */
    suspend fun bindablePortPairs(host: String, ports: Collection<Int>, companionOffset: Int): List<Int> = withContext(Dispatchers.IO) {
        ports.distinct().filter { port ->
            val companionPort = port + companionOffset
            port in 1..65_535 && companionPort in 1..65_535 && canBind(host, port) && canBind(host, companionPort)
        }
    }
}
