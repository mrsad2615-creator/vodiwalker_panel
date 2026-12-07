package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.data.LogRepository
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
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
 * Two modes, chosen per connection by whether a chain is up ([setChainUpstream]):
 *
 *  - No chain: plain byte copying, no protocol awareness. The SOCKS5 handshake between HEV and
 *    the core passes through untouched; UDP associate relays are addressed directly by the
 *    core's reply, so they bypass the mux exactly as they would without it.
 *  - Chain up (Psiphon over the core): the mux speaks SOCKS5 on both sides and routes every
 *    flow by its destination. Iranian destinations (the system direct list: names and networks)
 *    keep going to the session core, which sends them out through the real interface; everything
 *    else goes to the chain's SOCKS port. Before this the engine was restarted onto Psiphon
 *    whenever the chain came up or went, which dropped every open flow, and the core's Iran rules
 *    never saw a packet — an Iranian site left through the Psiphon exit country (1.17.0:
 *    "Iranian sites do not work at all"). The engine now stays on this port for the whole
 *    session: a chain change is one flip here, not a new engine.
 */
class SocksMux(private val listenHost: String, val listenPort: Int) {
    private val upstreamPort = AtomicInteger(0)
    /** SOCKS port of the chain (Psiphon) while it is up, 0 otherwise: see the class comment. */
    private val chainPort = AtomicInteger(0)
    /** Destination test for the chain split (host name or IP literal, the other null); null = no split. */
    @Volatile
    private var iranClassifier: ((String?, String?) -> Boolean)? = null
    private val clients: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val upstreams: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    /** Core port of every open flow, so a retired core is stopped only once its last flow is gone. */
    private val flowPorts = ConcurrentHashMap<Socket, Int>()

    @Volatile
    private var server: ServerSocket? = null
    private var pool: ExecutorService? = null

    val isActive: Boolean get() = server?.isClosed == false

    fun currentUpstreamPort(): Int = upstreamPort.get()

    /** True while flows are split between the chain and the core. */
    fun chainActive(): Boolean = chainPort.get() > 0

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

    /** The destination test that decides, while a chain is up, which flows stay on the core. */
    fun setIranClassifier(classifier: ((String?, String?) -> Boolean)?) {
        iranClassifier = classifier
    }

    /**
     * The chain's SOCKS port (Psiphon). While it is set, new flows are routed by destination:
     * Iranian ones to the core, the rest to the chain; open flows are left where they are.
     * 0 puts every new flow back on the core.
     */
    fun setChainUpstream(port: Int) {
        val before = chainPort.getAndSet(port)
        if (before == port) return
        if (port > 0) {
            LogRepository.i("[Mux] chain up: new flows split by destination -> 127.0.0.1:$port, Iranian destinations stay on the core 127.0.0.1:${upstreamPort.get()} (open flows untouched)")
        } else {
            LogRepository.i("[Mux] chain down: new flows back on the core 127.0.0.1:${upstreamPort.get()} (open flows untouched)")
        }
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

    private fun forget(client: Socket, upstream: Socket?) {
        clients.remove(client)
        if (upstream != null) {
            upstreams.remove(upstream)
            flowPorts.remove(upstream)
            runCatching { upstream.close() }
        }
        runCatching { client.close() }
    }

    private fun handle(client: Socket) {
        val chain = chainPort.get()
        if (chain == 0) pipe(client, upstreamPort.get()) else route(client, chain)
    }

    /** No chain: every byte is copied to the current core untouched. */
    private fun pipe(client: Socket, port: Int) {
        val upstream = connectUpstream(port)
        if (upstream == null) {
            forget(client, null)
            return
        }
        val p = pool
        if (p == null) {
            forget(client, upstream)
            return
        }
        val remaining = AtomicInteger(2)
        val done: () -> Unit = { if (remaining.decrementAndGet() == 0) forget(client, upstream) }
        p.execute { pump(client, upstream, done) }
        p.execute { pump(upstream, client, done) }
    }

    /**
     * Chain up: the SOCKS5 exchange with the engine is terminated here so the destination is known,
     * the flow is sent to the core or the chain by that destination, and from there on the bytes
     * are copied. A UDP associate is always forwarded to the chain (or to the core when the chain
     * is down): its relay address is answered to the engine, which sends its datagrams there directly.
     */
    private fun route(client: Socket, chain: Int) {
        val corePort = upstreamPort.get()
        val clientIn = DataInputStream(client.getInputStream())
        val clientOut = client.getOutputStream()
        var upstream: Socket? = null
        var handedOver = false
        try {
            // The engine speaks at once: a connection that says nothing is not a flow and must not hold a thread.
            runCatching { client.soTimeout = HANDSHAKE_TIMEOUT_MS }
            val version = clientIn.read()
            if (version != SOCKS5_VERSION) throw IOException("not SOCKS5 (version $version)")
            val methodCount = clientIn.read()
            if (methodCount <= 0) throw IOException("bad method count $methodCount")
            clientIn.readFully(ByteArray(methodCount))
            clientOut.write(SOCKS5_NO_AUTH)
            clientOut.flush()

            val head = ByteArray(4)
            clientIn.readFully(head)
            val command = head[1].toInt() and 0xFF
            val addressType = head[3].toInt() and 0xFF
            val address = readAddress(clientIn, addressType) ?: throw IOException("bad address type $addressType")
            val portBytes = ByteArray(2)
            clientIn.readFully(portBytes)

            // By destination: a name the engine resolved is a name; a name that is really an address is an address.
            val classifier = iranClassifier
            val literal = address.ip ?: address.host?.takeIf { isIpLiteral(it) }
            val name = if (literal == null) address.host else null
            val local = literal != null && isLocalLiteral(literal)
            val iranian = command == CMD_CONNECT && (local || (classifier != null && classifier(name, literal)))
            val target = if (iranian) corePort else chain
            var reply = negotiate(target, head, address, portBytes)
            // A chain with no UDP relay would otherwise leave every datagram with nothing: the core takes the
            // associate over, exactly as without a chain (its relay address is what the engine is handed).
            if (command == CMD_UDP_ASSOCIATE && target != corePort && reply?.ok != true) {
                reply?.let { dropUpstream(it.socket) }
                reply = negotiate(corePort, head, address, portBytes)
            }
            val verdict = reply ?: run {
                replyFailure(clientOut, REP_UNREACHABLE)
                return
            }
            upstream = verdict.socket
            val relayAddress = if (command == CMD_UDP_ASSOCIATE && verdict.address.isAny) loopbackFor(verdict.addressType) else verdict.address
            clientOut.write(verdict.head)
            clientOut.write(relayAddress.raw)
            clientOut.write(verdict.port)
            clientOut.flush()
            if (!verdict.ok) {
                // The upstream said no; the engine has the verdict, nothing more to carry.
                return
            }
            val p = pool
            if (p == null) throw IOException("mux stopped")
            // From here the flow may be idle as long as it likes.
            runCatching { client.soTimeout = 0 }
            handedOver = true
            val theUp = upstream
            val remaining = AtomicInteger(2)
            val done: () -> Unit = { if (remaining.decrementAndGet() == 0) forget(client, theUp) }
            p.execute { pump(client, verdict.socket, done) }
            p.execute { pump(verdict.socket, client, done) }
        } catch (e: IOException) {
            runCatching { replyFailure(clientOut, REP_FAILURE) }
        } catch (e: Exception) {
            LogRepository.d("[Mux] flow routing failed: ${e.javaClass.simpleName}: ${e.localizedMessage}")
        } finally {
            if (!handedOver) forget(client, upstream)
        }
    }

    /** An upstream's answer to the engine's request: the socket to pump, the verdict and the relay address. */
    private class Verdict(
        val socket: Socket,
        val head: ByteArray,
        val address: WireAddress,
        val port: ByteArray,
    ) {
        val addressType: Int get() = head[3].toInt() and 0xFF
        val ok: Boolean get() = head[1].toInt() == REPLY_SUCCEEDED
    }

    /** Greets the proxy on [port] and relays the engine's request to it; null when the proxy cannot be reached. */
    private fun negotiate(port: Int, head: ByteArray, address: WireAddress, portBytes: ByteArray): Verdict? {
        val up = connectUpstream(port) ?: return null
        try {
            val upIn = DataInputStream(up.getInputStream())
            val upOut = up.getOutputStream()
            upOut.write(SOCKS5_ONE_METHOD)
            upOut.flush()
            val m0 = upIn.read()
            val m1 = upIn.read()
            if (m0 != SOCKS5_VERSION || m1 != METHOD_NO_AUTH) throw IOException("upstream refused no-auth ($m0/$m1)")
            // The engine's request, verbatim: version, command, address and port as it sent them.
            upOut.write(head)
            upOut.write(address.raw)
            upOut.write(portBytes)
            upOut.flush()
            val replyHead = ByteArray(4)
            upIn.readFully(replyHead)
            val replyAddress = readAddress(upIn, replyHead[3].toInt() and 0xFF) ?: throw IOException("bad reply address type")
            val replyPort = ByteArray(2)
            upIn.readFully(replyPort)
            return Verdict(up, replyHead, replyAddress, replyPort)
        } catch (_: IOException) {
            dropUpstream(up)
            return null
        }
    }

    private fun dropUpstream(up: Socket) {
        upstreams.remove(up)
        flowPorts.remove(up)
        runCatching { up.close() }
    }

    private fun connectUpstream(port: Int): Socket? {
        val upstream = Socket()
        try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress("127.0.0.1", port), CONNECT_TIMEOUT_MS)
        } catch (_: IOException) {
            runCatching { upstream.close() }
            return null
        }
        upstreams.add(upstream)
        flowPorts[upstream] = port
        return upstream
    }

    /** Copies one way until EOF; then only that direction is shut, so the other side may finish its own answer. */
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

    /** One SOCKS5 address as read from the wire: its raw bytes, the host name or the IP literal. */
    private class WireAddress(val raw: ByteArray, val host: String?, val ip: String?, val isAny: Boolean)

    private fun loopbackFor(addressType: Int): WireAddress = when (addressType) {
        ATYP_IPV6 -> WireAddress(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1), null, "::1", false)
        else -> WireAddress(byteArrayOf(127, 0, 0, 1), null, "127.0.0.1", false)
    }

    private fun readAddress(input: DataInputStream, addressType: Int): WireAddress? = when (addressType) {
        ATYP_IPV4 -> {
            val b = ByteArray(4)
            input.readFully(b)
            val any = b.all { it == 0.toByte() }
            WireAddress(b, null, (b[0].toInt() and 0xFF).toString() + "." + (b[1].toInt() and 0xFF) + "." + (b[2].toInt() and 0xFF) + "." + (b[3].toInt() and 0xFF), any)
        }
        ATYP_DOMAIN -> {
            val len = input.read()
            if (len <= 0) {
                null
            } else {
                val b = ByteArray(len)
                input.readFully(b)
                WireAddress(byteArrayOf(len.toByte()) + b, String(b, Charsets.UTF_8).lowercase().trimEnd('.'), null, false)
            }
        }
        ATYP_IPV6 -> {
            val b = ByteArray(16)
            input.readFully(b)
            WireAddress(b, null, formatIpv6(b), b.all { it == 0.toByte() })
        }
        else -> null
    }

    /** A name that is really an address (some engines send literals as domain names). */
    private fun isIpLiteral(text: String): Boolean {
        if (IranSplit.parseIpv4(text) != null) return true
        if (!text.contains(':')) return false
        return text.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
    }

    /** LAN, loopback and link-local destinations: the core's own `private` rule sends them out of the device. */
    private fun isLocalLiteral(ip: String): Boolean {
        val v4 = IranSplit.parseIpv4(ip)
        if (v4 != null) {
            val a = (v4 ushr 24).toInt()
            val b = (v4 ushr 16).toInt() and 0xFF
            return a == 127 || a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
        }
        val groups = ip.lowercase().split(':')
        if (groups.size == 8 && groups.take(5).all { it == "0" } && groups[5] == "ffff") {
            val hi = groups[6].toIntOrNull(16) ?: return false
            val lo = groups[7].toIntOrNull(16) ?: return false
            return isLocalLiteral("${hi ushr 8}.${hi and 0xFF}.${lo ushr 8}.${lo and 0xFF}")
        }
        if (groups.size >= 2 && groups[0] == "fe80") return true
        if (groups.isNotEmpty() && (groups[0].startsWith("fc") || groups[0].startsWith("fd"))) return true
        return ip == "::1" || ip == "::"
    }

    private fun formatIpv6(b: ByteArray): String {
        val sb = StringBuilder(40)
        var i = 0
        while (i < 16) {
            if (i > 0) sb.append(':')
            sb.append(((b[i].toInt() and 0xFF) shl 8 or (b[i + 1].toInt() and 0xFF)).toString(16))
            i += 2
        }
        return sb.toString()
    }

    private fun replyFailure(output: OutputStream, code: Int) {
        runCatching {
            output.write(byteArrayOf(SOCKS5_VERSION.toByte(), code.toByte(), 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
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
        const val HANDSHAKE_TIMEOUT_MS = 10_000
        // 16 KB per direction: a copy loop this short of syscalls keeps line speed, and 300 open flows then hold
        // ~10 MB instead of ~40 MB of buffers (1.17.0: "it gets heavy after a while").
        const val BUFFER_SIZE = 16 * 1024
        const val SOCKS5_VERSION = 0x05
        const val METHOD_NO_AUTH = 0x00
        const val CMD_CONNECT = 1
        const val CMD_UDP_ASSOCIATE = 3
        const val ATYP_IPV4 = 1
        const val ATYP_DOMAIN = 3
        const val ATYP_IPV6 = 4
        const val REPLY_SUCCEEDED = 0x00
        const val REP_FAILURE = 0x01
        const val REP_UNREACHABLE = 0x03
        /** The engine's greeting is answered with "no authentication", and the same method is offered upstream. */
        val SOCKS5_NO_AUTH = byteArrayOf(SOCKS5_VERSION.toByte(), METHOD_NO_AUTH.toByte())
        val SOCKS5_ONE_METHOD = byteArrayOf(SOCKS5_VERSION.toByte(), 0x01, METHOD_NO_AUTH.toByte())
    }
}
