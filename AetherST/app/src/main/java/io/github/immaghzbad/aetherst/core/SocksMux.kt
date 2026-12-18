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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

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
 *    flow by its destination. Iranian bypass destinations and flows with explicit core routing
 *    policy (DIRECT/BLOCK) are sent to the session core first; other flows use the chain's SOCKS port.
 *    When the selected chain is unavailable, flows without a core policy fail closed rather than
 *    silently falling back to the core. Before this the engine was restarted onto Psiphon
 *    whenever the chain came up or went, which dropped every open flow, and the core's Iran rules
 *    never saw a packet — an Iranian site left through the Psiphon exit country (1.17.0:
 *    "Iranian sites do not work at all"). The engine now stays on this port for the whole
 *    session: a chain change is one flip here, not a new engine.
 */
class SocksMux(private val listenHost: String, private val requestedListenPort: Int) {
    @Volatile
    private var boundListenPort: Int = requestedListenPort
    val listenPort: Int get() = server?.localPort ?: boundListenPort

    private val upstreamPort = AtomicInteger(0)
    /** SOCKS port of the chain (Psiphon) while it is up, 0 otherwise: see the class comment. */
    private val chainPort = AtomicInteger(0)
    /** Destination test for core-owned routing policy (host, IP literal, destination port); null = no split. */
    @Volatile
    private var coreRouteClassifier: ((String?, String?, Int) -> Boolean)? = null
    /** Whether the direct link was alive when the chain was raised: then UDP (QUIC, VoIP, games) prefers the core,
     *  which has a relay of its own and the Iran split; a chain raised because direct is silent gets UDP first. */
    private val chainDirectAlive = AtomicBoolean(true)
    /** Fail closed for flows without a core policy while an explicitly selected Psiphon chain is unavailable. */
    private val chainRequired = AtomicBoolean(false)
    /** Chain mode: primary (true) = every flow without core policy goes over the chain; side road (false) = everything goes
     *  over the core except the destinations the core keeps refusing, which the [roadMemory] sends over the chain. */
    private val chainPrimary = AtomicBoolean(true)
    /** What each destination got on each road (see [RoadMemory]); the second road is tried first where it worked. */
    private val roadMemory = RoadMemory()
    /** Called when a destination has been refused [RESCUE_AFTER_FAILS] times in a row by the only road there is
     *  (rate-limited to once per [RESCUE_MIN_GAP_MS]): the host may raise a side road for it. */
    @Volatile
    var onDestinationStuck: ((String) -> Unit)? = null
    @Volatile
    private var lastRescueAskAt = 0L
    /** Destinations carried by the side road right now (the rescue watchdog's business). */
    private val sideRoadDestinations = ConcurrentHashMap<String, Long>()
    /** Flows and bytes per road since the mux came up, for the log: what actually went where. */
    private val directFlows = AtomicLong(0)
    private val chainFlows = AtomicLong(0)
    /** Successful SOCKS UDP_ASSOCIATE handshakes by upstream; UDP payload datagrams bypass the mux. */
    private val udpCoreAssociations = AtomicLong(0)
    private val udpChainAssociations = AtomicLong(0)
    private val directBytes = AtomicLong(0)
    private val chainBytes = AtomicLong(0)
    private val clients: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    private val upstreams: MutableSet<Socket> = ConcurrentHashMap.newKeySet()
    /** Core port of every open flow, so a retired core is stopped only once its last flow is gone. */
    private val flowPorts = ConcurrentHashMap<Socket, Int>()
    /** Client socket paired with each upstream, allowing a handoff to reset both ends of an old flow. */
    private val flowClients = ConcurrentHashMap<Socket, Socket>()

    @Volatile
    private var server: ServerSocket? = null
    private var pool: ExecutorService? = null

    val isActive: Boolean get() = server?.isClosed == false

    fun currentUpstreamPort(): Int = upstreamPort.get()

    /** True while flows are split between the chain and the core. */
    fun chainActive(): Boolean = chainPort.get() > 0

    /** Flows still open on the core listening on [port]. */
    fun flowsOn(port: Int): Int = flowPorts.values.count { it == port }

    /**
     * Closes the existing client/upstream pairs pinned to [port]. The mux's current upstream is unchanged, so new
     * flows reconnect over the replacement route. Used after a successful handoff, once apps have had a brief chance
     * to notice the new path.
     */
    fun closeFlowsOn(port: Int): Int {
        if (port <= 0) return 0
        val candidates = flowPorts.entries.filter { it.value == port }.map { it.key }
        var closed = 0
        for (upstream in candidates) {
            if (!flowPorts.remove(upstream, port)) continue
            val client = flowClients.remove(upstream)
            upstreams.remove(upstream)
            runCatching { upstream.close() }
            if (client != null) {
                clients.remove(client)
                runCatching { client.close() }
            }
            closed++
        }
        if (closed > 0) {
            LogRepository.i("[Mux] closed $closed existing flow(s) on retired upstream 127.0.0.1:$port; new flows use 127.0.0.1:${upstreamPort.get()}")
        }
        return closed
    }

    @Synchronized
    fun start(initialUpstreamPort: Int) {
        check(server?.isClosed != false) { "SOCKS mux is already listening on $listenHost:$listenPort" }
        upstreamPort.set(initialUpstreamPort)
        val s = ServerSocket()
        var createdPool: ExecutorService? = null
        try {
            s.reuseAddress = true
            s.bind(InetSocketAddress(listenHost, requestedListenPort), 128)
            boundListenPort = s.localPort
            server = s
            val p = Executors.newCachedThreadPool(DaemonThreads("socks-mux"))
            createdPool = p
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
        } catch (failure: Throwable) {
            runCatching { s.close() }
            createdPool?.shutdownNow()
            if (server === s) server = null
            if (pool === createdPool) pool = null
            throw failure
        }
    }

    /** New flows go to [port]; flows already established keep their core. */
    fun setUpstream(port: Int) {
        upstreamPort.set(port)
        LogRepository.i("[Mux] upstream -> 127.0.0.1:$port (open flows keep their core)")
    }

    /** The destination test that decides, while a chain is up, which flows stay on the core. */
    fun setCoreRouteClassifier(classifier: ((String?, String?, Int) -> Boolean)?) {
        coreRouteClassifier = classifier
    }

    /** Called on the mux's own thread whenever the first road (the core) refused a connection and the side road took it. */
    @Volatile var onFirstRoadRefused: ((String) -> Unit)? = null

    /** See [chainDirectAlive]: set by the controller when it raises the chain. */
    fun setChainDirectAlive(alive: Boolean) {
        chainDirectAlive.set(alive)
    }

    /** Keeps an explicitly selected chain fail-closed when Psiphon is down; it never silently routes around it. */
    fun setChainRequired(required: Boolean) {
        chainRequired.set(required)
        if (required) chainPrimary.set(true)
    }

    /** Chain mode for the upstream set by [setChainUpstream]: primary for everything, or a side road (see [chainPrimary]). */
    fun setChainPrimary(primary: Boolean) {
        chainPrimary.set(primary)
    }

    /** Whether new flows go to the chain (true) or only the destinations the core refuses (false: the side road). */
    fun isChainPrimary(): Boolean = chainPrimary.get()

    /**
     * Destinations the side road has carried in the last [windowMs]; empty when the side road is idle. The host
     * stops a side road nobody needs any more.
     */
    fun sideRoadDestinations(windowMs: Long): List<String> {
        val now = System.currentTimeMillis()
        return sideRoadDestinations.filterValues { now - it < windowMs }.keys.toList()
    }

    private fun roadsNow(): List<Int> = listOfNotNull(upstreamPort.get().takeIf { it > 0 }, chainPort.get().takeIf { it > 0 })

    /** Aggregate route counters for logs; UDP counts successful SOCKS associations, not their bypassing datagrams. */
    fun summary(): String {
        val d = directFlows.get()
        val c = chainFlows.get()
        val udpCore = udpCoreAssociations.get()
        val udpChain = udpChainAssociations.get()
        if (d + c + udpCore + udpChain == 0L) return ""
        fun mb(b: Long): String = if (b >= 1_000_000) "${b / 100_000 / 10f} MB" else "${b / 1000} kB"
        val base = "direct $d flows / ${mb(directBytes.get())}, chain $c / ${mb(chainBytes.get())}, " +
            "udp associations core=$udpCore chain=$udpChain"
        val roads = roadsNow()
        val mem = roadMemory.summary(roads, System.currentTimeMillis())
        return if (mem.isEmpty()) base else "$base; route memory: $mem"
    }

    /**
     * The chain's SOCKS port (Psiphon). While it is set, new flows are routed by destination:
     * Iran-bypass and explicit core-policy flows to the core first, the rest to the chain; open flows
     * are left where they are. 0 returns optional-chain flows to the core; a required chain stays
     * fail-closed for flows without a core policy.
     */
    fun setChainUpstream(port: Int) {
        val before = chainPort.getAndSet(port)
        if (before == port) return
        // A chain that goes takes its mode with it: the next one starts as the primary road (the rule), not as a
        // side road left over from a rescue.
        if (port == 0) chainPrimary.set(true)
        if (port > 0) {
            LogRepository.i("[Mux] chain up: new flows split by destination -> 127.0.0.1:$port; Iran-bypass and explicit core-policy destinations go to 127.0.0.1:${upstreamPort.get()} first (open flows untouched)" + if (chainPrimary.get()) "" else " — side road: only destinations the core refuses")
        } else {
            LogRepository.i("[Mux] chain down: new flows back on the core 127.0.0.1:${upstreamPort.get()} (open flows untouched)")
        }
    }

    @Synchronized
    fun stop() {
        val oldServer = server
        val oldPool = pool
        server = null
        pool = null
        runCatching { oldServer?.close() }
        for (c in clients) runCatching { c.close() }
        for (u in upstreams) runCatching { u.close() }
        clients.clear()
        upstreams.clear()
        flowPorts.clear()
        flowClients.clear()
        oldPool?.shutdownNow()
        LogRepository.i("[Mux] stopped")
    }

    private fun forget(client: Socket, upstream: Socket?) {
        clients.remove(client)
        if (upstream != null) {
            upstreams.remove(upstream)
            flowPorts.remove(upstream)
            flowClients.remove(upstream)
            runCatching { upstream.close() }
        }
        runCatching { client.close() }
    }

    /** Set by the host when a side road could be raised (Psiphon available): then every flow is routed by
     *  destination even with no chain up, so a destination the core keeps refusing is noticed (see askForRescue). */
    @Volatile
    var rescueCapable: Boolean = false

    private fun handle(client: Socket) {
        val chain = chainPort.get()
        if (chain == 0 && !rescueCapable && !chainRequired.get()) pipe(client, upstreamPort.get()) else route(client, chain)
    }

    /** No chain: every byte is copied to the current core untouched. */
    private fun pipe(client: Socket, port: Int) {
        val upstream = connectUpstream(port, client)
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
     * are copied. A UDP associate uses the chain when required, otherwise the current first road; an unavailable
     * required chain is rejected rather than falling back to the direct core.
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
            val destinationPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)

            // By destination: a name the engine resolved is a name; a name that is really an address is an address.
            val classifier = coreRouteClassifier
            val literal = address.ip ?: address.host?.takeIf { isIpLiteral(it) }
            val name = if (literal == null) address.host else null
            val local = literal != null && isLocalLiteral(literal)
            val corePolicyFlow = command == CMD_CONNECT &&
                (local || (classifier != null && classifier(name, literal, destinationPort)))
            // Fail closed for flows that must use the explicitly selected Psiphon chain. A missing or dead
            // Psiphon listener must not turn those flows into direct egress behind the user's back.
            val requiredChainFlow = chainRequired.get() && !corePolicyFlow
            if (requiredChainFlow && chain <= 0) {
                LogRepository.d("[Mux] selected Psiphon chain is unavailable -> rejecting a flow without core policy instead of routing it direct")
                replyFailure(clientOut, REP_UNREACHABLE)
                return
            }
            // UDP normally prefers the core while its direct underlay is alive; a required Psiphon selection is the
            // exception: UDP also stays on Psiphon and is never silently sent over the direct path.
            val udpFirst = if (requiredChainFlow) chain else if (chainDirectAlive.get() || chain == 0) corePort else chain
            // The rule: by destination while the chain is primary, the core for the intentional local/Iran split, or
            // the core while the chain is an optional side road. Route memory may not demote a required chain.
            val byRule = when {
                command == CMD_UDP_ASSOCIATE -> udpFirst
                corePolicyFlow || chain == 0 -> corePort
                requiredChainFlow -> chain
                chainPrimary.get() -> chain
                else -> corePort
            }
            val roads = listOfNotNull(corePort, chain.takeIf { it > 0 })
            val dest = if (command == CMD_CONNECT) roadMemory.key(name, literal) else null
            val target = if (requiredChainFlow) chain
                else if (command == CMD_CONNECT) roadMemory.preferred(dest, byRule, roads, System.currentTimeMillis())
                else byRule
            var reply = negotiate(target, head, address, portBytes, client)
            var triedOther = false
            var lastRoad = target
            if (reply?.ok != true) {
                reply?.let { dropUpstream(it.socket) }
                if (command == CMD_CONNECT && dest != null) roadMemory.record(dest, target, ok = false)
                val other = roads.firstOrNull { it != target }.takeUnless { requiredChainFlow }
                if (other != null) {
                    triedOther = true
                    lastRoad = other
                    reply = negotiate(other, head, address, portBytes, client)
                    if (reply?.ok != true) {
                        reply?.let { dropUpstream(it.socket) }
                        if (command == CMD_CONNECT && dest != null) roadMemory.record(dest, other, ok = false)
                    }
                }
            }
            val verdict = reply ?: run {
                replyFailure(clientOut, REP_UNREACHABLE)
                return
            }
            // Only a road's explicit "no" can ask for a side road (askForRescue): a road that did not answer at all
            // is a dead core — the heartbeat's and the agent's business, not a destination the core cannot reach.
            if (!chainRequired.get() && !verdict.ok && command == CMD_CONNECT && dest != null) {
                askForRescue(dest, roadMemory.consecutiveFails(dest, lastRoad))
            }
            if (verdict.ok && command == CMD_CONNECT && dest != null) {
                roadMemory.record(dest, lastRoad, ok = true)
                if (triedOther && lastRoad == chain) {
                    // The core refused this destination (1.18.6 device log: the first sign of the link dying at
                    // 00:28:52, 73 s before anything searched for a replacement): the controller is told at once.
                    dest.takeIf { it.isNotBlank() }?.let { d -> onFirstRoadRefused?.invoke(d) }
                    sideRoadDestinations[dest] = System.currentTimeMillis()
                    val streak = roadMemory.consecutiveFails(dest, target)
                    if (streak >= RoadMemory.FAIL_STREAK_FOR_MEMORY) {
                        LogRepository.i("[Mux] $dest refused on the first road $streak times in a row -> opened over the side road (remembered for ${RoadMemory.FAIL_MEMORY_MS / 60_000} min)")
                    } else {
                        // One refusal: this flow only. The next flow tries the first road again, so a site keeps
                        // one exit IP instead of being seen from a second country after a single blip.
                        LogRepository.d("[Mux] $dest refused on the first road once -> opened over the side road for this flow only")
                    }
                }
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
            // The road this flow took, for the summary; the engine's datagrams themselves bypass the mux.
            val road = lastRoad
            val bytes = if (command == CMD_UDP_ASSOCIATE) null else if (road == corePort) directBytes else chainBytes
            when {
                command == CMD_UDP_ASSOCIATE && road == chain && chain > 0 -> udpChainAssociations.incrementAndGet()
                command == CMD_UDP_ASSOCIATE -> udpCoreAssociations.incrementAndGet()
                road == corePort -> directFlows.incrementAndGet()
                else -> {
                    chainFlows.incrementAndGet()
                    if (dest != null) sideRoadDestinations[dest] = System.currentTimeMillis()
                }
            }
            // Time to first byte on this road for this destination, measured on the user's own flow: the memory
            // favours the road that answers a destination faster (see RoadMemory).
            val ttfbDest = dest
            val ttfbRoad = road
            val connectedAt = System.currentTimeMillis()
            val firstByte = AtomicBoolean(true)
            val ttfb: () -> Unit = {
                val d = ttfbDest
                if (d != null && command == CMD_CONNECT && firstByte.compareAndSet(true, false)) {
                    roadMemory.recordTtfb(d, ttfbRoad, (System.currentTimeMillis() - connectedAt).toInt())
                }
            }
            p.execute { pump(client, verdict.socket, done, bytes) }
            p.execute { pump(verdict.socket, client, done, bytes, ttfb) }
        } catch (e: IOException) {
            runCatching { replyFailure(clientOut, REP_FAILURE) }
        } catch (e: Exception) {
            LogRepository.d("[Mux] flow routing failed: ${e.javaClass.simpleName}: ${e.localizedMessage}")
        } finally {
            if (!handedOver) forget(client, upstream)
        }
    }

    /**
     * A destination refused [fails] times in a row with no other road alive: the host is told (at most once per
     * [RESCUE_MIN_GAP_MS]), so it can raise a side road for the destinations the core cannot reach.
     */
    private fun askForRescue(dest: String, fails: Int) {
        if (fails < RESCUE_AFTER_FAILS || chainPort.get() > 0) return
        val now = System.currentTimeMillis()
        if (now - lastRescueAskAt < RESCUE_MIN_GAP_MS) return
        // Refused by every road that tried it lately: the destination is down, not one road's reach.
        if (roadMemory.refusedEverywhere(dest, now, RESCUE_REFUSED_MEMORY_MS)) {
            LogRepository.d("[Mux] $dest refused on every road that tried it -> not asking for a side road")
            return
        }
        val cb = onDestinationStuck ?: return
        lastRescueAskAt = now
        LogRepository.w("[Mux] $dest refused $fails times in a row on the only road -> asking for a side road")
        runCatching { cb(dest) }.onFailure { LogRepository.d("[Mux] the side-road request failed: ${it.localizedMessage}") }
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
    private fun negotiate(port: Int, head: ByteArray, address: WireAddress, portBytes: ByteArray, client: Socket): Verdict? {
        val up = connectUpstream(port, client) ?: return null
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
        flowClients.remove(up)
        runCatching { up.close() }
    }

    private fun connectUpstream(port: Int, client: Socket): Socket? {
        val upstream = Socket()
        try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress("127.0.0.1", port), CONNECT_TIMEOUT_MS)
        } catch (_: IOException) {
            runCatching { upstream.close() }
            return null
        }
        upstreams.add(upstream)
        flowClients[upstream] = client
        flowPorts[upstream] = port
        return upstream
    }

    /** Copies one way until EOF; then only that direction is shut, so the other side may finish its own answer. */
    private fun pump(from: Socket, to: Socket, done: () -> Unit, bytes: AtomicLong? = null, afterFirstRead: (() -> Unit)? = null) {
        try {
            val input = from.getInputStream()
            val output = to.getOutputStream()
            val buffer = ByteArray(BUFFER_SIZE)
            var first = true
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (n == 0) continue
                output.write(buffer, 0, n)
                output.flush()
                bytes?.addAndGet(n.toLong())
                if (first) {
                    first = false
                    afterFirstRead?.invoke()
                }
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
        /** Refusals in a row on the only road before the host is asked for a side road. */
        const val RESCUE_AFTER_FAILS = 2
        /** At least this long between two side-road requests. */
        const val RESCUE_MIN_GAP_MS: Long = 5 * 60_000L
        /** How long a destination's refusals on every road keep it from asking for a side road again. */
        const val RESCUE_REFUSED_MEMORY_MS: Long = 30 * 60_000L
        const val REPLY_SUCCEEDED = 0x00
        const val REP_FAILURE = 0x01
        const val REP_UNREACHABLE = 0x03
        /** The engine's greeting is answered with "no authentication", and the same method is offered upstream. */
        val SOCKS5_NO_AUTH = byteArrayOf(SOCKS5_VERSION.toByte(), METHOD_NO_AUTH.toByte())
        val SOCKS5_ONE_METHOD = byteArrayOf(SOCKS5_VERSION.toByte(), 0x01, METHOD_NO_AUTH.toByte())
    }
}
