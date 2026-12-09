package io.github.immaghzbad.aetherst.core

import android.content.Context
import android.net.VpnService
import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.shared.data.AetherConfigRepository
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.data.PsiphonEgressRegistry
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import java.io.File
import java.io.InputStream
import java.lang.ref.WeakReference
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

object PsiphonController {
    /** How long a passed SOCKS probe counts as "tunnel up" when Psiphon's own connect notice has not arrived. */
    private const val PROBE_TTL_MS = 6_000L

    /** Tunnels Psiphon keeps up at once (tunnel-core default 1, maximum 32). See buildPsiphonConfig. */
    private const val TUNNEL_POOL_SIZE = 3

    /**
     * Where Psiphon's own clients fetch the current server list (signed; [REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY]
     * verifies it). tunnel-core (common/parameters/transferURLs.go, DecodeAndValidate) expects the URL
     * base64-obfuscated inside a TransferURL object: this is base64 of
     * https://s3.amazonaws.com//psiphon/web/mjr4-p23r-puwl/server_list_compressed
     */
    private const val REMOTE_SERVER_LIST_URL_B64 =
        "aHR0cHM6Ly9zMy5hbWF6b25hd3MuY29tLy9wc2lwaG9uL3dlYi9tanI0LXAyM3ItcHV3bC9zZXJ2ZXJfbGlzdF9jb21wcmVzc2Vk"

    @Volatile private var psiphonPort: Int = 3080
    @Volatile private var running = false
    @Volatile private var connected = false

    /** Psiphon's tunnel state, mirrored for the UI (the exit lookup waits for it instead of knocking on a closed SOCKS). */
    private fun setConnected(value: Boolean) {
        connected = value
        Bridge.psiphonConnected.value = value
    }
    /** Wall-clock of the last SOCKS probe that passed through the tunnel (see startProbeLoop). */
    @Volatile private var probeOkAt = 0L
    /** When the tunnel first became ready (notice or probe) in the current run; "stable" is measured from here. */
    @Volatile private var readySince = 0L
    @Volatile private var probeReported = false
    @Volatile private var tunnelObj: Any? = null
    private val lastEventTime = AtomicLong(0L)
    @Volatile private var vpnServiceRef: WeakReference<VpnService>? = null
    @Volatile private var probeThread: Thread? = null

    fun setVpnService(service: VpnService) {
        vpnServiceRef = WeakReference(service)
    }

    fun isSupported(config: AetherConfig): Boolean {
        return config.psiphonEnabled
    }

    fun getUpstreamProxy(): String {
        return "socks5://127.0.0.1:$psiphonPort"
    }

    private fun findFreePort(): Int {
        return try {
            ServerSocket(0).use { it.localPort }
        } catch (_: Exception) { 3080 }
    }

    fun start(context: Context, config: AetherConfig, upstream: String? = null): Boolean {
        if (!isSupported(config)) return false
        return try {
            val dir = File(context.filesDir, "psiphon")
            if (!dir.exists()) dir.mkdirs()
            val requested = config.psiphonSocksPort.toIntOrNull() ?: 3080
            val port = if (requested.toString() == config.socksPort) findFreePort() else requested
            psiphonPort = port
            // A fresh run: no notice, no probe and no "ready since" from an earlier tunnel may leak in.
            setConnected(false)
            probeOkAt = 0L
            readySince = 0L
            probeReported = false
            lastEventTime.set(System.currentTimeMillis())
            stopProbeLoop()
            try {
                val clazz = Class.forName("ca.psiphon.PsiphonTunnel")
                val hostServiceClass = Class.forName("ca.psiphon.PsiphonTunnel\$HostService")
                val hostService = java.lang.reflect.Proxy.newProxyInstance(
                    hostServiceClass.classLoader,
                    arrayOf(hostServiceClass, Class.forName("ca.psiphon.PsiphonTunnel\$HostLogger"), Class.forName("ca.psiphon.PsiphonTunnel\$HostLibraryLoader"))
                ) { _, method, args ->
                    when (method.name) {
                        "getContext" -> context
                        "getPsiphonConfig" -> {
                            val cfg = buildPsiphonConfig(context, port, config.psiphonEgressRegion, upstream)
                            LogRepository.i("Psiphon config: ${describePsiphonConfig(cfg)}", "Psiphon")
                            cfg
                        }
                        "onListeningSocksProxyPort" -> {
                            val p = args?.get(0) as? Int ?: port
                            psiphonPort = p
                            LogRepository.i("Psiphon listening on $p", "Psiphon")
                            null
                        }
                        "onConnected" -> {
                            setConnected(true)
                            lastEventTime.set(System.currentTimeMillis())
                            markReady()
                            LogRepository.i("Psiphon connected", "Psiphon")
                            null
                        }
                        "onConnecting" -> {
                            lastEventTime.set(System.currentTimeMillis())
                            LogRepository.i("Psiphon connecting", "Psiphon")
                            null
                        }
                        "onUnexpectedDisconnect" -> {
                            // The tunnel is gone: isConnected() must say so until Psiphon reports a new tunnel.
                            setConnected(false)
                            probeOkAt = 0L
                            readySince = 0L
                            probeReported = false
                            lastEventTime.set(System.currentTimeMillis())
                            LogRepository.w("Psiphon tunnel dropped unexpectedly", "Psiphon")
                            null
                        }
                        "onAvailableEgressRegions" -> {
                            val list = (args?.get(0) as? List<*>)?.mapNotNull { it?.toString()?.trim()?.uppercase() }?.filter { it.matches(Regex("^[A-Z]{2}$")) } ?: emptyList()
                            PsiphonEgressRegistry.setAvailableRegions(list)
                            runCatching { AetherConfigRepository.getInstance(getSettings(PlatformContext(context))).cacheEgressRegions(list) }
                            LogRepository.i("Psiphon available egress regions: ${list.joinToString()}", "Psiphon")
                            null
                        }
                        "bindToDevice" -> {
                            val fd = (args?.get(0) as? Long)?.toInt() ?: (args?.get(0) as? Int) ?: -1
                            val ok = if (fd > 0) {
                                vpnServiceRef?.get()?.protect(fd) ?: run {
                                    LogRepository.e("Psiphon bindToDevice: no VpnService available to protect fd=$fd", "Psiphon")
                                    false
                                }
                            } else {
                                LogRepository.e("Psiphon bindToDevice: invalid fd=$fd", "Psiphon")
                                false
                            }
                            if (!ok) LogRepository.e("Psiphon bindToDevice: protect(fd=$fd) failed; routing loop may persist", "Psiphon")
                            null
                        }
                        else -> null
                    }
                }
                val newTunnel = clazz.getMethod("newPsiphonTunnel", hostServiceClass).invoke(null, hostService)
                tunnelObj = newTunnel
                val serverEntries = try { context.assets.open("server_entries.txt").bufferedReader().readText().trim() } catch (_: Exception) { "" }
                val startMethod = clazz.getMethod("startTunneling", String::class.java)
                startMethod.invoke(newTunnel, serverEntries)
                val setVpnMode = try { clazz.getMethod("setVpnMode", Boolean::class.javaPrimitiveType) } catch (_: Exception) { null }
                setVpnMode?.invoke(newTunnel, false)
                running = true
                startProbeLoop()
                LogRepository.i("Psiphon started on 127.0.0.1:$psiphonPort", "Psiphon")
                true
            } catch (e: Exception) {
                val reason = e.message ?: "unknown error"
                LogRepository.w("Psiphon library not found or start failed ($reason), psiphon disabled", "Psiphon")
                running = false
                setConnected(false)
                probeOkAt = 0L
                readySince = 0L
                stopProbeLoop()
                false
            }
        } catch (e: Exception) {
            val reason = e.message ?: "unknown error"
            LogRepository.e("Psiphon start exception: $reason", "Psiphon")
            false
        }
    }

    private fun buildPsiphonConfig(context: Context, port: Int, egressRegion: String = "", upstream: String? = null): String {
        val dir = File(context.filesDir, "psiphon")
        return try {
            val json = org.json.JSONObject()
            json.put("PropagationChannelId", "FFFFFFFFFFFFFFFF")
            json.put("SponsorId", "1111111111111111")
            json.put("EgressRegion", egressRegion)
            json.put("EstablishTunnelTimeoutSeconds", 120)
            json.put("DataRootDirectory", dir.absolutePath)
            json.put("ClientVersion", "1")
            json.put("TunnelProtocol", "")
            // Fresh servers. tunnel-core 2.0.41 starts its remote server list fetcher only when the config names
            // the list (controller.go: "if controller.config.RemoteServerListURLs != nil"). The empty legacy
            // RemoteServerListURL key that was sent here until 1.18.4 did nothing: the app ran on the server
            // entries embedded in the APK alone, and those age from the day it was built. The list is signed and
            // verified with the key below; it is fetched through the first tunnel (or the upstream proxy).
            json.put("RemoteServerListURLs", org.json.JSONArray().put(org.json.JSONObject().put("URL", REMOTE_SERVER_LIST_URL_B64)))
            json.put("LocalSocksProxyPort", port)
            if (!upstream.isNullOrEmpty()) json.put("UpstreamProxyURL", upstream)
            json.put("RemoteServerListSignaturePublicKey",
                "MIICIDANBgkqhkiG9w0BAQEFAAOCAg0AMIICCAKCAgEAt7Ls+/39r+T6zNW7GiVpJfzq/xvL9SBH5rIFnk0RXYEYavax3WS6HOD35eTAqn8AniOwiH+DOkvgSKF2caqk/y1dfq47Pdymtwzp9ikpB1C5OfAysXzBiwVJlCdajBKvBZDerV1c" +
                "MvRzCKvKwRmvDmHgphQQ7WfXIGbRbmmk6opMBh3roE42KcotLFtqp0RRwLtcBRNtCdsrVsjiI1Lqz/lH+T61sGjSjQ3CHMuZYSQJZo/KrvzgQXpkaCTdbObxHqb6/+i1qaVOfEsvjoiyzTxJADvSytVtcTjijhPEV6XskJVHE1Zgl+7rATr/" +
                "pDQkw6DPCNBS1+Y6fy7GstZALQXwEDN/qhQI9kWkHijT8ns+i1vGg00Mk/6J75arLhqcodWsdeG/M/moWgqQAnlZAGVtJI1OgeF5fsPpXu4kctOfuZlGjVZXQNW34aOzm8r8S0eVZitPlbhcPiR4gT/aSMz/wd8lZlzZYsje/Jr8u/Ytlwjj" +
                "reZrGRmG8KMOzukV3lLmMppXFMvl4bxv6YFEmIuTsOhbLTwFgh7KYNjodLj/LsqRVfwz31PgWQFTEPICV7GCvgVlPRxnofqKSjgTWI4mxDhBpVcATvaoBl1L/6WLbFvBsoAUBItWwctO2xalKxF5szhGm8lccoc5MZr8kfE0uxMgsxz4er68" +
                "iCID+rsCAQM=")
            json.put("ServerEntrySignaturePublicKey", "sHuUVTWaRyh5pZwy4UguSgkwmBe0EHtJJkoF5WrxmvA=")
            json.put("ExchangeObfuscationKey", "DpXzloJk1Hw6aSzmKKky0xcahsEHubch81Mi6K0XMlU=")
            json.put("EmitBytesTransferred", true)
            json.put("DeviceRegion", "IR")
            json.put("ConnectionWorkerPoolSize", 12)
            // Three tunnels instead of the core's default one. Every app connection takes the next tunnel
            // (tunnel-core: round-robin, no affinity), so a page's connections do not queue behind a single
            // TCP flow that packet loss keeps slow. Measured with the app's own core on the shaped-link bench
            // (bench/psiphon: 90 ms ± 40 ms, 3 % loss, 20 Mbit/s, runs 48325767643, 48329955086, 48330008296):
            // four parallel downloads 1.19–1.76 Mbit/s with three tunnels, against 0.77–0.92 Mbit/s with one or
            // still unfinished after 120 s; a working tunnel in 3.0–3.8 s against 3.5–7.9 s. Cost: connections
            // leave from up to three exit IPs (three countries in one run).
            json.put("TunnelPoolSize", TUNNEL_POOL_SIZE)
            json.toString()
        } catch (_: Exception) {
            val safeDir = dir.absolutePath.replace("\\", "\\\\")
            "{\"LocalSocksProxyPort\":$port,\"DataRootDirectory\":\"$safeDir\"}"
        }
    }

    /** The knobs of a built config for the log, without the keys. */
    private fun describePsiphonConfig(cfg: String): String = try {
        val j = org.json.JSONObject(cfg)
        "egress=${j.optString("EgressRegion").ifEmpty { """" }} region=${j.optString("DeviceRegion")} workers=${j.optInt("ConnectionWorkerPoolSize")} " +
            "pool=${j.optInt("TunnelPoolSize", 1)} remote-list=${if (j.has("RemoteServerListURLs")) "on" else "off"} " +
            "upstream=${j.optString("UpstreamProxyURL").ifEmpty { "none" }}"
    } catch (_: Exception) { "unparsed" }

    fun stop() {
        stopProbeLoop()
        if (!running) return
        try {
            tunnelObj?.let {
                try {
                    val m = it.javaClass.getMethod("stop")
                    m.invoke(it)
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        tunnelObj = null
        running = false
        setConnected(false)
        probeOkAt = 0L
        readySince = 0L
        probeReported = false
        // The VpnService reference stays: it is weak, and a later Psiphon start in the same service lifetime
        // (chain restart, emergency fallback, a second connect) needs it to protect its sockets from the TUN.
        LogRepository.i("Psiphon stopped", "Psiphon")
    }

    /**
     * Psiphon's own "connected" notice is not reliable on every network (seen on the user's device: listening and
     * egress regions within 5 s, no notice for 45 s, while the tunnel worked). While the tunnel is up and
     * unconfirmed, a tiny SOCKS5 CONNECT through it decides: when Psiphon relays it, the tunnel is up for real.
     */
    private fun startProbeLoop() {
        stopProbeLoop()
        val t = Thread {
            while (running) {
                if (!connected && probeSocks()) {
                    val now = System.currentTimeMillis()
                    probeOkAt = now
                    markReady()
                    if (!probeReported) {
                        probeReported = true
                        LogRepository.i("Psiphon tunnel confirmed by a SOCKS probe through it (no connect notice yet)", "Psiphon")
                    }
                }
                try {
                    Thread.sleep(if (connected) 5_000L else 2_500L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
        t.isDaemon = true
        t.name = "psiphon-socks-probe"
        probeThread = t
        t.start()
    }

    private fun stopProbeLoop() {
        probeThread?.interrupt()
        probeThread = null
    }

    private fun markReady() {
        if (readySince == 0L) readySince = System.currentTimeMillis()
    }

    /** SOCKS5 CONNECT to 1.1.1.1:443 through Psiphon's local port; true only when Psiphon relays it (tunnel up). */
    private fun probeSocks(): Boolean {
        val socket = Socket()
        return try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress("127.0.0.1", psiphonPort), 1_500)
            socket.soTimeout = 5_000
            val ins = socket.getInputStream()
            val out = socket.getOutputStream()
            out.write(byteArrayOf(5, 1, 0))
            out.flush()
            val method = ByteArray(2)
            if (!readFully(ins, method) || method[0] != 5.toByte() || method[1] != 0.toByte()) return false
            out.write(byteArrayOf(5, 1, 0, 1, 1, 1, 1, 1, 0x01, 0xBB.toByte()))
            out.flush()
            val head = ByteArray(4)
            if (!readFully(ins, head) || head[0] != 5.toByte()) return false
            val rest = when (head[3].toInt() and 0xFF) {
                1 -> 6
                4 -> 18
                3 -> {
                    val len = ins.read()
                    if (len < 0) return false
                    len + 2
                }
                else -> return false
            }
            if (!readFully(ins, ByteArray(rest))) return false
            head[1].toInt() == 0
        } catch (_: Exception) {
            false
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readFully(ins: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = ins.read(buf, off, buf.size - off)
            if (n < 0) return false
            off += n
        }
        return true
    }

    fun isRunning(): Boolean {
        if (!running) return false
        return try {
            tunnelObj?.let {
                try {
                    val m = it.javaClass.getMethod("isRunning")
                    val r = m.invoke(it)
                    if (r is Boolean) return r
                } catch (_: Exception) {}
            }
            running
        } catch (_: Exception) { running }
    }

    /** Tunnel up: Psiphon said so, or a SOCKS probe passed through it within the last few seconds. */
    fun isConnected(): Boolean = running && (connected || System.currentTimeMillis() - probeOkAt < PROBE_TTL_MS)

    /** Tunnel up and ready for at least [graceMs], counted from the first notice or passing probe of this run. */
    fun stableFor(graceMs: Long): Boolean {
        if (!isConnected()) return false
        val since = readySince
        return since != 0L && System.currentTimeMillis() - since >= graceMs
    }
}
