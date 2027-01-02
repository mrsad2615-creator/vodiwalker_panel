package io.github.immaghzbad.aetherst.core

import android.content.Context
import io.github.immaghzbad.aetherst.shared.core.IranBypass
import io.github.immaghzbad.aetherst.shared.core.ZeroTrustLogRedactor
import io.github.immaghzbad.aetherst.shared.core.ZeroTrustProcessArguments
import io.github.immaghzbad.aetherst.shared.core.formatCoreRoutingPattern
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

object LastMimHops {
    @Volatile
    var outer: String = ""
    @Volatile
    var inner: String = ""
    fun snapshot(): Pair<String, String> = Pair(outer, inner)
    fun clear() {
        outer = ""
        inner = ""
    }
}

private val MimOuterRegex = Regex("""selected\s+MASQUE\s+gateway\s+(\S+)""", RegexOption.IGNORE_CASE)
private val MimReadyRegex = Regex("""masque-in-masque\s+ready:?\s*(\S+)\s*\(outer\)\s+and\s+(\S+)\s*\(inner\)""", RegexOption.IGNORE_CASE)

/**
 * Drives one core process. [probeMode] marks a short-lived search core: a core that exits before it was ever
 * ready (its port was still taken, the edge refused the handshake) is not restarted — the search measures it as a
 * failure and moves on instead of a restart storm on the same port.
 */
class AetherProcessRunner(private val context: Context, private var probeMode: Boolean = false) {
    /**
     * A search core whose process became the session's (the agent adopted it in place): from here it is the
     * session's own core — its rescans and reconnects move the gate and the chain like any session core's would.
     */
    fun promoteToSession() {
        probeMode = false
    }

    private val lock = Any()
    private val processLifecycle = ProcessLifecycleGate()
    @Volatile
    private var processStartPending = false
    @Volatile
    private var process: Process? = null
    @Volatile
    private var runnerJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val currentAttemptId = AtomicLong(0)
    private var goolOuterValidated = false
    private var dataPlaneOk = false
    private val isReconnecting = AtomicBoolean(false)
    /** The core could not bind its listener (the port is taken by another process): no retry can fix that. */
    private val bindFailed = AtomicBoolean(false)
    /** The current core process reached a listening/validated state at least once (resets with every process). */
    @Volatile
    private var everReady = false

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.STOPPED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    /** The edge the core says it runs on ("ip:port"), from its own log; null before its first selection. */
    @Volatile
    var currentEdge: String? = null
        private set

    private val quickRetryPending = AtomicBoolean(false)

    /** The pinned edge may fail with every profile this many times in a row before the shell drops the pin. */
    private val PINNED_EDGE_DEAD_AFTER = 3
    private val pinnedPeerFailures = java.util.concurrent.atomic.AtomicInteger()
    private var pinnedPeer: String = ""

    /**
     * Fires once per start when the pinned edge stayed dead for [PINNED_EDGE_DEAD_AFTER] full retries. The core's
     * own loop retries a *forced* peer forever ("using forced peer ... (probe skipped)" — with a peer pinned it
     * never rescans), so a dead pin can only be dropped from here for the scan to run again.
     */
    var onPinnedEdgeDead: (() -> Unit)? = null

    /** Silence on a WireGuard tunnel before the core counts it as dead (the default 10 s fires on a lossy DNS path). */
    private val WG_STALE_SECS = "30"
    /** Port of the core this runner drives, put in front of its log lines (several cores run at once during a search). */
    @Volatile
    private var corePortTag = ""
    @Volatile
    private var coreHttpPortTag = ""
    @Volatile
    private var bindFailureDetail: String? = null

    /** Snapshot process state together with both listener tags for safe allocation and actionable timeout logs. */
    internal fun ownershipSnapshot(): ProcessOwnershipSnapshot = synchronized(lock) {
        ProcessOwnershipSnapshot(
            attemptId = currentAttemptId.get(),
            status = _connectionStatus.value,
            processStartPending = processStartPending,
            runnerJobActive = runnerJob?.isActive == true,
            processAlive = process?.isAlive == true,
            socksPort = corePortTag.toIntOrNull() ?: 0,
            httpPort = coreHttpPortTag.toIntOrNull() ?: 0,
        )
    }

    /** The port this runner owns (0 before start or after exit): the probe pool must never land on it. */
    fun port(): Int = ownershipSnapshot().let { if (it.ownsPorts) it.socksPort else 0 }

    /** HTTP proxy port for this runner, reserved until its process has exited. */
    fun httpPort(): Int = ownershipSnapshot().let { if (it.ownsPorts) it.httpPort else 0 }

    /**
     * Waits (probe cores only) while another core is provisioning the WARP identity, so one identity is created
     * once instead of one per core (see the class KDoc). The first core through the gate starts at once and does
     * the provisioning itself; the others wait for the file to appear, or at most [IDENTITY_WAIT_MS].
     */
    private suspend fun awaitWarpIdentity(protocol: AetherProtocol) {
        // GOOL needs a second identity for its inner hop, provisioned into <config>-secondary.toml. 1.18.7 device log:
        // the main identity existed, so every probe core passed this gate at once and five provisioned the secondary
        // one together ("registration asked us to wait 30s") — four of them burned their probe time on a rate limit.
        val files = listOf(File(context.filesDir, IDENTITY_FILE)) +
            if (protocol == AetherProtocol.GOOL) listOf(File(context.filesDir, SECONDARY_IDENTITY_FILE)) else emptyList()
        if (files.all { it.exists() }) return
        // The gate is the moment the current provisioning started: a core that took it and never produced the file
        // (its edge did not answer) does not block the next one for longer than the wait.
        val now = System.currentTimeMillis()
        val taken = provisioningSince.get()
        if (taken == 0L || now - taken > IDENTITY_WAIT_MS) {
            if (provisioningSince.compareAndSet(taken, now)) {
                LogRepository.i("[Core] no WARP identity yet -> this core provisions it; the other cores wait for it")
                return
            }
        }
        val until = now + IDENTITY_WAIT_MS
        LogRepository.i("[Core] no WARP identity yet (${files.filter { !it.exists() }.joinToString { it.name }}) -> waiting for the first core to provision it (up to ${IDENTITY_WAIT_MS / 1000}s)")
        while (!files.all { it.exists() } && System.currentTimeMillis() < until) {
            if (!currentCoroutineContext().isActive) return
            delay(250)
        }
        val ready = files.all { it.exists() }
        LogRepository.i(if (ready) "[Core] the WARP identity is in place -> starting" else "[Core] no WARP identity after ${IDENTITY_WAIT_MS / 1000}s (${files.filter { !it.exists() }.joinToString { it.name }} missing) -> starting anyway")
    }

    fun start(
        config: AetherConfig,
        bindAddress: String,
        onCodeRequired: () -> Unit = {},
        inputProvider: (suspend () -> String)? = null,
        shouldStart: () -> Boolean = { true },
    ) {
        synchronized(lock) {
            if (!shouldStart()) {
                LogRepository.i("[AetherCore] start request ignored: its owning connection attempt was invalidated")
                return
            }
            // Keep ownership tags aligned with the process that actually starts. Updating them before this guard
            // made an already-live runner claim a new port it never bound, hiding the real listener from allocators.
            val previousOwnership = ownershipSnapshot()
            if (previousOwnership.runnerJobActive) return
            val previousProcess = process
            if (!previousOwnership.canStart) {
                val blockedAttempt = currentAttemptId.incrementAndGet()
                LogRepository.e(
                    "[AetherCore] refusing a new start while the previous process is still being reaped; ${previousOwnership.logDescription()}",
                    "AetherCore",
                )
                updateState(ConnectionStatus.ERROR, blockedAttempt)
                return
            }
            if (previousProcess != null) process = null
            corePortTag = bindAddress.substringAfterLast(':').toIntOrNull()?.toString() ?: ""
            coreHttpPortTag = config.httpPort.toIntOrNull()?.takeIf { config.httpProxyEnabled && it in 1..65_535 }?.toString() ?: ""
            currentEdge = null
            pinnedPeerFailures.set(0)
            pinnedPeer = config.wgPeer.ifBlank { config.peer }

            val attemptId = currentAttemptId.incrementAndGet()
            updateState(ConnectionStatus.STARTING, attemptId)
            runnerJob = scope.launch {
                var retryCount = 0

                while (isActive && currentAttemptId.get() == attemptId && shouldStart()) {
                    if (!config.smartReconnect && retryCount > 0) {
                        LogRepository.e("Smart Reconnect disabled -> stopping retry")
                        updateState(ConnectionStatus.ERROR, attemptId)
                        break
                    }
                    if (config.smartReconnect && (retryCount >= config.reconnectRetryLimit)) {
                        LogRepository.e("Smart Reconnect limit reached ($retryCount). Stopping...")
                        updateState(ConnectionStatus.ERROR, attemptId)
                        break
                    }

                    if (retryCount > 0) {
                        val waitTime = if (quickRetryPending.compareAndSet(true, false)) {
                            LogRepository.i("Recovering connection (Quick retry after cached gateway loss)...")
                            3000L
                        } else {
                            (retryCount * 1000L).coerceAtMost(10000L)
                        }
                        LogRepository.i("Recovering connection (Retry $retryCount)...")
                        updateState(ConnectionStatus.RECONNECTING, attemptId)
                        delay(waitTime.milliseconds)
                    } else {
                        LogRepository.i("Starting system core...")
                    }

                    if (currentAttemptId.get() != attemptId) break

                    bindFailed.set(false)
                    bindFailureDetail = null
                    try {
                        val result = runBinary(config, attemptId, bindAddress, onCodeRequired, inputProvider, shouldStart)
                        if (currentAttemptId.get() != attemptId) break
                        if (!result && bindFailed.get()) {
                            // 1.18.1 log: another VPN instance held 1819, the warm core failed to bind four times
                            // ("Stability check failed. Retrying...") and the core's own retry loop excluded every
                            // working edge it validated, one after another, for 300 s. A taken port is not a flaky edge.
                            LogRepository.e("[AetherCore] ${bindFailureDetail ?: "SOCKS port ${bindAddress.substringAfterLast(':')} is held by another process"} -> this core gives up (no retry on a taken port)", "AetherCore")
                            updateState(ConnectionStatus.ERROR, attemptId)
                            break
                        }
                        if (!result) {
                            if (probeMode && !everReady) {
                                // A search core that never came up (port still bound by the core released a moment
                                // ago, edge not answering) is a failed measurement, not an instability to retry.
                                LogRepository.w("[AetherCore] probe core exited before it was ready -> not retrying ($corePortTag)")
                                updateState(ConnectionStatus.ERROR, attemptId)
                                break
                            }
                            LogRepository.e("Stability check failed. Retrying...")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        LogRepository.e("Execution cycle critical error: ${ZeroTrustLogRedactor.redact(e.localizedMessage.orEmpty(), config)}")
                    }

                    retryCount++
                }
            }
        }
    }

    // Known debt: the core start-up sequence is one long, branch-heavy function (status lines, retries,
    // fallbacks). It is the connection path and works; splitting it is scheduled behind the agent work.
    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private suspend fun runBinary(
        config: AetherConfig,
        attemptId: Long,
        bindAddress: String,
        onCodeRequired: () -> Unit,
        inputProvider: (suspend () -> String)?,
        shouldStart: () -> Boolean,
    ): Boolean = coroutineScope {
        var proc: Process? = null
        try {
            dataPlaneOk = false
            everReady = false
            val binaryFile = BinaryManager.prepareBinary(context)
            if (currentAttemptId.get() != attemptId || !shouldStart()) return@coroutineScope true

            val commandList = mutableListOf<String>()
            commandList.add(binaryFile.absolutePath)
            commandList.add("--bind")
            commandList.add(bindAddress)

            val routingFile = writeRoutingFile(config)
            if (routingFile != null) {
                commandList.add("--routes")
                commandList.add(routingFile.absolutePath)
            }

            val effectiveIp = config.effectiveIpMode()
            commandList.add(
                when (effectiveIp) {
                    AetherIpMode.IPV4 -> "-4"
                    AetherIpMode.IPV6 -> "-6"
                    else -> "--dual"
                },
            )

            if (config.h2Mode) commandList.add("--h2")
            if (config.protocol == AetherProtocol.MASQUE && config.echEnabled) commandList.add("--ech")
            if (config.protocol == AetherProtocol.MASQUE && config.echEnabled) commandList.add("auto")

            if (config.httpProxyEnabled) {
                val httpBindHost = bindAddress.substringBefore(':')
                commandList.add("--http-proxy")
                commandList.add("$httpBindHost:${config.httpPort}")
            }

            if (config.protocol == AetherProtocol.MASQUE && config.h2Mode && config.h2Fragment) {
                commandList.add("--fragment")
                commandList.add("--fragment-size")
                commandList.add(config.fragmentSize)
                commandList.add("--fragment-delay")
                commandList.add(config.fragmentDelay)
            }
            if (config.noDataCheck) commandList.add("--no-data-check")
            if (config.quickReconnect) commandList.add("--quick-reconnect") else commandList.add("--no-quick-reconnect")

            val wiwOuter = if (config.protocol == AetherProtocol.GOOL) config.wiwOuter.trim() else ""
            val wiwInner = if (config.protocol == AetherProtocol.GOOL) config.wiwInner.trim() else ""
            val hasWiwManual = wiwOuter.isNotEmpty() || wiwInner.isNotEmpty()
            val effectivePeerForCmd = if (!hasWiwManual && (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL) && config.wgPeer.isNotEmpty()) config.wgPeer else if (!hasWiwManual) config.peer else ""
            if (effectivePeerForCmd.isNotEmpty()) {
                commandList.add("--peer")
                commandList.add(effectivePeerForCmd)
            }
            if (!hasWiwManual && (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL) && effectivePeerForCmd.isNotEmpty()) {
                commandList.add("--wg-peer")
                commandList.add(effectivePeerForCmd)
            }
            if (config.protocol == AetherProtocol.GOOL) {
                if (wiwOuter.isNotEmpty()) {
                    commandList.add("--wiw-outer")
                    commandList.add(wiwOuter)
                }
                if (wiwInner.isNotEmpty()) {
                    commandList.add("--wiw-inner")
                    commandList.add(wiwInner)
                }
                if (!hasWiwManual && config.wiwScan && effectivePeerForCmd.isEmpty()) {
                    commandList.add("--wiw-scan")
                }
            }

            if ((config.protocol == AetherProtocol.WG) || (config.protocol == AetherProtocol.GOOL)) {
                commandList.add("--keepalive")
                commandList.add(if (config.keepaliveEnabled) config.keepalive.toString() else "0")
            }

            if (config.tlsGroups.isNotEmpty()) {
                commandList.add("--tls-groups")
                commandList.add(config.tlsGroups)
            }

            commandList.add("--validate-secs")
            commandList.add(config.validateSecs.toString())

            commandList.add("--reconnect-secs")
            commandList.add(config.reconnectSecs.toString())

            if (config.noProfileRetry) commandList.add("--no-profile-retry")

            commandList.addAll(ZeroTrustProcessArguments.publicArguments(config))

            if (config.dnsEnabled && config.dnsList.isNotEmpty()) {
                commandList.add("--dns")
                commandList.add(config.dnsList)
            }

            if (config.upstreamProxyEnabled && config.upstreamProxy.isNotEmpty()) {
                commandList.add("--upstream")
                commandList.add(config.upstreamProxy)
                if (config.upstreamProxy.startsWith("http://", ignoreCase = true)) commandList.add("--h2")
            }

            if (config.torEnabled) {
                when (config.torMode) {
                    TorMode.TOR -> commandList.add("--tor")
                    TorMode.TOR_REVERSE -> commandList.add("--tor-reverse")
                    TorMode.TOR_ONLY -> commandList.add("--tor-only")
                }
                val torPort = TorController.activePort(config)
                commandList.add("--tor-bind")
                commandList.add("127.0.0.1:$torPort")
                val torDir = java.io.File(context.filesDir, "tor")
                if (!torDir.exists()) torDir.mkdirs()
                commandList.add("--tor-dir")
                commandList.add(torDir.absolutePath)
                when (config.torBridgesMode.trim().lowercase()) {
                    "force" -> commandList.add("--tor-bridges")
                    "off" -> commandList.add("--no-tor-bridges")
                }
                config.torBridgeLines.split(";", "\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                    commandList.add("--tor-bridge")
                    commandList.add(it)
                }
                if (config.torPtDir.isNotBlank()) {
                    commandList.add("--tor-pt-dir")
                    commandList.add(config.torPtDir.trim())
                } else {
                    commandList.add("--tor-pt-dir")
                    commandList.add(torDir.absolutePath)
                }
                config.torPtBinaries.split(";", "\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                    commandList.add("--tor-pt")
                    commandList.add(it)
                }
            }
            val mimActive = config.protocol == AetherProtocol.MASQUE && config.mimEnabled
            val hasMimManual = config.mimOuter.isNotBlank() || config.mimInner.isNotBlank()
            if (mimActive) {
                commandList.add("--mim")
                if (config.mimOuter.isNotBlank()) {
                    commandList.add("--mim-outer")
                    commandList.add(config.mimOuter.trim())
                }
                if (config.mimInner.isNotBlank()) {
                    commandList.add("--mim-inner")
                    commandList.add(config.mimInner.trim())
                }
                if (config.mimScan && !hasMimManual) commandList.add("--mim-scan")
                if (hasMimManual) {
                    LogRepository.i("[MIM] manual mode outer=${config.mimOuter.trim().ifEmpty { "auto" }} inner=${config.mimInner.trim().ifEmpty { "auto" }}")
                } else if (config.mimScan) {
                    LogRepository.i("[MIM] full-scan mode")
                } else {
                    LogRepository.i("[MIM] auto mode without scan flag")
                }
            } else if (config.mimEnabled) {
                LogRepository.w("MIM ignored because it is MASQUE-only (protocol=${config.protocol.rawValue})")
            }
            if (!config.quicV2Probe) commandList.add("--no-quic-v2")
            if (config.firewallMark.isNotBlank()) {
                commandList.add("--mark")
                commandList.add(config.firewallMark.trim())
            }

            val pb = ProcessBuilder(commandList)
            pb.directory(context.filesDir)

            val env = pb.environment()
            env["AETHER_PROTOCOL"] = config.protocol.rawValue
            env["AETHER_NOIZE"] = config.noise.rawValue
            env["AETHER_SCAN"] = config.scanMode.rawValue
            env["AETHER_IP"] = config.effectiveIpMode().rawValue
            env["AETHER_SOCKS"] = bindAddress

            routingFile?.let { env["AETHER_ROUTES_FILE"] = it.absolutePath }

            if (config.h2Mode) env["AETHER_MASQUE_HTTP2"] = "1"
            if (config.protocol == AetherProtocol.MASQUE && config.echEnabled) env["AETHER_ECH"] = "auto"

            if (config.httpProxyEnabled) {
                val httpBindHost = bindAddress.substringBefore(':')
                env["AETHER_HTTP_PROXY"] = "$httpBindHost:${config.httpPort}"
            }

            if (config.protocol == AetherProtocol.MASQUE && config.h2Mode && config.h2Fragment) {
                env["AETHER_MASQUE_H2_FRAGMENT"] = "1"
                env["AETHER_MASQUE_H2_FRAGMENT_SIZE"] = config.fragmentSize
                env["AETHER_MASQUE_H2_FRAGMENT_DELAY"] = config.fragmentDelay
            }

            if (config.noDataCheck) {
                env["AETHER_MASQUE_NO_DATA_CHECK"] = "1"
                env["AETHER_WG_NO_DATA_CHECK"] = "1"
            }

            if (config.quickReconnect) env["AETHER_QUICK_RECONNECT"] = "1" else env["AETHER_QUICK_RECONNECT"] = "0"

            if (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL) {
                if (!hasWiwManual) {
                    if (config.wgPeer.isNotEmpty()) env["AETHER_WG_PEER"] = config.wgPeer else if (config.peer.isNotEmpty()) env["AETHER_WG_PEER"] = config.peer
                    if (config.peer.isNotEmpty()) env["AETHER_PEER"] = config.peer
                }
                if (config.protocol == AetherProtocol.GOOL) {
                    if (wiwOuter.isNotEmpty()) env["AETHER_WIW_OUTER_PEER"] = wiwOuter
                    if (wiwInner.isNotEmpty()) env["AETHER_WIW_INNER_PEER"] = wiwInner
                    if (!hasWiwManual && config.wiwScan && effectivePeerForCmd.isEmpty()) env["AETHER_WIW_PEERS"] = "auto"
                }
            } else {
                if (config.peer.isNotEmpty()) env["AETHER_PEER"] = config.peer
            }

            env["AETHER_WG_KEEPALIVE"] = if (config.keepaliveEnabled) config.keepalive.toString() else "0"
            env["AETHER_WG_ENDPOINT_COOLDOWN_SECS"] = config.wgEndpointCooldownSecs.toString()
            env["AETHER_MASQUE_VALIDATE_SECS"] = config.validateSecs.toString()
            env["AETHER_WG_VALIDATE_SECS"] = config.validateSecs.toString()
            if (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL) {
                // The core's own startup data check is a DNS probe to 8.8.8.8 that WARP egress answers
                // unreliably (it failed on links that carried real traffic fine). The app confirms the data
                // plane with real traffic instead, and a quiet tunnel counts as dead only after 30 s, so a
                // lossy DNS path cannot tear a working session down.
                env["AETHER_WG_NO_DATA_CHECK"] = "1"
                env["AETHER_WG_STALE_SECS"] = WG_STALE_SECS
            }
            env["AETHER_MASQUE_RECONNECT_SECS"] = config.reconnectSecs.toString()
            env["AETHER_WG_RECONNECT_SECS"] = config.reconnectSecs.toString()

            if (config.noProfileRetry) env["AETHER_WG_NO_PROFILE_RETRY"] = "1"
            if (config.tlsGroups.isNotEmpty()) env["AETHER_TLS_GROUPS"] = config.tlsGroups
            if (config.masqueMtu > 0) env["AETHER_MASQUE_MTU"] = config.masqueMtu.toString()
            if (config.netstackTcpRx > 0) env["AETHER_NETSTACK_TCP_RX"] = config.netstackTcpRx.toString()
            if (config.netstackTcpTx > 0) env["AETHER_NETSTACK_TCP_TX"] = config.netstackTcpTx.toString()

            if (config.protocol == AetherProtocol.ZERO_TRUST) {
                // The bundled Core v2.0 CLI only reads authentication from environment; keep sign-in working,
                // but track this hand-off as a P1 until the packaged Core supports a private pipe/FD API.
                if (config.teamName.isNotEmpty()) env["AETHER_TEAM"] = config.teamName
                when {
                    config.accessToken.isNotEmpty() -> env["AETHER_ACCESS_TOKEN"] = config.accessToken
                    config.accessId.isNotEmpty() || config.accessSecret.isNotEmpty() -> {
                        env["AETHER_ACCESS_CLIENT_ID"] = config.accessId
                        env["AETHER_ACCESS_CLIENT_SECRET"] = config.accessSecret
                    }
                    config.accessEmail.isNotEmpty() -> env["AETHER_ACCESS_EMAIL"] = config.accessEmail
                }
                if (config.useGateway) env["AETHER_GATEWAY"] = "1"
            }
            routingFile?.let {
                try {
                    it.setReadable(false, false)
                    it.setReadable(true, true)
                    it.setWritable(false, false)
                    it.setWritable(true, true)
                } catch (_: Exception) {}
            }
            if (config.dnsEnabled && config.dnsList.isNotEmpty()) env["AETHER_DNS"] = config.dnsList
            if (config.upstreamProxyEnabled && config.upstreamProxy.isNotEmpty()) env["AETHER_UPSTREAM"] = config.upstreamProxy
            if (config.torEnabled) {
                env["AETHER_TOR"] = when (config.torMode) {
                    TorMode.TOR -> "chain"
                    TorMode.TOR_REVERSE -> "reverse"
                    TorMode.TOR_ONLY -> "only"
                }
                val torPort = TorController.activePort(config)
                env["AETHER_TOR_BIND"] = "127.0.0.1:$torPort"
                val torDir = java.io.File(context.filesDir, "tor")
                if (!torDir.exists()) torDir.mkdirs()
                env["AETHER_TOR_DIR"] = torDir.absolutePath
                when (config.torBridgesMode.trim().lowercase()) {
                    "force" -> env["AETHER_TOR_BRIDGES"] = "auto"
                    "off" -> env["AETHER_TOR_BRIDGES"] = "off"
                }
                val manualBridges = config.torBridgeLines.split(";", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                if (manualBridges.isNotEmpty()) env["AETHER_TOR_BRIDGES"] = manualBridges.joinToString(";")
                val ptBinaries = config.torPtBinaries.split(";", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                if (ptBinaries.isNotEmpty()) env["AETHER_TOR_PT"] = ptBinaries.joinToString(";")
                env["AETHER_TOR_PT_DIR"] = config.torPtDir.trim().ifEmpty { torDir.absolutePath }
                if (config.torCountry.isNotBlank()) env["AETHER_TOR_COUNTRY"] = config.torCountry.trim().lowercase()
            }
            if (mimActive) {
                env["AETHER_PROTOCOL"] = "mim"
                if (config.mimOuter.isNotBlank()) env["AETHER_MIM_OUTER_PEER"] = config.mimOuter.trim()
                if (config.mimInner.isNotBlank()) env["AETHER_MIM_INNER_PEER"] = config.mimInner.trim()
                if (config.mimScan && !hasMimManual) env["AETHER_MIM_PEERS"] = "auto"
            }
            if (!config.quicV2Probe) env["AETHER_QUIC_V2"] = "0"
            if (config.firewallMark.isNotBlank()) env["AETHER_MARK"] = config.firewallMark.trim()
            if (config.halfCloseSecs > 0) env["AETHER_HALF_CLOSE_SECS"] = config.halfCloseSecs.toString()
            if (config.tcpKeepaliveSecs > 0) env["AETHER_TCP_KEEPALIVE_SECS"] = config.tcpKeepaliveSecs.toString()
            if (config.tcpConnectSecs > 0) env["AETHER_TCP_CONNECT_SECS"] = config.tcpConnectSecs.toString()
            if (config.maxClients > 0) env["AETHER_MAX_CLIENTS"] = config.maxClients.toString()
            env["AETHER_ROUTE_SNIFF"] = if (config.routeSniffing) "1" else "0"
            env["AETHER_ROUTE_SNIFF_MS"] = config.sniffingTimeoutMs.toString()
            env["AETHER_REPROVISION"] = if (config.reprovision) "1" else "0"

            // "auto" is High (1.17.3): the buffers are ceilings that grow on demand, not reservations — Medium's
            // 1 MB TCP receive buffer capped a download at ~7 MB/s on a 140 ms link, and the device log of 1.17.2
            // showed every core on Medium with the link far below what the edge could carry. An explicit choice
            // (Balanced / Power Saver) is passed through untouched for anyone who prefers it.
            env["AETHER_PERF_PROFILE"] =
                if (config.perfProfile == AetherPerfProfile.AUTO) AetherPerfProfile.HIGH.rawValue else config.perfProfile.rawValue
            env["AETHER_LOG_LEVEL"] = config.coreLogLevel.rawValue

            pb.redirectErrorStream(true)

            // First launch: the core provisions a WARP identity into <filesDir>/aether.toml when the file is missing.
            // Three cores starting at once (1.17.2: the session core and two probes) each provisioned one and
            // overwrote each other's — three handshakes on a fresh radio, the first one at 865 ms. So while the
            // file is missing only the first core starts; the others wait for it to appear (the core writes it
            // within seconds of a successful provisioning) or, at most, this long, then start anyway.
            val warpIdentity = config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL || config.protocol == AetherProtocol.ZERO_TRUST
            if (probeMode && warpIdentity) awaitWarpIdentity(config.protocol)

            // A TCP connect probe misses sockets that are bound but not listening yet (and ports in reuse delay).
            // Verify every local listener immediately before spawning the native core. This is still a preflight,
            // not an atomic reservation, so scout slots remain unique until each runner has claimed its port.
            val bindHost = bindAddress.substringBeforeLast(':').removeSurrounding("[", "]")
            val socksPort = corePortTag.toIntOrNull() ?: 0
            val portsToCheck = LocalPortAvailability.requiredCoreListenerPorts(
                socksPort = socksPort,
                httpProxyEnabled = config.httpProxyEnabled,
                httpProxyPort = coreHttpPortTag.toIntOrNull() ?: 0,
            )
            var portsFree = LocalPortAvailability.awaitBindable(bindHost, portsToCheck, 1_000L)
            if (!portsFree) {
                // A same-app helper that inherited the listener outlives its parent core. Name it and reap it before
                // deciding the port is really taken, instead of refusing every start until the old listener leaves.
                CoreOrphans.reapListenerOwners(portsToCheck.toSet())
                portsFree = LocalPortAvailability.awaitBindable(bindHost, portsToCheck, PORT_BIND_WAIT_MS)
            }
            if (!portsFree) {
                val blocked = LocalPortAvailability.unavailablePorts(bindHost, portsToCheck).ifEmpty { portsToCheck }
                val blockedDescription = blocked.joinToString { port ->
                    if (port == socksPort) "SOCKS port $port" else "HTTP proxy port $port"
                }
                bindFailureDetail = "$blockedDescription is still occupied"
                bindFailed.set(true)
                LogRepository.e("[AetherCore] $bindFailureDetail after ${PORT_BIND_WAIT_MS / 1000}s -> refusing to spawn a duplicate core", "AetherCore")
                updateState(ConnectionStatus.ERROR, attemptId)
                return@coroutineScope false
            }

            // Stop and spawn share this gate. stop() changes the attempt id under this same gate, so it either
            // invalidates this start before spawn or sees and kills the registered child afterwards—never a gap
            // where stop returns before ProcessBuilder has produced a child.
            proc = withContext(Dispatchers.IO + NonCancellable) {
                processLifecycle.startIfCurrent(
                    isCurrent = { currentAttemptId.get() == attemptId && shouldStart() },
                    start = {
                        processStartPending = true
                        try {
                            pb.start()
                        } catch (error: Exception) {
                            processStartPending = false
                            throw error
                        }
                    },
                    register = { child ->
                        try {
                            val registered = synchronized(lock) {
                                if (currentAttemptId.get() == attemptId) {
                                    process = child
                                    true
                                } else {
                                    if (process?.isAlive != true) process = child
                                    false
                                }
                            }
                            if (!registered) LogRepository.w("[AetherCore] process start attempt $attemptId was invalidated while spawning; reaping the child")
                        } finally {
                            processStartPending = false
                        }
                    },
                )
            }
            if (proc == null || currentAttemptId.get() != attemptId || !shouldStart()) {
                proc?.let { child ->
                    stopAndWaitForProcess(child, "invalidated start attempt $attemptId")
                    if (!child.isAlive) synchronized(lock) { if (process === child) process = null }
                }
                return@coroutineScope true
            }

            val inputJob = ProcessInputPump.start(
                scope = this,
                inputProvider = inputProvider,
                outputStream = { proc!!.outputStream },
                onSent = { LogRepository.d("Sent input to binary") },
                onFailure = { exception ->
                    if (currentAttemptId.get() == attemptId) {
                        LogRepository.w("Process input pipe closed: ${ZeroTrustLogRedactor.redact(exception.localizedMessage.orEmpty(), config)}")
                    }
                },
            )

            BufferedReader(InputStreamReader(proc!!.inputStream)).use { reader ->
                var line: String?
                while (currentCoroutineContext().isActive && (currentAttemptId.get() == attemptId)) {
                    line = try {
                        reader.readLine()
                    } catch (e: java.io.IOException) {
                        if (currentAttemptId.get() != attemptId) null else throw e
                    } ?: break

                    parseOutputLine(line, attemptId, config, onCodeRequired)
                    if (bindFailed.get()) {
                        // The core keeps retrying its tunnel on a port it can never bind; nothing good can come of it.
                        LogRepository.w("[AetherCore] stopping this core: its listener port is taken", "AetherCore")
                        runCatching { proc?.destroyForcibly() }
                        break
                    }
                }
            }

            inputJob?.cancel()
            val exitCode = try { withContext(Dispatchers.IO) { proc.waitFor() } } catch (_: Exception) { -1 }
            if (currentAttemptId.get() == attemptId) {
                LogRepository.i("Core process terminated (Exit code: $exitCode)")
            }
            exitCode == 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (currentAttemptId.get() == attemptId) {
                LogRepository.e("Binary runtime error: ${ZeroTrustLogRedactor.redact(e.localizedMessage.orEmpty(), config)}")
                return@coroutineScope false
            }
            true
        } finally {
            // Do not clear the process reference before it has actually exited: port allocators must still see its
            // listener while cleanup is in progress, and stop() uses this same gate as its spawn barrier.
            processLifecycle.withLock {
                proc?.let { child ->
                    stopAndWaitForProcess(child, "runBinary cleanup attempt $attemptId")
                    if (!child.isAlive) synchronized(lock) { if (process === child) process = null }
                }
            }
        }
    }

    private fun stopAndWaitForProcess(proc: Process, reason: String): Boolean {
        if (!proc.isAlive) return true
        runCatching { proc.destroyForcibly() }
            .onFailure { LogRepository.w("[Core] destroyForcibly failed during $reason: ${it.localizedMessage}") }
        val exited = try {
            proc.waitFor(PORT_RELEASE_WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            false
        }
        if (!exited) {
            LogRepository.w("[Core] process did not exit within ${PORT_RELEASE_WAIT_MS}ms during $reason; ${ownershipSnapshot().logDescription()}")
        }
        return exited
    }

    private fun isZeroTrustCodePrompt(line: String): Boolean {
        return line.contains("code") && (
            line.contains("enter") || line.contains("login") || line.contains("verif") ||
            line.contains("confirm") || line.contains("otp") || line.contains("one-time") ||
            line.contains("type the") || line.contains("paste") || line.contains("prompt")
        )
    }

    @Suppress("CyclomaticComplexMethod") // one branch per core status line; a table would hide the protocol
    private suspend fun parseOutputLine(line: String, attemptId: Long, config: AetherConfig, onCodeRequired: () -> Unit) {
        if (currentAttemptId.get() != attemptId) return

        val protocol = config.protocol
        val lower = line.lowercase()
        val safeLine = ZeroTrustLogRedactor.redact(line, config)

        // The SOCKS listener only: the core's HTTP proxy port is a different one, and a clash there is not a reason
        // to give up a core whose data plane is fine.
        if (lower.contains("listener cannot use") || (lower.contains("address already in use") && corePortTag.isNotEmpty() && lower.contains(corePortTag))) {
            bindFailed.set(true)
            bindFailureDetail = "SOCKS listener port ${corePortTag.ifEmpty { "?" }} is taken by another process (another VPN app or a leftover core)"
            LogRepository.e("[AetherCore] $bindFailureDetail; the core cannot listen there", "AetherCore")
            updateState(ConnectionStatus.ERROR, attemptId)
            return
        }

        val isBroken = lower.contains("broken pipe") || lower.contains("stream closed")
        if (isBroken) {
            val cause = when {
                lower.contains("upstream") || lower.contains("socks") -> "UPSTREAM_PSIPHON_CLOSED"
                lower.contains("h2") || lower.contains("stream") -> "H2_STREAM_PEER_CLOSED"
                else -> "BROKEN_PIPE_UNKNOWN"
            }
            LogRepository.e("[AetherCore] $cause: $safeLine", "AetherCore")
            if (!PsiphonController.isConnected() && !TorController.isConnected()) {
                LogRepository.e("[AetherCore] Chain upstream down; delaying reconnect 5s before retry", "AetherCore")
                delay(5000.milliseconds)
            }
        } else {
            val source = if (lower.contains("tor")) "Tor" else "AetherCore"
            val tagged = if (corePortTag.isEmpty()) safeLine else "[$corePortTag] $safeLine"
            when {
                lower.contains(" error ") || lower.contains("[error]") -> LogRepository.e(tagged, source)
                lower.contains(" warn ") || lower.contains("[warn]") -> LogRepository.w(tagged, source)
                else -> LogRepository.i(tagged, source)
            }
        }

        if (lower.contains("failed with every aethernoize profile") && pinnedPeer.isNotBlank()) {
            val dead = pinnedPeerFailures.incrementAndGet()
            if (dead == PINNED_EDGE_DEAD_AFTER) {
                LogRepository.e("[AetherCore] the pinned edge answered no profile $dead times in a row -> dropping the pin so the core can scan", "AetherCore")
                onPinnedEdgeDead?.invoke()
            }
        }

        if (isZeroTrustCodePrompt(lower)) {
            onCodeRequired()
            return
        }

        if (lower.contains("masque")) {
            MimOuterRegex.find(line)?.let { LastMimHops.outer = it.groupValues[1].trim().trimEnd(',', ';') }
            MimReadyRegex.find(line)?.let {
                LastMimHops.outer = it.groupValues[1].trim().trimEnd(',', ';')
                LastMimHops.inner = it.groupValues[2].trim().trimEnd(',', ';')
            }
        }

        if (lower.contains("tor")) {
            val bootstrapMatch = Regex("""bootstrapp?ed?\s+(\d{1,3})\s*%""").find(lower)
            if (bootstrapMatch != null) {
                bootstrapMatch.groupValues.getOrNull(1)?.toIntOrNull()?.let { TorController.notifyBootstrap(it) }
            }
            if (lower.contains("tor is ready") || lower.contains("leaves through tor") || lower.contains("way out")) {
                TorController.notifyCoreReady()
                TorController.notifyBootstrap(100)
                val readyPort = Regex("""127\.0\.0\.1:(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
                TorController.notifySocksListening(readyPort ?: TorController.currentPort())
                TorController.notifyProxyReady(readyPort ?: TorController.currentPort())
            } else if (lower.contains("tor socks5 listening")) {
                val listenPort = Regex("""127\.0\.0\.1:(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
                TorController.notifySocksListening(listenPort ?: TorController.currentPort())
            }
        }

        val edgeAt = line.indexOf(EDGE_MARK)
        if (edgeAt >= 0) {
            line.substring(edgeAt + EDGE_MARK.length).trim().split(' ').firstOrNull()?.takeIf { it.isNotEmpty() && it.length <= 64 }?.let { currentEdge = it }
        }

        val isCriticalError = (lower.contains("fatal") || lower.contains("panic")) &&
                !lower.contains("socksbridge") &&
                !lower.contains("connection failed")

        val isLost = lower.contains("tunnel lost") ||
                     lower.contains("handshake timeout") ||
                     lower.contains("handshake failed") ||
                     lower.contains("connection refused") ||
                     lower.contains("all gateways failed") ||
                     lower.contains("broken pipe") ||
                     lower.contains("stream closed") ||
                     lower.contains("tunnel ended") ||
                     lower.contains("tunnel exited")

        when {
            lower.contains("scanning") -> {
                goolOuterValidated = false
                dataPlaneOk = false
                quickRetryPending.set(false)
                // The gate belongs to the session: a search core rescanning must not close it under the live link
                // (the bridge then reset every new flow until something re-probed the core).
                if (!probeMode) SocksGate.setReady(SocksReadiness.NOT_READY)
                updateState(ConnectionStatus.STARTING, attemptId)
            }
            lower.contains("validating") -> {
                if (_connectionStatus.value == ConnectionStatus.STARTING) updateState(ConnectionStatus.VALIDATING, attemptId)
            }
            lower.contains("tls established") || lower.contains("tls handshake complete") -> {
                if (protocol == AetherProtocol.MASQUE) updateState(ConnectionStatus.VALIDATING, attemptId)
                else if (protocol == AetherProtocol.WG) updateState(ConnectionStatus.VALIDATING, attemptId)
            }
            lower.contains("connect-ip status: 200") || lower.contains("connect-ip established") -> {
                quickRetryPending.set(false)
                dataPlaneOk = true
                updateState(ConnectionStatus.DATAPLANE_VALIDATED, attemptId)
            }
            protocol == AetherProtocol.GOOL && lower.contains("tunnel validated") -> {
                if (lower.contains("outer") && lower.contains("tunnel validated")) {
                    goolOuterValidated = true
                    updateState(ConnectionStatus.VALIDATING, attemptId)
                } else if (lower.contains("inner") && lower.contains("tunnel validated") && goolOuterValidated) {
                    quickRetryPending.set(false)
                    dataPlaneOk = true
                    updateState(ConnectionStatus.DATAPLANE_VALIDATED, attemptId)
                }
            }
            lower.contains("tunnel validated") || lower.contains("data-plane verification passed") || lower.contains("data plane verification passed") -> {
                if (protocol != AetherProtocol.GOOL) {
                    quickRetryPending.set(false)
                    dataPlaneOk = true
                    updateState(ConnectionStatus.DATAPLANE_VALIDATED, attemptId)
                }
            }
            lower.contains("socks") && lower.contains("listening") -> {
                if (dataPlaneOk) {
                    updateState(ConnectionStatus.SOCKS_READY, attemptId)
                } else {
                    LogRepository.i("[AetherCore] socks listening before data-plane validation; deferring SOCKS_READY", "AetherCore")
                }
            }

            lower.contains("reconnecting") || isLost -> {
                if (isReconnecting.compareAndSet(false, true)) {
                    goolOuterValidated = false
                    dataPlaneOk = false
                    if (!probeMode) SocksGate.setReady(SocksReadiness.NOT_READY)
                    if (!probeMode && (PsiphonController.isConnected() || TorController.isConnected()) && quickRetryPending.compareAndSet(false, true)) {
                        // A search core's "connection refused" on its forced peer is not the session's gateway going away.
                        LogRepository.i("[AetherCore] Cached gateway lost; scheduling single 3s quick retry (chain up)", "AetherCore")
                    }
                    updateState(ConnectionStatus.RECONNECTING, attemptId)
                    scope.launch {
                        delay(100.milliseconds)
                        isReconnecting.set(false)
                    }
                }
            }
            isCriticalError -> {
                val current = _connectionStatus.value
                if (current != ConnectionStatus.RUNNING && current != ConnectionStatus.RECONNECTING) {
                    updateState(ConnectionStatus.ERROR, attemptId)
                }
            }
        }
    }

    private fun updateState(state: ConnectionStatus, attemptId: Long = currentAttemptId.get()) {
        if (currentAttemptId.get() == attemptId) {
            if (state == ConnectionStatus.SOCKS_READY || state == ConnectionStatus.RUNNING || state == ConnectionStatus.DATAPLANE_VALIDATED) everReady = true
            _connectionStatus.value = state
        }
    }

    private fun writeRoutingFile(config: AetherConfig): java.io.File? {
        val block = config.routingRules.filter { it.mode == RoutingMode.BLOCK }
        val direct = IranBypass.directRuleLines(config) { asset ->
            runCatching { context.assets.open(asset).bufferedReader().use { it.readText() } }.getOrNull()
        }

        // Automatic ad and tracker blocking: the list is not user-maintained. A user TUNNEL or DIRECT rule for the same
        // domain, or for one of its parent domains, removes it from the block list, so the user keeps control.
        val adMatcher = AdBlockLists.matcherFor(context, config.adBlockEnabled)
        val userAllow = config.routingRules.filter { it.mode != RoutingMode.BLOCK }
            .map { it.pattern.trim().lowercase().removePrefix("domain:") }
        fun allowedByUser(domain: String): Boolean =
            userAllow.any { a -> a == domain || domain.endsWith(".$a") }
        val adCount = adMatcher.blockedCount

        if (block.isEmpty() && direct.isEmpty() && adCount == 0) return null

        return try {
            // One file per core (by its port), written atomically: the session core and up to three probe cores start
            // at once, and a shared path had one core reading the half-written list of another — a truncated [direct]
            // list is exactly how Iranian sites end up in the tunnel.
            val file = java.io.File(context.filesDir, "routing${if (corePortTag.isEmpty()) "" else "-$corePortTag"}.ast")
            val content = StringBuilder()

            if (block.isNotEmpty() || adCount > 0) {
                content.append("[block]\n")
                block.forEach { content.append(formatCoreRoutingPattern(it.pattern)).append("\n") }
                var adWritten = 0
                if (adCount > 0) {
                    adMatcher.domains().forEach { domain ->
                        if (!allowedByUser(domain)) {
                            content.append("domain:").append(domain).append("\n")
                            adWritten++
                        }
                    }
                    // Logged for every core, the session core included (it is the one with a port tag): this line is the
                    // only evidence that the automatic list reached the core the user is actually connected through.
                    val coreLabel = if (corePortTag.isEmpty()) "" else " (port $corePortTag)"
                    LogRepository.i("[AdBlock] core routing$coreLabel: $adWritten ad/tracker domains blocked (list of $adCount)")
                }
                content.append("\n")
            }
            if (direct.isNotEmpty()) {
                content.append("[direct]\n")
                direct.forEach { content.append(it).append("\n") }
                content.append("\n")
                LogRepository.i("[Route] direct rules for the core: ${direct.size} (${if (IranBypass.isEnabled(config)) "Iran system list on" else "Iran system list off"})")
            }

            val tmp = java.io.File(context.filesDir, file.name + ".tmp")
            tmp.writeText(content.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(content.toString())
                tmp.delete()
            }
            file
        } catch (e: Exception) {
            LogRepository.e("Failed to write routing file: ${e.localizedMessage}")
            null
        }
    }

    /** Serialize controller-attempt invalidation with the final check immediately before ProcessBuilder.start(). */
    fun invalidateControllerAttempt(invalidate: () -> Unit) {
        processLifecycle.withLock(invalidate)
    }

    fun stop() {
        val waitedForStartAt = System.currentTimeMillis()
        // Change the attempt id and snapshot ownership under the same gate as ProcessBuilder.start(). If a spawn is
        // already in flight, stop waits until it is registered, then kills it; if stop wins, that attempt cannot spawn.
        val (jobToCancel, procToDestroy) = processLifecycle.withLock {
            synchronized(lock) {
                currentAttemptId.incrementAndGet()
                LastMimHops.clear()
                _connectionStatus.value = ConnectionStatus.STOPPED
                val job = runnerJob
                val child = process
                runnerJob = null
                job to child
            }
        }
        val startWaitMs = System.currentTimeMillis() - waitedForStartAt
        if (startWaitMs >= 50) LogRepository.i("[Core] stop waited ${startWaitMs}ms for in-flight process lifecycle work to settle")

        jobToCancel?.cancel()
        procToDestroy?.let { child ->
            if (stopAndWaitForProcess(child, "runner stop")) {
                synchronized(lock) { if (process === child) process = null }
            }
        }

        LogRepository.i("System core shutdown initiated.")
    }

    fun release() {
        stop()
        scope.cancel()
    }

    private companion object {
        /** The identity the core provisions on first use (its working directory is the app's files dir). */
        const val IDENTITY_FILE = "aether.toml"
        /** The inner-hop identity GOOL provisions (the core names it <config>-secondary.toml). */
        const val SECONDARY_IDENTITY_FILE = "aether-secondary.toml"
        /** How long a core waits for another one's provisioning before starting anyway. */
        const val IDENTITY_WAIT_MS = 15_000L
        /** When the current provisioning started (0 = none): the first core through takes it, the others wait for the file. */
        val provisioningSince = AtomicLong(0L)
        /** The core's own announcement of the endpoint it settled on, e.g. "[+] using cloudflare edge 188.114.98.1:1701". */
        const val EDGE_MARK = "using cloudflare edge "
        const val PORT_RELEASE_WAIT_MS = 400L
        /** A killed core may release one of its paired SOCKS/HTTP listeners later than the old 3 s preflight. */
        const val PORT_BIND_WAIT_MS = 8_000L
    }
}

/** Core processes an earlier app process left behind (a crash or a kill ends the app, not its children). */
object CoreOrphans {
    /**
     * Kills the core processes an earlier app process left behind (a crash or a kill ends the app, not its
     * children). They go on holding the core ports — "Mux could not bind 127.0.0.1:1819 (EADDRINUSE)" in the
     * 1.18.7 and 1.18.9 device logs, a session with no listener behind the TUN — and keep sending handshakes
     * and padding on the user's data. Called at app startup and after the relevant session runners have been asked to stop.
     * The exact app-owned executable and UID are checked so an unrelated process with the same filename is never targeted.
     */
    fun killOrphanCores(context: Context): Int {
        val ownUid = android.os.Process.myUid()
        val ownedExecutables = setOf(
            File(context.applicationInfo.nativeLibraryDir, "libaether.so"),
            File(context.filesDir, "bin/aether_core"),
        ).mapNotNull { runCatching { it.canonicalPath }.getOrNull() }.toSet()
        if (ownedExecutables.isEmpty()) return 0

        var signalled = 0
        val entries = runCatching { File("/proc").listFiles() }.getOrNull() ?: return 0
        for (entry in entries) {
            val pid = entry.name.toIntOrNull() ?: continue
            if (pid == android.os.Process.myPid()) continue
            if (processUid(entry) != ownUid) continue
            if (processExecutables(entry).none { isOwnedCoreExecutable(it, ownedExecutables) }) continue
            val sent = runCatching { android.os.Process.killProcess(pid); true }.getOrDefault(false)
            if (sent) {
                signalled++
                LogRepository.w("[Core] orphan core process $pid termination requested (owned binary still held its ports)")
            }
        }
        return signalled
    }

    /** One same-UID process holding a LISTEN socket on a port this app needs. */
    internal data class ListenerOwner(val pid: Int, val port: Int, val description: String)

    /** Result of [listenerOwners]: the owners we may terminate, and the ports whose holder /proc hid from us. */
    internal data class ListenerScan(val owners: List<ListenerOwner>, val unreadablePorts: Set<Int>)

    /**
     * Maps LISTEN sockets on [wanted] ports to their inode, from the lines of /proc/net/tcp or /proc/net/tcp6.
     * State 0A is TCP_LISTEN; field 1 is local "HEX_ADDR:HEX_PORT" and field 9 is the inode.
     */
    internal fun parseListenInodes(procNetLines: List<String>, wanted: Set<Int>): Map<Long, Int> {
        val inodes = LinkedHashMap<Long, Int>()
        for (line in procNetLines.drop(1)) {
            val fields = line.trim().split(Regex("\\s+"))
            if (fields.size < 10 || fields[3] != "0A") continue
            val port = fields[1].substringAfterLast(':').toIntOrNull(16) ?: continue
            if (port !in wanted) continue
            val inode = fields[9].toLongOrNull() ?: continue
            if (inode != 0L) inodes[inode] = port
        }
        return inodes
    }

    /**
     * Finds same-UID processes that hold a LISTEN socket on [ports]. A core's helper child inherits the listening
     * socket, so killing the core's own pid leaves the port held, and the exe-name match in [killOrphanCores] never
     * sees that child. Only this app's UID is considered, so another app's listener is never a target.
     */
    internal fun listenerOwners(ports: Set<Int>): ListenerScan {
        val wanted = ports.filter { it in 1..65_535 }.toSet()
        if (wanted.isEmpty()) return ListenerScan(emptyList(), emptySet())
        val inodes = LinkedHashMap<Long, Int>()
        for (name in listOf("/proc/net/tcp", "/proc/net/tcp6")) {
            val lines = runCatching { File(name).readLines() }.getOrNull() ?: continue
            inodes.putAll(parseListenInodes(lines, wanted))
        }
        if (inodes.isEmpty()) return ListenerScan(emptyList(), emptySet())

        val ownUid = android.os.Process.myUid()
        val ownPid = android.os.Process.myPid()
        val matched = mutableSetOf<Long>()
        val owners = mutableListOf<ListenerOwner>()
        val entries = runCatching { File("/proc").listFiles() }.getOrNull().orEmpty()
        for (entry in entries) {
            val pid = entry.name.toIntOrNull() ?: continue
            if (pid == ownPid) continue
            if (processUid(entry) != ownUid) continue
            val fds = runCatching { File(entry, "fd").listFiles() }.getOrNull() ?: continue
            for (fd in fds) {
                val target = runCatching { android.system.Os.readlink(fd.path) }.getOrNull() ?: continue
                if (!target.startsWith("socket:[")) continue
                val inode = target.removePrefix("socket:[").removeSuffix("]").toLongOrNull() ?: continue
                val port = inodes[inode] ?: continue
                matched += inode
                val description = processExecutables(entry).firstOrNull() ?: "unknown executable"
                owners += ListenerOwner(pid, port, description)
            }
        }
        val unreadable = inodes.filterKeys { it !in matched }.values.toSet()
        return ListenerScan(owners.distinctBy { it.pid to it.port }, unreadable)
    }

    /** Terminates the same-UID listener owners found by [listenerOwners]. Returns how many were signalled. */
    fun reapListenerOwners(ports: Set<Int>): Int {
        val scan = listenerOwners(ports)
        var signalled = 0
        for (owner in scan.owners.distinctBy { it.pid }) {
            LogRepository.w("[Core] port ${owner.port} is held by same-app process ${owner.pid} (${owner.description}); terminating it")
            if (runCatching { android.os.Process.killProcess(owner.pid); true }.getOrDefault(false)) signalled++
        }
        if (scan.unreadablePorts.isNotEmpty()) {
            LogRepository.w("[Core] port(s) ${scan.unreadablePorts.sorted().joinToString()} are held by a process /proc does not let this app inspect; cannot reap it")
        } else if (scan.owners.isEmpty()) {
            // No LISTEN socket on these ports is visible from /proc/net/tcp{,6}: either nothing holds them any more, or
            // /proc/net does not expose the holder to this app. The log must say which, or the next device log proves nothing.
            LogRepository.w("[Core] no LISTEN socket on port(s) ${ports.sorted().joinToString()} is visible in /proc/net/tcp{,6} (gone, or /proc/net hidden from this app)")
        }
        return signalled
    }

    internal fun isOwnedCoreExecutable(executablePath: String, ownedExecutables: Set<String>): Boolean =
        executablePath.removeSuffix(" (deleted)") in ownedExecutables

    private fun processExecutables(entry: File): List<String> {
        val procExe = runCatching { File(entry, "exe").canonicalPath }.getOrNull()
        val cmdline = runCatching { File(entry, "cmdline").readBytes() }.getOrNull()
        val firstArgument = cmdline?.let { bytes ->
            val end = bytes.indexOf(0).let { if (it <= 0) bytes.size else it }
            String(bytes, 0, end).takeIf { it.isNotBlank() }
        }
        return listOfNotNull(procExe, firstArgument).map { it.removeSuffix(" (deleted)") }.distinct()
    }

    private fun processUid(entry: File): Int? = runCatching {
        val line = File(entry, "status").useLines { lines -> lines.firstOrNull { it.startsWith("Uid:") } }
            ?: return@runCatching null
        line.substringAfter(':').trim().split(Regex("\\s+")).firstOrNull()?.toIntOrNull()
    }.getOrNull()
}
