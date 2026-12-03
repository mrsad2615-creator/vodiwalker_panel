package io.github.immaghzbad.aetherst.core

import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Process
import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.shared.data.AetherConfigRepository
import io.github.immaghzbad.aetherst.shared.data.ActiveProxyProvider
import io.github.immaghzbad.aetherst.shared.data.IpInfoRepository
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.model.SessionTraffic
import io.github.immaghzbad.aetherst.shared.model.*
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

object SocksGate {
    private val _readiness = MutableStateFlow(SocksReadiness.NOT_READY)
    val readiness: StateFlow<SocksReadiness> = _readiness.asStateFlow()
    fun setReady(v: SocksReadiness) { _readiness.value = v }
}

interface ConnectionControl {
    suspend fun start()
    suspend fun stop()
    fun submitLoginCode(code: String)
}

class ConnectionController private constructor(context: Context) : ConnectionControl {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var runner: AetherProcessRunner = AetherProcessRunner(appContext)
    private var runnerStatusJob: Job? = null
    // ---- best & strongest connection (scout) ------------------------------------------------
    private var scout: ConnectionScout? = null
    @Volatile private var scoutSessionConfig: AetherConfig? = null
    /** Saved best link applied at the start of this session (null = normal connect). */
    @Volatile private var scoutStartOverride: ConnectionScout.SavedBest? = null
    /** True while the core is being swapped under a live tunnel; core events are ignored meanwhile. */
    @Volatile private var coreSwitching = false
    /** Core that was replaced by a switch and is still serving the flows opened before it. */
    private var retiredRunner: AetherProcessRunner? = null
    private var mux: SocksMux? = null
    /** Port the active core listens on (the user-facing port, or +1/+2 when the mux owns it). */
    @Volatile private var activeCorePort = 1819
    @Volatile private var activeBindHost = "127.0.0.1"
    // ---- connect timing (for the "connected in" badge) -----------------------------------------
    @Volatile private var connectStartedAt = 0L
    @Volatile private var connectAdopted = false
    private val mutex = Mutex()
    private val activeAttemptId = AtomicLong(0)
    private val loginCodeChannel = Channel<String>(Channel.CONFLATED)

    private var timerJob: Job? = null
    // ---- Two-layer link: keeps the Psiphon road alive under the Cloudflare tunnel ------------
    @Volatile private var dualLayerWatchJob: Job? = null
    /** Wall-clock until which a failed two-layer connect is not retried (the next connect goes single-layer). */
    @Volatile private var dualLayerCooldownUntil: Long = 0L
    // ---- Instant connect: the core is kept warm before the user swipes -----------------
    @Volatile private var preWarmConfig: AetherConfig? = null
    @Volatile private var preWarmBind: String = ""
    @Volatile private var preWarmBindPort: Int = 1819
    private var preWarmWatchJob: Job? = null
    private var preWarmScheduleJob: Job? = null
    private val preWarmMutex = Mutex()
    private var durationSeconds = 0L
    private var baseTx = 0L
    private var baseRx = 0L
    private var accumulatedTx = 0L
    private var accumulatedRx = 0L
    private var lastEngineTx = 0L
    private var lastEngineRx = 0L
    private var prevTotalTx = 0L
    private var prevTotalRx = 0L
    private var hasManualTraffic = false
    private var useTrafficStatsFallback = true

    companion object {
        const val ACTION_STATUS_CHANGED = "io.github.immaghzbad.aetherst.STATUS_CHANGED"

        /** Two-layer link budgets: the Psiphon road must come up fast or the connect goes single-layer. */
        const val DUAL_LAYER_PSIPHON_START_MS: Long = 12_000L
        /** Layer 1: how long Psiphon may take to report its tunnel (it can be slow on a filtered network). */
        const val ROAD_CONNECT_WAIT_MS: Long = 45_000L
        /** Layer 1: grace after the tunnel notice before the core is handed the road. */
        const val ROAD_GRACE_MS: Long = 1_500L
        /** Layer 2: how long the core may take to validate its tunnel through the road. */
        const val TWO_LAYER_CORE_BUDGET_MS: Long = 45_000L
        /** Single-layer try after a two-layer failure: bounded so the Psiphon last resort is still reached. */
        const val SINGLE_LAYER_AFTER_TWO_LAYER_BUDGET_MS: Long = 35_000L
        /** Last resort: how long Psiphon-alone may take to report its tunnel. */
        const val LAST_RESORT_PSIPHON_WAIT_SEC: Int = 45
        /** Dashboard phases of a two-layer connect (Bridge.dualLayerPhase). */
        const val DUAL_LAYER_PHASE_ROAD = 1
        const val DUAL_LAYER_PHASE_CORE = 2
        /** Two-layer watchdog: how long the road may stay down before it is restarted, and how often. */
        const val DUAL_LAYER_WATCH_TICK_MS: Long = 5_000L
        const val DUAL_LAYER_WATCH_GRACE_MS: Long = 15_000L
        const val DUAL_LAYER_WATCH_MAX_RESTARTS: Int = 2
        const val DUAL_LAYER_COOLDOWN_MS: Long = 15 * 60_000L

        @Volatile
        private var INSTANCE: ConnectionController? = null

        private val _status = MutableStateFlow(ConnectionStatus.STOPPED)
        val status: StateFlow<ConnectionStatus> = _status.asStateFlow()
        
        @Volatile
        var lastKnownStatus: ConnectionStatus = ConnectionStatus.STOPPED
            private set

        @Volatile
        var psiphonChaining: Boolean = false
            private set

        @Volatile
        var torChaining: Boolean = false
            private set

        @Volatile
        var mimGuardActive: Boolean = false
            private set

        private val _isWaitingForCode = MutableStateFlow(false)
        val isWaitingForCode: StateFlow<Boolean> = _isWaitingForCode.asStateFlow()

        private fun notifyStatusChanged(context: Context, newStatus: ConnectionStatus) {
            lastKnownStatus = newStatus
            _status.value = newStatus
            Bridge.statusOverride.value = newStatus
            val intent = Intent(ACTION_STATUS_CHANGED)
            intent.putExtra("status", newStatus.name)
            intent.setPackage(context.packageName)
            context.sendBroadcast(intent)
        }

        fun getInstance(context: Context): ConnectionController {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ConnectionController(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun updateIsWaitingForCode(waiting: Boolean) {
            _isWaitingForCode.value = waiting
            Bridge.isWaitingForCode.value = waiting
        }
    }

    init {
        attachRunner(runner)
        registerNetworkCallback()
        // Keep a warm core in step with configuration changes made while disconnected.
        scope.launch {
            runCatching {
                AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config
                    .drop(1)
                    .collect { newCfg ->
                        val warm = preWarmConfig ?: return@collect
                        if (warm.coreSignature() != newCfg.effectiveZeroTrustConfig().coreSignature()) {
                            LogRepository.i("[Controller] Config changed while core was pre-warmed -> refreshing warm core")
                            cancelPreWarm()
                            preWarm()
                        }
                    }
            }
        }
        // Best-connection mode toggled while connected: start or stop the scout right away.
        scope.launch {
            runCatching {
                AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config
                    .drop(1)
                    .collect { newCfg -> onConfigChangedWhileRunning(newCfg) }
            }
        }
    }

    /** Follows the active core's status; re-attached whenever a switch replaces the core. */
    private fun attachRunner(r: AetherProcessRunner) {
        runnerStatusJob?.cancel()
        runnerStatusJob = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            r.connectionStatus.drop(1).collect { coreStatus ->
                handleCoreStatus(coreStatus)
            }
        }
    }

    /** Every time the network comes back (or gets validated) the warm core is re-armed. */
    private fun registerNetworkCallback() {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    scope.launch {
                        delay(1500)
                        runCatching { preWarm() }
                    }
                }
                override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                    if (caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        scope.launch {
                            delay(500)
                            runCatching { preWarm() }
                        }
                    }
                }
            })
        }.onFailure { LogRepository.w("[Controller] Network callback not registered: ${it.localizedMessage}") }
    }


    override fun submitLoginCode(code: String) {
        updateIsWaitingForCode(false)
        loginCodeChannel.trySend(code)
    }

    fun markReconnecting() {
        if (_status.value == ConnectionStatus.RUNNING || _status.value == ConnectionStatus.TUN_ACTIVE) {
            notifyStatusChanged(appContext, ConnectionStatus.RECONNECTING)
        }
    }

    override suspend fun start() {
        val attemptId: Long
        mutex.withLock {
            if (_status.value == ConnectionStatus.RUNNING || _status.value == ConnectionStatus.VALIDATING) return
            connectStartedAt = System.currentTimeMillis()
            connectAdopted = false
            attemptId = System.currentTimeMillis()
            activeAttemptId.set(attemptId)
            notifyStatusChanged(appContext, ConnectionStatus.STARTING)
        }
        try {
            val config = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config.value.effectiveZeroTrustConfig()
            // Best-connection mode: the cores live on +1/+2 and the mux owns the configured port,
            // so a link switch never leaves the engine without a listener. Decided before the warm
            // core is looked at so the adoption check knows which port the core must be on.
            val useMux = config.bestConnectionEnabled && scoutSupported(config)
            val userPort = config.socksPort.toIntOrNull() ?: 1819
            val corePort = if (useMux) userPort + 1 else userPort
            // Instant connect: a core pre-warmed with exactly this configuration is adopted as-is
            // (its MASQUE session is already up); one warmed for another configuration is torn down.
            preWarmScheduleJob?.cancel(); preWarmScheduleJob = null
            preWarmWatchJob?.cancel(); preWarmWatchJob = null
            val warm = preWarmConfig
            preWarmConfig = null
            if (warm != null) {
                if (warm.coreSignature() == config.coreSignature() && preWarmBindPort == corePort) {
                    LogRepository.i("[Controller] Adopting pre-warmed core -> instant connect")
                    connectAdopted = true
                } else {
                    LogRepository.i("[Controller] Pre-warmed core is stale (${if (warm.coreSignature() == config.coreSignature()) "port" else "config"} changed) -> restarting")
                    runCatching { runner.stop() }
                    var waited = 0
                    while (waited < 2000 && isPortListening("127.0.0.1", preWarmBindPort)) { delay(100); waited += 100 }
                }
            }
            var effectiveConfig = config
            if (useMux && (config.httpPort.toIntOrNull() ?: -1) == corePort) {
                effectiveConfig = config.copy(httpPort = (userPort + 3).toString())
                LogRepository.i("[Controller] HTTP listener moved to port ${effectiveConfig.httpPort} (the core itself listens on $corePort in best-connection mode)")
            }
            if (CloakController.isSupported(config)) {
                val cloakStarted = runNativeBounded(30000L, "Cloak.start") { CloakController.start(appContext, config) } == true
                if (cloakStarted && CloakController.isRunning()) {
                    effectiveConfig = config.copy(peer = CloakController.getEffectivePeer(config))
                    LogRepository.i("[Controller] Cloak active, routing MASQUE via ${effectiveConfig.peer}")
                }
            }
            // Two-layer link (v7): Psiphon is the inner road of the Cloudflare tunnel. Decided here, before the chain
            // branches, so that a Psiphon chain flag the user turned on is honoured as "Psiphon in the path" (the
            // two-layer link below) instead of the legacy Psiphon-over-core chain. Psiphon-alone keeps its own path.
            val twoLayerWanted = effectiveConfig.dualLayer &&
                System.currentTimeMillis() >= dualLayerCooldownUntil &&
                ActiveProxyProvider.torProxyUrl == null &&
                !(effectiveConfig.upstreamProxyEnabled && effectiveConfig.upstreamProxy.isNotBlank()) &&
                runCatching { Class.forName("ca.psiphon.PsiphonTunnel") }.isSuccess
            val psiphonSupported = PsiphonController.isSupported(effectiveConfig) && effectiveConfig.chainProvider == ChainProvider.PSIPHON &&
                !(twoLayerWanted && !effectiveConfig.psiphonOnly)
            val torSupported = TorController.isSupported(effectiveConfig) && effectiveConfig.chainProvider == ChainProvider.TOR
            val bindHost = if (effectiveConfig.shareHotspot) "0.0.0.0" else "127.0.0.1"
            activeCorePort = corePort
            activeBindHost = bindHost
            if (useMux) {
                runCatching { mux?.stop() }
                mux = null
                val m = SocksMux(bindHost, userPort)
                try {
                    m.start(corePort)
                    mux = m
                    LogRepository.i("[Controller] Link switching armed: core on $bindHost:$corePort, engine dials $bindHost:$userPort via mux")
                } catch (e: Exception) {
                    // Port taken by something else: fall back to the plain layout for this session.
                    LogRepository.w("[Controller] Mux could not bind $bindHost:$userPort (${e.localizedMessage}) -> in-place switching only")
                    activeCorePort = userPort
                }
            } else {
                runCatching { mux?.stop() }
                mux = null
            }
            scoutStartOverride = null
            Bridge.lastResortActive.value = false
            // Best-connection mode: the scout searches BEFORE the core comes up, so the tunnel is raised on
            // the strongest measured link. A remembered best link is only seeded into that search.
            // Not for the two-layer link: every probe would have to go through Psiphon (10 s+ each), so the core
            // scans for its Cloudflare edge through the road itself instead.
            val useScout = scoutSupported(config) && config.bestConnectionEnabled && !twoLayerWanted
            if (useScout) {
                stopScout()
                scout = newScout()
            }
            scoutSessionConfig = effectiveConfig
            val bindAddress = "$bindHost:$activeCorePort"
            if (bindHost != "127.0.0.1") {
                LogRepository.w("[Controller] SOCKS5 listener bound to $bindAddress - not loopback, anyone who can reach this address can use the tunnel")
            }
            if (effectiveConfig.httpProxyEnabled && bindHost != "127.0.0.1") {
                LogRepository.w("[Controller] HTTP listener bound to $bindHost:${effectiveConfig.httpPort} - not loopback, anyone who can reach this address can use the tunnel")
            }
            hasManualTraffic = false
            accumulatedTx = 0L
            accumulatedRx = 0L
            lastEngineTx = 0L
            lastEngineRx = 0L
            prevTotalTx = 0L
            prevTotalRx = 0L
            useTrafficStatsFallback = effectiveConfig.connectionMode != ConnectionMode.TUNNEL
            val rawTx = TrafficStats.getUidTxBytes(Process.myUid())
            val rawRx = TrafficStats.getUidRxBytes(Process.myUid())
            baseTx = if (rawTx == TrafficStats.UNSUPPORTED.toLong() || rawTx < 0) 0L else rawTx
            baseRx = if (rawRx == TrafficStats.UNSUPPORTED.toLong() || rawRx < 0) 0L else rawRx
            if (torSupported) {
                torChaining = true
                startTorChain(effectiveConfig, bindAddress, attemptId)
                return
            }
            if (psiphonSupported) {
                psiphonChaining = true
                if (effectiveConfig.psiphonOnly) {
                    startPsiphonOnly(effectiveConfig, attemptId)
                    return
                }
                if (effectiveConfig.protocol == AetherProtocol.MASQUE) {
                    val masqueOrder = effectiveConfig.psiphonMasqueOrder.lowercase().trim()
                    if (masqueOrder == "psiphon_first") {
                        LogRepository.i("[Controller] Psiphon MASQUE order=psiphon-first -> starting Psiphon direct first")
                        runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) }
                        if (PsiphonController.isRunning()) {
                            if (awaitPsiphonStable()) {
                                LogRepository.i("[Controller] Psiphon settled (stable), proceeding to chain core")
                                effectiveConfig = effectiveConfig.copy(upstreamProxyEnabled = true, upstreamProxy = PsiphonController.getUpstreamProxy())
                                ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                LogRepository.i("[Controller] Psiphon active, chaining via ${effectiveConfig.upstreamProxy} outer=${effectiveConfig.protocol}")
                                if (status.value == ConnectionStatus.RUNNING) {
                                    notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                                }
                                psiphonChaining = false
                                if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                                    throw IllegalStateException("Core failed via psiphon chain")
                                }
                            } else {
                                LogRepository.e("[Controller] Psiphon not connected/stable over MASQUE - chain requires Psiphon, aborting")
                                ActiveProxyProvider.psiphonProxyUrl = null
                                PsiphonController.stop()
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon not connected/stable over MASQUE")
                            }
                        } else {
                            LogRepository.e("[Controller] Psiphon failed to start over MASQUE - chain requires Psiphon, aborting")
                            ActiveProxyProvider.psiphonProxyUrl = null
                            psiphonChaining = false
                            runCatching { runner.stop() }
                            throw IllegalStateException("Psiphon failed to start over MASQUE")
                        }
                        return
                    }
                    if (masqueOrder == "auto") {
                        LogRepository.i("[Controller] Psiphon MASQUE order=auto -> racing MASQUE direct against Psiphon direct, winner completes the chain")
                        val raceWinner = coroutineScope {
                            val masqueLeg = async {
                                try {
                                    startAetherInternal(effectiveConfig, bindAddress, attemptId)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    false
                                }
                            }
                            val psiphonLeg = async {
                                try {
                                    val started = runNativeBounded<Unit>(30000L, "Psiphon.race") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) } != null && PsiphonController.isRunning()
                                    if (!started) return@async false
                                    awaitPsiphonStable()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    false
                                }
                            }
                            var masqueOk = false
                            var psiphonOk = false
                            var masqueDone = false
                            var psiphonDone = false
                            while (!masqueOk && !psiphonOk && (!masqueDone || !psiphonDone)) {
                                if (activeAttemptId.get() != attemptId) {
                                    masqueLeg.cancel()
                                    psiphonLeg.cancel()
                                    return@coroutineScope "stale"
                                }
                                if (!masqueDone && masqueLeg.isCompleted) {
                                    masqueDone = true
                                    masqueOk = runCatching { masqueLeg.await() }.getOrDefault(false)
                                }
                                if (!psiphonDone && psiphonLeg.isCompleted) {
                                    psiphonDone = true
                                    psiphonOk = runCatching { psiphonLeg.await() }.getOrDefault(false)
                                }
                                if (!masqueOk && !psiphonOk) delay(500.milliseconds)
                            }
                            masqueLeg.cancel()
                            psiphonLeg.cancel()
                            when {
                                masqueOk -> "masque"
                                psiphonOk -> "psiphon"
                                else -> null
                            }
                        }
                        if (raceWinner == "stale") return
                        if (raceWinner == "masque") {
                            LogRepository.i("[Controller] Race won by MASQUE direct, completing masque-first chain")
                            runCatching { PsiphonController.stop() }
                            delay(500.milliseconds)
                            if (status.value == ConnectionStatus.RUNNING) {
                                notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                            }
                            val httpUpstream = "http://127.0.0.1:${effectiveConfig.httpPort}"
                            runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) }
                            if (PsiphonController.isRunning()) {
                                if (awaitPsiphonStable()) {
                                    ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                    LogRepository.i("[Controller] Psiphon over MASQUE ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                                    try { val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply { action = "io.github.immaghzbad.aetherst.SWITCH_HEV"; putExtra("host", "127.0.0.1"); putExtra("port", 3080) }; appContext.startService(intent) } catch (_: Exception) {}
                                    notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
                                } else {
                                    LogRepository.e("[Controller] Psiphon not connected over MASQUE via http - chain requires Psiphon, aborting")
                                    ActiveProxyProvider.psiphonProxyUrl = null
                                    PsiphonController.stop()
                                    psiphonChaining = false
                                    runCatching { runner.stop() }
                                    throw IllegalStateException("Psiphon not connected over MASQUE")
                                }
                            } else {
                                LogRepository.e("[Controller] Psiphon failed to start over MASQUE - chain requires Psiphon, aborting")
                                ActiveProxyProvider.psiphonProxyUrl = null
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon failed to start over MASQUE")
                            }
                            return
                        }
                        if (raceWinner == "psiphon") {
                            LogRepository.i("[Controller] Race won by Psiphon direct, completing psiphon-first chain")
                            runCatching { runner.stop() }
                            delay(500.milliseconds)
                            effectiveConfig = effectiveConfig.copy(upstreamProxyEnabled = true, upstreamProxy = PsiphonController.getUpstreamProxy())
                            ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                            LogRepository.i("[Controller] Psiphon active, chaining via ${effectiveConfig.upstreamProxy} outer=${effectiveConfig.protocol}")
                            if (status.value == ConnectionStatus.RUNNING) {
                                notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                            }
                            psiphonChaining = false
                            if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                                throw IllegalStateException("Core failed via psiphon chain")
                            }
                            return
                        }
                        LogRepository.e("[Controller] MASQUE auto race failed on both legs - chain requires a winner, aborting")
                        ActiveProxyProvider.psiphonProxyUrl = null
                        PsiphonController.stop()
                        psiphonChaining = false
                        runCatching { runner.stop() }
                        throw IllegalStateException("MASQUE auto race failed on both legs")
                    }
                    LogRepository.i("[Controller] Psiphon MASQUE order=masque-first (chainMode=${effectiveConfig.psiphonChainMode} order=${effectiveConfig.psiphonMasqueOrder})")
                    if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                        throw IllegalStateException("Core failed direct MASQUE")
                    }
                    if (status.value == ConnectionStatus.RUNNING) {
                        notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                    }
                    val httpUpstream = "http://127.0.0.1:${effectiveConfig.httpPort}"
                    runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) }
                    if (PsiphonController.isRunning()) {
                        if (awaitPsiphonStable()) {
                            ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                            LogRepository.i("[Controller] Psiphon over MASQUE ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                            try { val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply { action = "io.github.immaghzbad.aetherst.SWITCH_HEV"; putExtra("host", "127.0.0.1"); putExtra("port", 3080) }; appContext.startService(intent) } catch (_: Exception) {}
                            notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
                        } else {
                            LogRepository.e("[Controller] Psiphon not connected over MASQUE via http - chain requires Psiphon, aborting")
                            ActiveProxyProvider.psiphonProxyUrl = null
                            PsiphonController.stop()
                            psiphonChaining = false
                            runCatching { runner.stop() }
                            throw IllegalStateException("Psiphon not connected over MASQUE")
                        }
                    } else {
                        LogRepository.e("[Controller] Psiphon failed to start over MASQUE - chain requires Psiphon, aborting")
                        ActiveProxyProvider.psiphonProxyUrl = null
                        psiphonChaining = false
                        runCatching { runner.stop() }
                        throw IllegalStateException("Psiphon failed to start over MASQUE")
                    }
                    return
                }
                when (effectiveConfig.psiphonChainMode) {
                    PsiphonChainMode.ALWAYS -> {
                        val isWireGuardFamily = effectiveConfig.protocol == AetherProtocol.WG || effectiveConfig.protocol == AetherProtocol.GOOL
                        val masqueOrder = effectiveConfig.psiphonMasqueOrder
                        val shouldCoreFirst = isWireGuardFamily || (effectiveConfig.protocol == AetherProtocol.MASQUE && (masqueOrder == "masque_first" || masqueOrder == "auto"))
                        if (shouldCoreFirst) {
                            val modeDesc = if (isWireGuardFamily) "Psiphon over ${effectiveConfig.protocol} via http" else "MASQUE first -> Psiphon via http ($masqueOrder)"
                            LogRepository.i("[Controller] Psiphon ALWAYS $modeDesc")
                            if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                                if (effectiveConfig.protocol == AetherProtocol.MASQUE && masqueOrder == "auto") {
                                    LogRepository.w("[Controller] MASQUE direct failed, falling back to Psiphon first")
                                } else {
                                    throw IllegalStateException("Core failed direct ${effectiveConfig.protocol}")
                                }
                            }
                            if (status.value == ConnectionStatus.RUNNING) {
                                notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                            }
                            val httpUpstream = "http://127.0.0.1:${effectiveConfig.httpPort}"
                            runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) }
                            if (PsiphonController.isRunning()) {
                                if (awaitPsiphonStable()) {
                                    ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                    LogRepository.i("[Controller] Psiphon over ${effectiveConfig.protocol} ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                                    try { val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply { action = "io.github.immaghzbad.aetherst.SWITCH_HEV"; putExtra("host", "127.0.0.1"); putExtra("port", 3080) }; appContext.startService(intent) } catch (_: Exception) {}
                                    notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
                                } else {
                                    if (effectiveConfig.protocol == AetherProtocol.MASQUE && masqueOrder == "auto") {
                                        LogRepository.w("[Controller] Psiphon not connected over MASQUE auto, trying Psiphon first fallback")
                                        runCatching { runner.stop() }
                                        delay(800.milliseconds)
                                        runNativeBounded<Unit>(30000L, "Psiphon.start2") { PsiphonController.start(appContext, effectiveConfig, upstream = null) }
                                        var w2 = 0
                                        while (w2 < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); w2++ }
                                        var s2 = 0
                                        while (s2 < 25 && !PsiphonController.stableFor(10000)) { delay(1000.milliseconds); s2++ }
                                        if (PsiphonController.isConnected() && PsiphonController.stableFor(10000)) {
                                            effectiveConfig = effectiveConfig.copy(upstreamProxyEnabled = true, upstreamProxy = PsiphonController.getUpstreamProxy())
                                            ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                            if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                                                throw IllegalStateException("Core failed via psiphon chain fallback")
                                            }
                                        } else {
                                            LogRepository.e("[Controller] Psiphon not connected over ${effectiveConfig.protocol} after fallback - aborting chain")
                                            PsiphonController.stop()
                                            ActiveProxyProvider.psiphonProxyUrl = null
                                            psiphonChaining = false
                                            runCatching { runner.stop() }
                                            throw IllegalStateException("Psiphon not connected over ${effectiveConfig.protocol}")
                                        }
                                    } else {
                                        LogRepository.e("[Controller] Psiphon not connected over ${effectiveConfig.protocol} - chain requires Psiphon, aborting")
                                        PsiphonController.stop()
                                        ActiveProxyProvider.psiphonProxyUrl = null
                                        psiphonChaining = false
                                        runCatching { runner.stop() }
                                        throw IllegalStateException("Psiphon not connected over ${effectiveConfig.protocol}")
                                    }
                                }
                            } else {
                                LogRepository.e("[Controller] Psiphon failed to start over ${effectiveConfig.protocol} - chain requires Psiphon, aborting")
                                ActiveProxyProvider.psiphonProxyUrl = null
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon failed to start over ${effectiveConfig.protocol}")
                            }
                        } else {
                            LogRepository.i("[Controller] Psiphon ALWAYS mode -> psiphon-first chain")
                            runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) }
                            if (PsiphonController.isRunning()) {
                                var waitPsiphon = 0
                                while (waitPsiphon < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); waitPsiphon++ }
                                var stableWait = 0
                                while (stableWait < 25 && !PsiphonController.stableFor(10000)) { delay(1000.milliseconds); stableWait++ }
                                if (PsiphonController.isConnected() && PsiphonController.stableFor(10000)) {
                                    LogRepository.i("[Controller] Psiphon settled (stable), proceeding to chain core")
                                    effectiveConfig = effectiveConfig.copy(upstreamProxyEnabled = true, upstreamProxy = PsiphonController.getUpstreamProxy())
                                    ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                    LogRepository.i("[Controller] Psiphon active, chaining via ${effectiveConfig.upstreamProxy} outer=${effectiveConfig.protocol}")
                                } else {
                                    LogRepository.e("[Controller] Psiphon not connected/stable - chain requires Psiphon, aborting")
                                    ActiveProxyProvider.psiphonProxyUrl = null
                                    PsiphonController.stop()
                                    psiphonChaining = false
                                    runCatching { runner.stop() }
                                    throw IllegalStateException("Psiphon not connected/stable")
                                }
                            } else {
                                LogRepository.e("[Controller] Psiphon failed to start - chain requires Psiphon, aborting")
                                ActiveProxyProvider.psiphonProxyUrl = null
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon failed to start")
                            }
                            psiphonChaining = false
                            if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                                throw IllegalStateException("Core failed via psiphon chain")
                            }
                        }
                    }
                    PsiphonChainMode.FALLBACK -> {
                        val isWireGuardFamilyFallback = effectiveConfig.protocol == AetherProtocol.WG || effectiveConfig.protocol == AetherProtocol.GOOL
                        var directSuccess = false
                        try {
                            LogRepository.i("[Controller] Psiphon FALLBACK mode -> trying direct first")
                            directSuccess = startAetherInternal(effectiveConfig, bindAddress, attemptId)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            LogRepository.w("[Controller] Direct aether failed: ${e.localizedMessage}")
                            runCatching { cleanup(attemptId) }
                            delay(500.milliseconds)
                            if (activeAttemptId.get() != attemptId) return
                            notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                        }
                        if (directSuccess) {
                            LogRepository.i("[Controller] Direct aether ready, chaining Psiphon over it via http://127.0.0.1:${effectiveConfig.httpPort}")
                            notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                            var psiphonReady = false
                            try {
                                val httpUpstream = "http://127.0.0.1:${effectiveConfig.httpPort}"
                                val started = runNativeBounded<Unit>(30000L, "Psiphon.bg") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) } != null && PsiphonController.isRunning()
                                if (started) {
                                    var waitPsiphon = 0
                                    while (waitPsiphon < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); waitPsiphon++ }
                                    var stableWait = 0
                                    while (stableWait < 25 && !PsiphonController.stableFor(10000)) { delay(1000.milliseconds); stableWait++ }
                                    psiphonReady = PsiphonController.isConnected() && PsiphonController.stableFor(10000)
                                }
                            } catch (_: Exception) {}
                            if (psiphonReady) {
                                ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                LogRepository.i("[Controller] Psiphon over direct ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                                try {
                                    val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply {
                                        action = "io.github.immaghzbad.aetherst.SWITCH_HEV"
                                        putExtra("host", "127.0.0.1")
                                        putExtra("port", 3080)
                                    }
                                    appContext.startService(intent)
                                } catch (_: Exception) {}
                                psiphonChaining = false
                                notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
                                return
                            } else {
                                LogRepository.e("[Controller] Psiphon not ready after direct aether - chain requires Psiphon, aborting")
                                PsiphonController.stop()
                                ActiveProxyProvider.psiphonProxyUrl = null
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon not ready after direct aether")
                            }
                        }
                        if (isWireGuardFamilyFallback) {
                            LogRepository.w("[Controller] Direct ${effectiveConfig.protocol} failed, WireGuard cannot be chained over Psiphon SOCKS (code 7 UDP); failing")
                            throw IllegalStateException("WireGuard family cannot fallback via Psiphon SOCKS")
                        }
                        LogRepository.i("[Controller] Fallback to psiphon-first chain")
                        runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) }
                        if (PsiphonController.isRunning()) {
                            var waitPsiphon = 0
                            while (waitPsiphon < 30 && !PsiphonController.isConnected()) {
                                delay(1000.milliseconds)
                                waitPsiphon++
                            }
                            var stableWait = 0
                            while (stableWait < 25 && !PsiphonController.stableFor(10000)) {
                                delay(1000.milliseconds)
                                stableWait++
                            }
                            if (PsiphonController.isConnected() && PsiphonController.stableFor(10000)) {
                                LogRepository.i("[Controller] Psiphon settled (stable), proceeding to chain core")
                                effectiveConfig = effectiveConfig.copy(upstreamProxyEnabled = true, upstreamProxy = PsiphonController.getUpstreamProxy())
                                ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                LogRepository.i("[Controller] Psiphon active, chaining via ${effectiveConfig.upstreamProxy} outer=${effectiveConfig.protocol}")
                            } else {
                                LogRepository.e("[Controller] Psiphon not connected/stable - chain requires Psiphon, aborting")
                                ActiveProxyProvider.psiphonProxyUrl = null
                                PsiphonController.stop()
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon not connected/stable")
                            }
                        } else {
                            LogRepository.e("[Controller] Psiphon failed to start in fallback - chain requires Psiphon, aborting")
                            ActiveProxyProvider.psiphonProxyUrl = null
                            psiphonChaining = false
                            runCatching { runner.stop() }
                            throw IllegalStateException("Psiphon failed to start in fallback")
                        }
                        psiphonChaining = false
                        if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                            throw IllegalStateException("Core failed via psiphon chain")
                        }
                    }
                    else -> {
                        val isWireGuardFamily = effectiveConfig.protocol == AetherProtocol.WG || effectiveConfig.protocol == AetherProtocol.GOOL
                        if (isWireGuardFamily) {
                            var directSuccess = false
                            try {
                                LogRepository.i("[Controller] Psiphon AUTO WireGuard family -> direct first for Psiphon over ${effectiveConfig.protocol}")
                                directSuccess = startAetherInternal(effectiveConfig, bindAddress, attemptId)
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                LogRepository.w("[Controller] Direct aether failed: ${e.localizedMessage}")
                                runCatching { cleanup(attemptId) }
                                delay(500.milliseconds)
                                if (activeAttemptId.get() != attemptId) return
                                notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                            }
                            if (directSuccess) {
                                LogRepository.i("[Controller] Direct ${effectiveConfig.protocol} ready, chaining Psiphon over it via http://127.0.0.1:${effectiveConfig.httpPort}")
                                notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                                var psiphonReady = false
                                try {
                                    val httpUpstream = "http://127.0.0.1:${effectiveConfig.httpPort}"
                                    val started = runNativeBounded<Unit>(30000L, "Psiphon.bg") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) } != null && PsiphonController.isRunning()
                                    if (started) {
                                        var waitPsiphon = 0
                                        while (waitPsiphon < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); waitPsiphon++ }
                                        var stableWait = 0
                                        while (stableWait < 25 && !PsiphonController.stableFor(10000)) { delay(1000.milliseconds); stableWait++ }
                                        psiphonReady = PsiphonController.isConnected() && PsiphonController.stableFor(10000)
                                    }
                                } catch (_: Exception) {}
                                if (psiphonReady) {
                                    ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                    LogRepository.i("[Controller] Psiphon over ${effectiveConfig.protocol} ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                                    try {
                                        val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply {
                                            action = "io.github.immaghzbad.aetherst.SWITCH_HEV"
                                            putExtra("host", "127.0.0.1")
                                            putExtra("port", 3080)
                                        }
                                        appContext.startService(intent)
                                    } catch (_: Exception) {}
                                    psiphonChaining = false
                                    notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
                                    return
                                } else {
                                    LogRepository.e("[Controller] Psiphon not ready over ${effectiveConfig.protocol} after direct - chain requires Psiphon, aborting")
                                    PsiphonController.stop()
                                    ActiveProxyProvider.psiphonProxyUrl = null
                                    psiphonChaining = false
                                    runCatching { runner.stop() }
                                    throw IllegalStateException("Psiphon not ready over ${effectiveConfig.protocol}")
                                }
                            }
                            LogRepository.e("[Controller] Direct ${effectiveConfig.protocol} failed and Psiphon over HTTP also failed - aborting")
                            throw IllegalStateException("WireGuard family cannot fallback via Psiphon SOCKS")
                        } else {
                        val masqueOrder = effectiveConfig.psiphonMasqueOrder.lowercase().trim()
                        if (masqueOrder != "aether_first") {
                            LogRepository.i("[Controller] Psiphon AUTO MASQUE -> psiphon-first chain (order=$masqueOrder)")
                            runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) }
                            if (PsiphonController.isRunning()) {
                                var waitPsiphon = 0
                                while (waitPsiphon < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); waitPsiphon++ }
                                var stableWait = 0
                                while (stableWait < 25 && !PsiphonController.stableFor(10000)) { delay(1000.milliseconds); stableWait++ }
                                if (PsiphonController.isConnected() && PsiphonController.stableFor(10000)) {
                                    LogRepository.i("[Controller] Psiphon settled (stable), proceeding to chain core")
                                    effectiveConfig = effectiveConfig.copy(upstreamProxyEnabled = true, upstreamProxy = PsiphonController.getUpstreamProxy())
                                    ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                    LogRepository.i("[Controller] Psiphon active, chaining via ${effectiveConfig.upstreamProxy} outer=${effectiveConfig.protocol}")
                                    notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                                    psiphonChaining = false
                                    if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                                        throw IllegalStateException("Core failed via psiphon chain")
                                    }
                                    return
                                } else {
                                    LogRepository.e("[Controller] Psiphon not connected/stable over ${effectiveConfig.protocol} - chain requires Psiphon, aborting")
                                    PsiphonController.stop()
                                    ActiveProxyProvider.psiphonProxyUrl = null
                                    psiphonChaining = false
                                    runCatching { runner.stop() }
                                    throw IllegalStateException("Psiphon not connected/stable over ${effectiveConfig.protocol}")
                                }
                            } else {
                                LogRepository.e("[Controller] Psiphon failed to start over ${effectiveConfig.protocol} - chain requires Psiphon, aborting")
                                ActiveProxyProvider.psiphonProxyUrl = null
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon failed to start over ${effectiveConfig.protocol}")
                            }
                        }
                        var directSuccess = false
                        try {
                            LogRepository.i("[Controller] Psiphon AUTO mode -> trying direct first")
                            directSuccess = startAetherInternal(effectiveConfig, bindAddress, attemptId)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            LogRepository.w("[Controller] Direct aether failed: ${e.localizedMessage}")
                            runCatching { cleanup(attemptId) }
                            delay(500.milliseconds)
                            if (activeAttemptId.get() != attemptId) return
                            notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                        }
                        if (directSuccess) {
                            LogRepository.i("[Controller] Direct aether ready, now waiting for Psiphon to chain egress")
                            notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                            var psiphonReady = false
                            try {
                                val started = runNativeBounded<Unit>(30000L, "Psiphon.bg") { PsiphonController.start(appContext, effectiveConfig, upstream = null) } != null && PsiphonController.isRunning()
                                if (started) {
                                    var waitPsiphon = 0
                                    while (waitPsiphon < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); waitPsiphon++ }
                                    var stableWait = 0
                                    while (stableWait < 25 && !PsiphonController.stableFor(10000)) { delay(1000.milliseconds); stableWait++ }
                                    psiphonReady = PsiphonController.isConnected() && PsiphonController.stableFor(10000)
                                }
                            } catch (_: Exception) {}
                            if (psiphonReady) {
                                LogRepository.i("[Controller] Re-chaining aether via Psiphon for Psiphon egress")
                                runCatching { runner.stop() }
                                delay(800.milliseconds)
                                if (activeAttemptId.get() != attemptId) return
                                notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                                effectiveConfig = effectiveConfig.copy(upstreamProxyEnabled = true, upstreamProxy = PsiphonController.getUpstreamProxy())
                                ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                LogRepository.i("[Controller] Restarting aether via Psiphon ${effectiveConfig.upstreamProxy}")
                                psiphonChaining = false
                                if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                                    throw IllegalStateException("Core failed via psiphon chain after direct")
                                }
                                try {
                                    val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply {
                                        action = "io.github.immaghzbad.aetherst.SWITCH_HEV"
                                        putExtra("host", "127.0.0.1")
                                        putExtra("port", 3080)
                                    }
                                    appContext.startService(intent)
                                } catch (_: Exception) {}
                                return
                            } else {
                                LogRepository.e("[Controller] Psiphon not ready after direct aether - chain requires Psiphon, aborting")
                                PsiphonController.stop()
                                ActiveProxyProvider.psiphonProxyUrl = null
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon not ready after direct aether")
                            }
                        }
                        LogRepository.i("[Controller] Fallback to psiphon-first chain")
                        runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) }
                        if (PsiphonController.isRunning()) {
                            var waitPsiphon = 0
                            while (waitPsiphon < 30 && !PsiphonController.isConnected()) {
                                delay(1000.milliseconds)
                                waitPsiphon++
                            }
                            var stableWait = 0
                            while (stableWait < 25 && !PsiphonController.stableFor(10000)) {
                                delay(1000.milliseconds)
                                stableWait++
                            }
                            if (PsiphonController.isConnected() && PsiphonController.stableFor(10000)) {
                                LogRepository.i("[Controller] Psiphon settled (stable), proceeding to chain core")
                                effectiveConfig = effectiveConfig.copy(upstreamProxyEnabled = true, upstreamProxy = PsiphonController.getUpstreamProxy())
                                ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                LogRepository.i("[Controller] Psiphon active, chaining via ${effectiveConfig.upstreamProxy} outer=${effectiveConfig.protocol}")
                            } else {
                                LogRepository.e("[Controller] Psiphon not connected/stable in fallback - chain requires Psiphon, aborting")
                                ActiveProxyProvider.psiphonProxyUrl = null
                                PsiphonController.stop()
                                psiphonChaining = false
                                runCatching { runner.stop() }
                                throw IllegalStateException("Psiphon not connected/stable in fallback")
                            }
                        } else {
                            LogRepository.e("[Controller] Psiphon failed to start in fallback - chain requires Psiphon, aborting")
                            ActiveProxyProvider.psiphonProxyUrl = null
                            psiphonChaining = false
                            runCatching { runner.stop() }
                            throw IllegalStateException("Psiphon failed to start in fallback")
                        }
                        psiphonChaining = false
                        if (!startAetherInternal(effectiveConfig, bindAddress, attemptId)) {
                            throw IllegalStateException("Core failed via psiphon chain")
                        }
                        }
                    }
                }
            } else {
                ActiveProxyProvider.psiphonProxyUrl = null
                ActiveProxyProvider.torProxyUrl = null
                // ---- v7 two-layer link: the Cloudflare tunnel rides inside Psiphon -----------------------
                // Layer 1: Psiphon comes up as a plain SOCKS road. Layer 2: the core dials its Cloudflare edge
                // through that road, so the exit IP stays Cloudflare while Psiphon hides the dial from the filter.
                // A SOCKS5 road carries TCP only, so the tunnel goes over HTTP/2 (WireGuard's UDP cannot ride it).
                // Any failure falls through to the single-layer connect below, then to the Psiphon last resort.
                var ok = false
                var search: ConnectionScout.SearchResult? = null
                var twoLayerTried = false
                if (twoLayerWanted && activeAttemptId.get() == attemptId) {
                    twoLayerTried = true
                    val road = bringUpPsiphonRoad(effectiveConfig)
                    if (road != null && activeAttemptId.get() == attemptId) {
                        effectiveConfig = roadConfig(effectiveConfig, road)
                        scoutSessionConfig = effectiveConfig
                        // HEV keeps pointing at the core (not 3080): TUN -> core(SOCKS) -> Psiphon -> Cloudflare.
                        Bridge.dualLayerActive.value = true
                        LogRepository.i("[Controller] Two-layer link active: ${effectiveConfig.protocol} over HTTP/2 inside Psiphon via $road")
                        Bridge.dualLayerPhase.value = DUAL_LAYER_PHASE_CORE
                        ok = try {
                            startAetherInternal(effectiveConfig, bindAddress, attemptId, maxWaitMs = TWO_LAYER_CORE_BUDGET_MS)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            LogRepository.w("[Controller] Two-layer link: core did not come up through Psiphon (${e.localizedMessage})")
                            false
                        }
                        Bridge.dualLayerPhase.value = 0
                        if (ok) {
                            LogRepository.i("[Controller] Two-layer link up: ${effectiveConfig.protocol} tunnel validated through Psiphon")
                        }
                    } else {
                        LogRepository.w("[Controller] Two-layer link failed (Psiphon leg) -> single-layer ${effectiveConfig.protocol}")
                    }
                }
                if (!ok && activeAttemptId.get() == attemptId) {
                    val bounded = if (twoLayerTried) SINGLE_LAYER_AFTER_TWO_LAYER_BUDGET_MS else null
                    if (twoLayerTried) {
                        if (Bridge.dualLayerActive.value) {
                            LogRepository.w("[Controller] Two-layer link failed (core did not come up through Psiphon) -> single-layer ${config.protocol}")
                        }
                        Bridge.dualLayerActive.value = false
                        // A running Psiphon is kept for the last resort below; it is let go once the single-layer link is up.
                        runCatching { runner.stop() }
                        waitForPortFree(bindHost, corePort, 1500)
                        notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                        effectiveConfig = singleLayerConfig(config, effectiveConfig)
                        scoutSessionConfig = effectiveConfig
                    }
                    try {
                        val liveScout = if (useScout) scout else null
                        if (liveScout != null) {
                            val seed = ConnectionScout.loadSavedBest(appContext)?.let { ConnectionScout.savedAsCandidate(it) }
                            notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                            LogRepository.i("[Scout] best-connection mode: searching for the strongest link before connecting (up to ${ConnectionScout.PRE_BUDGET_MS / 1000}s, ${if (seed != null) "last best link first" else "no remembered link"})")
                            val result = liveScout.searchBeforeConnect(effectiveConfig, seed)
                            if (activeAttemptId.get() != attemptId) return
                            search = result
                            val winner = result.winner
                            if (winner != null) {
                                val chosen = ConnectionScout.SavedBest(winner.protocol, winner.endpoint, winner.transport, winner.label)
                                scoutStartOverride = chosen
                                effectiveConfig = applySavedBest(effectiveConfig, chosen)
                                scoutSessionConfig = effectiveConfig
                                LogRepository.i("[Controller] connecting on the strongest measured link: ${winner.label} ${winner.endpoint} (latency=${winner.latencyMs}ms kbps=${winner.kbps})")
                            } else {
                                LogRepository.i("[Scout] no link answered the search -> normal connect")
                            }
                        }
                        // After a two-layer failure the single-layer try is bounded too, so the Psiphon last resort is
                        // still reached on a network where Cloudflare cannot be reached directly at all.
                        ok = startAetherInternal(effectiveConfig, bindAddress, attemptId, maxWaitMs = bounded)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (scoutStartOverride == null && !twoLayerTried) throw e
                        LogRepository.w("[Controller] ${if (scoutStartOverride != null) "chosen link did not come up" else "single-layer link did not come up in time"} (${e.localizedMessage}) -> ${if (scoutStartOverride != null) "normal connect" else "last resort"}")
                        ok = false
                    }
                    if (!ok && scoutStartOverride != null && activeAttemptId.get() == attemptId) {
                        scoutStartOverride = null
                        ConnectionScout.forgetSavedBest(appContext)
                        effectiveConfig = singleLayerConfig(config, effectiveConfig)
                        scoutSessionConfig = effectiveConfig
                        runCatching { runner.stop() }
                        waitForPortFree(bindHost, corePort, 1500)
                        notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                        ok = startAetherInternal(effectiveConfig, bindAddress, attemptId, maxWaitMs = bounded)
                    }
                    if (ok && twoLayerTried && PsiphonController.isRunning()) {
                        LogRepository.i("[Controller] Single-layer link up -> releasing the unused Psiphon road")
                        runCatching { PsiphonController.stop() }
                    }
                }
                if (!ok) {
                    // Last resort: the direct WireGuard/MASQUE link is unavailable on this network right now.
                    // Psiphon comes up on its own so the user is not left offline; the dashboard says so.
                    val psiphonLibraryPresent = runCatching { Class.forName("ca.psiphon.PsiphonTunnel") }.isSuccess
                    if (config.lastResortFallback && psiphonLibraryPresent && activeAttemptId.get() == attemptId) {
                        LogRepository.w("[Controller] Direct ${config.protocol} link failed -> last-resort fallback: Psiphon")
                        stopScout()
                        psiphonChaining = true
                        Bridge.dualLayerActive.value = false
                        runCatching { runner.stop() }
                        waitForPortFree(bindHost, corePort, 1500)
                        notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                        // The session config stays pure; only this attempt rides on Psiphon.
                        startPsiphonOnly(config.copy(psiphonEnabled = true, psiphonOnly = true, chainProvider = ChainProvider.PSIPHON), attemptId)
                        Bridge.lastResortActive.value = true
                        LogRepository.i("[Controller] Last-resort fallback active: Psiphon-only tunnel (direct ${config.protocol} unavailable right now)")
                        return
                    }
                    throw IllegalStateException("Core failed direct")
                }
                if (useScout) {
                    val liveScout = scout
                    if (liveScout != null) {
                        val winner = search?.winner
                        if (winner != null) ConnectionScout.rememberBest(appContext, winner)
                        LogRepository.i("[Scout] best-connection mode: watching the link (re-check every ${config.bestConnectionIntervalMin} min)")
                        liveScout.startWatching(config, search ?: ConnectionScout.SearchResult(null, emptyList(), 0, 0L))
                    }
                }
            }
        } catch (e: Exception) {
            val st = _status.value
            if (st == ConnectionStatus.STOPPED || st == ConnectionStatus.STOPPING) {
                runCatching { cleanup(attemptId) }
                return
            }
            if (runner.connectionStatus.value != ConnectionStatus.RUNNING) {
                LogRepository.e("[Controller] Startup failed: ${e.localizedMessage}")
                if (Bridge.dualLayerActive.value) {
                    LogRepository.w("[Controller] Two-layer link failed (${e.localizedMessage}) -> tearing its Psiphon road down")
                    Bridge.dualLayerActive.value = false
                    runCatching { PsiphonController.stop() }
                }
                cleanup(attemptId)
                notifyStatusChanged(appContext, ConnectionStatus.ERROR)
            } else {
                LogRepository.w("[Controller] Startup check failed but core is running: ${e.localizedMessage}")
            }
        }
    }

    private suspend fun startPsiphonOnly(config: AetherConfig, attemptId: Long) {
        // A Psiphon left trying by the two-layer link is reused here rather than started a second time.
        if (!PsiphonController.isRunning()) {
            runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, config, upstream = null) }
        } else {
            LogRepository.i("[Controller] Psiphon already running (from the two-layer attempt) -> waiting for it in only mode")
        }
        if (!PsiphonController.isRunning()) {
            LogRepository.e("[Controller] Psiphon failed to start in only mode - aborting")
            abortPsiphonOnly("Psiphon failed to start")
        }
        if (!awaitPsiphonStable(timeoutSec = LAST_RESORT_PSIPHON_WAIT_SEC, stableMs = 2_000L)) {
            LogRepository.e("[Controller] Psiphon not connected/stable in only mode - aborting")
            abortPsiphonOnly("Psiphon not connected/stable")
        }
        if (activeAttemptId.get() != attemptId) {
            ActiveProxyProvider.psiphonProxyUrl = null
            PsiphonController.stop()
            psiphonChaining = false
            return
        }
        ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
        val onlyPort = ActiveProxyProvider.psiphonProxyUrl?.substringAfterLast(":")?.toIntOrNull() ?: 3080
        LogRepository.i("[Controller] Psiphon-only settled (stable), switching engine to ${ActiveProxyProvider.psiphonProxyUrl}")
        try {
            val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply {
                action = "io.github.immaghzbad.aetherst.SWITCH_HEV"
                putExtra("host", "127.0.0.1")
                putExtra("port", onlyPort)
            }
            appContext.startService(intent)
        } catch (_: Exception) {}
        notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
        startTimer()
        LogRepository.i("[Controller] Plain Psiphon active and validated on port $onlyPort")
        psiphonChaining = false
    }

    private suspend fun abortPsiphonOnly(reason: String): Nothing {
        ActiveProxyProvider.psiphonProxyUrl = null
        PsiphonController.stop()
        psiphonChaining = false
        runCatching { runner.stop() }
        throw IllegalStateException(reason)
    }

    private suspend fun startTorChain(config: AetherConfig, bindAddress: String, attemptId: Long) {
        if (config.torMode == TorMode.TOR_ONLY) {
            startTorOnly(config, bindAddress, attemptId)
            return
        }
        if (config.torMode == TorMode.TOR_REVERSE && (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL)) {
            LogRepository.e("[Controller] Tor reverse refuses WireGuard/Gool, use MASQUE - chain requires Tor, aborting")
            abortTorChain("Tor reverse requires MASQUE (WireGuard endpoints are UDP-only)")
        }
        runNativeBounded<Unit>(30000L, "Tor.start") {
            TorController.cleanStaleLocks(appContext)
            TorController.start(appContext, config)
        }
        if (!TorController.isPrepared()) {
            LogRepository.e("[Controller] Tor failed to start - chain requires Tor, aborting")
            abortTorChain("Tor failed to start")
        }
        if (status.value == ConnectionStatus.RUNNING) {
            notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
        }
        if (!startAetherInternal(config, bindAddress, attemptId)) {
            LogRepository.e("[Controller] Core failed with Tor chain - chain requires Tor, aborting")
            abortTorChain("Core failed with Tor chain")
        }
        if (activeAttemptId.get() != attemptId) {
            abortTorChain("Stale attempt during Tor chain")
        }
        TorController.notifyCoreReady()
        if (!TorController.isRunning()) {
            LogRepository.e("[Controller] Tor core not alive after validation - chain requires Tor, aborting")
            abortTorChain("Tor core not alive")
        }
        val torPort = TorController.activePort(config)
        if (!awaitTorStable(torPort, attemptId)) {
            LogRepository.e("[Controller] Tor not connected/stable - chain requires Tor, aborting")
            abortTorChain("Tor not connected/stable")
        }
        if (activeAttemptId.get() != attemptId) {
            abortTorChain("Stale attempt during Tor chain")
        }
        ActiveProxyProvider.torProxyUrl = TorController.getUpstreamProxy()
        LogRepository.i("[Controller] Tor proxy ready on 127.0.0.1:$torPort")
        if (config.torMode == TorMode.TOR) {
            LogRepository.i("[Controller] Tor settled (stable), switching engine to ${ActiveProxyProvider.torProxyUrl}")
            try {
                val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply {
                    action = "io.github.immaghzbad.aetherst.SWITCH_HEV"
                    putExtra("host", "127.0.0.1")
                    putExtra("port", torPort)
                }
                appContext.startService(intent)
            } catch (_: Exception) {}
            delay(800.milliseconds)
            if (activeAttemptId.get() != attemptId) {
                abortTorChain("Stale attempt during Tor chain")
            }
            if (!verifyPortListening("127.0.0.1", torPort) || !probeSocksReady("127.0.0.1", torPort)) {
                LogRepository.e("[Controller] Tor engine switch verify failed on 127.0.0.1:$torPort - chain requires Tor, aborting")
                abortTorChain("Tor engine switch verify failed")
            }
        } else {
            LogRepository.i("[Controller] Tor settled (stable) in ${config.torMode.rawValue} mode via ${ActiveProxyProvider.torProxyUrl}")
            if (!verifyPortListening("127.0.0.1", torPort) || !probeSocksReady("127.0.0.1", torPort)) {
                LogRepository.e("[Controller] Tor proxy verify failed on 127.0.0.1:$torPort - chain requires Tor, aborting")
                abortTorChain("Tor proxy verify failed")
            }
        }
        if (activeAttemptId.get() != attemptId) {
            abortTorChain("Stale attempt during Tor chain")
        }
        torChaining = false
        notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
        startTimer()
        LogRepository.i("[Controller] Tor chain active and validated via 127.0.0.1:$torPort")
    }

    private suspend fun startTorOnly(config: AetherConfig, bindAddress: String, attemptId: Long) {
        runNativeBounded<Unit>(30000L, "Tor.start") {
            TorController.cleanStaleLocks(appContext)
            TorController.start(appContext, config)
        }
        if (!TorController.isPrepared()) {
            LogRepository.e("[Controller] Tor failed to start - chain requires Tor, aborting")
            abortTorChain("Tor failed to start")
        }
        if (status.value == ConnectionStatus.RUNNING) {
            notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
        }
        LogRepository.i("[Controller] Tor-only mode, bringing up plain Tor without tunnel at $bindAddress")
        runner.start(config, bindAddress, onCodeRequired = { updateIsWaitingForCode(true) }, inputProvider = { loginCodeChannel.receive() })
        val bindPort = config.socksPort.toIntOrNull() ?: 1819
        val deadline = System.currentTimeMillis() + 180_000
        var lastStatus = runner.connectionStatus.value
        var socksReady = false
        while (currentCoroutineContext().isActive) {
            if (activeAttemptId.get() != attemptId) return
            val coreStatus = runner.connectionStatus.value
            if (coreStatus != lastStatus) {
                lastStatus = coreStatus
                LogRepository.i("[Controller] Core status -> $coreStatus")
            }
            if (coreStatus == ConnectionStatus.SOCKS_READY) {
                socksReady = true
                break
            }
            if (coreStatus == ConnectionStatus.ERROR) {
                LogRepository.e("[Controller] Core reported error in Tor-only mode - chain requires Tor, aborting")
                abortTorChain("Core reported error in Tor-only mode")
            }
            if (coreStatus == ConnectionStatus.STOPPED) {
                LogRepository.e("[Controller] Core stopped unexpectedly in Tor-only mode - chain requires Tor, aborting")
                abortTorChain("Core stopped unexpectedly in Tor-only mode")
            }
            if (probeSocksReady("127.0.0.1", bindPort)) {
                socksReady = true
                break
            }
            if (System.currentTimeMillis() > deadline) {
                LogRepository.e("[Controller] Tor-only proxy not ready after 180s - chain requires Tor, aborting")
                abortTorChain("Tor-only proxy not ready after 180s")
            }
            delay(1000.milliseconds)
        }
        if (!socksReady) {
            LogRepository.e("[Controller] Tor-only proxy not ready - chain requires Tor, aborting")
            abortTorChain("Tor-only proxy not ready")
        }
        TorController.notifyCoreReady()
        if (!verifyPortListening("127.0.0.1", bindPort)) {
            LogRepository.e("[Controller] Tor-only proxy port $bindPort is not listening - chain requires Tor, aborting")
            abortTorChain("Tor-only proxy port $bindPort is not listening")
        }
        TorController.notifyProxyReady(bindPort)
        ActiveProxyProvider.torProxyUrl = TorController.getUpstreamProxy()
        notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
        startTimer()
        LogRepository.i("[Controller] Plain Tor active and validated on port $bindPort")
        torChaining = false
    }

    private suspend fun abortTorChain(reason: String): Nothing {
        ActiveProxyProvider.torProxyUrl = null
        TorController.notifyCoreDead()
        TorController.stop()
        torChaining = false
        runCatching { runner.stop() }
        throw IllegalStateException(reason)
    }

    private suspend fun awaitTorStable(port: Int, attemptId: Long, timeoutSec: Int = 120, stableMs: Long = 10000): Boolean {
        var wait = 0
        var ready = false
        while (wait < timeoutSec && !ready) {
            if (activeAttemptId.get() != attemptId) return false
            if (!TorController.isRunning()) {
                delay(1000.milliseconds)
                wait++
                continue
            }
            if (probeSocksReady("127.0.0.1", port) && verifyPortListening("127.0.0.1", port)) {
                TorController.notifyProxyReady(port)
                ready = true
            } else {
                delay(1000.milliseconds)
                wait++
            }
        }
        if (!ready) return false
        var stable = 0
        while (stable < 25 && !TorController.stableFor(stableMs)) {
            if (activeAttemptId.get() != attemptId) return false
            delay(1000.milliseconds)
            stable++
        }
        if (!TorController.isConnected() || !TorController.stableFor(stableMs)) return false
        if (activeAttemptId.get() != attemptId) return false
        return probeSocksReady("127.0.0.1", port) && verifyPortListening("127.0.0.1", port) && TorController.isConnected()
    }

    private suspend fun startAetherInternal(config: AetherConfig, bindAddress: String, attemptId: Long, maxWaitMs: Long? = null): Boolean {
        var effective = config
        var round = 0
        // Optional wall-clock bound for the whole bring-up (every MIM round shares it); null = the core's own pace.
        val hardDeadline = maxWaitMs?.let { System.currentTimeMillis() + it }
        var originalLastconn: Map<String, ByteArray>? = null
        var backupTaken = false
        var prevOuter = ""
        var prevInner = ""
        mimGuardActive = true
        Bridge.mimGuardActive = true
        try {
            while (true) {
                if (activeAttemptId.get() != attemptId) return false
                if (round > 0) {
                    if (!backupTaken) {
                        originalLastconn = backupAndClearLastconn()
                        backupTaken = true
                    } else {
                        clearLastconn()
                    }
                    effective = effective.copy(quickReconnect = false, scanMode = AetherScanMode.BALANCED)
                    LogRepository.i("[MIM] retry round=$round fresh rescan without saved gateway")
                }
                if (!startAetherValidated(effective, bindAddress, attemptId, maxWaitMs = hardDeadline?.let { (it - System.currentTimeMillis()).coerceAtLeast(1_000L) })) {
                    if (round > 0) restoreLastconn(originalLastconn)
                    return false
                }
                if (activeAttemptId.get() != attemptId) return false
                if (effective.protocol != AetherProtocol.MASQUE || !effective.mimEnabled) {
                    return finishCoreStart(effective, attemptId)
                }
                val hops = LastMimHops.snapshot()
                if (round > 0 && hops.first.isNotEmpty() && hops.first == prevOuter && hops.second == prevInner) {
                    LogRepository.i("[MIM] rescan converged on same edges, keeping tunnel outer=${hops.first} inner=${hops.second.ifEmpty { "auto" }}")
                    restoreLastconn(originalLastconn)
                    return finishCoreStart(effective, attemptId)
                }
                prevOuter = hops.first
                prevInner = hops.second
                val hopOuter = hops.first.ifEmpty { effective.mimOuter.trim().ifEmpty { "auto" } }
                val hopInner = hops.second.ifEmpty { effective.mimInner.trim().ifEmpty { "auto" } }
                if (round >= 3) {
                    LogRepository.i("[MIM] retry budget exhausted, keeping tunnel outer=$hopOuter inner=$hopInner")
                    restoreLastconn(originalLastconn)
                    return finishCoreStart(effective, attemptId)
                }
                val exit = lookupTunnelExitCountry(effective, attemptId) ?: run {
                    LogRepository.w("[MIM] exit lookup failed, keeping tunnel outer=$hopOuter inner=$hopInner")
                    return finishCoreStart(effective, attemptId)
                }
                LogRepository.i("[MIM] exit check round=$round outer=$hopOuter inner=$hopInner exit=$exit")
                if (exit != "IR") {
                    if (round > 0 && hops.second.isNotEmpty() && hops.second != "auto") persistWorkingInner(hops.second)
                    return finishCoreStart(effective, attemptId)
                }
                round++
                LogRepository.i("[MIM] Iranian exit, retry $round/3 fresh rescan outer=$hopOuter inner=$hopInner")
                runCatching { runner.stop() }
                delay(1000.milliseconds)
            }
        } finally {
            mimGuardActive = false
            Bridge.mimGuardActive = false
        }
    }

    private suspend fun finishCoreStart(config: AetherConfig, attemptId: Long): Boolean {
        if (torChaining) return true
        publishCoreActive(activeCorePort, attemptId)
        return true
    }

    private suspend fun publishCoreActive(proxyPort: Int, attemptId: Long) {
        if (activeAttemptId.get() != attemptId) return
        if (!verifyPortListening("127.0.0.1", proxyPort)) throw IllegalStateException("Proxy port $proxyPort is not listening")
        // The core already verified the data plane before reporting; a long fixed settle delay
        // only slows every connect down. Short grace period (longer when it only reported a
        // listening socket rather than a validated data plane).
        val settleMs = if (runner.connectionStatus.value == ConnectionStatus.DATAPLANE_VALIDATED) 300L else 1500L
        delay(settleMs)
        if (activeAttemptId.get() != attemptId) return
        val took = System.currentTimeMillis() - connectStartedAt
        Bridge.connectDurationMs.value = took
        Bridge.connectInstant.value = connectAdopted
        notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
        startTimer()
        if (Bridge.dualLayerActive.value) startDualLayerWatch()
        LogRepository.i("[Controller] Core is active and validated on port $proxyPort (connect took ${took} ms${if (connectAdopted) ", pre-warmed core adopted" else ""})")
    }

    private suspend fun lookupTunnelExitCountry(config: AetherConfig, attemptId: Long): String? {
        if (activeAttemptId.get() != attemptId) return null
        return try {
            val proxyPort = config.socksPort.toIntOrNull() ?: 1819
            val exit = IpInfoRepository.fetchExitCountry("127.0.0.1", proxyPort, useProxy = true)
            if (activeAttemptId.get() != attemptId) return null
            exit?.countryCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun lastconnFiles(): List<java.io.File> {
        return try {
            appContext.filesDir.listFiles()?.filter { it.name.startsWith("aether-") && it.name.contains("lastconn") && it.name.endsWith(".toml") } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun backupAndClearLastconn(): Map<String, ByteArray> {
        val backup = mutableMapOf<String, ByteArray>()
        for (f in lastconnFiles()) {
            try {
                backup[f.name] = f.readBytes()
            } catch (_: Exception) {}
            try {
                f.delete()
            } catch (_: Exception) {}
        }
        LogRepository.i("[MIM] backed up ${backup.size} lastconn files for fresh rescan")
        return backup
    }

    private fun clearLastconn() {
        for (f in lastconnFiles()) {
            try {
                f.delete()
            } catch (_: Exception) {}
        }
    }

    private fun restoreLastconn(backup: Map<String, ByteArray>?) {
        if (backup == null) return
        clearLastconn()
        for ((name, bytes) in backup) {
            try {
                java.io.File(appContext.filesDir, name).writeBytes(bytes)
            } catch (_: Exception) {}
        }
        LogRepository.i("[MIM] restored ${backup.size} lastconn files")
    }

    private fun persistWorkingInner(inner: String) {
        val v = inner.trim()
        if (v.isEmpty()) return
        runCatching {
            val repo = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext)))
            val cur = repo.config.value
            if (cur.mimInner.trim() != v) {
                repo.updateConfig(cur.copy(mimInner = v))
                LogRepository.i("[MIM] persisted working inner=$v")
            }
        }
    }

    private suspend fun startAetherValidated(config: AetherConfig, bindAddress: String, attemptId: Long, maxWaitMs: Long? = null): Boolean {
        val waitStarted = System.currentTimeMillis()
        val chainingTor = torChaining
        LogRepository.i("[Controller] Starting core at $bindAddress (event-driven, awaiting core verdict)")
        runner.start(config, bindAddress, onCodeRequired = { updateIsWaitingForCode(true) }, inputProvider = { loginCodeChannel.receive() })
        val proxyPort = activeCorePort
        var dpValidated = false
        var lastStatus = runner.connectionStatus.value
        var lastProgressAt = System.currentTimeMillis()
        var stallWarned = false
        while (currentCoroutineContext().isActive) {
            if (activeAttemptId.get() != attemptId) return false
            val coreStatus = runner.connectionStatus.value
            if (coreStatus != lastStatus) {
                lastStatus = coreStatus
                lastProgressAt = System.currentTimeMillis()
                stallWarned = false
                LogRepository.i("[Controller] Core status -> $coreStatus")
            }
            if (coreStatus == ConnectionStatus.DATAPLANE_VALIDATED || coreStatus == ConnectionStatus.SOCKS_READY) {
                dpValidated = true
                break
            }
            if (coreStatus == ConnectionStatus.ERROR) throw IllegalStateException("Core reported error during startup")
            if (coreStatus == ConnectionStatus.STOPPED) throw IllegalStateException("Core stopped unexpectedly during startup")
            // A link pinned by the scout that has to reconnect on its very first attempt is dead:
            // fail fast so the normal (scanning) connect takes over instead of waiting out the retries.
            if (coreStatus == ConnectionStatus.RECONNECTING && scoutStartOverride != null) {
                throw IllegalStateException("Saved best link failed its first handshake")
            }
            if (isWaitingForCode.value) {
                lastProgressAt = System.currentTimeMillis()
                delay(1000.milliseconds)
                continue
            }
            if (maxWaitMs != null && System.currentTimeMillis() - waitStarted > maxWaitMs) {
                throw IllegalStateException("core did not validate within ${maxWaitMs / 1000}s")
            }
            val stalledMs = System.currentTimeMillis() - lastProgressAt
            if (stalledMs > 120_000 && !stallWarned) {
                LogRepository.w("[Controller] Core stalled without progress for ${stalledMs / 1000}s while awaiting data-plane validation (still waiting for core verdict)")
                stallWarned = true
            }
            if (stalledMs > 180_000) {
                throw IllegalStateException("Core stalled: no data-plane validation after 180s without status change (core did not report success or failure)")
            }
            delay(250.milliseconds)
        }
        if (!dpValidated) {
            val coreStatus = runner.connectionStatus.value
            if (coreStatus == ConnectionStatus.ERROR) throw IllegalStateException("Core failed to start (error)")
            if (coreStatus == ConnectionStatus.STOPPED) throw IllegalStateException("Core stopped unexpectedly")
            throw IllegalStateException("Core data-plane validation failed (no verdict from core)")
        }
        if (chainingTor) {
            if (_status.value != ConnectionStatus.VALIDATING) notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
            LogRepository.i("[Controller] Core dataplane validated, holding at VALIDATING until Tor chain is ready")
        } else {
            notifyStatusChanged(appContext, ConnectionStatus.DATAPLANE_VALIDATED)
        }
        val socksReady = withTimeoutOrNull(60.seconds) {
            while (currentCoroutineContext().isActive) {
                if (activeAttemptId.get() != attemptId) return@withTimeoutOrNull false
                val coreStatus = runner.connectionStatus.value
                if (coreStatus == ConnectionStatus.SOCKS_READY) return@withTimeoutOrNull true
                if (coreStatus == ConnectionStatus.ERROR) throw IllegalStateException("Core reported error during startup")
                if (coreStatus == ConnectionStatus.STOPPED) throw IllegalStateException("Core stopped unexpectedly during startup")
                if (probeSocksReady("127.0.0.1", proxyPort)) return@withTimeoutOrNull true
                delay(250.milliseconds)
            }
            false
        } ?: false
        if (!socksReady) throw IllegalStateException("SOCKS proxy not ready (0x00 probe failed) after 60s")
        if (chainingTor) {
            if (!verifyPortListening("127.0.0.1", proxyPort)) throw IllegalStateException("Proxy port $proxyPort is not listening")
            if (_status.value != ConnectionStatus.VALIDATING) notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
            LogRepository.i("[Controller] Core is validated on port $proxyPort, holding at VALIDATING until Tor chain is ready")
            return true
        }
        notifyStatusChanged(appContext, ConnectionStatus.SOCKS_READY)
        if (!verifyPortListening("127.0.0.1", proxyPort)) throw IllegalStateException("Proxy port $proxyPort is not listening")
        return true
    }

    override suspend fun stop() {
        mutex.withLock {
            if (_status.value == ConnectionStatus.STOPPED) {
                stopTimer()
                ActiveProxyProvider.psiphonProxyUrl = null
                ActiveProxyProvider.torProxyUrl = null
                return@withLock
            }

        psiphonChaining = false
        torChaining = false
        val attemptId = activeAttemptId.get()
        notifyStatusChanged(appContext, ConnectionStatus.STOPPING)
        LogRepository.i("[Controller] Stopping core")

        try {
            withTimeoutOrNull(10000.milliseconds) {
                withContext(Dispatchers.IO) {
                    runNativeBounded(3000L, "Cloak.stop") { CloakController.stop() }
                    runNativeBounded(3000L, "Psiphon.stop") { PsiphonController.stop() }
                    runNativeBounded(3000L, "Tor.stop") { TorController.stop() }
                }
                ActiveProxyProvider.psiphonProxyUrl = null
                ActiveProxyProvider.torProxyUrl = null
                runCatching { cleanup(attemptId) }
            } ?: LogRepository.w("[Controller] Stop teardown exceeded 10s safety bound")
        } catch (e: Exception) {
            LogRepository.e("[Controller] Stop teardown error: ${e.localizedMessage}")
        } finally {
            ActiveProxyProvider.psiphonProxyUrl = null
            ActiveProxyProvider.torProxyUrl = null
            stopTimer()
            runCatching { withTimeoutOrNull(2000.milliseconds) { cleanup(attemptId) } }
            notifyStatusChanged(appContext, ConnectionStatus.STOPPED)
            LogRepository.i("[Controller] Core stopped")
            // The next connect should be instant again: warm the core back up shortly.
            schedulePreWarm(15_000L)
        }
        }
    }

    // ------------------------------------------------------------------ instant connect

    /** Starts the tunnel core ahead of time so a later connect only has to raise the TUN. */
    fun preWarm() {
        if (!preWarmMutex.tryLock()) return
        try {
            if (_status.value != ConnectionStatus.STOPPED) return
            val repo = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext)))
            if (!repo.isOnboardingComplete.value) return
            val config = repo.config.value.effectiveZeroTrustConfig()
            val skip = when {
                !config.instantConnect -> "disabled in settings"
                config.bestConnectionEnabled && scoutSupported(config) -> "best-connection search runs on connect"
                preWarmConfig?.coreSignature() == config.coreSignature() -> null
                config.protocol == AetherProtocol.ZERO_TRUST -> "zero trust"
                config.psiphonEnabled || config.torEnabled -> "chain provider active"
                // The two-layer connect dials through Psiphon, so a core warmed without the road is discarded anyway.
                config.dualLayer && !config.upstreamProxyEnabled -> "two-layer link brings up its own road on connect"
                config.cloakEnabled || config.mimEnabled -> "cloak/mim"
                !isNetworkAvailable() -> "no network yet"
                else -> null
            }
            if (skip != null) {
                if (skip != "disabled in settings") LogRepository.i("[Controller] Pre-warm skipped: $skip")
                return
            }
            if (preWarmConfig != null) cancelPreWarm()
            preWarmConfig = config
            preWarmBind = "${if (config.shareHotspot) "0.0.0.0" else "127.0.0.1"}:${corePortFor(config)}"
            preWarmBindPort = corePortFor(config)
            LogRepository.i("[Controller] Pre-warming core on $preWarmBind (instant connect)")
            runner.start(config, preWarmBind, onCodeRequired = {}, inputProvider = { "" })
            preWarmWatchJob?.cancel()
            preWarmWatchJob = scope.launch {
                delay(10 * 60_000L)
                if (_status.value == ConnectionStatus.STOPPED && preWarmConfig != null) {
                    LogRepository.i("[Controller] Pre-warm idle for 10 min -> releasing core")
                    cancelPreWarm()
                }
            }
        } finally {
            preWarmMutex.unlock()
        }
    }

    fun cancelPreWarm() {
        preWarmWatchJob?.cancel(); preWarmWatchJob = null
        if (preWarmConfig == null) return
        preWarmConfig = null
        if (_status.value == ConnectionStatus.STOPPED) {
            runCatching { runner.stop() }
            LogRepository.i("[Controller] Pre-warmed core released")
        }
    }

    private fun schedulePreWarm(delayMs: Long) {
        preWarmScheduleJob?.cancel()
        preWarmScheduleJob = scope.launch {
            delay(delayMs)
            runCatching { preWarm() }
        }
    }

    private fun isNetworkValidated(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) { false }
    }

    /**
     * Internet-capable network, validated or not. Validation depends on Android's own probe
     * (a Google endpoint) which filtered networks often fail even though the tunnel works, so
     * the pre-warm only insists on connectivity and lets the core's own validation decide.
     */
    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) { false }
    }

    // ------------------------------------------------------------------ best & strongest connection

    /** The scout needs a plain core: no chain providers, no cloak/mim, and an engine that dials the local port. */
    private fun scoutSupported(cfg: AetherConfig): Boolean {
        if (cfg.protocol == AetherProtocol.ZERO_TRUST) return false
        if (cfg.psiphonEnabled || cfg.torEnabled || cfg.cloakEnabled || cfg.mimEnabled) return false
        if (cfg.connectionMode == ConnectionMode.TUNNEL && cfg.tunnelEngine != TunnelEngine.HEV_TUN2SOCKS) return false
        return true
    }

    /** Port the core itself listens on: the configured one, or +1 when the mux owns the configured one. */
    private fun corePortFor(cfg: AetherConfig): Int {
        val userPort = cfg.socksPort.toIntOrNull() ?: 1819
        return if (cfg.bestConnectionEnabled && scoutSupported(cfg)) userPort + 1 else userPort
    }

    private fun onConfigChangedWhileRunning(newCfg: AetherConfig) {
        if (_status.value != ConnectionStatus.RUNNING) return
        val live = scout
        if (newCfg.bestConnectionEnabled && live == null && scoutSupported(newCfg) && ActiveProxyProvider.psiphonProxyUrl == null) {
            // Turned on mid-session: the pre-connect search is over, the background watch takes over from here.
            val cfg = newCfg.effectiveZeroTrustConfig()
            scoutSessionConfig = cfg
            val s = newScout()
            scout = s
            s.startWatching(cfg, ConnectionScout.SearchResult(null, emptyList(), 0, 0L))
            LogRepository.i("[Scout] best-connection mode turned on while connected -> watching the link (re-check every ${cfg.bestConnectionIntervalMin} min)")
        } else if (!newCfg.bestConnectionEnabled && live != null) {
            LogRepository.i("[Scout] best-connection mode turned off -> stopping the scout")
            stopScout()
        }
    }

    /** The scout for this session; the watch pass is started once the tunnel is up. */
    private fun newScout(): ConnectionScout {
        val fallbackCfg = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config.value.effectiveZeroTrustConfig()
        return ConnectionScout(appContext, object : ConnectionScout.Host {
            override fun userPort(): Int = scoutSessionConfig?.socksPort?.toIntOrNull() ?: fallbackCfg.socksPort.toIntOrNull() ?: 1819
            override fun sessionConfig(): AetherConfig = scoutSessionConfig ?: fallbackCfg
            override suspend fun switchTo(candidate: ScoutCandidate): Boolean = scoutSwitchTo(candidate)
            override fun sessionLive(): Boolean = _status.value != ConnectionStatus.STOPPED && _status.value != ConnectionStatus.STOPPING && _status.value != ConnectionStatus.ERROR
        })
    }

    private fun stopScout() {
        val s = scout ?: return
        scout = null
        runCatching { s.stop() }
    }

    /** Pins the session configuration onto a measured link (protocol, carrier, edge address). */
    private fun applySavedBest(cfg: AetherConfig, saved: ConnectionScout.SavedBest): AetherConfig {
        val proto = runCatching { AetherProtocol.valueOf(saved.protocol.uppercase()) }.getOrNull() ?: return cfg
        if (proto == AetherProtocol.ZERO_TRUST) return cfg
        val pinned = saved.endpoint.contains(":")
        return cfg.copy(
            protocol = proto,
            h2Mode = saved.transport == "h2",
            peer = if (pinned) saved.endpoint else "",
            wgPeer = if (pinned && proto == AetherProtocol.WG) saved.endpoint else "",
            wiwOuter = "",
            wiwInner = "",
            wiwScan = false,
        )
    }

    private suspend fun waitForPortFree(host: String, port: Int, maxMs: Long) {
        var waited = 0L
        while (waited < maxMs && isPortListening(host, port)) {
            delay(100)
            waited += 100
        }
    }

    /** Brings a core up on [bind] and waits for its data-plane verdict. */
    private suspend fun bringUp(r: AetherProcessRunner, cfg: AetherConfig, bind: String): Boolean {
        r.start(cfg, bind, onCodeRequired = {}, inputProvider = { "" })
        val deadline = System.currentTimeMillis() + 30_000L
        var reconnectingSince = 0L
        while (System.currentTimeMillis() < deadline) {
            val st = r.connectionStatus.value
            if (st == ConnectionStatus.DATAPLANE_VALIDATED || st == ConnectionStatus.SOCKS_READY || st == ConnectionStatus.RUNNING) return true
            if (st == ConnectionStatus.ERROR) return false
            if (st == ConnectionStatus.RECONNECTING) {
                // A pinned edge that needs a second attempt is not coming back; give it a few seconds at most.
                if (reconnectingSince == 0L) reconnectingSince = System.currentTimeMillis()
                if (System.currentTimeMillis() - reconnectingSince > 6_000L) return false
            } else {
                reconnectingSince = 0L
            }
            delay(200)
        }
        return false
    }

    /**
     * Moves the live tunnel onto [candidate]. With the mux armed the new core is started on the
     * other port first and verified, then the mux flips and the old core is retired after a grace
     * period — no flow is dropped. Without the mux (mode enabled mid-session) the core is
     * restarted in place on the same port; the status stays RUNNING throughout.
     */
    private suspend fun scoutSwitchTo(candidate: ScoutCandidate): Boolean {
        val sessionCfg = scoutSessionConfig ?: AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config.value.effectiveZeroTrustConfig()
        val target = applySavedBest(sessionCfg, ConnectionScout.SavedBest(candidate.protocol, candidate.endpoint, candidate.transport, candidate.label))
        val bindHost = activeBindHost
        val oldPort = activeCorePort
        val userPort = sessionCfg.socksPort.toIntOrNull() ?: 1819
        val oldRunner = runner
        val m = mux
        val newPort = if (m != null) { if (oldPort == userPort + 1) userPort + 2 else userPort + 1 } else oldPort
        coreSwitching = true
        try {
            if (m != null) {
                val newRunner = AetherProcessRunner(appContext)
                if (!bringUp(newRunner, target, "$bindHost:$newPort")) {
                    runCatching { newRunner.release() }
                    LogRepository.w("[Scout] ${candidate.label} ${candidate.endpoint} did not validate on port $newPort -> no switch")
                    return false
                }
                m.setUpstream(newPort)
                activeCorePort = newPort
                scoutSessionConfig = target
                runner = newRunner
                attachRunner(newRunner)
                val retired = oldRunner
                retiredRunner = retired
                scope.launch {
                    delay(20_000L)
                    runCatching { retired.stop() }
                    LogRepository.i("[Scout] previous core retired (flows opened before the switch have drained)")
                }
                LogRepository.i("[Scout] tunnel moved to ${candidate.label} ${candidate.endpoint} on port $newPort without a gap")
                return true
            }
            oldRunner.stop()
            waitForPortFree(bindHost, oldPort, 1500)
            val newRunner = AetherProcessRunner(appContext)
            if (bringUp(newRunner, target, "$bindHost:$oldPort")) {
                scoutSessionConfig = target
                runner = newRunner
                attachRunner(newRunner)
                LogRepository.i("[Scout] tunnel moved to ${candidate.label} ${candidate.endpoint} (in-place restart on port $oldPort)")
                return true
            }
            runCatching { newRunner.release() }
            waitForPortFree(bindHost, oldPort, 1500)
            val back = AetherProcessRunner(appContext)
            val ok = bringUp(back, sessionCfg, "$bindHost:$oldPort")
            runner = back
            attachRunner(back)
            LogRepository.i("[Scout] rolled back to the previous link (${if (ok) "ok" else "core not validating yet; its own reconnect takes over"})")
            return false
        } finally {
            coreSwitching = false
        }
    }

    private suspend fun awaitPsiphonStable(timeoutSec: Int = 30, stableMs: Long = 10000): Boolean {
        var wait = 0
        while (wait < timeoutSec && !PsiphonController.isConnected()) { delay(1000.milliseconds); wait++ }
        var stable = 0
        while (stable < 25 && !PsiphonController.stableFor(stableMs)) { delay(1000.milliseconds); stable++ }
        return PsiphonController.isConnected() && PsiphonController.stableFor(stableMs)
    }

    /**
     * Two-layer link, layer 1: brings Psiphon up as a plain SOCKS road (no tunnel of its own) and waits for its
     * tunnel notice. Psiphon can take a while on a filtered network, so the wait is generous and logged; the
     * dashboard shows "layer 1 of 2" meanwhile. Returns the SOCKS URL the Cloudflare core dials through, or null
     * when the road did not come up in time (the caller then connects single-layer). A Psiphon that is still
     * trying is left running when the last resort may need it, so that work is not thrown away.
     */
    private suspend fun bringUpPsiphonRoad(cfg: AetherConfig): String? {
        val started = if (PsiphonController.isRunning()) {
            LogRepository.i("[Controller] Two-layer link: Psiphon already running, reusing it")
            true
        } else {
            psiphonChaining = true
            Bridge.dualLayerPhase.value = DUAL_LAYER_PHASE_ROAD
            notifyStatusChanged(appContext, ConnectionStatus.STARTING)
            LogRepository.i("[Controller] Two-layer link: layer 1/2, bringing up the Psiphon road (up to ${ROAD_CONNECT_WAIT_MS / 1000}s)")
            runNativeBounded<Unit>(DUAL_LAYER_PSIPHON_START_MS, "Psiphon.road") {
                PsiphonController.start(appContext, cfg.copy(psiphonEnabled = true, psiphonOnly = false), upstream = null)
            } != null && PsiphonController.isRunning()
        }
        Bridge.dualLayerPhase.value = DUAL_LAYER_PHASE_ROAD
        val waitStarted = System.currentTimeMillis()
        var nextProgress = 10_000L
        while (PsiphonController.isRunning() && !PsiphonController.isConnected()) {
            val waited = System.currentTimeMillis() - waitStarted
            if (waited >= ROAD_CONNECT_WAIT_MS) break
            if (waited >= nextProgress) {
                LogRepository.i("[Controller] Two-layer link: Psiphon road still connecting (${waited / 1000}s, up to ${ROAD_CONNECT_WAIT_MS / 1000}s)")
                nextProgress += 10_000L
            }
            delay(500.milliseconds)
        }
        val connected = PsiphonController.isRunning() && PsiphonController.isConnected()
        if (!connected) {
            LogRepository.w("[Controller] Two-layer link: Psiphon road did not come up in ${ROAD_CONNECT_WAIT_MS / 1000}s -> single-layer ${cfg.protocol}")
            if (cfg.lastResortFallback && PsiphonController.isRunning()) {
                LogRepository.i("[Controller] Two-layer link: leaving Psiphon trying in the background for the last resort")
            } else {
                runCatching { PsiphonController.stop() }
            }
            psiphonChaining = false
            Bridge.dualLayerPhase.value = 0
            return null
        }
        // A short grace so a road that drops right away is not handed to the core.
        delay(ROAD_GRACE_MS)
        if (!PsiphonController.isRunning()) {
            LogRepository.w("[Controller] Two-layer link: Psiphon road dropped right after connecting -> single-layer ${cfg.protocol}")
            psiphonChaining = false
            Bridge.dualLayerPhase.value = 0
            return null
        }
        psiphonChaining = false
        Bridge.dualLayerPhase.value = 0
        val road = PsiphonController.getUpstreamProxy()
        LogRepository.i("[Controller] Two-layer link: Psiphon road ready at $road after ${(System.currentTimeMillis() - waitStarted) / 1000}s")
        return road
    }

    /**
     * Layer 2 of the two-layer link: the Cloudflare tunnel as the core should run it through the road. Only TCP
     * carriers fit a SOCKS5 road, so the tunnel is MASQUE over HTTP/2 (GOOL keeps its WireGuard hop inside the
     * MASQUE tunnel and stays GOOL); a plain WireGuard profile becomes MASQUE here. The core scans for its own
     * edge through the road, so nothing is pinned. Obfuscation is pointless inside Psiphon and is switched off.
     */
    private fun roadConfig(cfg: AetherConfig, road: String): AetherConfig = cfg.copy(
        protocol = if (cfg.protocol == AetherProtocol.GOOL) AetherProtocol.GOOL else AetherProtocol.MASQUE,
        h2Mode = true,
        peer = "",
        wgPeer = "",
        wiwOuter = "",
        wiwInner = "",
        wiwScan = false,
        noise = AetherNoise.OFF,
        mimEnabled = false,
        upstreamProxyEnabled = true,
        upstreamProxy = road,
    )

    /** The session's own protocol, peer and noise again, without the road; listener ports are kept as fixed above. */
    private fun singleLayerConfig(cfg: AetherConfig, portsFrom: AetherConfig): AetherConfig = portsFrom.copy(
        protocol = cfg.protocol,
        h2Mode = cfg.h2Mode,
        peer = if (portsFrom.cloakEnabled) portsFrom.peer else cfg.peer,
        wgPeer = cfg.wgPeer,
        wiwOuter = cfg.wiwOuter,
        wiwInner = cfg.wiwInner,
        wiwScan = cfg.wiwScan,
        noise = cfg.noise,
        mimEnabled = cfg.mimEnabled,
        upstreamProxyEnabled = false,
        upstreamProxy = "",
    )

    /**
     * Keeps the two-layer link honest while it is up: if the Psiphon road drops, it is brought back once
     * (the Cloudflare core reconnects on its own once the SOCKS port answers again). If it drops twice
     * within a short window the session is rebuilt on the single-layer link instead of leaving the user
     * with a tunnel that goes nowhere.
     */
    private fun startDualLayerWatch() {
        dualLayerWatchJob?.cancel()
        val attemptId = activeAttemptId.get()
        dualLayerWatchJob = scope.launch {
            var downSince = 0L
            var restarted = 0
            var lastRestartAt = 0L
            while (isActive) {
                delay(DUAL_LAYER_WATCH_TICK_MS)
                if (activeAttemptId.get() != attemptId || !Bridge.dualLayerActive.value) break
                if (PsiphonController.isConnected()) {
                    if (downSince != 0L) LogRepository.i("[Controller] Two-layer link: Psiphon road is back")
                    downSince = 0L
                    continue
                }
                val now = System.currentTimeMillis()
                if (downSince == 0L) {
                    downSince = now
                    LogRepository.w("[Controller] Two-layer link: Psiphon road lost, waiting for it to recover")
                    continue
                }
                if (now - downSince < DUAL_LAYER_WATCH_GRACE_MS) continue
                if (now - lastRestartAt > 10 * 60_000L) restarted = 0
                if (restarted >= DUAL_LAYER_WATCH_MAX_RESTARTS) {
                    LogRepository.e("[Controller] Two-layer link: Psiphon road dropped ${restarted + 1} times -> rebuilding on the single-layer link")
                    dualLayerCooldownUntil = now + DUAL_LAYER_COOLDOWN_MS
                    Bridge.dualLayerActive.value = false
                    runCatching { PsiphonController.stop() }
                    notifyStatusChanged(appContext, ConnectionStatus.ERROR)
                    break
                }
                restarted++
                lastRestartAt = now
                LogRepository.w("[Controller] Two-layer link: restarting the Psiphon road (attempt $restarted)")
                psiphonChaining = true
                runCatching { PsiphonController.stop() }
                delay(600.milliseconds)
                val cfg = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config.value.effectiveZeroTrustConfig()
                runNativeBounded<Unit>(DUAL_LAYER_PSIPHON_START_MS, "Psiphon.road.restart") {
                    PsiphonController.start(appContext, cfg.copy(psiphonEnabled = true, psiphonOnly = false), upstream = null)
                }
                psiphonChaining = false
                downSince = 0L
            }
        }
    }

    private fun stopDualLayerWatch() {
        dualLayerWatchJob?.cancel()
        dualLayerWatchJob = null
    }

    private suspend fun <T> runNativeBounded(timeoutMs: Long, label: String, block: () -> T): T? {
        return withContext(Dispatchers.IO) {
            val done = CompletableDeferred<T?>()
            val thread = Thread {
                try {
                    done.complete(block())
                } catch (e: Throwable) {
                    LogRepository.w("[Controller] $label failed: ${e.message}")
                    done.complete(null)
                }
            }
            thread.isDaemon = true
            thread.name = "native-$label"
            thread.start()
            withTimeoutOrNull(timeoutMs.milliseconds) { done.await() }
                ?: run { LogRepository.w("[Controller] $label did not finish within ${timeoutMs}ms; continuing"); null }
        }
    }

    @Suppress("UNUSED_EXPRESSION")
    private suspend fun cleanup(attemptId: Long) {
        if (activeAttemptId.get() == attemptId) {
            activeAttemptId.set(0)
        }
        stopScout()
        stopDualLayerWatch()
        Bridge.lastResortActive.value = false
        Bridge.dualLayerActive.value = false
        Bridge.dualLayerPhase.value = 0
        coreSwitching = false
        retiredRunner?.let { r -> runCatching { r.release() } }
        retiredRunner = null
        mux?.let { m -> runCatching { m.stop() } }
        mux = null
        scoutStartOverride = null
        scoutSessionConfig = null
        runner.stop()
        updateIsWaitingForCode(false)
        runCatching {
            var r = loginCodeChannel.tryReceive()
            while (r.isSuccess) r = loginCodeChannel.tryReceive()
        }
        delay(500.milliseconds)
    }

    private fun handleCoreStatus(coreStatus: ConnectionStatus) {
        _status.update { current ->
            if (current == ConnectionStatus.STOPPED) {
                if (coreStatus == ConnectionStatus.ERROR && preWarmConfig != null) {
                    LogRepository.w("[Controller] Pre-warmed core failed -> releasing it, retrying in 30s")
                    cancelPreWarm()
                    schedulePreWarm(30_000L)
                }
                return@update current
            }
            if (coreSwitching) return@update current
            if (psiphonChaining || torChaining) return@update current
            if (current == ConnectionStatus.STOPPING && coreStatus != ConnectionStatus.STOPPED) {
                return@update current
            }

            val next = when (coreStatus) {
                ConnectionStatus.ERROR -> {
                    TorController.notifyCoreDead()
                    if (current == ConnectionStatus.RUNNING || current == ConnectionStatus.RECONNECTING) {
                        LogRepository.e("[Controller] Core reported error")
                        stopTimer()
                        ConnectionStatus.ERROR
                    } else {
                        LogRepository.e("[Controller] Core error during $current")
                        coreStatus
                    }
                }
                ConnectionStatus.STOPPED -> {
                    TorController.notifyCoreDead()
                    if (current == ConnectionStatus.RUNNING || current == ConnectionStatus.RECONNECTING) {
                        if (mimGuardActive) return@update current
                        LogRepository.w("[Controller] Core stopped unexpectedly")
                        stopTimer()
                        ConnectionStatus.ERROR
                    } else if (current == ConnectionStatus.STOPPING) {
                        stopTimer()
                        ConnectionStatus.STOPPED
                    } else if (current == ConnectionStatus.STARTING || current == ConnectionStatus.VALIDATING) {
                        LogRepository.w("[Controller] Core stopped during $current")
                        stopTimer()
                        coreStatus
                    } else {
                        current
                    }
                }
                ConnectionStatus.RECONNECTING -> {
                    if (current != ConnectionStatus.RECONNECTING) {
                        pauseTimer()
                        ConnectionStatus.RECONNECTING
                    } else {
                        current
                    }
                }
                ConnectionStatus.SOCKS_READY -> {
                    if (current == ConnectionStatus.RECONNECTING) {
                        resumeTimer()
                        ConnectionStatus.RUNNING
                    } else {
                        current
                    }
                }
                ConnectionStatus.DATAPLANE_VALIDATED -> current
                ConnectionStatus.RUNNING -> {
                    if (current != ConnectionStatus.RUNNING) {
                        if (current == ConnectionStatus.RECONNECTING) resumeTimer() else startTimer()
                        ConnectionStatus.RUNNING
                    } else {
                        current
                    }
                }
                else -> current
            }
            
            if (next != current) {
                notifyStatusChanged(appContext, next)
            }
            next
        }
    }

    private suspend fun isPortListening(host: String, port: Int): Boolean {
        return withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 1000)
                    true
                }
            }.getOrDefault(false)
        }
    }

    private suspend fun verifyPortListening(host: String, port: Int): Boolean {
        val deadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < deadline) {
            if (isPortListening(host, port)) return true
            delay(500.milliseconds)
        }
        return false
    }

    private suspend fun probeSocksReady(host: String, port: Int): Boolean {
        return withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(host, port), 3000)
                    socket.soTimeout = 6000
                    val ins = socket.getInputStream()
                    val out = socket.getOutputStream()
                    out.write(byteArrayOf(5, 1, 0))
                    out.flush()
                    val method = ByteArray(2)
                    if (!fillStream(ins, method)) return@runCatching false
                    if (method[0] != 5.toByte() || method[1] != 0.toByte()) return@runCatching false
                    val addr = InetAddress.getByName("1.1.1.1").address
                    val req = ByteArray(5 + 4 + 2)
                    req[0] = 5; req[1] = 1; req[2] = 0; req[3] = 1
                    System.arraycopy(addr, 0, req, 4, 4)
                    req[8] = (80 shr 8).toByte(); req[9] = 80.toByte()
                    out.write(req)
                    out.flush()
                    val hdr = ByteArray(4)
                    if (!fillStream(ins, hdr)) return@runCatching false
                    hdr[1].toInt() and 0xFF == 0
                }
            }.getOrDefault(false)
        }
    }

    private fun fillStream(ins: java.io.InputStream, buffer: ByteArray): Boolean {
        var offset = 0
        while (offset < buffer.size) {
            val n = ins.read(buffer, offset, buffer.size - offset)
            if (n <= 0) return false
            offset += n
        }
        return true
    }

    private fun startTimer() {
        timerJob?.cancel()
        durationSeconds = 0L
        prevTotalTx = 0L
        prevTotalRx = 0L
        timerJob = scope.launch {
            while (isActive) {
                delay(1000.milliseconds)
                durationSeconds++
                Bridge.elapsedOverride.value = durationSeconds
                if (useTrafficStatsFallback && !hasManualTraffic) {
                    updateTrafficFromStats()
                }
            }
        }
    }

    private fun pauseTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun resumeTimer() {
        if (timerJob?.isActive == true) return
        timerJob = scope.launch {
            while (isActive) {
                delay(1000.milliseconds)
                durationSeconds++
                Bridge.elapsedOverride.value = durationSeconds
                if (useTrafficStatsFallback && !hasManualTraffic) {
                    updateTrafficFromStats()
                }
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
        durationSeconds = 0L
        Bridge.elapsedOverride.value = 0L
        Bridge.trafficOverride.value = SessionTraffic()
        hasManualTraffic = false
        accumulatedTx = 0L
        accumulatedRx = 0L
        lastEngineTx = 0L
        lastEngineRx = 0L
        prevTotalTx = 0L
        prevTotalRx = 0L
        baseTx = 0L
        baseRx = 0L
    }

    private fun updateTrafficFromStats() {
        val rawTx = TrafficStats.getUidTxBytes(Process.myUid())
        val rawRx = TrafficStats.getUidRxBytes(Process.myUid())
        if (rawTx == TrafficStats.UNSUPPORTED.toLong() || rawRx == TrafficStats.UNSUPPORTED.toLong()) return
        val currentTx = if (rawTx < 0) 0L else rawTx
        val currentRx = if (rawRx < 0) 0L else rawRx
        val diffTx = (currentTx - baseTx).coerceAtLeast(0)
        val diffRx = (currentRx - baseRx).coerceAtLeast(0)
        val uploadSpeed = (diffTx - prevTotalTx).coerceAtLeast(0).toDouble()
        val downloadSpeed = (diffRx - prevTotalRx).coerceAtLeast(0).toDouble()
        prevTotalTx = diffTx
        prevTotalRx = diffRx
        Bridge.trafficOverride.value = SessionTraffic(diffTx, diffRx, uploadSpeed, downloadSpeed)
    }

    fun setTraffic(tx: Long, rx: Long) {
        val safeTx = tx.coerceAtLeast(0)
        val safeRx = rx.coerceAtLeast(0)
        if (!hasManualTraffic) {
            if (safeTx == 0L && safeRx == 0L) {
                hasManualTraffic = true
                lastEngineTx = 0L
                lastEngineRx = 0L
                accumulatedTx = 0L
                accumulatedRx = 0L
                prevTotalTx = 0L
                prevTotalRx = 0L
                Bridge.trafficOverride.value = SessionTraffic(0, 0, 0.0, 0.0)
                return
            }
            hasManualTraffic = true
        }
        if (safeTx < lastEngineTx || safeRx < lastEngineRx) {
            accumulatedTx += lastEngineTx
            accumulatedRx += lastEngineRx
        }
        lastEngineTx = safeTx
        lastEngineRx = safeRx
        val totalTx = accumulatedTx + safeTx
        val totalRx = accumulatedRx + safeRx
        val uploadSpeed = (totalTx - prevTotalTx).coerceAtLeast(0).toDouble()
        val downloadSpeed = (totalRx - prevTotalRx).coerceAtLeast(0).toDouble()
        prevTotalTx = totalTx
        prevTotalRx = totalRx
        Bridge.trafficOverride.value = SessionTraffic(totalTx, totalRx, uploadSpeed, downloadSpeed)
    }
}
