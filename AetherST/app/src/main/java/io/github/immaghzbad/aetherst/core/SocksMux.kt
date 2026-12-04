package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.data.LogRepository
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local TCP forwarder that owns the port the tunnel engine dials (the configured SOCKS port).
 *
 * The cores themselves listen on neighbouring ports and the mux copies every accepted
 * connection to whichever core is current. A link switch then becomes: start the new core on
 * the other port, verify it, flip the upstream here, retire the old core after a grace period.
 * New flows go straight to the new core, flows already open keep flowing through the old one
 * until they finish — nothing is dropped.
 *
 * Plain byte copying, no protocol awareness: the SOCKS5 handshake between HEV and the core
 * passes through untouched. UDP associate relays are addressed directly by the core's reply,
 * so they bypass the mux exactly as they would without it.
 */
class SocksMux(private val listenHost: String, val listenPort: Int) {

    private val upstreamPort = AtomicInteger(0)
    private val clients: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val upstreams: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    /** Core port of every open flow, so a retired core is stopped only once its last flow is gone. */
    private val flowPorts = ConcurrentHashMap<Socket, Int>()

    @Volatile
    private var server: ServerSocket? = null
    private var pool: ExecutorService? = null

    val isActive: Boolean get() = server?.isClosed == false

    fun currentUpstreamPort(): Int = upstreamPort.get()

    /** Flows still open on the core listening on [port]. */
    fun flowsOn(port: Int): Int = flowPorts.values.count { it == port }

    fun start(initialUpstreamPort: Int) {
        upstreamPort.set(initialUpstreamPort)
        val s = ServerSocket()
        s.reuseAddress = true
        s.bind(InetSocketAddress(listenHost, listenPort), 128)
        server = s
        val p = Executors.newCachedThreadPool(DaemonThreads("socks-mux"))
        pool = p
        val t = Thread({
            while (!s.isClosed) {
                val client = try {
                    s.accept()
                } catch (_: IOException) {
                    break
                }
                try {
                    client.tcpNoDelay = true
                } catch (_: SocketException) {
                }
                clients.add(client)
                try {
                    p.execute { handle(client) }
                } catch (_: Exception) {
                    clients.remove(client)
                    runCatching { client.close() }
                }
            }
        }, "socks-mux-accept")
        t.isDaemon = true
        t.priority = Thread.NORM_PRIORITY + 1
        t.start()
        LogRepository.i("[Mux] listening on $listenHost:$listenPort -> 127.0.0.1:$initialUpstreamPort")
    }

    /** New flows go to [port]; flows already established keep their core. */
    fun setUpstream(port: Int) {
        upstreamPort.set(port)
        LogRepository.i("[Mux] upstream -> 127.0.0.1:$port (open flows keep their core)")
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        for (c in clients) runCatching { c.close() }
        for (u in upstreams) runCatching { u.close() }
        clients.clear()
        upstreams.clear()
        flowPorts.clear()
        pool?.shutdownNow()
        pool = null
        LogRepository.i("[Mux] stopped")
    }

    private fun handle(client: Socket) {
        val port = upstreamPort.get()
        val upstream = Socket()
        try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress("127.0.0.1", port), CONNECT_TIMEOUT_MS)
        } catch (_: IOException) {
            clients.remove(client)
            runCatching { client.close() }
            return
        }
        upstreams.add(upstream)
        flowPorts[upstream] = port
        val remaining = AtomicInteger(2)
        val done: () -> Unit = {
            if (remaining.decrementAndGet() == 0) {
                clients.remove(client)
                upstreams.remove(upstream)
                flowPorts.remove(upstream)
                runCatching { client.close() }
                runCatching { upstream.close() }
            }
        }
        val p = pool
        if (p == null) {
            clients.remove(client)
            upstreams.remove(upstream)
            flowPorts.remove(upstream)
            runCatching { client.close() }
            runCatching { upstream.close() }
            return
        }
        p.execute { pump(from = client, to = upstream, done = done) }
        p.execute { pump(from = upstream, to = client, done = done) }
    }

    private fun pump(from: Socket, to: Socket, done: () -> Unit) {
        try {
            val input = from.getInputStream()
            val output = to.getOutputStream()
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (n == 0) continue
                output.write(buffer, 0, n)
                output.flush()
            }
        } catch (_: Throwable) {
            // Socket closed by either end — the finally block tears the pair down.
        } finally {
            runCatching { to.shutdownOutput() }
            runCatching { from.shutdownInput() }
            done()
        }
    }

    private class DaemonThreads(private val name: String) : ThreadFactory {
        private val n = AtomicInteger(0)
        override fun newThread(r: Runnable): Thread {
            val t = Thread(r, "$name-${n.incrementAndGet()}")
            t.isDaemon = true
            return t
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        const val BUFFER_SIZE = 64 * 1024
    }
}
