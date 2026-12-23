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
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

object PsiphonController {
    /** How long a passed SOCKS probe counts as "tunnel up" when Psiphon's own connect notice has not arrived. */
    private const val PROBE_TTL_MS = 6_000L

    /**
     * Where Psiphon's own clients fetch the current server list (signed; [REMOTE_SERVER_LIST_SIGNATURE_PUBLIC_KEY]
     * verifies it). tunnel-core (common/parameters/transferURLs.go, DecodeAndValidate) expects the URL
     * base64-obfuscated inside a TransferURL object: this is base64 of
     * https://s3.amazonaws.com//psiphon/web/mjr4-p23r-puwl/server_list_compressed
     */
    private const val REMOTE_SERVER_LIST_URL_B64 =
        "aHR0cHM6Ly9zMy5hbWF6b25hd3MuY29tLy9wc2lwaG9uL3dlYi9tanI0LXAyM3ItcHV3bC9zZXJ2ZXJfbGlzdF9jb21wcmVzc2Vk"

    private const val SOCKS_LISTENER_READY_TIMEOUT_MS = 8_000L

    private val tunnelState = PsiphonTunnelState(PROBE_TTL_MS)
    private val callbackLock = Any()
    private val runCounter = AtomicLong(0L)
    @Volatile private var activeRunId = 0L
    @Volatile private var probeReported = false
    @Volatile private var tunnelObj: Any? = null
    @Volatile private var vpnServiceRef: WeakReference<VpnService>? = null
    @Volatile private var probeThread: Thread? = null

    fun setVpnService(service: VpnService) {
        vpnServiceRef = WeakReference(service)
    }

    /** A centralized start guard: standalone Psiphon is valid, but a toggle without provider selection is not. */
    fun isSupported(config: AetherConfig): Boolean =
        ConnectionStartPolicy.isPsiphonExplicitlySelected(config.psiphonEnabled, config.chainProvider)

    fun getUpstreamProxy(): String {
        return "socks5://127.0.0.1:${tunnelState.socksPort()}"
    }

    /** SDK-confirmed loopback SOCKS listener port; null until it reports a valid port or after it exits. */
    fun getSocksPort(): Int? = tunnelState.socksPort().takeIf { it in 1..65_535 }

    /** Use the configured port unless it conflicts with this session's local proxy ports; zero means OS-selected. */
    private fun requestedSocksPort(config: AetherConfig): Int =
        PsiphonPortPolicy.requestedSocksPort(config.psiphonSocksPort, config.socksPort, config.httpPort)

    /**
     * Starts Psiphon only after its own SOCKS listener has reported the real loopback port. Port conflicts fall
     * back once to an OS-assigned port; an unconfirmed listener is never treated as a live tunnel.
     */
    @Synchronized
    fun start(context: Context, config: AetherConfig, upstream: String? = null): Boolean {
        if (!isSupported(config)) return false
        return startAttempt(context, config, upstream, allowAutomaticPortRetry = true)
    }

    private fun startAttempt(
        context: Context,
        config: AetherConfig,
        upstream: String?,
        allowAutomaticPortRetry: Boolean,
    ): Boolean {
        var port = 0
        try {
            // PsiphonTunnel is a process-global singleton in the shipped 2.0.41 AAR. Clean even a partially-started
            // previous instance before selecting a port; a failed start may still own callbacks or a port.
            stopInternal()
            val requestedPort = requestedSocksPort(config)
            val portBindable = requestedPort == 0 || LocalPortAvailability.canBind("127.0.0.1", requestedPort)
            port = PsiphonPortPolicy.selectAvailableSocksPort(requestedPort, portBindable)
            if (requestedPort > 0 && port == 0) {
                LogRepository.w("Configured Psiphon SOCKS port $requestedPort is already bound -> asking the OS for a free loopback port", "Psiphon")
            }
            val dir = File(context.filesDir, "psiphon")
            if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("could not create Psiphon data directory")

            val runId = runCounter.incrementAndGet()
            synchronized(callbackLock) {
                activeRunId = runId
                tunnelState.beginRun()
                Bridge.psiphonConnected.value = false
                Bridge.psiphonProxyPort.value = null
                probeReported = false
            }
            val listenerSignal = java.util.concurrent.CountDownLatch(1)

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
                        val listeningPort = args?.getOrNull(0) as? Int ?: 0
                        synchronized(callbackLock) {
                            if (activeRunId == runId && tunnelState.onSocksListener(listeningPort)) {
                                Bridge.psiphonProxyPort.value = listeningPort
                                val ready = tunnelState.isConnected()
                                Bridge.psiphonConnected.value = ready
                                LogRepository.i(
                                    if (ready) "Psiphon SOCKS listener and tunnel are ready on 127.0.0.1:$listeningPort"
                                    else "Psiphon SOCKS listener ready on 127.0.0.1:$listeningPort; waiting for a connected notice or successful probe",
                                    "Psiphon",
                                )
                            } else if (activeRunId == runId) {
                                LogRepository.e("Psiphon reported an invalid SOCKS listener port=$listeningPort", "Psiphon")
                            }
                        }
                        listenerSignal.countDown()
                        null
                    }
                    "onSocksProxyPortInUse" -> {
                        val inUsePort = args?.getOrNull(0) as? Int ?: port
                        synchronized(callbackLock) {
                            if (activeRunId == runId) {
                                tunnelState.onSocksPortConflict()
                                Bridge.psiphonConnected.value = false
                                Bridge.psiphonProxyPort.value = null
                                LogRepository.e("Psiphon SOCKS port $inUsePort is already in use; rejecting that listener and retrying with an OS-assigned loopback port when possible", "Psiphon")
                            }
                        }
                        listenerSignal.countDown()
                        null
                    }
                    "onConnected" -> {
                        synchronized(callbackLock) {
                            if (activeRunId == runId) {
                                tunnelState.onConnected()
                                val ready = tunnelState.isConnected()
                                Bridge.psiphonConnected.value = ready
                                if (ready) {
                                    LogRepository.i("Psiphon connected; its loopback SOCKS listener is ready", "Psiphon")
                                } else {
                                    LogRepository.w("Psiphon reported a tunnel but its SOCKS listener is not confirmed; not routing through it yet", "Psiphon")
                                }
                            }
                        }
                        null
                    }
                    "onConnecting" -> {
                        synchronized(callbackLock) {
                            if (activeRunId == runId) {
                                // In AAR v2.0.41 this is emitted for Tunnels(count = 0), the SDK's documented
                                // disconnected/reconnecting state. There is no onUnexpectedDisconnect method.
                                tunnelState.onConnecting()
                                Bridge.psiphonConnected.value = false
                                probeReported = false
                                LogRepository.w("Psiphon has no established tunnel; connection is down until re-confirmed", "Psiphon")
                            }
                        }
                        null
                    }
                    "onExiting" -> {
                        synchronized(callbackLock) {
                            if (activeRunId == runId) {
                                tunnelState.onExiting()
                                Bridge.psiphonConnected.value = false
                                Bridge.psiphonProxyPort.value = null
                                probeReported = false
                                LogRepository.w("Psiphon tunnel core is exiting", "Psiphon")
                            }
                        }
                        listenerSignal.countDown()
                        null
                    }
                    "onUpstreamProxyError" -> {
                        val message = args?.getOrNull(0)?.toString().orEmpty()
                        if (synchronized(callbackLock) { activeRunId == runId }) {
                            LogRepository.e("Psiphon upstream proxy error: $message", "Psiphon")
                        }
                        null
                    }
                    "onAvailableEgressRegions" -> {
                        val list = (args?.getOrNull(0) as? List<*>)?.mapNotNull { it?.toString()?.trim()?.uppercase() }?.filter { it.matches(Regex("^[A-Z]{2}$")) } ?: emptyList()
                        synchronized(callbackLock) {
                            if (activeRunId == runId) {
                                PsiphonEgressRegistry.setAvailableRegions(list)
                                runCatching { AetherConfigRepository.getInstance(getSettings(PlatformContext(context))).cacheEgressRegions(list) }
                                LogRepository.i("Psiphon available egress regions: ${list.joinToString()}", "Psiphon")
                            }
                        }
                        null
                    }
                    "bindToDevice" -> {
                        val fd = (args?.getOrNull(0) as? Long)?.toInt() ?: (args?.getOrNull(0) as? Int) ?: -1
                        val ok = if (fd >= 0) {
                            vpnServiceRef?.get()?.protect(fd) ?: run {
                                LogRepository.e("Psiphon bindToDevice: no VpnService available to protect fd=$fd", "Psiphon")
                                false
                            }
                        } else {
                            LogRepository.e("Psiphon bindToDevice: invalid fd=$fd", "Psiphon")
                            false
                        }
                        if (!ok) LogRepository.e("Psiphon bindToDevice: protect(fd=$fd) failed; routing loop may persist", "Psiphon")
                        // The shipped HostService.bindToDevice(long) returns void; the SDK's proxy method handles the result.
                        null
                    }
                    else -> null
                }
            }

            val newTunnel = clazz.getMethod("newPsiphonTunnel", hostServiceClass).invoke(null, hostService)
                ?: throw IllegalStateException("Psiphon returned no tunnel instance")
            tunnelObj = newTunnel
            val serverEntries = try { context.assets.open("server_entries.txt").bufferedReader().use { it.readText().trim() } } catch (_: Exception) { "" }
            clazz.getMethod("startTunneling", String::class.java).invoke(newTunnel, serverEntries)
            val setVpnMode = try { clazz.getMethod("setVpnMode", Boolean::class.javaPrimitiveType) } catch (_: Exception) { null }
            setVpnMode?.invoke(newTunnel, false)

            val listenerReady = listenerSignal.await(SOCKS_LISTENER_READY_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!listenerReady || !tunnelState.hasSocksListener()) {
                val conflict = tunnelState.hasSocksPortConflict()
                val reason = when {
                    conflict -> "the requested port was occupied"
                    !listenerReady -> "the SDK did not report a SOCKS listener within ${SOCKS_LISTENER_READY_TIMEOUT_MS / 1000}s"
                    else -> "the reported SOCKS listener was invalid"
                }
                LogRepository.e("Psiphon did not become locally usable: $reason", "Psiphon")
                val automaticRetryPort = PsiphonPortPolicy.automaticRetryPort(
                    requestedPort = port,
                    listenerReady = tunnelState.hasSocksListener(),
                    retryAllowed = allowAutomaticPortRetry,
                )
                stopInternal()
                if (automaticRetryPort != null) {
                    LogRepository.w("Retrying Psiphon SOCKS on an OS-assigned loopback port", "Psiphon")
                    return startAttempt(context, config.copy(psiphonSocksPort = automaticRetryPort.toString()), upstream, allowAutomaticPortRetry = false)
                }
                return false
            }

            if (!tunnelState.isRunning()) {
                LogRepository.e("Psiphon exited before startup completed", "Psiphon")
                stopInternal()
                return false
            }
            startProbeLoop(runId)
            LogRepository.i("Psiphon started with a verified loopback SOCKS listener on 127.0.0.1:${tunnelState.socksPort()}", "Psiphon")
            return true
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            LogRepository.w("Psiphon start was interrupted: ${e.localizedMessage}", "Psiphon")
            stopInternal()
            return false
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            val conflict = tunnelState.hasSocksPortConflict()
            val automaticRetryPort = if (conflict) {
                PsiphonPortPolicy.automaticRetryPort(
                    requestedPort = port,
                    listenerReady = tunnelState.hasSocksListener(),
                    retryAllowed = allowAutomaticPortRetry,
                )
            } else null
            LogRepository.w("Psiphon library not found or start failed ($reason)", "Psiphon")
            stopInternal()
            if (automaticRetryPort != null) {
                LogRepository.w("Retrying Psiphon SOCKS on an OS-assigned loopback port", "Psiphon")
                return startAttempt(context, config.copy(psiphonSocksPort = automaticRetryPort.toString()), upstream, allowAutomaticPortRetry = false)
            }
            return false
        }
    }

    private fun stopInternal() {
        val oldTunnel = tunnelObj
        val wasActive = oldTunnel != null || tunnelState.isRunning()
        synchronized(callbackLock) {
            activeRunId = runCounter.incrementAndGet()
            tunnelState.stop()
            Bridge.psiphonConnected.value = false
            Bridge.psiphonProxyPort.value = null
            probeReported = false
        }
        stopProbeLoop()
        tunnelObj = null
        if (oldTunnel != null) {
            runCatching { oldTunnel.javaClass.getMethod("stop").invoke(oldTunnel) }
                .onFailure { LogRepository.w("Psiphon stop cleanup failed: ${it.javaClass.simpleName}", "Psiphon") }
        }
        if (wasActive) LogRepository.i("Psiphon stopped", "Psiphon")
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
            // Deliberately omit ListenInterface: tunnel-core's default is 127.0.0.1; "any" would expose this
            // unauthenticated proxy on every network interface.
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
            // One tunnel (the core's default). 1.18.5 tried three (TunnelPoolSize 3): on the shaped-link bench that
            // multiplied four parallel downloads under 3 % loss, but a device session on a throttled link showed
            // what it costs — tunnel-core hands every new connection to the next tunnel (round-robin), so one
            // browsing session left through four exit IPs in three countries in five minutes, which is exactly what
            // sites read as a bot, while the chain measured 0.1-0.5 Mbit/s either way (the operator's throttle, not
            // loss, sets the speed there). One tunnel: one exit for the whole session.
            json.toString()
        } catch (_: Exception) {
            val safeDir = dir.absolutePath.replace("\\", "\\\\")
            "{\"LocalSocksProxyPort\":$port,\"DataRootDirectory\":\"$safeDir\"}"
        }
    }

    /** The knobs of a built config for the log, without the keys. */
    private fun describePsiphonConfig(cfg: String): String = try {
        val j = org.json.JSONObject(cfg)
        "egress=${j.optString("EgressRegion").ifEmpty { "auto" }} region=${j.optString("DeviceRegion")} workers=${j.optInt("ConnectionWorkerPoolSize")} " +
            "pool=${j.optInt("TunnelPoolSize", 1)} remote-list=${if (j.has("RemoteServerListURLs")) "on" else "off"} " +
            "upstream=${j.optString("UpstreamProxyURL").ifEmpty { "none" }}"
    } catch (_: Exception) { "unparsed" }

    @Synchronized
    fun stop() {
        stopInternal()
    }

    /**
     * Psiphon's own connected notice is not delivered on every network transition. While the official `onConnecting`
     * notice has cleared tunnel state, a small SOCKS5 CONNECT can confirm when the tunnel is usable again.
     */
    private fun startProbeLoop(runId: Long) {
        stopProbeLoop()
        val t = Thread {
            while (activeRunId == runId && tunnelState.isRunning()) {
                if (!tunnelState.isConnected()) {
                    val port = tunnelState.socksPort()
                    val epoch = tunnelState.probeEpoch()
                    if (port > 0 && probeSocks(port)) {
                        val now = System.currentTimeMillis()
                        synchronized(callbackLock) {
                            if (activeRunId == runId && tunnelState.onProbeSucceeded(epoch, now)) {
                                Bridge.psiphonConnected.value = tunnelState.isConnected(now)
                                if (!probeReported) {
                                    probeReported = true
                                    LogRepository.i("Psiphon tunnel confirmed by a SOCKS probe through its reported listener", "Psiphon")
                                }
                            }
                        }
                    }
                }
                try {
                    Thread.sleep(if (tunnelState.isConnected()) 5_000L else 2_500L)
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
        val thread = probeThread
        probeThread = null
        thread?.interrupt()
    }

    /** SOCKS5 CONNECT to 1.1.1.1:443 through the SDK-reported loopback listener. */
    private fun probeSocks(port: Int): Boolean {
        if (port !in 1..65_535) return false
        val socket = Socket()
        return try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress("127.0.0.1", port), 1_500)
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
        if (!tunnelState.isRunning()) return false
        return try {
            tunnelObj?.let {
                try {
                    val method = it.javaClass.getMethod("isRunning")
                    val result = method.invoke(it)
                    if (result is Boolean) return result
                } catch (_: Exception) {}
            }
            tunnelState.isRunning()
        } catch (_: Exception) {
            tunnelState.isRunning()
        }
    }

    /** A connection notice or a recent successful probe, but only after the SDK confirms its SOCKS listener. */
    fun isConnected(): Boolean = tunnelState.isConnected()

    /** Tunnel up and ready for at least [graceMs], measured from the current connection/probe epoch. */
    fun stableFor(graceMs: Long): Boolean = tunnelState.stableFor(graceMs)
}
