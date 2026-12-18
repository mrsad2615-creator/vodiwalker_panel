package io.github.immaghzbad.aetherst.core

import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Process
import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.service.LinkRecoveryNotifier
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
import java.util.concurrent.atomic.AtomicInteger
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
    private val scope: CoroutineScope = CrashGuard.ownedScope()
    @Volatile
    private var runner: AetherProcessRunner = AetherProcessRunner(appContext)
    private var runnerStatusJob: Job? = null
    // ---- best & strongest connection (scout) ------------------------------------------------
    private var scout: ConnectionScout? = null
    @Volatile private var scoutSessionConfig: AetherConfig? = null
    /** Saved best link applied at the start of this session (null = normal connect). */
    @Volatile private var scoutStartOverride: ConnectionScout.SavedBest? = null
    /** True while the core is being swapped under a live tunnel; core events are ignored meanwhile. */
    private val coreSwitching = java.util.concurrent.atomic.AtomicBoolean(false)
    private val engineSwitchSequence = AtomicLong(0)
    private val engineSwitchAcks = java.util.concurrent.ConcurrentHashMap<Long, CompletableDeferred<Boolean>>()
    /** Keeps a WireGuard session fed while the phone is idle, so the core never mistakes silence for a dead tunnel. */
    private var heartbeatJob: Job? = null
    /** Other links the search measured (strongest first): the next ones to try when the chosen link goes silent. */
    private var scoutAlternates: MutableList<ScoutCandidate>? = null
    /** Core that was replaced by a switch and is still serving the flows opened before it. */
    private var retiredRunner: AetherProcessRunner? = null
    /** All draining cores, not only the newest hot standby: a rapid second switch must not hide an older listener. */
    private val drainingRunners = java.util.concurrent.ConcurrentHashMap.newKeySet<AetherProcessRunner>()
    /** The link before the last switch, kept warm as a hot standby for [STANDBY_MS]: if the new link dies in that
     *  window the mux flips back to it at once — no handshake, no search. Null once it is retired. */
    private var standbyPort: Int = 0
    private var standbyUntil: Long = 0L
    private var standbyConfig: AetherConfig? = null
    private var mux: SocksMux? = null
    /**
     * Second mux for the Psiphon chain: Psiphon dials the core's HTTP proxy through it, so a link switch only
     * flips this upstream — Psiphon keeps its upstream (and its tunnels) and never has to be restarted for a switch.
     */
    private var httpMux: SocksMux? = null
    /** Port the active core listens on (the user-facing port, or +1/+2 when the mux owns it). */
    @Volatile private var activeCorePort = 1819
    @Volatile private var activeBindHost = "127.0.0.1"
    // ---- connect timing (for the "connected in" badge) -----------------------------------------
    @Volatile private var connectStartedAt = 0L
    @Volatile private var connectAdopted = false
    /** The agent raised the Psiphon chain back for this session (once at most). */
    @Volatile private var chainFallbackDone = false
    /** Routes set aside after fading or failing (protocol/transport/path/endpoint key -> expiry). */
    private val routeQuarantine = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var lastFadedAt = 0L
    /** A single recovered packet must not clear the notice for a path that is still slow. */
    private val linkRecoveryGoodStreak = AtomicInteger(0)
    /** The mux's "the core refused this destination" events of the last [MUX_REFUSAL_WINDOW_MS]: time to destination. */
    private val muxRefusals = ArrayList<Pair<Long, String>>()
    /** True while Psiphon runs WITHOUT the direct underlay because that route is not usable. */
    @Volatile private var chainOnDirectBridge = false
    private var chainRestoreJob: Job? = null
    /** The direct core's exit country as the last measurement saw it (the geo rule's fallback when its own lookup fails). */
    @Volatile private var lastDirectExitCountry = ""
    /** The chain is the primary road because of where the links leave (not speed): a slow chain does not send the user back to a blocked exit. */
    @Volatile private var chainPrimaryForExitGeo = false
    private val mutex = Mutex()
    private val activeAttemptId = AtomicLong(0)
    private val startAttemptSequence = AtomicLong(System.currentTimeMillis())
    private val loginCodeChannel = Channel<String>(Channel.CONFLATED)

    private var timerJob: Job? = null
    // ---- Flagship/strong mode: one connect at a time, and a self-healing Psiphon chain ---------

    /** One owner for the full start coroutine; release is tied to that attempt and runs on cancellation/early return. */
    private val startGate = ConnectionStartGate()
    /** Keeps the Psiphon chain (Psiphon over the active core route) alive while it is up. */
    @Volatile private var chainWatchJob: Job? = null
    /** Retries the explicitly selected Psiphon chain after a failed initial bring-up; it never changes the user's setting. */
    @Volatile private var chainRetryJob: Job? = null
    /** The background bring-up of the chain over a direct link that is already the session (see raiseChainInBackground). */
    @Volatile private var chainRaiseJob: Job? = null
    @Volatile private var rescueWatchJob: Job? = null
    @Volatile private var rescueRaiseJob: Job? = null
    @Volatile private var rescueRaisedAt: Long = 0L
    /** The core HTTP proxy the chain's Psiphon dials through; also what the watch restarts it with. */
    @Volatile private var chainUpstream: String? = null
    // ---- Instant connect: the core is kept warm before the user swipes -----------------
    @Volatile private var preWarmConfig: AetherConfig? = null
    @Volatile private var preWarmBind: String = ""
    @Volatile private var preWarmBindPort: Int = 1819
    /** Serializes a warm-core spawn with connect/stop invalidation so a cancelled bind check cannot start late. */
    private val preWarmLifecycle = ProcessLifecycleGate()
    private data class LocalListenerBinding(val host: String, val port: Int, val label: String)
    private data class PreWarmPlan(
        val generation: Long,
        val config: AetherConfig,
        val bind: String,
        val port: Int,
        val host: String,
    )
    private data class PreWarmSnapshot(
        val config: AetherConfig?,
        val bindHost: String,
        val bindPort: Int,
        val runnerHost: String,
        val runnerPort: Int,
        val runnerHttpPort: Int,
        val runnerAlive: Boolean,
    ) {
        fun listenerBindings(): List<LocalListenerBinding> = buildList {
            if (runnerPort in 1..65_535) add(LocalListenerBinding(runnerHost, runnerPort, "core SOCKS"))
            if (runnerHttpPort in 1..65_535) add(LocalListenerBinding(runnerHost, runnerHttpPort, "core HTTP"))
            config?.let { warm ->
                if (bindPort in 1..65_535) add(LocalListenerBinding(bindHost, bindPort, "warm-core SOCKS"))
                if (warm.httpProxyEnabled) {
                    warm.httpPort.toIntOrNull()?.takeIf { it in 1..65_535 }?.let {
                        add(LocalListenerBinding(bindHost, it, "warm-core HTTP"))
                    }
                }
            }
        }.distinctBy { it.host to it.port }
    }
    private var preWarmWatchJob: Job? = null
    /** Keeps the idle warm core's edge talking (see preWarm): a WireGuard core that hears nothing for ~30 s calls its tunnel dead. */
    private var warmKeepAliveJob: Job? = null
    private var preWarmScheduleJob: Job? = null
    @Volatile private var preWarmStartJob: Job? = null
    private val preWarmGeneration = AtomicLong(0)
    /** The last pre-warm skip reason that was logged (repeated callbacks log it once). */
    private var lastPreWarmSkip: String? = null
    private var warmRefreshJob: Job? = null

    /** The last edge a session of this protocol really carried traffic on: the warm core's pin when the remembered list is empty. */
    @Volatile private var lastProvenEdge: ConnectionScout.SavedBest? = null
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

        /** Last resort: how long Psiphon-alone may take to report its tunnel. */
        const val LAST_RESORT_PSIPHON_WAIT_SEC: Int = 45
        /** Dashboard phases of a two-layer connect (Bridge.dualLayerPhase); the two-layer link is retired, the
         *  values stay so the UI contract (0 = none) is unchanged. */
        const val DUAL_LAYER_PHASE_ROAD = 1
        const val DUAL_LAYER_PHASE_CORE = 2
        /** Psiphon chain watchdog: how long Psiphon may stay down before it is restarted over the core, how often. */
        const val CHAIN_WATCH_TICK_MS: Long = 5_000L
        const val CHAIN_WATCH_GRACE_MS: Long = 15_000L
        const val CHAIN_WATCH_MAX_RESTARTS: Int = 2
        /** Backoff before retrying a user-selected Psiphon chain after its bring-up fails. */
        const val CHAIN_RETRY_BACKOFF_MS: Long = 30_000L
        /** Side road: how often it is checked, how long Psiphon may be down, how long nobody may need it. */
        const val RESCUE_WATCH_TICK_MS: Long = 15_000L
        const val RESCUE_GRACE_MS: Long = 20_000L
        const val RESCUE_IDLE_MS: Long = 6 * 60_000L
        const val RESCUE_MAX_RESTARTS: Int = 2
        /** Flagship/strong mode with the Psiphon chain on: the edge search gets the same budget as everywhere else. */
        const val CHAIN_SCOUT_BUDGET_MS: Long = ConnectionScout.PRE_BUDGET_MS
        /** Psiphon counts as settled once its SOCKS probe answered for this long (it used to wait 10 s every connect). */
        const val PSIPHON_STABLE_MS: Long = 3_000L
        /** Background chain bring-up over a live direct link: how long Psiphon gets to connect, then to settle.
         *  30 s until 1.18.4; the same patience the last-resort path gives Psiphon (LAST_RESORT_PSIPHON_WAIT_SEC),
         *  since a 1.18.3 device log shows a session in which the chain did not come up in the shorter window while
         *  the direct link carried the user anyway — waiting costs nothing but radio, giving up costs the chain. */
        const val CHAIN_CONNECT_WAIT_SEC: Int = LAST_RESORT_PSIPHON_WAIT_SEC
        /** The chain's wait on a long link (round-trip at or above [CHAIN_SLOW_LINK_RTT_MS]): Psiphon's own establish timeout is 120 s. */
        const val CHAIN_CONNECT_WAIT_SLOW_SEC: Int = 100
        const val CHAIN_SLOW_LINK_RTT_MS: Int = 400
        const val CHAIN_STABLE_WAIT_SEC: Int = 10
        /** HTTP probes that may go unanswered before a fresh WireGuard core counts as data-plane silent. */
        const val DATA_PLANE_TRIES = 2
        /** How many other measured links a connect may try after the chosen one goes silent. */
        const val MAX_LINK_SWITCHES = 3
        /** Wall-clock bound of a direct bring-up that has the Psiphon last resort behind it (see startAetherBounded). */
        const val CORE_BRING_UP_BOUND_MS: Long = 75_000L
        /** Second chain/direct speed sample shown for diagnostics; speed never changes the user's selected Psiphon route. */
        const val CHAIN_EGRESS_RECHECK_MS: Long = 45_000L
        const val CHAIN_EGRESS_MIN_GAP_MS: Long = 30_000L
        /** Psiphon's handshake briefly saturates the radio; do not compare until the chain has settled. */
        const val CHAIN_EGRESS_SETTLE_MS: Long = 30_000L
        const val HEARTBEAT_MS: Long = 5_000L
        /** The warm core (WireGuard/GOOL) gets one tiny request this often while it waits, under the core's ~30 s stale limit. */
        const val WARM_KEEPALIVE_MS: Long = 20_000L
        /** Heartbeats in a row that may go unanswered before the link counts as silent (and a re-search is asked for). */
        const val HEARTBEAT_SILENT_MISSES = 2
        /** The heartbeat's wait is three times the last round trip, between these bounds (ms). */
        const val HEARTBEAT_BASE_RTT_MS = LinkJudgement.HEARTBEAT_BASE_RTT_MS
        const val HEARTBEAT_MAX_RTT_MS = LinkJudgement.HEARTBEAT_MAX_RTT_MS
        const val HEARTBEAT_SLOW_RTT_MS = LinkJudgement.WEAK_RTT_MS
        /** A confirmed silent/dead route sits out this long: no pin, pre-warm, or probe. */
        const val EDGE_QUARANTINE_MS: Long = 10 * 60_000L
        /** A slow-but-answering route is only cooled briefly; it is not treated as a dead endpoint. */
        const val DEGRADED_ROUTE_COOLDOWN_MS: Long = 2 * 60_000L
        /** Two "link faded" reports closer than this are one event. */
        const val FADED_DEBOUNCE_MS: Long = 15_000L
        /** The core refusing two connections within ten seconds (the side road took them) is a faded link; the list keeps this long. */
        const val MUX_REFUSAL_WINDOW_MS: Long = 20_000L
        /** After a link died and Psiphon went up directly: the new link must answer this long before Psiphon rides on it again. */
        const val CHAIN_RESTORE_DELAY_MS: Long = 20_000L
        /** Give existing app and chain flows a short chance to notice a successful handoff before resetting them. */
        const val HANDOFF_FLOW_GRACE_MS: Long = 10_000L
        /** Hard upper bound for an old core's drain/standby retirement window. */
        const val RETIRE_MAX_MS: Long = 10 * 60_000L
        /** Fallback bound for old chain tunnels; normal handoffs reset those flows after [HANDOFF_FLOW_GRACE_MS]. */
        const val CHAIN_RETIRE_MAX_MS: Long = 30 * 60_000L
        /** How long the replaced link stays a hot standby (the agent's first fallback on a failed switch). */
        const val STANDBY_MS: Long = 10 * 60_000L
        /** Size of the download that measures the live link for the dashboard: ~300 KB on mobile data, ~1 MB on Wi-Fi. */
        const val FASTEST_DOWNLOAD_BYTES_METERED: Int = 300_000
        const val FASTEST_DOWNLOAD_BYTES: Int = 1_000_000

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

        /**
         * The session can no longer be shown as live (its TUN is gone: revoked, or the service was destroyed): the
         * dashboard drops to STOPPED-path at once and the core teardown follows on its own — never a ghost
         * "connected" while nothing is tunnelled.
         */
        fun markStoppedForUi() {
            val ctx = INSTANCE?.appContext ?: return
            if (_status.value == ConnectionStatus.STOPPED) return
            notifyStatusChanged(ctx, ConnectionStatus.STOPPING)
        }

        fun updateIsWaitingForCode(waiting: Boolean) {
            _isWaitingForCode.value = waiting
            Bridge.isWaitingForCode.value = waiting
        }

        /** True while the mux routes the engine's flows (the engine then stays on the user port for the whole session). */
        fun chainViaMux(): Boolean = INSTANCE?.chainViaMux() == true

        /** Completes a request/ack handoff from the VPN service for an engine retarget without a SOCKS mux. */
        fun reportEngineSwitchResult(requestId: Long, success: Boolean) {
            if (requestId <= 0L) return
            INSTANCE?.engineSwitchAcks?.remove(requestId)?.complete(success)
        }

        /** The direct session core may use a measured probe port when the configured local port is already occupied. */
        fun sessionSocksHost(configuredHost: String): String {
            val controller = INSTANCE ?: return ConnectionStartPolicy.sessionSocksHost(configuredHost, muxActive = false)
            return ConnectionStartPolicy.sessionSocksHost(
                configuredHost,
                muxActive = controller.mux?.isActive == true,
            )
        }

        fun sessionSocksPort(configuredPort: Int): Int {
            val controller = INSTANCE ?: return configuredPort
            val sessionLive = when (_status.value) {
                ConnectionStatus.DATAPLANE_VALIDATED,
                ConnectionStatus.SOCKS_READY,
                ConnectionStatus.RUNNING,
                ConnectionStatus.TUN_ACTIVE,
                ConnectionStatus.RECONNECTING -> true
                else -> false
            }
            val liveMuxPort = controller.mux?.takeIf { it.isActive }?.listenPort
            if (liveMuxPort != null) return liveMuxPort
            return ConnectionStartPolicy.sessionSocksPort(configuredPort, controller.activeCorePort, sessionLive)
        }

        /** Aggregate mux counters for logs: TCP flows/bytes and successful UDP SOCKS associations by road. */
        fun flowsSummary(): String = INSTANCE?.mux?.summary() ?: ""
    }

    init {
        attachRunner(runner)
        registerNetworkCallback()
        // Keep a warm core in step with configuration changes made while disconnected.
        scope.launch {
            runCatching {
                val repo = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext)))
                repo.config.drop(1).collect { newCfg ->
                    val warm = preWarmConfig ?: return@collect
                    if (warm.coreSignature() == preWarmCoreCfg(newCfg.effectiveZeroTrustConfig()).coreSignature()) return@collect
                    // A burst of config writes used to kill and raise the warm core once per write (1.17.4 log,
                    // 18:09:43: three "refreshing warm core" inside one second, two of them left hunting 400
                    // candidates). The last write of a burst decides; the ones before it never touch the core.
                    warmRefreshJob?.cancel()
                    warmRefreshJob = scope.launch {
                        delay(1_200)
                        val alive = preWarmConfig ?: return@launch
                        val target = preWarmCoreCfg(repo.config.value.effectiveZeroTrustConfig())
                        if (alive.coreSignature() == target.coreSignature()) return@launch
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
        r.onPinnedEdgeDead = { scope.launch { onPinnedEdgeDead() } }
        runnerStatusJob?.cancel()
        runnerStatusJob = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CrashGuard.handler).launch {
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
                override fun onLost(network: android.net.Network) {
                    scope.launch {
                        // A warm core reaches nothing without a network; left alive it retried its pinned edge every
                        // 2 s (1.17.4 log, 17:59-18:01) and burned the radio for nothing. The next onAvailable or
                        // capabilities callback raises it again.
                        delay(1_500)
                        if (preWarmConfig != null && _status.value == ConnectionStatus.STOPPED) {
                            // onLost also fires for a network that was merely replaced (Wi-Fi <-> cellular, a
                            // re-validated default): the warm core survives those. It is released only when no network
                            // is left (1.18.0 log: "network lost -> releasing the warm core" every ~30 s while
                            // disconnected, each time a fresh core raised on the next callback).
                            if (isNetworkAvailable()) {
                                LogRepository.i("[Controller] a network was lost but another one is up -> the warm core stays")
                            } else {
                                LogRepository.i("[Controller] network lost -> releasing the warm core until the network is back")
                                cancelPreWarm()
                            }
                        }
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
        val startJob = currentCoroutineContext()[Job]
        val attemptId: Long
        mutex.withLock {
            if (_status.value == ConnectionStatus.RUNNING || _status.value == ConnectionStatus.VALIDATING) return
            // One connect at a time. A start() arriving while another is still working (the service's
            // network-restored auto-reconnect, always-on VPN, a second tap) used to race it: two cores on one
            // port, "Core failed direct", and a session torn down from under the user.
            val inFlightAttempt = startGate.ownerAttempt()
            if (inFlightAttempt != 0L) {
                val heldForMs = startGate.ownerElapsedMs()
                LogRepository.w("[Controller] start() ignored: a connect or its teardown is already in flight (status ${_status.value}, attempt $inFlightAttempt, held ${heldForMs}ms)")
                return
            }
            connectStartedAt = System.currentTimeMillis()
            connectAdopted = false
            chainFallbackDone = false
            chainRetryJob?.cancel()
            chainRetryJob = null
            attemptId = startAttemptSequence.incrementAndGet()
            activeAttemptId.set(attemptId)
            Bridge.fastestResult.value = null
            Bridge.fastestMeasuring.value = false
            Bridge.chainAutoReleasedRatio.value = 0f
            Bridge.turboSession.value = false
            chainEgressSamples.clear()
            chainEgressCheckJob?.cancel()
            earlyPsiphon = false
            notifyStatusChanged(appContext, ConnectionStatus.STARTING)
            check(startGate.tryAcquire(attemptId, startJob)) { "start attempt $attemptId could not claim the controller start gate" }
        }
        val gateStartedAt = System.currentTimeMillis()
        try {
            startGate.runClaimed(attemptId) { runStartAttempt(attemptId) }
        } finally {
            LogRepository.i("[Controller] start attempt $attemptId released its gate after ${System.currentTimeMillis() - gateStartedAt}ms")
        }
    }

    private suspend fun runStartAttempt(attemptId: Long) {
        try {
            val config = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config.value.effectiveZeroTrustConfig()
            // Best-connection mode: the cores live on +1/+2 and the mux owns the configured port,
            // so a link switch never leaves the engine without a listener. Decided before the warm
            // core is looked at so the adoption check knows which port the core must be on.
            // With the Psiphon chain over WireGuard/GOOL the search runs as well (chainSearchWanted): the mux is
            // armed too, so the engine dials the user port and the mux points at whichever core is the session.
            // One connect strategy at a time (AetherConfig.connectStrategy): STRONG measures the edges before the connect,
            // TURBO connects first on the last proven compatible route and optimises in the background; both keep the scout (remembered
            // links, the background watch), so both run in the mux layout where a route switch never drops a flow.
            val strongMode = config.strongConnection
            val turboMode = config.turboConnect && scoutSearchAllowed(config)
            ConnectionQualityDiagnostics.connectBegin(
                attemptId = attemptId,
                config = config,
                strongMode = strongMode,
                turboMode = turboMode,
                prewarmAvailable = preWarmConfig != null,
            )
            // Turbo: the core dials the last proven compatible route — no scan of its own — so the pre-warmed core
            // is ready and idle long before the connect and its adoption answers at once. The
            // same pin is used here and in the pre-warm, so the two configurations match and the core is adopted.
            val turboPin = if (turboMode && !strongMode) turboRememberedLink(config) else null
            val sessionBase = if (turboPin != null) applySavedBest(config, turboPin) else config
            val chainSearchWanted = strongMode && selectedPsiphonChain(config) && scoutSearchAllowed(config) &&
                (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL)
            val useMux = usesScoutLayout(config)
            val userPort = config.socksPort.toIntOrNull() ?: 1819
            val corePort = if (useMux) userPort + 1 else userPort
            // In the mux layout the session core's HTTP proxy follows the core (+100 above its SOCKS port; the HTTP mux
            // owns the configured port) — the configuration a pre-warmed core must match to be adopted.
            val sessionCoreCfg = if (useMux) sessionBase.copy(httpPort = (corePort + ConnectionScout.PROBE_HTTP_PORT_OFFSET).toString()) else sessionBase
            // Instant connect: a core pre-warmed with exactly this configuration is adopted as-is
            // (its MASQUE session is already up); one warmed for another configuration is torn down.
            val warmSnapshot = invalidatePreWarm()
            val warm = warmSnapshot.config
            val warmRunnerAlive = warmSnapshot.runnerAlive
            if (warm != null) {
                if (warm.coreSignature() == sessionCoreCfg.coreSignature() && warmSnapshot.bindPort == corePort && warmRunnerAlive) {
                    LogRepository.i("[Controller] Adopting pre-warmed core -> instant connect${if (turboMode) " (turbo)" else ""}")
                    connectAdopted = true
                } else {
                    val staleReason = when {
                        !warmRunnerAlive -> "start was not alive"
                        warm.coreSignature() != sessionCoreCfg.coreSignature() -> "config changed"
                        else -> "port changed"
                    }
                    LogRepository.i("[Controller] Pre-warmed core is stale ($staleReason) -> restarting")
                    runCatching { runner.stop() }
                    // Never start the replacement until both old listeners are actually bindable. Include the runner's
                    // owned ports as well as the warm config: a stale process can outlive its status/config metadata.
                    val staleListeners = warmSnapshot.listenerBindings()
                    if (staleListeners.isNotEmpty() &&
                        !stopAndAwaitRunnerAndListenerBindingsFree(listOf(runner), staleListeners, 8_000L, "stale warm-core listener(s)")) {
                        throw IllegalStateException("Previous warm-core listener(s) are still owned; refusing overlapping core startup")
                    }
                }
            } else if (warmSnapshot.runnerPort > 0 || warmSnapshot.runnerHttpPort > 0) {
                // A cleared warm-config marker is not proof that its process has exited. Reap any runner-owned pair
                // before launching the session core on a potentially reused port.
                LogRepository.w("[Controller] runner still owns listener port(s) without warm metadata -> stopping before connect")
                runCatching { runner.stop() }
                val staleListeners = warmSnapshot.listenerBindings()
                if (staleListeners.isNotEmpty() &&
                    !stopAndAwaitRunnerAndListenerBindingsFree(listOf(runner), staleListeners, 8_000L, "orphaned core listener(s)")) {
                    throw IllegalStateException("Runner-owned core listener(s) remain unavailable; refusing overlapping startup")
                }
            }
            var effectiveConfig = sessionBase
            // In link-switching mode the cores live on +1/+2 and their HTTP proxies follow them (+100 above their
            // SOCKS port). The configured HTTP port is served by an HTTP mux that forwards to whichever core is the
            // session, so the port stays the same across switches and the Psiphon chain (which dials it) is never
            // pulled out from under by a switch.
            val muxHttpPort = if (useMux) chainHttpPortFor(config, userPort) else -1
            if (muxHttpPort > 0) {
                // Keep Turbo's remembered compatible route (protocol, transport, endpoint and proxy path) in the
                // pre-warm/adoption config; replacing it with the UI's base config would silently undo that route.
                effectiveConfig = sessionBase.copy(httpPort = muxHttpPort.toString())
                LogRepository.i("[Controller] HTTP entry point: port $muxHttpPort (mux) -> the cores' HTTP proxies follow them (+100 above their SOCKS port)")
            }
            if (CloakController.isSupported(config)) {
                val cloakStarted = runNativeBounded(30000L, "Cloak.start") { CloakController.start(appContext, config) } == true
                if (cloakStarted && CloakController.isRunning()) {
                    effectiveConfig = config.copy(peer = CloakController.getEffectivePeer(config))
                    LogRepository.i("[Controller] Cloak active, routing MASQUE via ${effectiveConfig.peer}")
                }
            }
            // Strong/Turbo may select another compatible core route for this session, but they never turn a chain
            // on or off or change its configuration. Psiphon is in the path only when the user enabled and selected
            // its provider; last-resort use also requires its fallback toggle. Optimization never adds a layer itself.
            // isSupported requires the Psiphon toggle and provider selection but deliberately allows psiphonOnly:
            // that is an explicit Psiphon choice too, even though it is not a Psiphon-over-core chain.
            val psiphonSupported = PsiphonController.isSupported(effectiveConfig)
            val torSupported = TorController.isSupported(effectiveConfig) && effectiveConfig.chainProvider == ChainProvider.TOR
            val bindHost = if (effectiveConfig.shareHotspot) "0.0.0.0" else "127.0.0.1"
            activeCorePort = corePort
            activeBindHost = bindHost
            if (useMux) {
                runCatching { mux?.stop() }
                mux = null
                var m = SocksMux(bindHost, userPort)
                var movedRequiredMux = false
                try {
                    // A recently released listener may clear during this short grace. For a selected Psiphon chain,
                    // do not spend eight seconds waiting on a permanently occupied engine port: bind the required
                    // mux on an OS-assigned local port instead, then retarget the private TUN to that mux.
                    ensureCurrentStart(attemptId)
                    val configuredMuxWaitMs = if (selectedPsiphonChain(config) &&
                        ConnectionStartPolicy.canRetargetTunnelEngine(config.connectionMode)
                    ) 1_000L else 8_000L
                    if (!waitForPortFree(bindHost, userPort, configuredMuxWaitMs)) {
                        LogRepository.w("[Controller] port $userPort is still held -> attempting the configured mux bind once")
                    }
                    ensureCurrentStart(attemptId)
                    m.setChainRequired(selectedPsiphonChain(config))
                    try {
                        m.start(corePort)
                    } catch (bindFailure: java.net.BindException) {
                        val canMoveRequiredMux = ConnectionStartPolicy.mayRebindSelectedPsiphonMux(
                            selectedPsiphonChain(config),
                            config.connectionMode,
                        )
                        if (!canMoveRequiredMux) throw bindFailure
                        runCatching { m.stop() }
                        m = SocksMux(bindHost, 0)
                        m.setChainRequired(true)
                        m.start(corePort)
                        movedRequiredMux = true
                        LogRepository.w("[Controller] required Psiphon mux could not bind configured port $userPort -> fail-closed mux rebound to OS-assigned port ${m.listenPort}")
                    }
                    m.onFirstRoadRefused = { dest -> onMuxFirstRoadRefused(dest) }
                    // Iranian bypass and explicit DIRECT/BLOCK rules stay on the core while Psiphon is up; other
                    // destinations use the chain. The large system list is parsed once, off the caller's thread.
                    m.setCoreRouteClassifier(withContext(Dispatchers.Default) { IranSplit.classifier(config) { asset -> runCatching { appContext.assets.open(asset).bufferedReader().use { it.readText() } }.getOrNull() } })
                    // A destination the core refuses twice with no other road: Psiphon comes up as a side road for it
                    // (only when Psiphon is there to raise — otherwise the mux keeps its plain byte copying).
                    if (selectedPsiphonChain(config)) {
                        m.rescueCapable = true
                        m.onDestinationStuck = { dest -> raiseRescueChain(dest) }
                    }
                    ensureCurrentStart(attemptId)
                    if (movedRequiredMux) {
                        val engineHost = "127.0.0.1"
                        if (!switchEngineRouteAndAwait(engineHost, m.listenPort, attemptId)) {
                            throw IllegalStateException("VPN engine could not switch to the required fail-closed Psiphon mux on port ${m.listenPort}")
                        }
                        LogRepository.i("[Controller] VPN engine confirmed on fail-closed Psiphon mux port ${m.listenPort}; no direct-core fallback was used")
                    }
                    ensureCurrentStart(attemptId)
                    mux = m
                    LogRepository.i("[Controller] Link switching armed: core on $bindHost:$corePort, engine dials 127.0.0.1:${m.listenPort} via mux")
                } catch (e: Exception) {
                    // Dispose even if the mux bound before a later setup step failed; never leak its listening socket.
                    if (mux === m) mux = null
                    runCatching { m.stop() }
                    if (e is CancellationException) throw e
                    if (selectedPsiphonChain(config)) {
                        // Never bypass the user's selected egress. Moving the mux is allowed only when the TUN is
                        // confirmed on it; every other failure remains fail-closed.
                        LogRepository.e("[Controller] required Psiphon routing mux could not be established -> refusing direct-core fallback to preserve fail-closed egress")
                        runCatching { runner.stop() }
                        throw IllegalStateException("Required Psiphon routing mux could not be started", e)
                    }
                    // The configured engine port is occupied too, so falling back to it would guarantee a failed
                    // core start. Pick a bindable session slot and retarget the private TUN engine after validation.
                    LogRepository.w("[Controller] Mux could not bind $bindHost:$userPort (${e.localizedMessage}) -> looking for a free direct core port")
                    val canRetargetEngine = ConnectionStartPolicy.canAdoptMeasuredCoreWithoutMux(config.connectionMode)
                    val reusableWarmPort = corePort.takeIf { canRetargetEngine && connectAdopted && warmCoreAlive() && runner.port() == it }
                    if (connectAdopted && reusableWarmPort == null) {
                        runCatching { runner.stop() }
                        connectAdopted = false
                    }
                    activeCorePort = reusableWarmPort ?: if (canRetargetEngine) {
                        findFreeSessionCorePort(userPort, sessionCoreCfg) ?: userPort
                    } else {
                        userPort
                    }
                    when {
                        reusableWarmPort != null -> LogRepository.i("[Controller] keeping the live warm core on $bindHost:$activeCorePort as the direct fallback")
                        activeCorePort != userPort -> LogRepository.i("[Controller] direct fallback core selected on $bindHost:$activeCorePort; the VPN engine will be switched after validation")
                        else -> LogRepository.w("[Controller] no alternative direct core port is currently bindable")
                    }
                }
                if (muxHttpPort > 0) {
                    effectiveConfig = armHttpMux(bindHost, userPort, muxHttpPort, effectiveConfig, attemptId)
                }
            } else {
                runCatching { mux?.stop() }
                mux = null
                runCatching { httpMux?.stop() }
                httpMux = null
            }
            scoutStartOverride = null
            Bridge.lastResortActive.value = false
            if (turboPin != null) {
                scoutStartOverride = turboPin
                LogRepository.i("[Turbo] the core dials the last proven compatible route ${turboPin.label} ${turboPin.endpoint} (the pre-warmed core was raised on it: no scan, no search before the connect)")
            }
            // Best-connection mode: the scout compares compatible route families BEFORE the core comes up, so the
            // tunnel is raised on a measured winner. Remembered routes seed their own families and are re-measured.
            val useScout = scoutSearchAllowed(config) && (strongMode || turboMode)
            Bridge.turboSession.value = turboMode
            // With the supported Psiphon chain over WireGuard/GOOL, strong mode searches first and the existing
            // chain then stays attached to the selected underlay. Turbo skips that pre-search and starts its light
            // background comparison after the chain is usable.
            val chainSearch = chainSearchWanted
            if (useScout || chainSearch) {
                stopScout()
                scout = newScout()
            }
            scoutSessionConfig = effectiveConfig
            publishSessionSocksEndpoint(effectiveConfig)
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
                // Flagship/strong mode with the Psiphon chain on (WireGuard/GOOL): the minute is shared. Compatible
                // underlays are measured directly (at most CHAIN_SCOUT_BUDGET_MS), then Psiphon picks its fastest exit
                // country itself, and the live link is measured for the dashboard (chainUp -> measureFastest).
                var chainAdopted = false
                if ((effectiveConfig.protocol == AetherProtocol.WG || effectiveConfig.protocol == AetherProtocol.GOOL) && chainSearch) {
                    val pre = scoutPreSearch(effectiveConfig, attemptId, CHAIN_SCOUT_BUDGET_MS)
                    effectiveConfig = pre.cfg
                    chainAdopted = pre.adopted
                    scoutSessionConfig = effectiveConfig
                    if (activeAttemptId.get() != attemptId) return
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
                                    val started = runNativeBounded<Unit>(30000L,
                                        "Psiphon.race") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) } != null && PsiphonController.isRunning()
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
                            val httpUpstream = "http://127.0.0.1:${httpEntryPoint(effectiveConfig)}"
                            runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) }
                            if (PsiphonController.isRunning()) {
                                if (awaitPsiphonStable()) {
                                    ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                    LogRepository.i("[Controller] Psiphon over MASQUE ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                                    chainUp(effectiveConfig, attemptId)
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
                    val httpUpstream = "http://127.0.0.1:${httpEntryPoint(effectiveConfig)}"
                    runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) }
                    if (PsiphonController.isRunning()) {
                        if (awaitPsiphonStable()) {
                            ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                            LogRepository.i("[Controller] Psiphon over MASQUE ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                            chainUp(effectiveConfig, attemptId)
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
                            val directReady = if (chainAdopted) finishCoreStart(effectiveConfig, attemptId)
                            else startAetherBounded(effectiveConfig, bindAddress, attemptId)
                            if (!directReady) {
                                if (effectiveConfig.protocol == AetherProtocol.MASQUE && masqueOrder == "auto") {
                                    LogRepository.w("[Controller] MASQUE direct failed, falling back to Psiphon first")
                                } else {
                                    // Flagship/strong mode: the selected direct core route is down -> Psiphon alone.
                                    lastResortPsiphon(effectiveConfig, attemptId, "Core failed direct ${effectiveConfig.protocol}")
                                    return
                                }
                            }
                            if (isWireGuardFamily) {
                                // The direct WireGuard/GOOL link is the session from this second on; the chain is raised
                                // over it in the background and a chain that does not come up leaves the link as it is
                                // (1.18.0: a second VALIDATING phase for the chain's whole budget ended the session).
                                raiseChainInBackground(effectiveConfig, attemptId)
                                return
                            }
                            if (status.value == ConnectionStatus.RUNNING) {
                                notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                            }
                            val httpUpstream = "http://127.0.0.1:${httpEntryPoint(effectiveConfig)}"
                            runNativeBounded<Unit>(30000L, "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) }
                            if (PsiphonController.isRunning()) {
                                if (awaitPsiphonStable()) {
                                    ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                    LogRepository.i("[Controller] Psiphon over ${effectiveConfig.protocol} ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                                    chainUp(effectiveConfig, attemptId)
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
                                        while (s2 < 25 && !PsiphonController.stableFor(PSIPHON_STABLE_MS)) { delay(1000.milliseconds); s2++ }
                                        if (PsiphonController.isConnected() && PsiphonController.stableFor(PSIPHON_STABLE_MS)) {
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
                                        chainNotReady(effectiveConfig, attemptId, "Psiphon not connected over ${effectiveConfig.protocol}")
                                        return
                                    }
                                }
                            } else {
                                chainNotReady(effectiveConfig, attemptId, "Psiphon failed to start over ${effectiveConfig.protocol}")
                                return
                            }
                        } else {
                            LogRepository.i("[Controller] Psiphon ALWAYS mode -> psiphon-first chain")
                            runNativeBounded<Unit>(30000L,
                                "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) }
                            if (PsiphonController.isRunning()) {
                                var waitPsiphon = 0
                                while (waitPsiphon < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); waitPsiphon++ }
                                var stableWait = 0
                                while (stableWait < 25 && !PsiphonController.stableFor(PSIPHON_STABLE_MS)) { delay(1000.milliseconds); stableWait++ }
                                if (PsiphonController.isConnected() && PsiphonController.stableFor(PSIPHON_STABLE_MS)) {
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
                            directSuccess = if (chainAdopted) finishCoreStart(effectiveConfig, attemptId) else startAetherBounded(effectiveConfig, bindAddress, attemptId)
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            LogRepository.w("[Controller] Direct aether failed: ${e.localizedMessage}")
                            runCatching { cleanup(attemptId) }
                            delay(500.milliseconds)
                            if (activeAttemptId.get() != attemptId) return
                            notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                        }
                        if (directSuccess) {
                            LogRepository.i("[Controller] Direct aether ready, chaining Psiphon over it via http://127.0.0.1:${httpEntryPoint(effectiveConfig)}")
                            notifyStatusChanged(appContext, ConnectionStatus.VALIDATING)
                            var psiphonReady = false
                            try {
                                val httpUpstream = "http://127.0.0.1:${httpEntryPoint(effectiveConfig)}"
                                val started = runNativeBounded<Unit>(30000L, "Psiphon.bg") { PsiphonController.start(appContext, effectiveConfig, upstream = httpUpstream) } != null && PsiphonController.isRunning()
                                if (started) {
                                    var waitPsiphon = 0
                                    while (waitPsiphon < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); waitPsiphon++ }
                                    var stableWait = 0
                                    while (stableWait < 25 && !PsiphonController.stableFor(PSIPHON_STABLE_MS)) { delay(1000.milliseconds); stableWait++ }
                                    psiphonReady = PsiphonController.isConnected() && PsiphonController.stableFor(PSIPHON_STABLE_MS)
                                }
                            } catch (_: Exception) {}
                            if (psiphonReady) {
                                ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                                LogRepository.i("[Controller] Psiphon over direct ready via ${ActiveProxyProvider.psiphonProxyUrl}")
                                chainUp(effectiveConfig, attemptId)
                                psiphonChaining = false
                                notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
                                return
                            } else {
                                chainNotReady(effectiveConfig, attemptId, "Psiphon not ready after direct aether")
                                return
                            }
                        }
                        if (isWireGuardFamilyFallback) {
                            // WireGuard's UDP cannot ride Psiphon's SOCKS, so the chain cannot be inverted; the emergency
                            // path is Psiphon alone.
                            lastResortPsiphon(effectiveConfig, attemptId, "Direct ${effectiveConfig.protocol} failed, WireGuard cannot be chained over Psiphon SOCKS (code 7 UDP)")
                            return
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
                            while (stableWait < 25 && !PsiphonController.stableFor(PSIPHON_STABLE_MS)) {
                                delay(1000.milliseconds)
                                stableWait++
                            }
                            if (PsiphonController.isConnected() && PsiphonController.stableFor(PSIPHON_STABLE_MS)) {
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
                                // Turbo with the chain: no search before the connect — the core goes up on the last proven
                                // compatible WG/GOOL underlay at once (else the default edge) and Psiphon starts behind it.
                                // The HTTP mux preserves the chain while this core route changes; a failed remembered route is forgotten and the default takes over.
                                val turboLink = if (turboMode && !chainAdopted && !connectAdopted) turboRememberedLink(effectiveConfig) else null
                                val turboPinned = turboLink?.let { applySavedBest(effectiveConfig, it) }
                                if (turboPinned != null) {
                                    scoutStartOverride = turboLink
                                    effectiveConfig = turboPinned
                                    scoutSessionConfig = turboPinned
                                    LogRepository.i("[Turbo] chain connect on the last proven compatible route: ${turboLink!!.label} ${turboLink.endpoint} (no search before the connect)")
                                } else if (turboMode) {
                                    LogRepository.i("[Turbo] ${if (connectAdopted) "adopting the pre-warmed core" else "no compatible route remembered -> default route"} (no search before the connect)")
                                }
                                if (turboMode) startPsiphonEarly(effectiveConfig)
                                directSuccess = try {
                                    if (chainAdopted) finishCoreStart(effectiveConfig, attemptId) else startAetherInternal(effectiveConfig, bindAddress, attemptId)
                                } catch (e: IllegalStateException) {
                                    if (e is CancellationException) throw e
                                    if (turboPinned == null || activeAttemptId.get() != attemptId) throw e
                                    LogRepository.w("[Turbo] the remembered link did not come up (${e.localizedMessage}) -> default edge")
                                    false
                                }
                                if (!directSuccess && turboPinned != null && activeAttemptId.get() == attemptId) {
                                    forgetRememberedLink(turboLink!!)
                                    scoutStartOverride = null
                                    effectiveConfig = restoreConfiguredRoute(effectiveConfig, config)
                                    scoutSessionConfig = effectiveConfig
                                    runCatching { runner.stop() }
                                    waitForPortFree(bindHost, corePort, 1500)
                                    notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                                    directSuccess = startAetherInternal(effectiveConfig, bindAddress, attemptId)
                                }
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                LogRepository.w("[Controller] Direct aether failed: ${e.localizedMessage}")
                                runCatching { cleanup(attemptId) }
                                delay(500.milliseconds)
                                if (activeAttemptId.get() != attemptId) return
                                notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                            }
                            if (directSuccess) {
                                // The direct link is the session from this second on; Psiphon is raised over it in the
                                // background (see raiseChainInBackground). 1.18.0 kept the session on VALIDATING for the
                                // chain's whole budget (~45 s on the user's device) and the session ended the moment the
                                // chain gave up; a chain that is late or missing must cost the direct link nothing.
                                raiseChainInBackground(effectiveConfig, attemptId)
                                return
                            }
                            // WireGuard's UDP cannot ride Psiphon's SOCKS, so the chain cannot be inverted; the emergency
                            // path is Psiphon alone.
                            lastResortPsiphon(effectiveConfig, attemptId, "Direct ${effectiveConfig.protocol} failed and Psiphon over HTTP did not come up either")
                            return
                        } else {
                        val masqueOrder = effectiveConfig.psiphonMasqueOrder.lowercase().trim()
                        if (masqueOrder != "aether_first") {
                            LogRepository.i("[Controller] Psiphon AUTO MASQUE -> psiphon-first chain (order=$masqueOrder)")
                            runNativeBounded<Unit>(30000L,
                                "Psiphon.start") { PsiphonController.start(appContext, effectiveConfig, upstream = config.upstreamProxy.takeIf { config.upstreamProxyEnabled && it.isNotBlank() }) }
                            if (PsiphonController.isRunning()) {
                                var waitPsiphon = 0
                                while (waitPsiphon < 30 && !PsiphonController.isConnected()) { delay(1000.milliseconds); waitPsiphon++ }
                                var stableWait = 0
                                while (stableWait < 25 && !PsiphonController.stableFor(PSIPHON_STABLE_MS)) { delay(1000.milliseconds); stableWait++ }
                                if (PsiphonController.isConnected() && PsiphonController.stableFor(PSIPHON_STABLE_MS)) {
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
                                chainNotReady(effectiveConfig, attemptId, "Psiphon failed to start over ${effectiveConfig.protocol}")
                                return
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
                                    while (stableWait < 25 && !PsiphonController.stableFor(PSIPHON_STABLE_MS)) { delay(1000.milliseconds); stableWait++ }
                                    psiphonReady = PsiphonController.isConnected() && PsiphonController.stableFor(PSIPHON_STABLE_MS)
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
                                chainUp(effectiveConfig, attemptId)
                                return
                            } else {
                                chainNotReady(effectiveConfig, attemptId, "Psiphon not ready after direct aether")
                                return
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
                            while (stableWait < 25 && !PsiphonController.stableFor(PSIPHON_STABLE_MS)) {
                                delay(1000.milliseconds)
                                stableWait++
                            }
                            if (PsiphonController.isConnected() && PsiphonController.stableFor(PSIPHON_STABLE_MS)) {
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
                // Flagship/strong mode compares compatible routes first, then starts the core on the measured winner;
                // the emergency last resort remains below. No second layer is added here; a configured Psiphon chain
                // remains a separate, explicit choice handled by the chain branch.
                var ok = false
                var search: ConnectionScout.SearchResult? = null
                if (!ok && activeAttemptId.get() == attemptId) {
                    try {
                        val liveScout = if (useScout) scout else null
                        if (turboMode) {
                            // Turbo connect: connect first, optimise later. Nothing is measured before the core comes up.
                            // A pre-warmed core of exactly this configuration is adopted as-is (instant); otherwise the
                            // core is raised at once on the last proven compatible route (remembered by the scout, 24 h),
                            // else on the default route. Should the remembered route not answer, the
                            // connect falls back to the default edge — and the background re-search still follows.
                            val remembered = if (connectAdopted) null else turboRememberedLink(config)
                            val pinned = remembered?.let { applySavedBest(effectiveConfig, it) }
                            if (pinned != null) {
                                scoutStartOverride = remembered
                                scoutAlternates = null
                                LogRepository.i("[Turbo] connecting at once on the last proven compatible route: ${remembered!!.label} ${remembered.endpoint} (no search before the connect)")
                            } else {
                                LogRepository.i("[Turbo] ${if (connectAdopted) "adopting the pre-warmed core" else "no compatible route remembered -> default route"} (no search before the connect)")
                            }
                            val turboStarted = System.currentTimeMillis()
                            // Never wait for route scouting in Turbo. Raise the remembered/default route now; once
                            // the tunnel is usable, the scout compares a small candidate set in the background.
                            ok = try {
                                startAetherBounded(pinned ?: effectiveConfig, bindAddress, attemptId)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                LogRepository.w("[Turbo] the remembered link did not come up (${e.localizedMessage}) -> default edge")
                                false
                            }
                            if (ok && pinned != null) {
                                // The scout card shows the link the tunnel runs on from the first second; the first
                                // background re-search fills in its latency and throughput.
                                val cand = ConnectionScout.savedAsCandidate(remembered!!)?.copy(ok = true, isCurrent = true)
                                if (cand != null) {
                                    effectiveConfig = pinned
                                    scoutSessionConfig = pinned
                                    search = ConnectionScout.SearchResult(cand, listOf(cand), 1, System.currentTimeMillis() - turboStarted)
                                }
                            }
                            if (!ok && activeAttemptId.get() == attemptId && pinned != null) {
                                scoutStartOverride = null
                                forgetRememberedLink(remembered!!)
                                effectiveConfig = restoreConfiguredRoute(effectiveConfig, config)
                                scoutSessionConfig = effectiveConfig
                                runCatching { runner.stop() }
                                waitForPortFree(bindHost, corePort, 1500)
                                notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                                ok = startAetherInternal(effectiveConfig, bindAddress, attemptId)
                            }
                        } else if (liveScout != null) {
                            val pre = scoutPreSearch(effectiveConfig, attemptId, ConnectionScout.PRE_BUDGET_MS)
                            effectiveConfig = pre.cfg
                            scoutSessionConfig = effectiveConfig
                            search = pre.result
                            if (activeAttemptId.get() != attemptId) return
                            ok = if (pre.adopted) finishCoreStart(effectiveConfig, attemptId) else startAetherBounded(effectiveConfig, bindAddress, attemptId)
                        } else {
                            ok = startAetherBounded(effectiveConfig, bindAddress, attemptId)
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (scoutStartOverride == null) throw e
                        LogRepository.w("[Controller] chosen link did not come up (${e.localizedMessage}) -> normal connect")
                        ok = false
                    }
                    if (!ok && scoutStartOverride != null && activeAttemptId.get() == attemptId) {
                        scoutStartOverride = null
                        ConnectionScout.forgetSavedBest(appContext)
                        effectiveConfig = restoreConfiguredRoute(effectiveConfig, config).copy(noise = config.noise)
                        scoutSessionConfig = effectiveConfig
                        runCatching { runner.stop() }
                        waitForPortFree(bindHost, corePort, 1500)
                        notifyStatusChanged(appContext, ConnectionStatus.STARTING)
                        ok = startAetherBounded(effectiveConfig, bindAddress, attemptId)
                    }
                }
                if (!ok) {
                    // Last resort: the direct WireGuard/MASQUE link is unavailable on this network right now.
                    if (startLastResort(config, attemptId, bindHost, corePort)) return
                    throw IllegalStateException("Core failed direct")
                }
                // A plain connection performs no background measurements. Strong mode keeps its user-requested
                // dashboard measurement; Turbo starts only a small, traffic-aware route optimization after the tunnel
                // is usable (never before connect, and no full speed-test download on Turbo).
                val maintain = ok && config.bestConnectionEnabled && activeAttemptId.get() == attemptId
                val watchScout = ok && (config.bestConnectionEnabled || config.turboConnect) && activeAttemptId.get() == attemptId
                if (maintain) {
                    measureFastest(attemptId, activeCorePort, "edge", search?.winner?.latencyMs, search?.winner?.kbps)
                }
                if (ok && !config.bestConnectionEnabled && !config.turboConnect && activeAttemptId.get() == attemptId) {
                    LogRepository.i("[Controller] connected: no search and no measurement until the link goes silent (best-connection re-check is off)")
                }
                if (useScout) {
                    val winner = search?.winner
                    if (winner != null) ConnectionScout.rememberBest(appContext, winner)
                    val liveScout = scout
                    if (watchScout && liveScout != null) {
                        LogRepository.i(
                            if (config.turboConnect) "[Turbo] usable route is up -> starting light background route optimization"
                            else "[Scout] best-connection mode: watching the link (re-check every ${config.bestConnectionIntervalMin} min)",
                        )
                        liveScout.startWatching(config, search ?: ConnectionScout.SearchResult(null, emptyList(), 0, 0L))
                    }
                }
            }
        } catch (e: CancellationException) {
            // A connect the user stopped (or that a newer one superseded) ends as a cancellation, not a failure
            // (1.17.2 logged "Startup failed: StandaloneCoroutine was cancelled" as an error on every stop).
            // Also invalidate a caller-cancelled attempt so its independent runner job cannot retry or spawn later.
            withContext(NonCancellable + Dispatchers.IO) {
                runner.invalidateControllerAttempt { activeAttemptId.compareAndSet(attemptId, 0L) }
            }
            ConnectionQualityDiagnostics.connectCancelled(attemptId, connectStartedAt, _status.value)
            LogRepository.i("[Controller] connect $attemptId cancelled: ${e.localizedMessage}")
            throw e
        } catch (e: Exception) {
            val st = _status.value
            if (st == ConnectionStatus.STOPPED || st == ConnectionStatus.STOPPING) {
                runCatching { cleanup(attemptId) }
                return
            }
            if (activeAttemptId.get() != attemptId) {
                // Superseded by a newer connect: its outcome is not the session's, and it must not mark it failed.
                LogRepository.i("[Controller] connect $attemptId was superseded by attempt ${activeAttemptId.get()} -> its failure is dropped")
                return
            }
            if (runner.connectionStatus.value != ConnectionStatus.RUNNING) {
                ConnectionQualityDiagnostics.connectFailed(attemptId, connectStartedAt, e, st)
                LogRepository.e("[Controller] Startup failed: ${e.localizedMessage}")
                if (earlyPsiphon && !psiphonChaining) {
                    earlyPsiphon = false
                    runCatching { runNativeBounded<Unit>(3000L, "Psiphon.stop") { PsiphonController.stop() } }
                    LogRepository.i("[Turbo] Psiphon (started early) stopped again: the connect failed")
                }
                if (Bridge.dualLayerActive.value) {
                    LogRepository.w("[Controller] Psiphon chain failed (${e.localizedMessage}) -> releasing it")
                    Bridge.dualLayerActive.value = false
                    Bridge.chainStandby.value = false
                    runCatching { PsiphonController.stop() }
                }
                // The failed state must reach the UI whatever the teardown does: an exception escaping cleanup
                // left the app on "connecting" for good (1.17.2, Psiphon-only: taps that never ended).
                runCatching { cleanup(attemptId) }.onFailure { LogRepository.w("[Controller] teardown after a failed connect threw: ${it.localizedMessage}") }
                notifyStatusChanged(appContext, ConnectionStatus.ERROR)
            } else {
                LogRepository.w("[Controller] Startup check failed but core is running: ${e.localizedMessage}")
            }
        }
    }

    // ---- Psiphon start discipline + smart chain egress ---------------------------------------------------

    private val psiphonStartMutex = Mutex()
    /** A Psiphon raised by turbo before the core validated: it must not outlive a failed connect. */
    @Volatile
    private var earlyPsiphon = false
    /** (chain kbps, direct kbps, at ms) of this session's live-link measurements, newest last. */
    private val chainEgressSamples = ArrayList<Triple<Int, Int, Long>>()
    private var chainEgressCheckJob: Job? = null
    /** When the chain came up: samples before CHAIN_EGRESS_SETTLE_MS are shown but never decide. */
    @Volatile
    private var chainUpAt: Long = 0L
    private var directAliveMisses = 0

    /** True while Psiphon's tunnels ride through the core (the chain as the primary road, or as a side road). */
    private fun chainTunnelsUp(): Boolean = Bridge.dualLayerActive.value || Bridge.rescueChainActive.value

    /**
     * Side road: the mux reported a destination the core refused twice in a row while it was the only road (see
     * SocksMux.askForRescue). Psiphon is raised over the core exactly as the chain is, but the engine is not
     * pointed at it: the mux keeps sending everything over the core and hands the chain only the destinations the
     * core keeps refusing — which then resolve at Psiphon's exit and open. The session's speed is untouched; a
     * site that would not open opens. The side road goes away by itself once nobody has needed it for
     * [RESCUE_IDLE_MS] (see startRescueWatch).
     */
    private fun raiseRescueChain(dest: String) {
        val attemptId = activeAttemptId.get()
        val cfg = scoutSessionConfig ?: liveConfig()
        if (!selectedPsiphonChain(cfg) || !PsiphonController.isSupported(cfg)) return
        if (_status.value != ConnectionStatus.RUNNING || mux?.isActive != true) return
        if (chainTunnelsUp() || Bridge.lastResortActive.value) return
        if (rescueRaiseJob?.isActive == true) return
        rescueRaiseJob = scope.launch {
            LogRepository.w("[Rescue] $dest refused twice on the only road -> raising Psiphon as a side road for the destinations the core cannot reach; everything else stays on the core")
            val port = httpEntryPoint(cfg)
            psiphonStartMutex.withLock {
                if (!PsiphonController.isRunning()) {
                    runNativeBounded<Unit>(30_000L, "Rescue.Psiphon.start") { PsiphonController.start(appContext, cfg, upstream = "http://127.0.0.1:$port") }
                }
            }
            if (!awaitPsiphonStable(timeoutSec = 45)) {
                LogRepository.w("[Rescue] Psiphon did not come up -> nothing changes for the session")
                if (!PsiphonController.isConnected() && !chainTunnelsUp()) runCatching { runNativeBounded<Unit>(3000L, "Rescue.Psiphon.stop") { PsiphonController.stop() } }
                return@launch
            }
            if (activeAttemptId.get() != attemptId || mux?.isActive != true || chainTunnelsUp()) return@launch
            val p = PsiphonController.getSocksPort() ?: run {
                LogRepository.e("[Rescue] Psiphon reported connected without a confirmed SOCKS port -> side road was not enabled")
                return@launch
            }
            mux?.setChainDirectAlive(true)
            mux?.setChainPrimary(false)
            mux?.setChainUpstream(p)
            Bridge.rescueChainActive.value = true
            rescueRaisedAt = System.currentTimeMillis()
            LogRepository.i("[Rescue] side road up: Psiphon on 127.0.0.1:$p over ${cfg.protocol} (http://127.0.0.1:$port); only the destinations the core refuses go there")
            startRescueWatch(attemptId, cfg)
        }
    }

    /** Keeps the side road honest: restarts Psiphon if it drops (at most twice), lets it go once nobody needs it. */
    private fun startRescueWatch(attemptId: Long, cfg: AetherConfig) {
        rescueWatchJob?.cancel()
        rescueWatchJob = scope.launch {
            var downSince = 0L
            var restarted = 0
            while (isActive) {
                delay(RESCUE_WATCH_TICK_MS)
                if (activeAttemptId.get() != attemptId || !Bridge.rescueChainActive.value || _status.value != ConnectionStatus.RUNNING) break
                val now = System.currentTimeMillis()
                if (mux?.sideRoadDestinations(RESCUE_IDLE_MS)?.isEmpty() == true && now - rescueRaisedAt > RESCUE_IDLE_MS) {
                    if (selectedPsiphonChain(cfg)) {
                        if (PsiphonController.isConnected() && PsiphonController.getSocksPort() != null) {
                            LogRepository.i("[Rescue] Psiphon is explicitly selected -> promoting the live chain instead of releasing it after an idle period")
                            rescueWatchJob = null
                            chainUp(cfg, attemptId, directAlive = true)
                            break
                        }
                        rescueRaisedAt = now
                        LogRepository.i("[Rescue] the selected Psiphon chain is still required; it remains fail-closed while reconnection is watched")
                    } else {
                        LogRepository.i("[Rescue] no destination needed the optional side road for ${RESCUE_IDLE_MS / 60_000} min -> letting it go")
                        releaseRescueChain()
                        break
                    }
                }
                if (PsiphonController.isConnected()) {
                    if (downSince != 0L) LogRepository.i("[Rescue] Psiphon is back")
                    downSince = 0L
                } else if (downSince == 0L) {
                    downSince = now
                    LogRepository.w("[Rescue] Psiphon dropped, waiting ${RESCUE_GRACE_MS / 1000}s for it to recover")
                } else if (now - downSince >= RESCUE_GRACE_MS) {
                    if (restarted >= RESCUE_MAX_RESTARTS) {
                        if (selectedPsiphonChain(cfg)) {
                            LogRepository.w("[Rescue] selected Psiphon dropped ${restarted + 1} times -> keeping flows without core policy fail-closed and scheduling a background retry")
                            chainNotReady(cfg, attemptId, "selected Psiphon rescue chain dropped ${restarted + 1} times")
                        } else {
                            LogRepository.w("[Rescue] optional Psiphon side road dropped ${restarted + 1} times -> releasing it")
                            releaseRescueChain()
                        }
                        break
                    }
                    restarted++
                    LogRepository.w("[Rescue] restarting Psiphon over the core (attempt $restarted)")
                    psiphonStartMutex.withLock {
                        if (!PsiphonController.isRunning()) {
                            runNativeBounded<Unit>(30_000L, "Rescue.Psiphon.restart") { PsiphonController.start(appContext, cfg, upstream = "http://127.0.0.1:${httpEntryPoint(cfg)}") }
                        }
                    }
                    downSince = 0L
                }
            }
        }
    }

    /**
     * The side road goes: the mux forgets it (nothing was pointed at it), Psiphon stops — unless it became the chain.
     * Called from the watch's own coroutine, which then ends: it must not cancel itself before Psiphon is stopped.
     */
    private suspend fun releaseRescueChain() {
        if (!Bridge.rescueChainActive.value) return
        if (Bridge.dualLayerActive.value) {
            Bridge.rescueChainActive.value = false
            LogRepository.i("[Rescue] the side road had become the chain -> Psiphon stays up for it")
            return
        }
        val cfg = scoutSessionConfig ?: liveConfig()
        if (selectedPsiphonChain(cfg)) {
            val attemptId = activeAttemptId.get()
            if (attemptId != 0L && PsiphonController.isConnected() && PsiphonController.getSocksPort() != null) {
                rescueWatchJob = null
                chainUp(cfg, attemptId, directAlive = true)
            } else if (attemptId != 0L) {
                chainNotReady(cfg, attemptId, "selected Psiphon side road is unavailable")
            }
            return
        }
        Bridge.rescueChainActive.value = false
        mux?.setChainUpstream(0)
        runCatching { runNativeBounded<Unit>(3000L, "Rescue.Psiphon.stop") { PsiphonController.stop() } }
        LogRepository.i("[Rescue] side road released; every destination is back on the core")
    }

    /**
     * The direct link behind a chain, from small HTTP responses (never download throughput): alive resets the count;
     * no HTTP response twice in a row means the underlay itself may be gone, so the agent can re-search it. A slow or
     * failed speed transfer alone never releases the user's Psiphon route.
     */
    private fun noteDirectAlive(alive: Boolean) {
        if (alive) {
            if (directAliveMisses > 0) LogRepository.i("[ChainEgress] the direct link behind the chain answers again (port $activeCorePort)")
            directAliveMisses = 0
            return
        }
        directAliveMisses += 1
        if (directAliveMisses < 2) {
            LogRepository.w("[ChainEgress] the direct link behind the chain did not answer once (port $activeCorePort) -> watching it")
            return
        }
        directAliveMisses = 0
        LogRepository.e("[ChainEgress] the direct link behind the user-selected Psiphon chain did not answer twice -> keeping Psiphon primary and searching for a replacement underlay")
        declareLinkFaded("the direct underlay behind the Psiphon chain missed two health checks", silent = true)
    }

    /** Starts Psiphon once per session (a second start() would build a second tunnel); blocking, bounded. */
    private suspend fun startPsiphonOnce(
        cfg: AetherConfig,
        upstream: String?,
        label: String,
        attemptId: Long? = null,
    ): Boolean {
        if (!PsiphonController.isSupported(cfg)) {
            LogRepository.i("[Controller] Psiphon start suppressed: it is not the explicitly selected chain provider")
            return false
        }
        if (attemptId != null && activeAttemptId.get() != attemptId) return false
        if (PsiphonController.isRunning()) {
            LogRepository.i("[Controller] Psiphon already running -> reusing its tunnel")
            return true
        }
        return psiphonStartMutex.withLock {
            if (attemptId != null && activeAttemptId.get() != attemptId) return@withLock false
            if (PsiphonController.isRunning()) {
                LogRepository.i("[Controller] Psiphon already running (started early) -> reusing its tunnel")
                return@withLock true
            }
            runNativeBounded<Unit>(30000L, label) { PsiphonController.start(appContext, cfg, upstream = upstream) } != null
        }
    }

    /** Turbo: Psiphon is raised while the core validates; it dials the HTTP mux, which answers as soon as the core does. */
    private fun startPsiphonEarly(cfg: AetherConfig) {
        if (!selectedPsiphonChain(cfg) || PsiphonController.isRunning()) return
        earlyPsiphon = true
        val port = httpEntryPoint(cfg)
        scope.launch {
            runCatching {
                psiphonStartMutex.withLock {
                    if (!selectedPsiphonChain(cfg) || PsiphonController.isRunning()) return@withLock
                    val ok = runNativeBounded<Unit>(30000L, "Turbo.Psiphon.start") { PsiphonController.start(appContext, cfg, upstream = "http://127.0.0.1:$port") } != null
                    LogRepository.i("[Turbo] Psiphon ${if (ok) "started" else "did not start"} in parallel with the core (upstream http://127.0.0.1:$port)")
                }
            }
        }
    }

    /*
     * The configured Psiphon chain is the user's selected egress, not a speed-test candidate. Throughput samples
     * remain visible for diagnostics, but they never demote the chain or stop Psiphon.
     */

    /** The direct link's exit country (ISO code, empty when unknown), cached ten minutes per session. */
    private var coreExitCountryAt = 0L
    private var coreExitCountryValue = ""
    private suspend fun coreExitCountry(): String {
        val now = System.currentTimeMillis()
        if (coreExitCountryValue.isNotEmpty() && now - coreExitCountryAt < 10 * 60_000L) return coreExitCountryValue
        val c = runCatching { IpInfoRepository.fetchExitCountry("127.0.0.1", activeCorePort, useProxy = true)?.countryCode?.uppercase() }
            .getOrNull().orEmpty()
        if (c.isEmpty()) return ""
        coreExitCountryAt = now
        coreExitCountryValue = c
        noteExitCountry(c)
        return c
    }

    /**
     * The exit country as the sites see it. An exit in the user's own country brings that country's region blocks
     * although the tunnel is up; the user is told so (notification and dashboard status line) while nothing leaves
     * elsewhere — the chain as the primary road ends the notice, and so does another exit.
     */
    private fun noteExitCountry(country: String) {
        val n = Bridge.linkNotice.value
        if (mux?.isChainPrimary() != true) chainPrimaryForExitGeo = false
        if (mux?.isChainPrimary() == true || country.isBlank() || country != "IR") {
            if (n.kind == LinkNoticeKind.EXIT_LOCAL) {
                Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.NONE)
                LogRepository.i("[Exit] the exit is ${country.ifBlank { "unknown" }} / the chain is primary -> the exit notice ends")
            }
            return
        }
        if (n.kind == LinkNoticeKind.EXIT_LOCAL || n.kind == LinkNoticeKind.SEARCHING || n.kind == LinkNoticeKind.BRIDGED || n.kind == LinkNoticeKind.PSIPHON_RETRYING) return
        Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.EXIT_LOCAL, country, System.currentTimeMillis())
        LogRepository.w("[Exit] the link exits through $country: sites that block it answer with a block page (the chain is not the primary road)")
    }

    /**
     * The exit-geography part of [evaluateChainEgress] without a measurement: the chain's exit country is looked up
     * (no download), and when the direct exit geolocates to Iran while the chain leaves elsewhere, the chain takes
     * the foreign destinations — Iran-bypass and explicit core-policy destinations go to the core first. Used when nothing else may run after the
     * connect (1.18.6).
     */
    private fun applyChainExitGeoRule(attemptId: Long, port: Int) {
        val cfg = scoutSessionConfig ?: liveConfig()
        if (!cfg.smartChainEgress || !selectedPsiphonChain(cfg)) return
        if (!chainViaMux() || mux?.isChainPrimary() == true) return
        scope.launch {
            val exit = IpInfoRepository.fetchExitCountry("127.0.0.1", port, useProxy = true)
            if (activeAttemptId.get() != attemptId || _status.value != ConnectionStatus.RUNNING) return@launch
            val chainCountry = exit?.countryCode?.uppercase() ?: ""
            LogRepository.i("[ChainEgress] the chain leaves through ${exit?.ip ?: "?"} $chainCountry (speed not measured: the scheduled re-search is off)")
            if (chainCountry.isBlank() || chainCountry == "IR") return@launch
            if (mux?.isChainPrimary() == true) return@launch
            val direct = coreExitCountry().ifBlank { lastDirectExitCountry }
            LogRepository.i("[ChainEgress] exit geography: the direct link leaves through ${direct.ifBlank { "an unknown country (the lookup failed)" }}")
            if (direct.isBlank() || direct != "IR") return@launch
            if (activeAttemptId.get() != attemptId || _status.value != ConnectionStatus.RUNNING || mux?.isChainPrimary() == true) return@launch
            Bridge.dualLayerActive.value = true
            Bridge.chainStandby.value = false
            mux?.setChainPrimary(true)
            noteExitCountry(coreExitCountryValue)
            chainPrimaryForExitGeo = true
                LogRepository.w("[ChainEgress] the direct exit geolocates to IR and the chain's exit to $chainCountry -> the chain takes the foreign destinations (Iran-bypass and explicit core-policy destinations go to the core first)")
        }
    }

    private fun evaluateChainEgress(attemptId: Long, r: FastestResult) {
        val cfg = scoutSessionConfig ?: liveConfig()
        if (!cfg.smartChainEgress || !selectedPsiphonChain(cfg)) return
        if (activeAttemptId.get() != attemptId || !Bridge.dualLayerActive.value) return

        // A chain the user selected always stays the primary road. If any earlier session state left the mux on
        // the side-road mode, restore the configured route instead of allowing a speed result to keep it there.
        if (chainViaMux() && mux?.isChainPrimary() != true) {
            mux?.setChainPrimary(true)
            Bridge.chainStandby.value = false
            LogRepository.w("[ChainEgress] restored the configured Psiphon chain as the primary road; speed measurements never switch it off")
        }
        if (r.kbps <= 0 || r.directKbps <= 0) {
            LogRepository.i("[ChainEgress] no comparable chain/direct throughput measurement -> the Psiphon primary route is unchanged")
            return
        }

        val now = System.currentTimeMillis()
        val ratio = r.directKbps.toFloat() / r.kbps.toFloat()
        if (now - chainUpAt < CHAIN_EGRESS_SETTLE_MS) {
            LogRepository.i("[ChainEgress] chain ${r.kbps} kbps vs direct ${r.directKbps} kbps (x${(ratio * 10).toInt() / 10f}) within ${CHAIN_EGRESS_SETTLE_MS / 1000}s of the chain coming up -> not counted")
            return
        }
        chainEgressSamples += Triple(r.kbps, r.directKbps, now)
        chainEgressSamples.removeAll { now - it.third > 15 * 60_000L }
        val last = chainEgressSamples.takeLast(2)
        val twoApart = last.size >= 2 && now - last.first().third >= CHAIN_EGRESS_MIN_GAP_MS
        LogRepository.i(
            "[ChainEgress] chain ${r.kbps} kbps vs direct ${r.directKbps} kbps (x${(ratio * 10).toInt() / 10f}), " +
                "${chainEgressSamples.size} deciding measurement(s) -> advisory only; Psiphon remains the primary road",
        )
        if (twoApart || chainEgressCheckJob?.isActive == true) return

        LogRepository.i("[ChainEgress] one measurement so far -> another in ${CHAIN_EGRESS_RECHECK_MS / 1000}s for diagnostics; the route stays on Psiphon")
        chainEgressCheckJob = scope.launch {
            delay(CHAIN_EGRESS_RECHECK_MS)
            if (ActiveProxyProvider.psiphonProxyUrl == null) return@launch
            if (activeAttemptId.get() != attemptId || _status.value != ConnectionStatus.RUNNING || !Bridge.dualLayerActive.value) return@launch
            val port = PsiphonController.getSocksPort() ?: return@launch
            measureFastest(attemptId, port, "psiphon", null, null)
        }
    }

    /**
     * Last resort: the direct link did not come up on this network. Psiphon may carry this attempt only when the user
     * explicitly selected its chain and enabled the fallback; otherwise the direct connect fails closed. True when
     * the fallback was started; the session config stays pure and only this attempt rides on Psiphon.
     */
    private suspend fun startLastResort(config: AetherConfig, attemptId: Long, bindHost: String, corePort: Int): Boolean {
        val psiphonLibraryPresent = runCatching { Class.forName("ca.psiphon.PsiphonTunnel") }.isSuccess
        if (!ConnectionStartPolicy.mayStartPsiphonLastResort(
                selectedPsiphonChain = selectedPsiphonChain(config),
                lastResortFallbackEnabled = config.lastResortFallback,
            )
        ) {
            LogRepository.i("[Controller] last-resort Psiphon suppressed: it must be explicitly selected and enabled")
            return false
        }
        if (!psiphonLibraryPresent || activeAttemptId.get() != attemptId) return false
        LogRepository.w("[Controller] active direct core route ${config.protocol} failed -> explicitly selected last-resort Psiphon")
        stopScout()
        psiphonChaining = true
        Bridge.dualLayerActive.value = false
        Bridge.chainStandby.value = false
        runCatching { runner.stop() }
        waitForPortFree(bindHost, corePort, 1500)
        notifyStatusChanged(appContext, ConnectionStatus.STARTING)
        // Flagged before Psiphon is raised: the engine's switch to Psiphon arrives while it is being raised, and
        // the mux (whose core is now stopped) must not swallow it.
        Bridge.lastResortActive.value = true
        startPsiphonOnly(config.copy(psiphonEnabled = true, psiphonOnly = true, chainProvider = ChainProvider.PSIPHON), attemptId)
        LogRepository.i("[Controller] Last-resort fallback active: Psiphon-only tunnel (direct ${config.protocol} unavailable right now)")
        return true
    }

    private suspend fun startPsiphonOnly(config: AetherConfig, attemptId: Long) {
        // Psiphon-only is a valid explicit provider choice even though it is not a Psiphon-over-core chain.
        if (!PsiphonController.isSupported(config)) {
            abortPsiphonOnly("Psiphon-only mode requires Psiphon to be explicitly enabled and selected")
        }
        // A Psiphon left trying by the two-layer link is reused here rather than started a second time.
        if (!PsiphonController.isRunning()) {
            startPsiphonOnce(config, null, "Psiphon.start")
        } else {
            LogRepository.i("[Controller] Psiphon already running (left by the chain attempt) -> waiting for it in only mode")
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
        val onlyPort = PsiphonController.getSocksPort() ?: abortPsiphonOnly("Psiphon SOCKS listener disappeared after stability check")
        ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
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
        if (config.bestConnectionEnabled) measureFastest(attemptId, onlyPort, "psiphon", null, null)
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
            // Through the mux when it is armed (Iran-bypass and explicit core-policy destinations go to the core first), else the engine itself moves.
            pointEngineAt("127.0.0.1", torPort, chain = true)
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
        ensureCurrentStart(attemptId)
        runner.start(
            config,
            bindAddress,
            onCodeRequired = { updateIsWaitingForCode(true) },
            inputProvider = { loginCodeChannel.receive() },
            shouldStart = { activeAttemptId.get() == attemptId },
        )
        ensureCurrentStart(attemptId)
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
        var linkSwitches = 0
        // Optional wall-clock bound for the whole bring-up (every MIM round shares it); null = the core's own pace.
        val hardDeadline = maxWaitMs?.let { System.currentTimeMillis() + it }
        var originalLastconn: Map<String, ByteArray>? = null
        var backupTaken = false
        var prevOuter = ""
        var prevInner = ""
        // The MIM guard only means something for MASQUE with the MIM hop on. Elsewhere it froze the dashboard's IP/ping
        // for the whole bring-up and nothing re-triggered them afterwards.
        val mimSession = config.protocol == AetherProtocol.MASQUE && config.mimEnabled
        mimGuardActive = mimSession
        Bridge.mimGuardActive = mimSession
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
                var silentRetry = false
                val validated = try {
                    startAetherValidated(effective, bindAddress, attemptId, maxWaitMs = hardDeadline?.let { (it - System.currentTimeMillis()).coerceAtLeast(1_000L) })
                } catch (e: IllegalStateException) {
                    val msg = e.message.orEmpty()
                    if (!(msg.startsWith("data plane silent") || msg.startsWith("Saved best link failed")) || linkSwitches >= MAX_LINK_SWITCHES) throw e
                    // The chosen edge did not carry traffic: it is set aside, the next strongest measured link is
                    // used, else a fresh scan.
                    val failedRoute = ScoutRoutePlanner.currentCandidate(effective)
                    quarantineRoute(failedRoute, "handshake without a data plane")
                    if (scoutAlternates.isNullOrEmpty() && linkSwitches == 0) {
                        // 1.18.7: the core's own hunt ranks edges by handshake round trip only, and under this carrier
                        // an edge that shakes hands often carries nothing (1.18.6 log: two "fresh scans" in a row
                        // landed on edges whose data plane was silent, 27 s each). The first silence is answered
                        // with a measured search: only an edge that carried a download is tried next.
                        measuredReplacementForConnect(effective, attemptId)
                    }
                    val alt = scoutAlternates?.firstOrNull()
                    if (alt != null) {
                        scoutAlternates!!.removeAt(0)
                        val saved = ConnectionScout.SavedBest(alt.protocol, alt.endpoint, alt.transport, alt.label, alt.path)
                        scoutStartOverride = saved
                        effective = applySavedBest(effective, saved)
                        LogRepository.w("[Controller] $msg -> next measured link ${alt.label} ${alt.endpoint}")
                    } else {
                        scoutStartOverride = null
                        LogRepository.w("[Controller] $msg -> no measured link left, fresh scan")
                    }
                    linkSwitches++
                    silentRetry = true
                    clearLastconn()
                    runCatching { runner.stop() }
                    false
                }
                if (!validated) {
                    if (round > 0 && !silentRetry) restoreLastconn(originalLastconn)
                    if (silentRetry) {
                        delay(500.milliseconds)
                        continue
                    }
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
        if (httpMux?.isActive == true) {
            val coreHttpPort = runner.httpPort().takeIf { it in 1..65_535 }
                ?: (activeCorePort + ConnectionScout.PROBE_HTTP_PORT_OFFSET)
            httpMux?.setUpstream(coreHttpPort)
        }
        publishSessionSocksEndpoint(config)
        val configuredPort = config.socksPort.toIntOrNull() ?: 1819
        val liveMux = mux?.takeIf { it.isActive }
        val enginePort = liveMux?.listenPort ?: activeCorePort
        if ((enginePort != configuredPort || liveMux != null) && ConnectionStartPolicy.canRetargetTunnelEngine(config.connectionMode)) {
            val host = ConnectionStartPolicy.sessionSocksHost(config.socksHost, muxActive = liveMux != null)
            if (!switchEngineRouteAndAwait(host, enginePort, attemptId)) {
                throw IllegalStateException("VPN engine could not switch to the active SOCKS entry point on port $enginePort")
            }
            LogRepository.i("[Controller] TUN engine confirmed on the active SOCKS entry point $host:$enginePort")
        }
        publishCoreActive(activeCorePort, attemptId)
        // Remember the exact live route (including a GOOL outer hop, transport, and proxy path) for Turbo's next warm core.
        val proven = ScoutRoutePlanner.currentCandidate(config, runner.currentEdge)
        if (ScoutRoutePlanner.supportsCandidate(config, proven)) {
            lastProvenEdge = ConnectionScout.SavedBest(
                proven.protocol,
                proven.endpoint,
                proven.transport,
                proven.label,
                proven.path,
            )
        }
        startHeartbeat(attemptId, config)
        return true
    }

    private suspend fun publishCoreActive(proxyPort: Int, attemptId: Long) {
        if (activeAttemptId.get() != attemptId) return
        if (!verifyPortListening("127.0.0.1", proxyPort)) throw IllegalStateException("Proxy port $proxyPort is not listening")
        // The core already verified the data plane before reporting; a long fixed settle delay
        // only slows every connect down. Short grace period (longer when it only reported a
        // listening socket rather than a validated data plane).
        val settleMs = ConnectionStartPolicy.coreConnectSettleMs(runner.connectionStatus.value)
        delay(settleMs)
        if (activeAttemptId.get() != attemptId) return
        val took = System.currentTimeMillis() - connectStartedAt
        Bridge.connectDurationMs.value = took
        Bridge.connectInstant.value = connectAdopted
        notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
        startTimer()
        // The built-in bridge engine admits new flows only once the proxy has carried real traffic (the core
        // confirmed the data plane before this point; the heartbeat keeps the gate current on WireGuard).
        SocksGate.setReady(SocksReadiness.PROBED_OK)
        ConnectionQualityDiagnostics.log(
            "connect_ready",
            "attempt_id" to attemptId,
            "elapsed_ms" to took.coerceAtLeast(0L),
            "route_family" to ConnectionQualityDiagnostics.routeFamily(runCatching { activeSessionEdge() }.getOrNull()),
            "prewarm_adopted" to connectAdopted,
            "data_plane_validated" to ConnectionStartPolicy.isDataPlaneValidated(runner.connectionStatus.value),
        )
        LogRepository.i("[Controller] Core is active and validated on port $proxyPort (connect took $took ms${if (connectAdopted) ", pre-warmed core adopted" else ""})")
    }

    /** The route a user flow can currently take; heartbeat health below measures only the direct core route. */
    private fun effectivePathDescription(config: AetherConfig): String = when {
        config.chainProvider == ChainProvider.TOR && config.torEnabled -> if (TorController.isConnected()) {
            "configured Tor egress is connected"
        } else {
            "configured Tor egress is unavailable; the direct core is only its underlay"
        }
        Bridge.lastResortActive.value -> if (PsiphonController.isConnected()) {
            "Psiphon-only last-resort egress is connected"
        } else {
            "Psiphon-only last-resort is reconnecting; the direct core is stopped"
        }
        chainOnDirectBridge -> if (PsiphonController.isConnected()) {
            "Psiphon-direct bridge is connected; the core still receives Iran-bypass and explicit DIRECT/BLOCK destinations first"
        } else {
            "Psiphon-direct bridge is reconnecting; the core still receives Iran-bypass and explicit DIRECT/BLOCK destinations first"
        }
        Bridge.rescueChainActive.value -> if (PsiphonController.isConnected()) {
            "Psiphon side road is connected for refused destinations"
        } else {
            "Psiphon side road is unavailable; the core remains the primary route"
        }
        selectedPsiphonChain(config) -> when {
            !Bridge.dualLayerActive.value -> "selected Psiphon chain is not confirmed; the direct core remains its configured underlay"
            !PsiphonController.isConnected() -> "selected Psiphon chain is reconnecting over the direct core route"
            chainViaMux() -> "selected Psiphon chain is connected; the mux routes each destination by policy"
            else -> "selected Psiphon chain is connected; the engine routes through Psiphon"
        }
        else -> "direct core egress only; no selected Psiphon path is confirmed"
    }

    /**
     * WireGuard only: one tiny HTTPS request through the direct core every [HEARTBEAT_MS] while the session runs.
     * The core declares a tunnel dead after 30 s without data from the edge; on an idle phone its own DNS health
     * probes are the only traffic, and WARP egress answers those unreliably — this keeps a working underlay
     * from being torn down. These probes do not prove whether a separate Psiphon egress is serving app traffic.
     * One miss asks for another bounded check; sustained silence or two slow replies is handed to the scout.
     */
    private fun startHeartbeat(attemptId: Long, config: AetherConfig) {
        heartbeatJob?.cancel()
        if (config.protocol != AetherProtocol.WG && config.protocol != AetherProtocol.GOOL) return
        heartbeatJob = scope.launch {
            var misses = 0
            var slowReplies = 0
            var lastSlowSearchAt = 0L
            // The probe's wait follows the link's own round trip. A fixed 4 s called a slow link silent twice in a
            // row (1.18.10 device log: page round-trips of 2-4 s, "link faded" at 16:14:03 and 16:15:15 while the
            // 204 check answered at 215 ms) and the only working edge was set aside for ten minutes.
            var hbRttMs = HEARTBEAT_BASE_RTT_MS
            fun hbTimeoutSec(): Int = LinkJudgement.heartbeatTimeoutSec(hbRttMs)
            while (isActive) {
                delay(HEARTBEAT_MS)
                if (activeAttemptId.get() != attemptId || _status.value != ConnectionStatus.RUNNING || coreSwitching.get()) continue
                val port = activeCorePort
                val rtt = runCatching {
                    LinkProbe.ping(port, "heartbeat", hbTimeoutSec(), retryOnFailure = false)
                }.getOrDefault(-1)
                // The next watchdog tick reuses a fresh connection if this one failed. Avoid a second full timeout
                // (and a third, nested retry) here: it used to keep recovery asleep for 30–60 s on silent links.
                if (coreSwitching.get() || port != activeCorePort) {
                    if (port != activeCorePort) LogRepository.i("[Heartbeat] the link moved from $port to $activeCorePort under the probe -> the next tick asks the new core")
                    misses = 0
                    slowReplies = 0
                    continue
                }
                if (rtt < 0) {
                    // No answer within three times the last round trip: the next probe waits longer still before the link is called silent.
                    slowReplies = 0
                    hbRttMs = (hbRttMs * 2).coerceAtMost(HEARTBEAT_MAX_RTT_MS)
                    misses++
                    LogRepository.w("[Heartbeat] no answer from direct core underlay 127.0.0.1:$port ($misses in a row); effective path: ${effectivePathDescription(config)}")
                    if (misses >= HEARTBEAT_SILENT_MISSES) {
                        LogRepository.e("[Heartbeat] the link has been silent for $misses probes -> asking for a new search now")
                        SocksGate.setReady(SocksReadiness.NOT_READY)
                        misses = 0
                        declareLinkFaded("heartbeat: $HEARTBEAT_SILENT_MISSES probes unanswered in a row", silent = true)
                        // A silent link with no scout watching it stayed dead until the edge came back on its own
                        // (1.17.4 log: 18:01:41 -> 18:04:14, "asking for a new search" with nobody to ask).
                        ensureRecoveryScout()
                        // The runner-up of the last search is still up: the tunnel moves to it at once, with no
                        // search and no gap; the re-check below refills the standby in the background.
                        if (!coreSwitching.get()) {
                            scout?.takeWarmStandby()?.let { live ->
                                LogRepository.w("[Heartbeat] the link is silent -> moving to the warm standby ${live.candidate.label} ${live.candidate.endpoint} (port ${live.port})")
                                scope.launch { if (coreSwitching.get()) runCatching { live.runner.release() } else runCatching { scoutSwitchTo(live.candidate, live) } }
                            }
                        }
                        scout?.requestRecheck(silent = true)
                    }
                } else {
                    if (misses > 0) LogRepository.i("[Heartbeat] link back (rtt ${rtt}ms)")
                    hbRttMs = rtt.coerceIn(HEARTBEAT_BASE_RTT_MS, HEARTBEAT_MAX_RTT_MS)
                    misses = 0
                    if (rtt >= HEARTBEAT_SLOW_RTT_MS) {
                        slowReplies++
                        LogRepository.w("[Heartbeat] direct core underlay is alive but degraded (rtt ${rtt}ms, $slowReplies in a row); effective path: ${effectivePathDescription(config)}")
                        val now = System.currentTimeMillis()
                        if (LinkJudgement.slowRttRequiresSearch(slowReplies) &&
                            (lastSlowSearchAt == 0L || now - lastSlowSearchAt >= LinkJudgement.SLOW_RECHECK_COOLDOWN_MS)) {
                            lastSlowSearchAt = now
                            LogRepository.w("[Heartbeat] sustained slow replies -> asking the scout to search for a stronger road")
                            declareLinkFaded("heartbeat: slow RTT ${rtt}ms for $slowReplies consecutive replies")
                        }
                    } else {
                        if (slowReplies > 0) LogRepository.i("[Heartbeat] response recovered to ${rtt}ms -> the slow-link streak ends")
                        slowReplies = 0
                        lastSlowSearchAt = 0L
                    }
                    linkAnswering(rtt)
                    // The built-in bridge engine lets new flows through only once the proxy has answered real traffic.
                    SocksGate.setReady(SocksReadiness.PROBED_OK)
                }
            }
        }
    }

    private suspend fun lookupTunnelExitCountry(config: AetherConfig, attemptId: Long): String? {
        if (activeAttemptId.get() != attemptId) return null
        return try {
            val proxyPort = activeCorePort.takeIf { it in 1..65_535 } ?: (config.socksPort.toIntOrNull() ?: 1819)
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
        // With the chain's HTTP mux armed the core's HTTP proxy follows the core (its SOCKS port + 100); the
        // chain itself dials the mux. Without it the core listens on the configured HTTP port as before.
        val coreCfg = if (httpMux?.isActive == true) {
            bindAddress.substringAfterLast(':').toIntOrNull()?.let { p -> config.copy(httpPort = (p + ConnectionScout.PROBE_HTTP_PORT_OFFSET).toString()) } ?: config
        } else {
            config
        }
        LogRepository.i("[Controller] Starting core at $bindAddress (event-driven, awaiting core verdict)")
        // Whatever is pooled for this port belongs to a core that is gone or about to be replaced on it.
        ensureCurrentStart(attemptId)
        LinkProbe.forgetPort(activeCorePort)
        runner.start(
            coreCfg,
            bindAddress,
            onCodeRequired = { updateIsWaitingForCode(true) },
            inputProvider = { loginCodeChannel.receive() },
            shouldStart = { activeAttemptId.get() == attemptId },
        )
        ensureCurrentStart(attemptId)
        val proxyPort = activeCorePort
        var dpValidated = false
        var lastStatus = runner.connectionStatus.value
        var lastProgressAt = System.currentTimeMillis()
        var stallWarned = false
        var codeWaitedMs = 0L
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
                codeWaitedMs += 1_000L
                continue
            }
            // The bound is wall-clock from the start (a core that keeps rescanning never reports a failure on its
            // own), minus the time the user was typing a login code.
            if (maxWaitMs != null && System.currentTimeMillis() - waitStarted - codeWaitedMs > maxWaitMs) {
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
        if (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL) {
            // The core reports SOCKS_READY after the handshake (its own startup probe is a DNS query to 8.8.8.8,
            // which WARP egress answers unreliably); real traffic through the SOCKS port is the verdict.
            var rtt = -1
            var tries = 0
            while (rtt < 0 && tries < DATA_PLANE_TRIES && activeAttemptId.get() == attemptId) {
                rtt = LinkProbe.ping(proxyPort, "validate", 6)
                if (rtt < 0) {
                    tries++
                    delay(800.milliseconds)
                }
            }
            if (rtt < 0) throw IllegalStateException("direct core data plane silent through 127.0.0.1:$proxyPort after the handshake ($tries HTTP probes unanswered)")
            LogRepository.i("[Controller] Data plane confirmed through 127.0.0.1:$proxyPort (HTTP round-trip ${rtt}ms)")
        }
        notifyStatusChanged(appContext, ConnectionStatus.SOCKS_READY)
        if (!verifyPortListening("127.0.0.1", proxyPort)) throw IllegalStateException("Proxy port $proxyPort is not listening")
        return true
    }

    override suspend fun stop() {
        mutex.withLock {
            val hasOwnedAttempt = activeAttemptId.get() != 0L || startGate.isOwned
            if (ConnectionStartPolicy.maySkipStopTeardown(_status.value, hasOwnedAttempt)) {
                stopTimer()
                ActiveProxyProvider.psiphonProxyUrl = null
                ActiveProxyProvider.torProxyUrl = null
                return@withLock
            }

        psiphonChaining = false
        torChaining = false
        val ownedStartAttempt = startGate.ownerAttempt()
        val attemptId = activeAttemptId.get().takeIf { it != 0L } ?: ownedStartAttempt
        val stopJob = currentCoroutineContext()[Job]
        notifyStatusChanged(appContext, ConnectionStatus.STOPPING)
        if (attemptId != 0L) {
            runner.invalidateControllerAttempt { activeAttemptId.compareAndSet(attemptId, 0L) }
        }
        val startJob = startGate.ownerJob()
        if (startJob != null && startJob !== stopJob) {
            startJob.cancel(CancellationException("connection stop requested"))
            val drained = withContext(NonCancellable) {
                withTimeoutOrNull(3_000L) {
                    startJob.join()
                    true
                } ?: false
            }
            if (!drained) {
                LogRepository.w("[Controller] start attempt $ownedStartAttempt did not unwind within 3000ms; its start gate remains owned and blocks any overlapping retry")
            }
        }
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
            if (_status.value != ConnectionStatus.STOPPED || startGate.isOwned) return
            val repo = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext)))
            if (!repo.isOnboardingComplete.value) return
            val config = repo.config.value.effectiveZeroTrustConfig()
            // In the scout layout the session core's HTTP proxy sits 100 above its SOCKS port (the HTTP mux owns the
            // configured HTTP port): the warm core must be raised exactly like that, or it could never be adopted.
            val layout = usesScoutLayout(config)
            val coreCfg = preWarmCoreCfg(config)
            val sameWarmConfig = preWarmConfig?.coreSignature() == coreCfg.coreSignature()
            val warmStartPending = preWarmStartJob?.isActive == true
            val psiphonFirst = selectedPsiphonChain(config) && config.protocol == AetherProtocol.MASQUE && config.psiphonMasqueOrder.lowercase().trim() == "psiphon_first"
            val skip = when {
                !config.instantConnect -> "disabled in settings"
                config.strongConnection && scoutSearchAllowed(config) -> "strong connection measures before the connect"
                // Keep a same-config core or its pending bind check. Treating an in-flight start as dead caused
                // each network callback to cancel/relaunch it, repeatedly tearing down the listener on 1819.
                ConnectionStartPolicy.keepPreWarm(sameWarmConfig, warmCoreAlive(), warmStartPending) -> "already warm"
                sameWarmConfig -> null
                config.protocol == AetherProtocol.ZERO_TRUST -> "zero trust"
                config.torEnabled -> "tor chain"
                config.psiphonOnly -> "psiphon only"
                psiphonFirst -> "psiphon-first chain"
                config.cloakEnabled || config.mimEnabled -> "cloak/mim"
                !isNetworkAvailable() -> "no network yet"
                else -> null
            }
            if (skip != null) {
                // The network callback fires this every few seconds while the state that causes the skip holds
                // (1.18.1 log: "Pre-warm skipped: psiphon only" forty times in half an hour). A reason is logged
                // once, when it starts; the next line appears when a different reason applies.
                if (skip != "disabled in settings" && skip != "already warm") {
                    val key = "prewarm-skip:$skip"
                    if (lastPreWarmSkip != key) {
                        lastPreWarmSkip = key
                        LogRepository.i("[Controller] Pre-warm skipped: $skip")
                    }
                }
                return
            }
            if (preWarmConfig != null) cancelPreWarm()
            val warmHost = if (config.shareHotspot) "0.0.0.0" else "127.0.0.1"
            val warmPort = corePortFor(config)
            val warmBind = "$warmHost:$warmPort"
            val plan = preWarmLifecycle.withLock {
                if (_status.value != ConnectionStatus.STOPPED || startGate.isOwned) {
                    null
                } else {
                    preWarmStartJob?.cancel()
                    val generation = preWarmGeneration.incrementAndGet()
                    preWarmConfig = coreCfg
                    lastPreWarmSkip = null
                    preWarmBind = warmBind
                    preWarmBindPort = warmPort
                    PreWarmPlan(generation, coreCfg, warmBind, warmPort, warmHost)
                }
            } ?: return
            LogRepository.i("[Controller] Pre-warming core on ${plan.bind} (instant connect${if (layout) ", scout layout, http ${coreCfg.httpPort}" else ""})")
            val scheduled = preWarmLifecycle.withLock {
                if (preWarmGeneration.get() != plan.generation || preWarmConfig !== plan.config ||
                    _status.value != ConnectionStatus.STOPPED || startGate.isOwned
                ) {
                    false
                } else {
                    // Both listeners must be free before the warm core starts. Checking only SOCKS let a recently
                    // stopped core's HTTP proxy (for example 1920) fail later inside the runner's shorter preflight.
                    preWarmStartJob?.cancel()
                    preWarmStartJob = scope.launch {
                        if (!waitForCorePortsFree(plan.host, plan.port, plan.config, 5_000L) &&
                            preWarmGeneration.get() == plan.generation && preWarmConfig === plan.config
                        ) {
                            LogRepository.w("[Controller] warm-core SOCKS/HTTP listener pair is still held -> skipping this warm start")
                            cancelPreWarm()
                            return@launch
                        }
                        preWarmLifecycle.startIfCurrent(
                            isCurrent = {
                                preWarmGeneration.get() == plan.generation && preWarmConfig === plan.config &&
                                    _status.value == ConnectionStatus.STOPPED && !startGate.isOwned
                            },
                            start = { runner.start(plan.config, plan.bind, onCodeRequired = {}) },
                            register = {},
                        )
                    }
                    preWarmWatchJob?.cancel()
                    preWarmWatchJob = scope.launch {
                        delay(10 * 60_000L)
                        if (_status.value == ConnectionStatus.STOPPED && !startGate.isOwned && preWarmConfig != null) {
                            LogRepository.i("[Controller] Pre-warm idle for 10 min -> releasing core")
                            cancelPreWarm()
                        }
                    }
                    // An idle WireGuard core hears nothing from its edge and declares the tunnel dead after ~30 s
                    // (1.18.0 log: "no valid data from peer in 32.8s"). A tiny request keeps the adopted core live.
                    warmKeepAliveJob?.cancel()
                    if (config.protocol == AetherProtocol.WG || config.protocol == AetherProtocol.GOOL) {
                        warmKeepAliveJob = scope.launch {
                            while (isActive) {
                                delay(WARM_KEEPALIVE_MS)
                                if (preWarmGeneration.get() != plan.generation || preWarmConfig !== plan.config) break
                                if (_status.value != ConnectionStatus.STOPPED || startGate.isOwned || !warmCoreAlive() || !isNetworkAvailable()) continue
                                runCatching { LinkProbe.ping(plan.port, "warm-keepalive", 5) }
                            }
                        }
                    }
                    true
                }
            }
            if (!scheduled) return
        } finally {
            preWarmMutex.unlock()
        }
    }

    /** The core config the warm core must run with (scout layout moves the HTTP proxy 100 above the SOCKS port). */
    private fun preWarmCoreCfg(config: AetherConfig): AetherConfig {
        val layout = if (usesScoutLayout(config)) config.copy(httpPort = (corePortFor(config) + ConnectionScout.PROBE_HTTP_PORT_OFFSET).toString()) else config
        // Turbo: the warm core dials the last proven compatible route instead of scanning for one, so it
        // is up and idle long before the connect (a scanning warm core saturated the radio for 30 s at every connect,
        // and the connect then waited for it). The connect pins the same edge, so the two configurations match.
        val link = if (config.turboConnect && !config.strongConnection) turboRememberedLink(config) else null
        return if (link != null) applySavedBest(layout, link) else layout
    }

    private fun warmCoreAlive(): Boolean = runner.connectionStatus.value.let {
        it != ConnectionStatus.STOPPED && it != ConnectionStatus.ERROR && it != ConnectionStatus.FAILED
    }

    /** Invalidates a pending warm bind check and snapshots every listener it may have owned under one lifecycle gate. */
    private fun invalidatePreWarm(stopRunnerIfIdle: Boolean = false): PreWarmSnapshot = preWarmLifecycle.withLock {
        val warmConfig = preWarmConfig
        val warmPort = preWarmBindPort
        val warmHost = preWarmBind.substringBeforeLast(':').takeIf { preWarmBind.isNotBlank() }
            ?: if (warmConfig?.shareHotspot == true) "0.0.0.0" else "127.0.0.1"
        val runnerPort = runner.port()
        val runnerHttpPort = runner.httpPort()
        val runnerHost = if (warmConfig != null && runnerPort == warmPort) warmHost else activeBindHost
        val snapshot = PreWarmSnapshot(
            config = warmConfig,
            bindHost = warmHost,
            bindPort = warmPort,
            runnerHost = runnerHost,
            runnerPort = runnerPort,
            runnerHttpPort = runnerHttpPort,
            runnerAlive = warmCoreAlive() && runnerPort == warmPort,
        )

        preWarmScheduleJob?.cancel()
        preWarmScheduleJob = null
        preWarmWatchJob?.cancel()
        preWarmWatchJob = null
        warmKeepAliveJob?.cancel()
        warmKeepAliveJob = null
        preWarmGeneration.incrementAndGet()
        preWarmStartJob?.cancel()
        preWarmStartJob = null
        preWarmConfig = null
        if (stopRunnerIfIdle && warmConfig != null && _status.value == ConnectionStatus.STOPPED) {
            runCatching { runner.stop() }
        }
        snapshot
    }

    fun cancelPreWarm() {
        val snapshot = invalidatePreWarm(stopRunnerIfIdle = true)
        if (snapshot.config != null && _status.value == ConnectionStatus.STOPPED) {
            LogRepository.i("[Controller] Pre-warmed core released")
        }
    }

    // ------------------------------------------------------------------ the link faded / died (1.18.7)

    /**
     * Cools one exact route (protocol + transport + path + IP:port). A different protocol or port at the same IP
     * remains eligible; a slow-but-answering route gets a short cooldown, while confirmed silence gets a longer one.
     */
    private fun quarantineRoute(
        candidate: ScoutCandidate,
        why: String,
        durationMs: Long = EDGE_QUARANTINE_MS,
    ) {
        if (candidate.endpoint.isBlank()) return
        val key = ScoutRoutePlanner.routeKey(candidate)
        val now = System.currentTimeMillis()
        val cooldownMs = durationMs.coerceAtLeast(0L)
        routeQuarantine.forEach { (expiredKey, expiry) -> if (expiry <= now) routeQuarantine.remove(expiredKey, expiry) }
        routeQuarantine[key] = now + cooldownMs
        val provenCandidate = lastProvenEdge?.let { ConnectionScout.savedAsCandidate(it) }
        if (provenCandidate != null && ScoutRoutePlanner.routeKey(provenCandidate) == key) lastProvenEdge = null
        ConnectionScout.forgetTopRoute(appContext, candidate)
        val warmRoute = preWarmConfig?.let { ScoutRoutePlanner.currentCandidate(it) }
        if (warmRoute != null && ScoutRoutePlanner.routeKey(warmRoute) == key) cancelPreWarm()
        val cooldown = if (cooldownMs >= 60_000L) "${cooldownMs / 60_000L} min" else "${cooldownMs / 1_000L}s"
        LogRepository.i("[Controller] exact route ${candidate.label} ${candidate.endpoint} set aside ($why): no pin, pre-warm, or probe for $cooldown")
    }

    private fun isRouteQuarantined(candidate: ScoutCandidate): Boolean {
        val key = ScoutRoutePlanner.routeKey(candidate)
        val until = routeQuarantine[key] ?: return false
        if (until > System.currentTimeMillis()) return true
        if (routeQuarantine[key] == until) routeQuarantine.remove(key)
        return false
    }

    /** One entry point for "the link in use faded or died" — whoever saw it first: sets the route aside, tells the user, starts the measured replacement. */
    private fun declareLinkFaded(reason: String, silent: Boolean = false) {
        val now = System.currentTimeMillis()
        if (now - lastFadedAt < FADED_DEBOUNCE_MS) return
        val st = _status.value
        if (st != ConnectionStatus.RUNNING && st != ConnectionStatus.TUN_ACTIVE) return
        lastFadedAt = now
        linkRecoveryGoodStreak.set(0)
        val edge = activeSessionEdge()
        // Post a localized heads-up synchronously before any probe can win and hand the TUN to another core.
        val notice = LinkNotice(LinkNoticeKind.SEARCHING, edge?.endpoint.orEmpty(), now)
        Bridge.linkNotice.value = notice
        LinkRecoveryNotifier.show(appContext, notice)
        val cooldown = if (silent) EDGE_QUARANTINE_MS else DEGRADED_ROUTE_COOLDOWN_MS
        if (edge != null) quarantineRoute(edge, reason, cooldown)
        LogRepository.w("[Controller] link faded ($reason) -> ${edge?.let { "${it.label} ${it.endpoint}" } ?: "the link in use"} is set aside; a measured replacement is searched for now")
        ensureRecoveryScout()
        scout?.requestRecheck(silent = silent)
    }

    /** A slow reply is not recovery: require two healthy answers before ending a faded-link notice. */
    private fun linkAnswering(rttMs: Int) {
        if (rttMs < 0) return
        val n = Bridge.linkNotice.value
        if (rttMs >= HEARTBEAT_SLOW_RTT_MS) {
            linkRecoveryGoodStreak.set(0)
            if (n.kind == LinkNoticeKind.SEARCHING || n.kind == LinkNoticeKind.NONE_FOUND) {
                LogRepository.i("[Controller] the link answered in ${rttMs}ms but remains slow -> keeping the search notice")
            }
            return
        }
        if (Bridge.scoutState.value?.linkWeak == true &&
            (n.kind == LinkNoticeKind.SEARCHING || n.kind == LinkNoticeKind.NONE_FOUND)) {
            linkRecoveryGoodStreak.set(0)
            LogRepository.i("[Controller] a small request answered, but the scout's last throughput measurement remains weak -> keeping the link notice")
            return
        }
        if (n.kind == LinkNoticeKind.SEARCHING || n.kind == LinkNoticeKind.NONE_FOUND) {
            val good = linkRecoveryGoodStreak.incrementAndGet()
            if (good < LinkJudgement.RECOVERY_GOOD_STREAK_REQUIRED) {
                LogRepository.i("[Controller] one healthy answer (${rttMs}ms); keeping the link notice until ${LinkJudgement.RECOVERY_GOOD_STREAK_REQUIRED} consecutive answers")
                return
            }
            linkRecoveryGoodStreak.set(0)
            Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.NONE)
            LogRepository.i("[Controller] the link in use answered ${LinkJudgement.RECOVERY_GOOD_STREAK_REQUIRED} healthy checks -> the notice ends")
        } else {
            linkRecoveryGoodStreak.set(0)
        }
        // Another link may leave through another country: the exit is asked again (one small lookup), never from
        // the ten-minute cache of the link before.
        if (n.kind == LinkNoticeKind.EXIT_LOCAL || coreExitCountryValue.isNotEmpty()) {
            coreExitCountryValue = ""
            coreExitCountryAt = 0L
            val attemptId = activeAttemptId.get()
            scope.launch {
                delay(3_000L)
                if (activeAttemptId.get() != attemptId || _status.value != ConnectionStatus.RUNNING) return@launch
                runCatching { coreExitCountry() }
            }
        }
        if (chainOnDirectBridge) scheduleChainUpstreamRestore(activeAttemptId.get())
    }

    /** No scout is watching this session and one is possible: a recovery scout is started for the replacement search (it searches only when asked, and on schedule only with the 30 min / 1 h option). */
    private fun ensureRecoveryScout() {
        val config = scoutSessionConfig ?: liveConfig()
        if (scout != null || !scoutSearchAllowed(config)) return
        LogRepository.w("[Controller] no scout is watching this session -> starting one for the recovery search")
        val s = newScout()
        scout = s
        s.startWatching(config, ConnectionScout.SearchResult(null, emptyList(), 0, 0L))
    }

    /**
     * The mux's report that the core refused a destination and the side road took it. Two refusals within ten
     * seconds are a faded link (1.18.6 log: the first refusals came at 00:28:52, 73 s before anything searched).
     */
    private fun onMuxFirstRoadRefused(dest: String) {
        val now = System.currentTimeMillis()
        var count = 0
        synchronized(muxRefusals) {
            muxRefusals += now to dest
            muxRefusals.removeAll { now - it.first > MUX_REFUSAL_WINDOW_MS }
            val recent = muxRefusals.count { now - it.first <= 10_000L }
            if (recent >= 2) {
                count = recent
                muxRefusals.clear()
            }
        }
        if (count >= 2) declareLinkFaded("the core refused $count connections within 10s (the side road took them)")
    }

    /**
     * The direct path is silent or confirmed unusably weak and no measured edge can replace it: Psiphon is restarted
     * WITHOUT the upstream — its own tunnels to its servers, not through the weak core — and carries every foreign
     * destination until a measured link takes over. The TUN, engine and mux stay as they are; Iranian destinations
     * keep the core road (the mux tries the chain for them after one refusal). Never throws.
     */
    private suspend fun bridgeOverPsiphonDirect(cfg: AetherConfig, attemptId: Long): Boolean {
        if (activeAttemptId.get() != attemptId || _status.value != ConnectionStatus.RUNNING) return false
        if (!ConnectionStartPolicy.mayStartSelectedPsiphonBridge(
                selectedPsiphonChain = selectedPsiphonChain(cfg),
                dualLayerEnabled = cfg.dualLayer,
                lastResortFallbackEnabled = cfg.lastResortFallback,
            )
        ) return false
        if (Bridge.lastResortActive.value || chainOnDirectBridge) return false
        LogRepository.w("[Controller] the direct path is silent/too weak and no measured route can replace it -> explicitly selected Psiphon is restarted without the upstream until a measured link takes over")
        return try {
            psiphonStartMutex.withLock {
                runCatching { PsiphonController.stop() }
                delay(600.milliseconds)
                if (activeAttemptId.get() == attemptId) {
                    runNativeBounded<Unit>(30_000L, "Bridge.PsiphonDirect.start") {
                        PsiphonController.start(appContext, cfg, upstream = null)
                    }
                }
            }
            if (activeAttemptId.get() != attemptId) return false
            if (!awaitPsiphonStable(timeoutSec = 30)) {
                LogRepository.w("[Controller] Psiphon did not come up without the upstream either -> nothing carries the foreign traffic for now; the search goes on")
                return false
            }
            ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
            chainWatchJob?.cancel()
            chainWatchJob = null
            chainUpstream = null
            chainOnDirectBridge = true
            Bridge.dualLayerActive.value = true
            Bridge.chainStandby.value = false
            mux?.setChainDirectAlive(false)
            mux?.setChainPrimary(true)
            noteExitCountry(coreExitCountryValue)
            chainUpAt = System.currentTimeMillis()
            chainEgressSamples.clear()
            Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.BRIDGED, "", System.currentTimeMillis())
            LogRepository.i("[Controller] Psiphon is up directly: foreign destinations without core policy go over it until a measured link takes over (Iran-bypass and explicit core-policy destinations go to the core first)")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogRepository.w("[Controller] Psiphon-direct bridge failed: ${e.localizedMessage}")
            false
        }
    }

    /**
     * The direct link answered again after the bridge: after [CHAIN_RESTORE_DELAY_MS] (and a probe of the new link)
     * Psiphon is restarted over the core again — the two-layer chain the user chose. The exit-geography rule then
     * decides which road is primary, as after any connect.
     */
    private fun scheduleChainUpstreamRestore(attemptId: Long) {
        if (chainRestoreJob?.isActive == true) return
        chainRestoreJob = scope.launch {
            delay(CHAIN_RESTORE_DELAY_MS)
            val cfg = scoutSessionConfig ?: liveConfig()
            if (activeAttemptId.get() != attemptId || _status.value != ConnectionStatus.RUNNING || !chainOnDirectBridge) return@launch
            if (!selectedPsiphonChain(cfg)) {
                LogRepository.i("[Controller] Psiphon underlay restore suppressed: the chain is no longer explicitly selected")
                return@launch
            }
            if (LinkProbe.ping(activeCorePort, "chain-restore") < 0) {
                LogRepository.i("[Controller] the new link does not answer yet -> Psiphon stays direct for now")
                chainRestoreJob = null
                scheduleChainUpstreamRestore(attemptId)
                return@launch
            }
            LogRepository.i("[Controller] the direct link answered for ${CHAIN_RESTORE_DELAY_MS / 1000}s -> Psiphon goes back over it (two-layer chain)")
            psiphonStartMutex.withLock {
                runCatching { PsiphonController.stop() }
                delay(600.milliseconds)
                if (activeAttemptId.get() == attemptId) {
                    runNativeBounded<Unit>(30_000L, "Bridge.PsiphonUpstream.restore") {
                        PsiphonController.start(appContext, cfg, upstream = "http://127.0.0.1:${httpEntryPoint(cfg)}")
                    }
                }
            }
            if (activeAttemptId.get() != attemptId) return@launch
            if (!awaitPsiphonStable(timeoutSec = 30)) {
                LogRepository.w("[Controller] Psiphon did not come back over the core -> preserving the selected chain and retrying without direct fallback")
                chainRestoreJob = null
                chainNotReady(cfg, attemptId, "Psiphon did not stabilize while restoring its selected underlay")
                return@launch
            }
            val livePsiphonPort = PsiphonController.getSocksPort()
            if (livePsiphonPort == null) {
                LogRepository.w("[Controller] Psiphon has no confirmed SOCKS listener during restore -> preserving the selected chain and retrying")
                chainRestoreJob = null
                chainNotReady(cfg, attemptId, "Psiphon lost its SOCKS listener during underlay restore")
                return@launch
            }
            ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
            chainOnDirectBridge = false
            chainUpstream = "http://127.0.0.1:${httpEntryPoint(cfg)}"
            startChainWatch(attemptId)
            mux?.setChainDirectAlive(true)
            // Primary road again, as on any chain-up (the egress watch may step it back later).
            chainPrimaryForExitGeo = false
            mux?.setChainPrimary(true)
            Bridge.chainStandby.value = false
            chainUpAt = System.currentTimeMillis()
            chainEgressSamples.clear()
            applyChainExitGeoRule(attemptId, livePsiphonPort)
            LogRepository.i("[Controller] the chain is two-layer again: Psiphon over the core, carrying the session")
        }
    }

    /**
     * A measured search for the connect loop, without adoption (the loop starts the pinned core itself): the edges
     * are measured with real downloads and the best one that carried traffic becomes the next link to try, the
     * rest its alternates. False when nothing carried traffic (the loop then scans fresh as before).
     */
    private suspend fun measuredReplacementForConnect(cfg: AetherConfig, attemptId: Long): Boolean {
        val sessionCfg = scoutSessionConfig ?: cfg
        if (!scoutSearchAllowed(sessionCfg)) return false
        val liveScout = scout ?: newScout().also { scout = it }
        notifyStatusChanged(appContext, ConnectionStatus.STARTING)
        val remembered = ConnectionScout.loadTop(appContext).mapNotNull { ConnectionScout.savedAsCandidate(it) }.filterNot(::isRouteQuarantined)
        LogRepository.w("[Controller] an edge that shook hands but carried nothing is not trusted twice -> measuring the edges for a link that does")
        val result = liveScout.searchBeforeConnect(sessionCfg, remembered, ConnectionScout.PRE_BUDGET_MS)
        liveScout.releaseCore()
        if (activeAttemptId.get() != attemptId) return false
        val ok = result.results.filter { LinkIntelligence.isPromotionEligible(it) && !isRouteQuarantined(it) }
            .sortedByDescending { LinkIntelligence.utility(it) }
        if (ok.isEmpty()) {
            LogRepository.w("[Controller] the measured search found no usable route above the data-plane floor (${result.tested} edges)")
            return false
        }
        val best = ok.first()
        scoutStartOverride = ConnectionScout.SavedBest(best.protocol, best.endpoint, best.transport, best.label, best.path)
        scoutAlternates = ok.drop(1).toMutableList()
        ConnectionScout.rememberTop(appContext, result.results)
        LogRepository.w("[Controller] measured search: ${best.label} ${best.endpoint} (latency=${best.latencyMs}ms kbps=${best.kbps}) is the next link, ${ok.size - 1} measured alternate(s) behind it")
        return true
    }

    /**
     * The core's pinned edge is dead: the core itself retries the same forced peer forever and never rescans
     * (1.17.4 log, 17:59-18:01: seventy retries on one edge). The shell drops the pin — a warm core is raised
     * again without it, a live session is handed to the scout for a measured replacement.
     */
    private fun onPinnedEdgeDead() {
        // Forget only the route the core actually tried; a sibling protocol/transport may still work at this IP.
        val routeConfig = preWarmConfig ?: scoutSessionConfig
        val failedRoute = routeConfig?.let { ScoutRoutePlanner.currentCandidate(it, runner.currentEdge) }
        val failedKey = failedRoute?.let { ScoutRoutePlanner.routeKey(it) }
        val proven = lastProvenEdge?.let { ConnectionScout.savedAsCandidate(it) }
        if (failedKey != null && proven != null && ScoutRoutePlanner.routeKey(proven) == failedKey) lastProvenEdge = null
        if (_status.value == ConnectionStatus.STOPPED) {
            if (preWarmConfig == null) return
            failedRoute?.let { quarantineRoute(it, "the warm core reported this route dead") }
            LogRepository.i("[Controller] the warm core's route is dead -> raising a fresh one that scans")
            cancelPreWarm()
            preWarm()
        } else {
            failedRoute?.let { quarantineRoute(it, "the pinned core reported this route dead") }
            LogRepository.w("[Controller] the session's pinned route is dead -> asking the scout for a measured replacement")
            ensureRecoveryScout()
            scout?.requestRecheck(silent = true)
        }
    }

    private fun schedulePreWarm(delayMs: Long) {
        preWarmScheduleJob?.cancel()
        preWarmScheduleJob = scope.launch {
            delay(delayMs)
            runCatching { preWarm() }
        }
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

    /** Routes can be scouted only when the session can keep its non-core settings intact during a core swap. */
    private fun scoutSupported(cfg: AetherConfig): Boolean {
        if (selectedPsiphonChain(cfg) || cfg.psiphonOnly || cfg.torEnabled || cfg.cloakEnabled || cfg.mimEnabled) return false
        if (cfg.connectionMode == ConnectionMode.TUNNEL && cfg.tunnelEngine != TunnelEngine.HEV_TUN2SOCKS) return false
        return ScoutRoutePlanner.compatibleProtocols(cfg).isNotEmpty()
    }

    /**
     * Strong-mode search is also safe beneath the existing Psiphon chain for WG/GOOL sessions: the stable HTTP mux
     * keeps Psiphon's tunnels alive while only the direct core route changes. In that case the planner limits options
     * to WG and GOOL; it never restarts or changes the user's configured chain.
     */
    private fun scoutSearchAllowed(cfg: AetherConfig): Boolean {
        if (selectedPsiphonChain(cfg) &&
            (cfg.protocol == AetherProtocol.WG || cfg.protocol == AetherProtocol.GOOL)
        ) {
            if (cfg.torEnabled || cfg.cloakEnabled || cfg.mimEnabled) return false
            if (cfg.connectionMode == ConnectionMode.TUNNEL && cfg.tunnelEngine != TunnelEngine.HEV_TUN2SOCKS) return false
            return ScoutRoutePlanner.compatibleProtocols(cfg).isNotEmpty()
        }
        return scoutSupported(cfg)
    }

    /**
     * The mux layout: the cores live behind the mux on +1/+2. Strong or turbo on a scout-capable configuration, and
     * every configuration a Psiphon chain can be raised on, strong or not — the chain's flows are split by
     * destination there (Iran-bypass and explicit core-policy destinations go to the core first) and the engine is never restarted onto Psiphon.
     * Psiphon-only has no core to split for.
     */
    private fun usesScoutLayout(cfg: AetherConfig): Boolean =
        ((cfg.strongConnection || cfg.turboConnect) && scoutSearchAllowed(cfg)) || selectedPsiphonChain(cfg)

    private fun selectedPsiphonChain(cfg: AetherConfig): Boolean = cfg.isPsiphonChainSelected()

    /** Port the core itself listens on: the configured one, or +1 when the mux owns the configured one. */
    private fun corePortFor(cfg: AetherConfig): Int {
        val userPort = cfg.socksPort.toIntOrNull() ?: 1819
        return if (usesScoutLayout(cfg)) userPort + 1 else userPort
    }

    /** Port the chain dials the core's HTTP proxy on: the HTTP mux when it is armed, else the core's own port. */
    private fun httpEntryPoint(cfg: AetherConfig): Int = httpMux?.takeIf { it.isActive }?.listenPort ?: (cfg.httpPort.toIntOrNull() ?: 1820)

    /** The HTTP mux's port: the configured HTTP port unless it collides with a core, mux or probe port. */
    private fun chainHttpPortFor(cfg: AetherConfig, userPort: Int): Int {
        val wanted = cfg.httpPort.toIntOrNull() ?: (userPort + 100)
        val taken = setOf(userPort, userPort + 1, userPort + 2) +
            (0 until ConnectionScout.PROBE_PORT_COUNT).map { userPort + 10 + it } +
            (listOf(1, 2) + (0 until ConnectionScout.PROBE_PORT_COUNT).map { 10 + it })
                .map { userPort + it + ConnectionScout.PROBE_HTTP_PORT_OFFSET }
        return if (wanted in taken) userPort + 3 else wanted
    }

    /** Start the chain's independent HTTP entry mux, moving it to a free local port if the configured one is taken. */
    private suspend fun armHttpMux(
        bindHost: String,
        userPort: Int,
        preferredPort: Int,
        config: AetherConfig,
        attemptId: Long,
    ): AetherConfig {
        ensureCurrentStart(attemptId)
        runCatching { httpMux?.stop() }
        httpMux = null
        var candidateMux: SocksMux? = null
        var selectedPort = preferredPort
        var effectiveConfig = config
        try {
            selectedPort = findBindableChainHttpPort(bindHost, userPort, preferredPort)
                ?: throw java.net.BindException("no free HTTP mux port near configured port $preferredPort")
            if (selectedPort != preferredPort) {
                LogRepository.w("[Controller] configured HTTP mux port $preferredPort is unavailable -> using free local port $selectedPort")
                effectiveConfig = effectiveConfig.copy(httpPort = selectedPort.toString())
            }
            val newMux = SocksMux(bindHost, selectedPort)
            candidateMux = newMux
            if (!waitForPortFree(bindHost, selectedPort, 3_000L)) {
                throw java.net.BindException("HTTP mux port $selectedPort is still occupied")
            }
            ensureCurrentStart(attemptId)
            val initialHttpUpstream = activeCorePort + ConnectionScout.PROBE_HTTP_PORT_OFFSET
            newMux.start(initialHttpUpstream)
            ensureCurrentStart(attemptId)
            httpMux = newMux
            LogRepository.i("[Controller] HTTP mux armed: http://$bindHost:${newMux.listenPort} -> core http $initialHttpUpstream")
        } catch (e: Exception) {
            runCatching { candidateMux?.stop() }
            if (httpMux === candidateMux) httpMux = null
            if (e is CancellationException) throw e
            LogRepository.w("[Controller] HTTP mux could not bind $bindHost:$selectedPort (${e.localizedMessage}) -> the cores expose their HTTP proxies directly")
            effectiveConfig = effectiveConfig.copy(httpPort = (activeCorePort + ConnectionScout.PROBE_HTTP_PORT_OFFSET).toString())
        }
        return effectiveConfig
    }

    /** Prefer the configured HTTP entry port, but keep the chain-switch mux on a genuinely free socket. */
    private suspend fun findBindableChainHttpPort(bindHost: String, userPort: Int, preferred: Int): Int? {
        val probeOffsets = (0 until ConnectionScout.PROBE_PORT_COUNT).map { 10 + it }
        val structurallyReserved = setOf(userPort, userPort + 1, userPort + 2) +
            probeOffsets.map { userPort + it } +
            (listOf(1, 2) + probeOffsets).map { userPort + it + ConnectionScout.PROBE_HTTP_PORT_OFFSET }
        val owned = busyCorePorts() + (scout?.reservedPorts() ?: emptySet())
        val candidates = (listOf(preferred) +
            ((userPort + 3)..(userPort + 9)).toList() +
            ((userPort + 200)..(userPort + 220)).toList() +
            (28_000..28_031).toList()).distinct()
        for (port in candidates) {
            if (port !in 1..65_535 || port in structurallyReserved || port in owned) continue
            if (LocalPortAvailability.awaitBindable(bindHost, listOf(port), timeoutMs = 0L)) return port
        }
        return null
    }

    private fun onConfigChangedWhileRunning(newCfg: AetherConfig) {
        if (_status.value != ConnectionStatus.RUNNING) return
        val live = scout
        if ((newCfg.strongConnection || newCfg.turboConnect) && live == null && scoutSearchAllowed(newCfg)) {
            // Turned on mid-session: the pre-connect search is over, the background watch takes over from here.
            // Supported WG/GOOL Psiphon chains remain eligible because their stable HTTP mux keeps the chain attached.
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
            override fun activeCorePort(): Int = this@ConnectionController.activeCorePort
            override fun busyPorts(): Set<Int> = this@ConnectionController.busyCorePorts()
            override fun activeEdge(): ScoutCandidate? = this@ConnectionController.activeSessionEdge()
            override fun chainUp(): Boolean = this@ConnectionController.chainTunnelsUp()
            override fun flowsSummary(): String = mux?.summary() ?: ""
            override fun sessionConfig(): AetherConfig = scoutSessionConfig ?: fallbackCfg
            override suspend fun switchTo(candidate: ScoutCandidate, live: ConnectionScout.LiveCore?): Boolean = scoutSwitchTo(candidate, live)
            override fun sessionLive(): Boolean = _status.value != ConnectionStatus.STOPPED && _status.value != ConnectionStatus.STOPPING && _status.value != ConnectionStatus.ERROR
            override fun bindHost(): String = activeBindHost
            override fun userDownloadBps(): Long = Bridge.trafficOverride.value?.downloadSpeedBps?.toLong()?.coerceAtLeast(0L) ?: 0L
            override suspend fun chainFallback(): Boolean = chainFallbackForAgent()
            override suspend fun fallbackToStandby(): Boolean = scoutFallbackToStandby()
            override fun releaseStandby() = this@ConnectionController.releaseStandby()
            override fun edgeQuarantined(candidate: ScoutCandidate): Boolean = isRouteQuarantined(candidate)
            override fun linkFaded(reason: String, silent: Boolean) = declareLinkFaded(reason, silent)
            override fun linkAnswering(rttMs: Int) = this@ConnectionController.linkAnswering(rttMs)
        })
    }

    private fun stopScout() {
        val s = scout ?: return
        scout = null
        runCatching { s.stop() }
    }

    // Pins the session configuration onto a measured link (protocol, carrier, edge address).

    /** The most recently proven compatible route, regardless of which core protocol measured it. */
    private fun turboRememberedLink(cfg: AetherConfig): ConnectionScout.SavedBest? {
        val remembered = ConnectionScout.loadTop(appContext) + listOfNotNull(lastProvenEdge)
        return remembered.firstOrNull { saved ->
            val candidate = ConnectionScout.savedAsCandidate(saved)
            candidate != null && ScoutRoutePlanner.supportsCandidate(cfg, candidate) &&
                candidate.endpoint.isNotBlank() && !isRouteQuarantined(candidate)
        }
    }

    /** Drops a dead edge from both persisted Turbo memory and the process-local last-proven shortcut. */
    private fun forgetRememberedLink(link: ConnectionScout.SavedBest) {
        val failed = ConnectionScout.savedAsCandidate(link) ?: return
        val failedKey = ScoutRoutePlanner.routeKey(failed)
        ConnectionScout.forgetTopRoute(appContext, failed)
        val proven = lastProvenEdge?.let { ConnectionScout.savedAsCandidate(it) }
        if (proven != null && ScoutRoutePlanner.routeKey(proven) == failedKey) {
            lastProvenEdge = null
            LogRepository.i("[Turbo] failed remembered route removed from both persistent and in-process memory")
        }
    }

    private fun applySavedBest(cfg: AetherConfig, saved: ConnectionScout.SavedBest): AetherConfig {
        val candidate = ConnectionScout.savedAsCandidate(saved) ?: return cfg
        return ScoutRoutePlanner.applyCandidate(cfg, candidate) ?: cfg
    }

    /** Restore the user's configured core route after a remembered/scouted route failed to start. */
    private fun restoreConfiguredRoute(effective: AetherConfig, configured: AetherConfig): AetherConfig = effective.copy(
        protocol = configured.protocol,
        h2Mode = configured.h2Mode,
        h2Fragment = configured.h2Fragment,
        echEnabled = configured.echEnabled,
        peer = if (effective.cloakEnabled) effective.peer else configured.peer,
        wgPeer = configured.wgPeer,
        wiwOuter = configured.wiwOuter,
        wiwInner = configured.wiwInner,
        wiwScan = configured.wiwScan,
        mimEnabled = configured.mimEnabled,
        mimOuter = configured.mimOuter,
        mimInner = configured.mimInner,
        mimScan = configured.mimScan,
    )

    private suspend fun ensureCurrentStart(attemptId: Long) {
        currentCoroutineContext().ensureActive()
        if (activeAttemptId.get() != attemptId) {
            throw CancellationException("connection start $attemptId no longer owns the session")
        }
    }

    private suspend fun waitForPortFree(host: String, port: Int, maxMs: Long): Boolean {
        val available = LocalPortAvailability.awaitBindable(host, listOf(port), maxMs)
        if (!available) LogRepository.w("[Controller] port $port on $host is still not bindable after ${maxMs}ms")
        return available
    }

    /** Waits until every captured listener is bindable again; hosts can differ after a config change. */
    private suspend fun waitForListenerBindingsFree(
        bindings: Collection<LocalListenerBinding>,
        maxMs: Long,
        description: String,
    ): Boolean = waitForRunnerAndListenerBindingsFree(emptyList(), bindings, maxMs, description)

    /** A port probe alone is not enough: runner.stop() can still be reaping a live child after its status changed. */
    private suspend fun waitForRunnerAndListenerBindingsFree(
        runners: Collection<AetherProcessRunner>,
        bindings: Collection<LocalListenerBinding>,
        maxMs: Long,
        description: String,
    ): Boolean {
        val listeners = bindings.filter { it.port in 1..65_535 }.distinctBy { it.host to it.port }
        val deadline = System.currentTimeMillis() + maxMs.coerceAtLeast(0L)
        while (true) {
            val blocked = withContext(Dispatchers.IO) {
                listeners.filterNot { LocalPortAvailability.canBind(it.host, it.port) }
            }
            val stillOwned = runners.filter { it.port() > 0 || it.httpPort() > 0 }
            if (blocked.isEmpty() && stillOwned.isEmpty()) return true
            if (System.currentTimeMillis() >= deadline) {
                val owners = buildList {
                    blocked.forEach { add("${it.label} ${it.port} on ${it.host}") }
                    stillOwned.forEach { runner ->
                        add("runner-owned ${runner.ownershipSnapshot().logDescription()}")
                    }
                }.distinct().joinToString()
                LogRepository.w("[Controller] $description ${owners.ifBlank { "listener ownership" }} remain after ${maxMs}ms")
                return false
            }
            delay(100)
        }
    }

    /** After a requested stop, reap only this app's exact core binary if the listener did not drain promptly. */
    private suspend fun stopAndAwaitRunnerAndListenerBindingsFree(
        runners: Collection<AetherProcessRunner>,
        bindings: Collection<LocalListenerBinding>,
        maxMs: Long,
        description: String,
    ): Boolean {
        val totalWaitMs = maxMs.coerceAtLeast(0L)
        val initialWaitMs = minOf(totalWaitMs, 1_000L)
        if (waitForRunnerAndListenerBindingsFree(runners, bindings, initialWaitMs, description)) return true
        val signalled = CoreOrphans.killOrphanCores(appContext)
        if (signalled > 0) LogRepository.w("[Controller] requested termination of $signalled remaining app-owned core process(es) before retrying the listener drain")
        val remainingWaitMs = totalWaitMs - initialWaitMs
        return remainingWaitMs > 0L &&
            waitForRunnerAndListenerBindingsFree(runners, bindings, remainingWaitMs, "$description after core reap")
    }

    /** Waits for the complete local listener pair, reporting whether SOCKS or HTTP is still owned. */
    private suspend fun waitForCorePortsFree(host: String, socksPort: Int, config: AetherConfig, maxMs: Long): Boolean {
        val httpPort = config.httpPort.toIntOrNull() ?: 0
        val bindings = buildList {
            add(LocalListenerBinding(host, socksPort, "SOCKS"))
            if (config.httpProxyEnabled && httpPort in 1..65_535) add(LocalListenerBinding(host, httpPort, "HTTP"))
        }
        return waitForRunnerAndListenerBindingsFree(listOf(runner), bindings, maxMs, "core listener(s)")
    }

    /** Brings a core up on [bind] and waits for its data-plane verdict. */
    private suspend fun bringUp(r: AetherProcessRunner, cfg: AetherConfig, bind: String): Boolean {
        r.start(cfg, bind, onCodeRequired = {})
        val deadline = System.currentTimeMillis() + 30_000L
        var reconnectingSince = 0L
        while (System.currentTimeMillis() < deadline) {
            val st = r.connectionStatus.value
            if (st == ConnectionStatus.DATAPLANE_VALIDATED || st == ConnectionStatus.SOCKS_READY || st == ConnectionStatus.RUNNING) {
                val port = bind.substringAfterLast(':').toIntOrNull() ?: return true
                var rtt = LinkProbe.ping(port, "switch", 8)
                if (rtt < 0) {
                    delay(800)
                    rtt = LinkProbe.ping(port, "switch-retry", 8)
                }
                return rtt >= 0
            }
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
     * Moves the live tunnel onto [candidate]. With the mux armed the new core is either [live] — the search's
     * own core, already validated on that edge a moment ago — or started on the other port and verified; then
     * the mux (and the chain's HTTP mux) flip and the old core is retired once the flows opened before the
     * switch have drained — no flow is dropped, Psiphon is never restarted. Without a SOCKS mux a live core is
     * staged on its own port and the TUN is retargeted only after it validates; an active chain requires a stable
     * HTTP mux. With [live] given, this function owns it: adopted on success, released on every other path.
     */
    private suspend fun scoutSwitchTo(candidate: ScoutCandidate, live: ConnectionScout.LiveCore?): Boolean {
        val sessionCfg = scoutSessionConfig ?: AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config.value.effectiveZeroTrustConfig()
        val target = ScoutRoutePlanner.applyCandidate(sessionCfg, candidate)
        if (target == null) {
            live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
            LogRepository.w("[Scout] route ${candidate.protocol}/${candidate.transport}/${candidate.path} is no longer compatible with this session -> no switch")
            return false
        }
        val bindHost = activeBindHost
        val oldPort = activeCorePort
        val userPort = sessionCfg.socksPort.toIntOrNull() ?: 1819
        val switchAttemptId = activeAttemptId.get()
        val switchStartedAt = System.currentTimeMillis()
        val oldRouteFamily = ConnectionQualityDiagnostics.routeFamily(runCatching { activeSessionEdge() }.getOrNull())
        val oldRunner = runner
        val m = mux?.takeIf { it.isActive }
        val hm = httpMux?.takeIf { it.isActive }
        val chainWasUp = chainTunnelsUp()
        val directTunnelSwitchAllowed = ConnectionStartPolicy.canSwitchWithoutSocksMux(
            sessionCfg.connectionMode,
            chainActive = chainWasUp,
            stableHttpMux = hm != null,
        )
        if (switchAttemptId == 0L || activeAttemptId.get() != switchAttemptId || _status.value == ConnectionStatus.STOPPING || _status.value == ConnectionStatus.STOPPED) {
            live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
            LogRepository.i("[Scout] switch ${candidate.endpoint} ignored: the session is no longer active")
            return false
        }
        if (chainWasUp && hm == null) {
            live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
            LogRepository.w("[Scout] keeping the current core: no stable HTTP mux can carry Psiphon's upstream across this switch")
            return false
        }
        if (m == null && !directTunnelSwitchAllowed) {
            live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
            LogRepository.w("[Scout] keeping the current core: this connection mode has no safe direct TUN handoff")
            return false
        }
        // One switch at a time: the heartbeat's move to the warm standby and the agent's own switch may both want
        // the tunnel in the same second (both saw the same silence); two interleaved moves could leave the mux on
        // one core and the session bookkeeping on another. The second one simply does not happen.
        if (coreSwitching.get()) {
            live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
            LogRepository.i("[Scout] another switch is already in progress -> ${candidate.endpoint} not switched to now")
            return false
        }
        val makeBeforeBreakAvailable = m != null || hm != null || directTunnelSwitchAllowed
        if (!ScoutRoutePlanner.canSwitchLive(sessionCfg, candidate, makeBeforeBreakAvailable = makeBeforeBreakAvailable)) {
            live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
            LogRepository.w("[Scout] live route switch to ${target.protocol} needs the make-before-break mux when the protocol changes -> keeping ${sessionCfg.protocol}")
            return false
        }
        if (!coreSwitching.compareAndSet(false, true)) {
            live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
            LogRepository.i("[Scout] another switch won the handoff race -> ${candidate.endpoint} not switched to now")
            return false
        }
        try {
            if (m != null || hm != null || directTunnelSwitchAllowed) {
                val newPort: Int
                val newRunner: AetherProcessRunner
                val targetCfg: AetherConfig
                val measured: ConnectionScout.LiveCore? = live?.let { l ->
                    // The search's winning core becomes the session: no second handshake on the new edge. One round trip
                    // proves it still carries traffic (with a second try: a slow DNS path must not lose the switch to one
                    // timeout — both re-searches of one device log ended in "no longer answers" here). A core that does
                    // not answer is released and the measured edge gets a fresh core below instead of giving up: the mux
                    // still points at the old core meanwhile, so the user notices nothing either way.
                    var rtt = -1
                    if (ScoutRoutePlanner.routeKey(l.candidate) == ScoutRoutePlanner.routeKey(candidate) && LinkProbe.portOpen(l.port)) {
                        // Avoid nested retries here: LinkProbe.ping retries by default, and this block already owns
                        // one explicit retry. A fresh measured core gets two short, bounded confirmations at most.
                        rtt = LinkProbe.ping(l.port, "switch", ConnectionScout.VERIFY_TIMEOUT_SEC, retryOnFailure = false)
                        if (rtt < 0) {
                            delay(750)
                            rtt = LinkProbe.ping(l.port, "switch-retry", ConnectionScout.VERIFY_TIMEOUT_SEC, retryOnFailure = false)
                        }
                    }
                    if (rtt >= 0) {
                        LogRepository.i("[Scout] adopting the measured core on ${candidate.label} ${candidate.endpoint} (port ${l.port}, answered in ${rtt}ms)")
                        l
                    } else {
                        runCatching { l.runner.release() }
                        LogRepository.w("[Scout] the measured core for ${candidate.endpoint} no longer answers (rtt=$rtt) -> a fresh core on the measured edge instead")
                        null
                    }
                }
                if (measured != null) {
                    newPort = measured.port
                    newRunner = measured.runner
                    targetCfg = if (target.httpProxyEnabled) target.copy(httpPort = measured.httpPort.toString()) else target
                } else {
                    newPort = findFreeSessionCorePort(userPort, target) ?: run {
                        LogRepository.w("[Scout] no free core SOCKS/HTTP port for a make-before-break switch -> keeping the current route")
                        return false
                    }
                    val started = AetherProcessRunner(appContext)
                    // Every core gets its own HTTP port, 100 above its SOCKS port. The allocator also excludes
                    // retained flows, probe cores, muxes and sockets that are bound but not listening yet.
                    val cfg = if (target.httpProxyEnabled) target.copy(httpPort = (newPort + ConnectionScout.PROBE_HTTP_PORT_OFFSET).toString()) else target
                    val broughtUp = try {
                        bringUp(started, cfg, "$bindHost:$newPort")
                    } catch (e: CancellationException) {
                        runCatching { started.release() }
                        throw e
                    }
                    if (!broughtUp) {
                        runCatching { started.release() }
                        LogRepository.w("[Scout] ${candidate.label} ${candidate.endpoint} did not validate on port $newPort -> no switch")
                        return false
                    }
                    newRunner = started
                    targetCfg = cfg
                }
                var retireStandbyDeadline = 0L
                val retired = oldRunner
                val oldHttpPort = retired.httpPort().takeIf { it in 1..65_535 }
                    ?: (oldPort + ConnectionScout.PROBE_HTTP_PORT_OFFSET)
                val newHttpPort = newRunner.httpPort().takeIf { it in 1..65_535 }
                    ?: targetCfg.httpPort.toIntOrNull()?.takeIf { it in 1..65_535 }
                    ?: (newPort + ConnectionScout.PROBE_HTTP_PORT_OFFSET)
                val needsEngineSwitch = m == null && !chainWasUp
                val engineHost = sessionCfg.socksHost.takeIf { it.isNotBlank() } ?: "127.0.0.1"
                if (needsEngineSwitch && !switchEngineRouteAndAwait(engineHost, newPort, switchAttemptId)) {
                    if (newRunner !== oldRunner) {
                        runCatching { newRunner.release() }
                        LinkProbe.forgetPort(newPort)
                    }
                    LogRepository.w("[Scout] candidate core is healthy on $newPort, but the VPN engine did not confirm the handoff -> keeping the old core")
                    return false
                }
                val committed = mutex.withLock {
                    if (activeAttemptId.get() != switchAttemptId || mux?.takeIf { it.isActive } !== m ||
                        httpMux?.takeIf { it.isActive } !== hm ||
                        _status.value == ConnectionStatus.STOPPING || _status.value == ConnectionStatus.STOPPED
                    ) {
                        false
                    } else {
                        // Serialize the route handoff with start()/stop(): otherwise a teardown could release the
                        // old runner while this switch publishes a new one after the session had already stopped.
                        m?.setUpstream(newPort)
                        if (targetCfg.httpProxyEnabled) hm?.setUpstream(newHttpPort)
                        activeCorePort = newPort
                        scoutSessionConfig = targetCfg
                        runner = newRunner
                        newRunner.promoteToSession()
                        attachRunner(newRunner)
                        if (oldPort > 0) {
                            standbyPort = oldPort
                            standbyConfig = sessionCfg
                            standbyUntil = System.currentTimeMillis() + STANDBY_MS
                        }
                        retireStandbyDeadline = standbyUntil
                        retiredRunner = retired
                        drainingRunners += retired
                        lastProvenEdge = ConnectionScout.SavedBest(candidate.protocol, candidate.endpoint, candidate.transport, candidate.label, candidate.path)
                        true
                    }
                }
                if (!committed) {
                    if (needsEngineSwitch && activeAttemptId.get() == switchAttemptId &&
                        mux?.takeIf { it.isActive } === m && httpMux?.takeIf { it.isActive } === hm &&
                        _status.value != ConnectionStatus.STOPPING && _status.value != ConnectionStatus.STOPPED
                    ) {
                        runCatching { switchEngineRouteAndAwait(engineHost, oldPort, switchAttemptId) }
                    }
                    if (newRunner !== runner) {
                        runCatching { newRunner.release() }
                        LinkProbe.forgetPort(newPort)
                    }
                    LogRepository.i("[Scout] switch to ${candidate.endpoint} discarded: the session ended or a mux changed while the core was starting")
                    return false
                }
                publishSessionSocksEndpoint(targetCfg)
                scope.launch {
                    // New flows already use the measured core. Give old app/chain flows a brief handoff window, then
                    // close both socket ends so applications can reconnect over the new route. The old core itself
                    // remains available as a hot standby; this does not change the configured egress or chain.
                    val startedAt = System.currentTimeMillis()
                    delay(HANDOFF_FLOW_GRACE_MS)
                    val muxesStillCurrent = activeAttemptId.get() == switchAttemptId &&
                        mux?.takeIf { it.isActive } === m &&
                        httpMux?.takeIf { it.isActive } === hm &&
                        _status.value != ConnectionStatus.STOPPING && _status.value != ConnectionStatus.STOPPED
                    if (muxesStillCurrent) {
                        val directFlowsClosed = m?.takeIf { it.currentUpstreamPort() != oldPort }?.closeFlowsOn(oldPort) ?: 0
                        val chainFlowsClosed = if (targetCfg.httpProxyEnabled) {
                            hm?.takeIf { it.currentUpstreamPort() != oldHttpPort }?.closeFlowsOn(oldHttpPort) ?: 0
                        } else 0
                        if (directFlowsClosed + chainFlowsClosed > 0) {
                            LogRepository.i("[Scout] handoff flow reset: $directFlowsClosed old core flow(s), $chainFlowsClosed old HTTP-chain flow(s) after ${HANDOFF_FLOW_GRACE_MS / 1000}s; apps can reconnect on the new route")
                        }
                    }
                    while (true) {
                        val now = System.currentTimeMillis()
                        val flowsBusy = now < retireStandbyDeadline || (m?.flowsOn(oldPort) ?: 0) > 0
                        val chainBusy = chainTunnelsUp() && (hm?.flowsOn(oldHttpPort) ?: 0) > 0
                        if (flowsBusy && now - startedAt < RETIRE_MAX_MS) {
                            delay(2_000)
                            continue
                        }
                        if (!flowsBusy && chainBusy && now - startedAt < CHAIN_RETIRE_MAX_MS) {
                            delay(2_000)
                            continue
                        }
                        break
                    }
                    if (!drainingRunners.contains(retired)) return@launch
                    if (activeAttemptId.get() != switchAttemptId) {
                        // A new connect can supersede this drain without going through stop() (for example, after an
                        // ERROR). Do not leave the old core alive just because its session id changed.
                        if (runner !== retired) {
                            runCatching { retired.release() }
                            LinkProbe.forgetPort(oldPort)
                        }
                        drainingRunners -= retired
                        if (retiredRunner === retired) retiredRunner = null
                        return@launch
                    }
                    if (runner === retired) {
                        // The hot-standby fallback made this runner active again while its drain timer was waiting.
                        drainingRunners -= retired
                        if (retiredRunner === retired) retiredRunner = null
                        LogRepository.i("[Scout] previous core on port $oldPort became active again -> keeping its listener")
                        return@launch
                    }
                    if (standbyPort == oldPort) standbyPort = 0
                    runCatching { retired.release() }
                    LinkProbe.forgetPort(oldPort)
                    drainingRunners -= retired
                    if (retiredRunner === retired) retiredRunner = null
                    val waited = (System.currentTimeMillis() - startedAt) / 1000
                    LogRepository.i("[Scout] previous core on port $oldPort retired after ${waited}s (the flows opened before the switch have drained)")
                }
                val handoff = when {
                    m != null -> "SOCKS mux handoff"
                    chainWasUp -> "stable HTTP-mux handoff"
                    else -> "confirmed TUN retarget"
                }
                ConnectionQualityDiagnostics.log(
                    "route_handoff",
                    "outcome" to "committed",
                    "handoff" to when {
                        m != null -> "socks_mux"
                        chainWasUp -> "http_mux"
                        else -> "tun_retarget"
                    },
                    "elapsed_ms" to (System.currentTimeMillis() - switchStartedAt).coerceAtLeast(0L),
                    "old_family" to oldRouteFamily,
                    "new_family" to ConnectionQualityDiagnostics.routeFamily(candidate),
                    "chain_up" to chainWasUp,
                )
                LogRepository.i("[Scout] tunnel moved to ${candidate.label} ${candidate.endpoint} on port $newPort via $handoff; the old core drains before release")
                return true
            }
            // All supported no-mux paths must use a staged core and an acknowledged engine handoff above.
            // Never stop the working core first and hope its SOCKS/HTTP listeners have both disappeared in time.
            live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
            LogRepository.w("[Scout] refusing an unsafe break-before-make route switch; the existing core remains active")
            return false
        } catch (e: CancellationException) {
            // The switch is owned by the scout job. If stop/cancel wins before the handoff, its measured core is
            // still only ours; release it instead of leaving a probe runner orphaned.
            if (live != null && live.runner !== runner) {
                runCatching { live.runner.release() }
                LinkProbe.forgetPort(live.port)
            }
            throw e
        } finally {
            coreSwitching.set(false)
        }
    }

    /** The port of the hot standby link right now, 0 when there is none (never the live core's). */
    fun standbyLinkPort(): Int {
        val p = standbyPort
        if (p <= 0 || System.currentTimeMillis() > standbyUntil) return 0
        return p
    }

    /**
     * Fallback of the agent's escalation ladder after a failed switch: route back to the replaced, still-warm core.
     * A direct TUN is retargeted with an acknowledgement; a chained session needs its stable HTTP mux.
     */
    suspend fun scoutFallbackToStandby(): Boolean {
        val p = standbyPort
        val m = mux?.takeIf { it.isActive }
        val hm = httpMux?.takeIf { it.isActive }
        val chainWasUp = chainTunnelsUp()
        val attemptId = activeAttemptId.get()
        if (p <= 0 || System.currentTimeMillis() > standbyUntil || p == activeCorePort || coreSwitching.get()) return false
        if (chainWasUp && hm == null) return false
        if (m == null && !ConnectionStartPolicy.canSwitchWithoutSocksMux(
                scoutSessionConfig?.connectionMode ?: return false,
                chainActive = chainWasUp,
                stableHttpMux = hm != null,
            )
        ) return false
        if (LinkProbe.ping(p, "standby", 5) < 0) {
            LogRepository.w("[Scout] standby link on port $p no longer answers -> not used")
            return false
        }
        val retired = retiredRunner ?: return false
        if (retired.port() != p) return false
        val failed = runner
        if (!coreSwitching.compareAndSet(false, true)) return false
        try {
            val directHost = scoutSessionConfig?.socksHost?.takeIf { it.isNotBlank() } ?: "127.0.0.1"
            if (m == null && !chainWasUp && !switchEngineRouteAndAwait(directHost, p, attemptId)) {
                LogRepository.w("[Scout] standby core is alive on $p, but the VPN engine did not confirm the fallback")
                return false
            }
            val restored = mutex.withLock {
                if (activeAttemptId.get() != attemptId || runner !== failed || retiredRunner !== retired ||
                    mux?.takeIf { it.isActive } !== m || httpMux?.takeIf { it.isActive } !== hm ||
                    _status.value == ConnectionStatus.STOPPING || _status.value == ConnectionStatus.STOPPED
                ) return@withLock false
                m?.setUpstream(p)
                val httpPort = retired.httpPort().takeIf { it in 1..65_535 } ?: (p + ConnectionScout.PROBE_HTTP_PORT_OFFSET)
                if (scoutSessionConfig?.httpProxyEnabled == true) hm?.setUpstream(httpPort)
                activeCorePort = p
                runner = retired
                retiredRunner = null
                scoutSessionConfig = standbyConfig
                attachRunner(retired)
                true
            }
            if (!restored) {
                if (m == null && !chainWasUp && activeAttemptId.get() == attemptId &&
                    _status.value != ConnectionStatus.STOPPING && _status.value != ConnectionStatus.STOPPED
                ) {
                    val currentPort = failed.port()
                    runCatching { switchEngineRouteAndAwait(directHost, currentPort, attemptId) }
                }
                return false
            }
            publishSessionSocksEndpoint(scoutSessionConfig)
            runCatching { failed.release() }
            standbyPort = 0
            standbyConfig = null
            LogRepository.i("[Scout] tunnel flipped back to the previous link on port $p (hot standby, no handshake)")
            return true
        } finally {
            coreSwitching.set(false)
        }
    }

    /** Drops the hot standby (the agent is satisfied with the new link). */
    fun releaseStandby() {
        standbyPort = 0
        standbyConfig = null
    }

    private suspend fun awaitPsiphonStable(timeoutSec: Int = 30, stableMs: Long = PSIPHON_STABLE_MS): Boolean {
        var wait = 0
        while (wait < timeoutSec && !PsiphonController.isConnected()) { delay(1000.milliseconds); wait++ }
        var stable = 0
        while (stable < 25 && !PsiphonController.stableFor(stableMs)) { delay(1000.milliseconds); stable++ }
        return PsiphonController.isConnected() && PsiphonController.stableFor(stableMs)
    }

    // ---- Psiphon chain over the active core route (flagship/strong mode) -----------------------------

    /**
     * The chain is up: the engine now dials Psiphon (exit through Psiphon), which dials the core's HTTP proxy, so
     * the selected compatible underlay still carries the tunnel. In flagship/strong mode a watch keeps the chain alive.
     */
    private fun chainUp(cfg: AetherConfig, attemptId: Long, restartWatch: Boolean = true, directAlive: Boolean = true) {
        val port = checkNotNull(PsiphonController.getSocksPort()) { "Psiphon SOCKS listener is no longer confirmed" }
        chainRetryJob?.cancel()
        chainRetryJob = null
        if (Bridge.linkNotice.value.kind == LinkNoticeKind.PSIPHON_RETRYING) {
            Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.NONE)
        }
        val url = PsiphonController.getUpstreamProxy()
        ActiveProxyProvider.psiphonProxyUrl = url
        Bridge.dualLayerActive.value = true
        Bridge.chainStandby.value = false
        // The chain takes over from a side road that was up: Psiphon is already running, its watch is the chain's now.
        if (Bridge.rescueChainActive.value) {
            rescueWatchJob?.cancel()
            rescueWatchJob = null
            rescueRaiseJob?.cancel()
            rescueRaiseJob = null
            Bridge.rescueChainActive.value = false
            LogRepository.i("[Rescue] the side road became the chain (Psiphon was already up)")
        }
        mux?.setChainRequired(selectedPsiphonChain(cfg))
        mux?.setChainDirectAlive(directAlive)
        // The chain carries the session from the moment it is up: Psiphon is the user's selected primary route.
        // Speed comparisons are diagnostic only; they never step the chain back or stop Psiphon (see
        // evaluateChainEgress).
        mux?.setChainPrimary(true)
        Bridge.chainStandby.value = false
        pointEngineAt("127.0.0.1", port, chain = true)
        chainUpAt = System.currentTimeMillis()
        chainEgressSamples.clear()
        if (selectedPsiphonChain(cfg)) {
            chainUpstream = "http://127.0.0.1:${httpEntryPoint(cfg)}"
            startChainWatch(attemptId)
        }
        val enginePath = if (chainViaMux()) "engine stays on the mux, new flows go over Psiphon 127.0.0.1:$port (Iran-bypass and explicit core-policy destinations go to the core first) - primary road" else "engine -> Psiphon 127.0.0.1:$port"
        LogRepository.i("[Controller] Psiphon chain up over ${cfg.protocol}: $enginePath -> core http://127.0.0.1:${httpEntryPoint(cfg)}")
        // Nothing is measured while Psiphon's handshake is on the radio: a diagnostic comparison comes after
        // the settle time, with one optional follow-up CHAIN_EGRESS_RECHECK_MS later (see evaluateChainEgress).
        chainEgressCheckJob?.cancel()
        chainPrimaryForExitGeo = false
        // Where the two links leave is asked at once in every mode (one small request, no stream): the chain
        // becomes the primary road within seconds when the direct exit is in Iran (1.18.9 device log: with the
        // 30-minute re-search on, the rule waited for a measurement that comes 60 s later — if at all — and the
        // exit stayed in Iran while the user opened the sites that block it).
        applyChainExitGeoRule(attemptId, port)
        if (cfg.bestConnectionEnabled) {
            chainEgressCheckJob = scope.launch {
                delay(CHAIN_EGRESS_SETTLE_MS)
                if (activeAttemptId.get() != attemptId || !Bridge.dualLayerActive.value) return@launch
                measureFastest(attemptId, port, "psiphon", null, null)
            }
        }
        // The chain rides on the active core underlay, so compatible WG/GOOL routes are searched again like any
        // other session's: each scheduled/recovery pass re-measures alternatives and flips the mux onto a winner.
        // Psiphon keeps dialing its stable HTTP mux, so its tunnels stay up. (Not when the agent itself
        // raised the chain from inside its own watch: restarting the watch there would cancel the caller.)
        if (restartWatch) startScoutWatch(cfg)
    }

    /**
     * The agent's last move when the direct path is silent or confirmed unusably weak and no measured direct route
     * replaced it: restore only the user's explicitly selected Psiphon chain as a direct bridge. The TUN stays up;
     * this recovery path is never used for a healthy-route speed comparison. Once per session; never throws.
     */
    private suspend fun chainFallbackForAgent(): Boolean {
        val attemptId = activeAttemptId.get()
        val cfg = scoutSessionConfig ?: liveConfig()
        // Recovery may restore only the explicitly selected Psiphon chain. A merely enabled/available Psiphon (or
        // another selected provider such as Tor) is not permission to change the user's egress behind their back.
        if (chainFallbackDone || !ConnectionStartPolicy.mayStartSelectedPsiphonBridge(
                selectedPsiphonChain = selectedPsiphonChain(cfg),
                dualLayerEnabled = cfg.dualLayer,
                lastResortFallbackEnabled = cfg.lastResortFallback,
            )
        ) return false
        if (_status.value != ConnectionStatus.RUNNING || activeAttemptId.get() != attemptId) return false
        if (Bridge.lastResortActive.value) return false
        // A chain raised over a silent/too-weak underlay is not a useful fallback. Psiphon goes up without that
        // upstream instead and carries foreign destinations until a measured direct route takes over.
        if (!bridgeOverPsiphonDirect(cfg, attemptId)) return false
        chainFallbackDone = true
        Bridge.chainAutoReleasedRatio.value = 0f
        return true
    }

    /** Starts the background re-search for a session that is up (nothing to do when the mode is off or unsupported). */
    private fun startScoutWatch(cfg: AetherConfig) {
        val liveScout = scout ?: return
        if (!(cfg.strongConnection || cfg.turboConnect) || !scoutSearchAllowed(cfg)) return
        LogRepository.i("[Scout] best-connection mode: comparing compatible routes every ${cfg.bestConnectionIntervalMin.coerceIn(30, 60)} min, and searching on its own the moment the link fades")
        liveScout.startWatching(cfg, ConnectionScout.SearchResult(null, emptyList(), 0, 0L))
    }

    /**
     * A configured Psiphon chain has not yet come up. Keep the TUN alive, report the selected chain as unavailable,
     * hold flows without core policy on the chain path (fail-closed), and retry Psiphon in the background.
     */
    private suspend fun chainNotReady(cfg: AetherConfig, attemptId: Long, reason: String) {
        if (activeAttemptId.get() != attemptId) return
        val liveSession = _status.value == ConnectionStatus.RUNNING || _status.value == ConnectionStatus.TUN_ACTIVE
        if (!cfg.dualLayer && !liveSession) {
            // Strict startup failure: no live route can be preserved or retried. Stop the partial chain before
            // propagating the failure; the normal startup rollback owns the not-yet-running TUN. Serialize the SDK
            // stop with starts and re-check ownership so an obsolete recovery cannot stop a newer session's Psiphon.
            val stopped = psiphonStartMutex.withLock {
                if (activeAttemptId.get() != attemptId) false
                else {
                    runCatching { PsiphonController.stop() }
                    true
                }
            }
            if (!stopped) return
            ActiveProxyProvider.psiphonProxyUrl = null
            psiphonChaining = false
            throw IllegalStateException(reason)
        }
        // Post synchronously before stopping Psiphon or changing any route state, so the recovery notice cannot
        // arrive after the chain path has already been handed off. Keep the attempt check and SDK stop serialized
        // with Psiphon starts to avoid an old recovery stopping a newer session's tunnel.
        val notice = LinkNotice(LinkNoticeKind.PSIPHON_RETRYING, "", System.currentTimeMillis())
        val notifiedAndStopped = psiphonStartMutex.withLock {
            if (activeAttemptId.get() != attemptId) false
            else {
                Bridge.linkNotice.value = notice
                LinkRecoveryNotifier.show(appContext, notice)
                runCatching { PsiphonController.stop() }
                true
            }
        }
        if (!notifiedAndStopped || activeAttemptId.get() != attemptId) return
        ActiveProxyProvider.psiphonProxyUrl = null
        psiphonChaining = false
        chainOnDirectBridge = false
        chainUpstream = null
        rescueWatchJob = null
        rescueRaiseJob?.cancel()
        rescueRaiseJob = null
        Bridge.rescueChainActive.value = false
        val requiredChain = selectedPsiphonChain(cfg)
        mux?.setChainRequired(requiredChain)
        if (requiredChain) mux?.setChainUpstream(0) // clear a stopped SDK port; the mux then rejects instead of dialing a stale/reused local port
        Bridge.dualLayerActive.value = false
        Bridge.chainStandby.value = false
        Bridge.fastestResult.value = null
        if (activeAttemptId.get() != attemptId) return
        LogRepository.w("[Controller] selected Psiphon chain not ready ($reason) -> keeping the VPN up and retrying Psiphon instead of treating direct as the chosen route")
        // Keep the direct core available as Psiphon's underlay, but do not report the chain as active. The mux
        // holds flows without core policy on the selected chain path until its local listener is confirmed again.
        val exit = coreExitCountry().ifBlank { lastDirectExitCountry }
        if (exit.isNotBlank()) noteExitCountry(exit)
        if (_status.value != ConnectionStatus.RUNNING) notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
        startScoutWatch(cfg)
        scheduleSelectedPsiphonRetry(cfg, attemptId)
    }

    /** Retries the configured Psiphon chain with backoff while the already-established TUN stays up. */
    private fun scheduleSelectedPsiphonRetry(cfg: AetherConfig, attemptId: Long) {
        if (!selectedPsiphonChain(cfg)) return
        chainRetryJob?.cancel()
        chainRetryJob = scope.launch {
            var keepRetrying = true
            while (isActive && activeAttemptId.get() == attemptId && !chainTunnelsUp() && keepRetrying) {
                keepRetrying = retrySelectedPsiphonChainOnce(attemptId)
            }
            if (activeAttemptId.get() == attemptId && chainTunnelsUp() && Bridge.linkNotice.value.kind == LinkNoticeKind.PSIPHON_RETRYING) {
                Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.NONE)
            }
        }
    }

    /** One backoff/poll iteration. Returns false when the session or its explicit Psiphon selection has ended. */
    private suspend fun retrySelectedPsiphonChainOnce(attemptId: Long): Boolean {
        val status = _status.value
        if (!ConnectionStartPolicy.shouldKeepSelectedChainRetry(status)) return false
        // A transient underlay reconnect must pause, not kill, the only retry loop for the explicitly selected chain.
        // Resume as soon as the same session returns to RUNNING.
        if (!ConnectionStartPolicy.canAttemptSelectedChainRetry(status)) {
            delay(1_000.milliseconds)
            return true
        }

        delay(CHAIN_RETRY_BACKOFF_MS)
        if (!currentCoroutineContext().isActive || activeAttemptId.get() != attemptId) return false
        if (!ConnectionStartPolicy.canAttemptSelectedChainRetry(_status.value)) return true
        val current = scoutSessionConfig ?: liveConfig()
        if (!selectedPsiphonChain(current)) return false
        val live = runner
        if (!ConnectionStartPolicy.isSelectedChainUnderlayReady(live.connectionStatus.value)) {
            LogRepository.i("[Controller] Psiphon retry waits: the underlay core is not up yet; the VPN/TUN remains in place")
            return true
        }

        val upstream = "http://127.0.0.1:${httpEntryPoint(current)}"
        LogRepository.i("[Controller] retrying the selected Psiphon chain over the live ${current.protocol} underlay")
        psiphonChaining = true
        try {
            // PsiphonTunnel is a process-global SDK singleton: share the same mutex as initial, rescue, and chain-watch
            // starts so a retry cannot race a second start against the selected route or an obsolete attempt.
            val started = startPsiphonOnce(current, upstream, "Psiphon.retry", attemptId) && PsiphonController.isRunning()
            if (!started) {
                LogRepository.w("[Controller] selected Psiphon retry did not start; the VPN/TUN remains up")
                return activeAttemptId.get() == attemptId
            }
            if (activeAttemptId.get() != attemptId) return false

            val stable = awaitPsiphonStable(timeoutSec = 20)
            if (activeAttemptId.get() != attemptId) return false
            val socksPort = PsiphonController.getSocksPort()
            if (stable && socksPort != null &&
                _status.value == ConnectionStatus.RUNNING &&
                ConnectionStartPolicy.isSelectedChainUnderlayReady(live.connectionStatus.value)
            ) {
                val proxyUrl = PsiphonController.getUpstreamProxy()
                ActiveProxyProvider.psiphonProxyUrl = proxyUrl
                val liveConfigNow = scoutSessionConfig ?: current
                val chained = liveConfigNow.copy(upstreamProxyEnabled = true, upstreamProxy = proxyUrl)
                // chainUp normally cancels a pending retry; this coroutine is the successful retry itself.
                chainRetryJob = null
                chainUp(chained, attemptId, directAlive = true)
                notifyStatusChanged(appContext, ConnectionStatus.RUNNING)
                return false
            }

            LogRepository.w("[Controller] selected Psiphon retry did not stabilize on its SOCKS listener; the VPN/TUN remains up")
            stopPsiphonForSelectedChainRetry(attemptId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogRepository.w("[Controller] selected Psiphon retry failed; the VPN/TUN remains up: ${e.localizedMessage}")
            if (activeAttemptId.get() == attemptId) stopPsiphonForSelectedChainRetry(attemptId)
        } finally {
            if (activeAttemptId.get() == attemptId) psiphonChaining = false
        }
        return activeAttemptId.get() == attemptId
    }

    /** Serialize cleanup with other starts; an obsolete retry must never stop a newer attempt's global Psiphon SDK. */
    private suspend fun stopPsiphonForSelectedChainRetry(attemptId: Long) {
        psiphonStartMutex.withLock {
            if (activeAttemptId.get() == attemptId) runCatching { PsiphonController.stop() }
        }
    }

    /**
     * Raises the selected Psiphon chain over the active direct core route in the background. The TUN is already
     * RUNNING and never restarts for the handshake. Until Psiphon is confirmed, the mux keeps flows without core policy
     * fail-closed instead of silently using direct egress; a failed bring-up is retried in the background.
     * Once ready the chain is attached in place, so no live flow is cut. A newer connect or stop supersedes it.
     */
    private fun raiseChainInBackground(cfg: AetherConfig, attemptId: Long) {
        val httpUpstream = "http://127.0.0.1:${httpEntryPoint(cfg)}"
        LogRepository.i("[Controller] Direct ${cfg.protocol} ready -> the session runs on it now; Psiphon is raised over it in the background via $httpUpstream")
        psiphonChaining = true
        chainRaiseJob?.cancel()
        chainRaiseJob = scope.launch {
            var ready = false
            // The core already passed data-plane validation. Sample its RTT in parallel so choosing the slow-link
            // wait budget can never put another serial HTTP round trip in front of Psiphon's start.
            val rttPort = activeCorePort
            val rttCheck = async(Dispatchers.IO) {
                try {
                    LinkProbe.ping(rttPort, "chain-rtt", timeoutSec = 4, retryOnFailure = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    -1
                }
            }
            try {
                val started = startPsiphonOnce(cfg, httpUpstream, "Psiphon.bg") && PsiphonController.isRunning()
                if (activeAttemptId.get() != attemptId) {
                    // Stopped while Psiphon was starting: nothing owns this tunnel any more.
                    if (activeAttemptId.get() == 0L || _status.value == ConnectionStatus.STOPPED) runCatching { runNativeBounded<Unit>(3000L, "Psiphon.stop.orphan") { PsiphonController.stop() } }
                    return@launch
                }
                if (started) {
                    var waitSec = CHAIN_CONNECT_WAIT_SEC
                    var rttConsumed = false
                    var waitPsiphon = 0
                    while (waitPsiphon < waitSec && !PsiphonController.isConnected()) {
                        if (!rttConsumed && rttCheck.isCompleted) {
                            val rtt = try {
                                rttCheck.await()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                -1
                            }
                            rttConsumed = true
                            val hintedWait = ConnectionStartPolicy.psiphonChainWaitSeconds(
                                observedRttMs = rtt,
                                slowRttThresholdMs = CHAIN_SLOW_LINK_RTT_MS,
                                normalWaitSeconds = CHAIN_CONNECT_WAIT_SEC,
                                slowWaitSeconds = CHAIN_CONNECT_WAIT_SLOW_SEC,
                            )
                            if (hintedWait > waitSec) {
                                waitSec = hintedWait
                                LogRepository.i("[Controller] the link answers in ${rtt}ms -> Psiphon gets up to ${waitSec}s")
                            }
                        }
                        delay(1_000.milliseconds)
                        waitPsiphon++
                        if (activeAttemptId.get() != attemptId) return@launch
                    }
                    var stableWait = 0
                    while (stableWait < CHAIN_STABLE_WAIT_SEC && !PsiphonController.stableFor(PSIPHON_STABLE_MS)) {
                        delay(1_000.milliseconds)
                        stableWait++
                    }
                    ready = PsiphonController.isConnected() && PsiphonController.stableFor(PSIPHON_STABLE_MS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.w("[Controller] the chain's bring-up failed: ${e.localizedMessage}")
            } finally {
                rttCheck.cancel()
            }
            // A newer connect (or a stop) owns Psiphon by now: this outcome is nobody's.
            if (activeAttemptId.get() != attemptId) return@launch
            psiphonChaining = false
            try {
                if (ready) {
                    ActiveProxyProvider.psiphonProxyUrl = PsiphonController.getUpstreamProxy()
                    LogRepository.i("[Controller] Psiphon over ${cfg.protocol} ready via ${ActiveProxyProvider.psiphonProxyUrl} (raised in the background)")
                    chainUp(cfg, attemptId)
                } else {
                    chainNotReady(cfg, attemptId, "Psiphon not ready over ${cfg.protocol} after direct")
                }
            } catch (e: Exception) {
                LogRepository.w("[Controller] the chain's bring-up ended with an error: ${e.localizedMessage}")
            }
        }
    }

    /**
     * Strong mode can use Psiphon-only as a last resort only for an explicitly selected Psiphon chain with the
     * fallback enabled. Otherwise a failed direct route remains a failure rather than silently changing egress.
     */
    private suspend fun lastResortPsiphon(base: AetherConfig, attemptId: Long, reason: String) {
        val libraryPresent = runCatching { Class.forName("ca.psiphon.PsiphonTunnel") }.isSuccess
        if (!base.dualLayer ||
            !ConnectionStartPolicy.mayStartPsiphonLastResort(
                selectedPsiphonChain = selectedPsiphonChain(base),
                lastResortFallbackEnabled = base.lastResortFallback,
            ) ||
            !libraryPresent || activeAttemptId.get() != attemptId
        ) {
            throw IllegalStateException(reason)
        }
        LogRepository.w("[Controller] $reason -> last-resort fallback: Psiphon")
        stopScout()
        psiphonChaining = true
        Bridge.dualLayerActive.value = false
        Bridge.chainStandby.value = false
        ActiveProxyProvider.psiphonProxyUrl = null
        runCatching { PsiphonController.stop() }
        runCatching { runner.stop() }
        waitForPortFree(activeBindHost, activeCorePort, 1500)
        delay(600.milliseconds)
        if (activeAttemptId.get() != attemptId) return
        notifyStatusChanged(appContext, ConnectionStatus.STARTING)
        Bridge.lastResortActive.value = true
        startPsiphonOnly(base.copy(psiphonEnabled = true, psiphonOnly = true, chainProvider = ChainProvider.PSIPHON), attemptId)
        LogRepository.i("[Controller] Last-resort fallback active: Psiphon-only tunnel (direct ${base.protocol} unavailable right now)")
    }

    /**
     * Keeps the selected Psiphon chain alive over the core. After bounded in-place restarts, it marks Psiphon as
     * unavailable, keeps the TUN up, and schedules background retries without switching flows without core policy to direct.
     */
    private fun startChainWatch(attemptId: Long) {
        val upstream = chainUpstream ?: return
        chainWatchJob?.cancel()
        chainWatchJob = scope.launch {
            var downSince = 0L
            var restarted = 0
            var lastRestartAt = 0L
            while (isActive) {
                delay(CHAIN_WATCH_TICK_MS)
                if (activeAttemptId.get() != attemptId || !Bridge.dualLayerActive.value) break
                if (PsiphonController.isConnected()) {
                    if (downSince != 0L) LogRepository.i("[Controller] Psiphon chain: Psiphon is back")
                    downSince = 0L
                    continue
                }
                val now = System.currentTimeMillis()
                if (downSince == 0L) {
                    downSince = now
                    LogRepository.w("[Controller] Psiphon chain: Psiphon dropped, waiting ${CHAIN_WATCH_GRACE_MS / 1000}s for it to recover")
                    continue
                }
                if (now - downSince < CHAIN_WATCH_GRACE_MS) continue
                if (now - lastRestartAt > 10 * 60_000L) restarted = 0
                if (restarted >= CHAIN_WATCH_MAX_RESTARTS) {
                    val cfg = scoutSessionConfig ?: liveConfig()
                    LogRepository.e("[Controller] Psiphon chain: Psiphon dropped ${restarted + 1} times -> preserving the selected chain, holding traffic without core policy fail-closed, and scheduling another retry")
                    chainNotReady(cfg, attemptId, "Psiphon dropped ${restarted + 1} times in this recovery window")
                    break
                }
                restarted++
                lastRestartAt = now
                LogRepository.w("[Controller] Psiphon chain: restarting Psiphon over the core (attempt $restarted)")
                runCatching { PsiphonController.stop() }
                delay(600.milliseconds)
                if (activeAttemptId.get() != attemptId || !Bridge.dualLayerActive.value) break
                val cfg = AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config.value.effectiveZeroTrustConfig()
                if (!selectedPsiphonChain(cfg)) {
                    LogRepository.w("[Controller] Psiphon chain restart suppressed: the chain is no longer explicitly selected")
                    break
                }
                runNativeBounded<Unit>(30_000L, "Psiphon.chain.restart") {
                    PsiphonController.start(appContext, cfg, upstream = upstream)
                }
                downSince = 0L
            }
        }
    }

    /**
     * Where the engine's new flows go from now on. With the mux armed (strong/turbo layouts) the engine itself never
     * moves: it keeps dialing the mux, which routes each new flow to the chain or the core by destination (Iranian
     * destinations stay on the core). The engine used to be restarted onto Psiphon and back at every chain change,
     * which dropped every open flow and the mapped-DNS cache each time. Without a mux the engine is restarted onto
     * the port, as before.
     */
    private fun pointEngineAt(host: String, port: Int, chain: Boolean) {
        val m = mux
        if (m?.isActive == true) {
            m.setChainUpstream(if (chain) port else 0)
            return
        }
        try {
            val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply {
                action = "io.github.immaghzbad.aetherst.SWITCH_HEV"
                putExtra("host", host)
                putExtra("port", port)
            }
            appContext.startService(intent)
        } catch (_: Exception) {}
    }

    /** Retarget the live TUN and wait for the VPN service to confirm it before retiring the old core. */
    private suspend fun switchEngineRouteAndAwait(host: String, port: Int, attemptId: Long): Boolean {
        if (activeAttemptId.get() != attemptId || port !in 1..65_535) return false
        val requestId = engineSwitchSequence.incrementAndGet()
        val ack = CompletableDeferred<Boolean>()
        engineSwitchAcks[requestId] = ack
        return try {
            val intent = Intent().setClassName(appContext.packageName, "io.github.immaghzbad.aetherst.service.AetherVpnService").apply {
                action = "io.github.immaghzbad.aetherst.SWITCH_HEV"
                putExtra("host", host)
                putExtra("port", port)
                putExtra("requestId", requestId)
            }
            appContext.startService(intent)
            val switched = withTimeoutOrNull(8.seconds) { ack.await() } == true
            switched && activeAttemptId.get() == attemptId
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogRepository.w("[Controller] VPN engine switch to $host:$port could not be confirmed (${e.localizedMessage})")
            false
        } finally {
            engineSwitchAcks.remove(requestId)
        }
    }

    private fun publishSessionSocksEndpoint(config: AetherConfig? = scoutSessionConfig) {
        val cfg = config ?: return
        val port = mux?.takeIf { it.isActive }?.listenPort ?: activeCorePort
        if (port !in 1..65_535) return
        Bridge.sessionSocksHost.value = ConnectionStartPolicy.sessionSocksHost(cfg.socksHost, mux?.isActive == true)
        Bridge.sessionSocksPort.value = port
    }

    /** True while the mux routes the engine's flows: the engine then stays on the user port for the whole session. */
    fun chainViaMux(): Boolean = mux?.isActive == true

    /**
     * Every local port a session core or mux owns right now, including each core's HTTP proxy. The probe pool is
     * filtered by this so a probe never lands on a SOCKS/HTTP listener still held by an active, standby, or draining core.
     */
    private fun busyCorePorts(): Set<Int> {
        val ports = HashSet<Int>()
        if (activeCorePort > 0) ports += activeCorePort
        if (standbyPort > 0) ports += standbyPort
        runner.port().takeIf { it > 0 }?.let { ports += it }
        runner.httpPort().takeIf { it > 0 }?.let { ports += it }
        retiredRunner?.port()?.takeIf { it > 0 }?.let { ports += it }
        retiredRunner?.httpPort()?.takeIf { it > 0 }?.let { ports += it }
        drainingRunners.forEach { old ->
            old.port().takeIf { it > 0 }?.let { ports += it }
            old.httpPort().takeIf { it > 0 }?.let { ports += it }
        }
        mux?.listenPort?.takeIf { it > 0 }?.let { ports += it }
        httpMux?.listenPort?.takeIf { it > 0 }?.let { ports += it }
        return ports
    }

    /** A fresh make-before-break core may use either session slot or a free probe slot; never guess +1/+2. */
    private suspend fun findFreeSessionCorePort(userPort: Int, config: AetherConfig): Int? {
        val reserved = busyCorePorts() + (scout?.reservedPorts() ?: emptySet())
        val candidates = (listOf(userPort + 1, userPort + 2) +
            (0 until ConnectionScout.PROBE_PORT_COUNT).map { userPort + 10 + it }).distinct()
        for (port in candidates) {
            if (port !in 1..65_535 || port in reserved) continue
            val requiredPorts = buildList {
                add(port)
                if (config.httpProxyEnabled) add(port + ConnectionScout.PROBE_HTTP_PORT_OFFSET)
            }
            if (LocalPortAvailability.awaitBindable(activeBindHost, requiredPorts, timeoutMs = 0L)) return port
        }
        return null
    }

    /**
     * The edge the session core runs on right now, as the core reports it: the agent's card and its baseline need
     * the name of the link in use (1.17.0 showed "—" for every adopted or turbo session, so the per-edge memory was
     * never credited for the link actually in use).
     */
    private fun activeSessionEdge(): ScoutCandidate? {
        val cfg = scoutSessionConfig ?: return null
        return ScoutRoutePlanner.currentCandidate(cfg, runner.currentEdge)
    }

    /**
     * The bring-up with a wall-clock bound whenever a last resort stands behind it. A core whose hunt keeps
     * "scanning fresh" never reports a failure (every rescan is a status change, and each one reset the stall clock),
     * so on a network where WireGuard is blocked the connect waited for minutes and the Psiphon fallback never had
     * its turn. False when the bound is hit, exactly like a core that gave up.
     */
    private suspend fun startAetherBounded(config: AetherConfig, bindAddress: String, attemptId: Long): Boolean {
        val hasSelectedLastResort = ConnectionStartPolicy.mayStartPsiphonLastResort(
            selectedPsiphonChain = selectedPsiphonChain(config),
            lastResortFallbackEnabled = config.lastResortFallback,
        )
        val bound = if (hasSelectedLastResort) CORE_BRING_UP_BOUND_MS else null
        if (bound == null) return startAetherInternal(config, bindAddress, attemptId)
        return try {
            startAetherInternal(config, bindAddress, attemptId, maxWaitMs = bound)
        } catch (e: IllegalStateException) {
            // A cancelled attempt (CancellationException is an IllegalStateException) is not a verdict on the link.
            if (e is CancellationException || activeAttemptId.get() != attemptId) throw e
            LogRepository.w("[Controller] no data plane ${bound / 1000}s after the core was started -> the direct ${config.protocol} link counts as down (${e.localizedMessage})")
            false
        }
    }

    private fun stopChainWatch() {
        chainWatchJob?.cancel()
        chainWatchJob = null
        chainUpstream = null
    }

    /** Result of the pre-connect search: the config to connect with, whether the measured core was adopted, the search itself. */
    private class PreSearch(val cfg: AetherConfig, val adopted: Boolean, val result: ConnectionScout.SearchResult?)

    /**
     * Flagship/strong mode, step 1 (also with the supported Psiphon chain on): compare compatible route families
     * and pin the strongest measured winner. The winning probe core — validated by real traffic a moment ago — is
     * adopted as the session core when it still answers, so there is no second handshake (WARP egress fails the
     * core's own startup confirmation too often). Only routes compatible with the configured privacy path and
     * saved credentials are compared.
     */
    private suspend fun scoutPreSearch(cfg: AetherConfig, attemptId: Long, budgetMs: Long = ConnectionScout.PRE_BUDGET_MS): PreSearch {
        val liveScout = scout ?: return PreSearch(cfg, false, null)
        if (!scoutSearchAllowed(cfg) || !(cfg.bestConnectionEnabled || cfg.turboConnect)) return PreSearch(cfg, false, null)
        notifyStatusChanged(appContext, ConnectionStatus.STARTING)
        val remembered = ConnectionScout.loadTop(appContext).mapNotNull { ConnectionScout.savedAsCandidate(it) }
        LogRepository.i("[Scout] best-connection mode: comparing compatible routes before connecting (up to ${budgetMs / 1000}s, ${remembered.size} remembered route(s) seeded)")
        val result = liveScout.searchBeforeConnect(cfg, remembered, budgetMs)
        if (activeAttemptId.get() != attemptId) {
            liveScout.releaseCore()
            return PreSearch(cfg, false, result)
        }
        val winner = result.winner ?: run {
            LogRepository.i("[Scout] no route met the usable data-plane floor -> normal connect")
            return PreSearch(cfg, false, result)
        }
        val chosen = ConnectionScout.SavedBest(winner.protocol, winner.endpoint, winner.transport, winner.label, winner.path)
        scoutStartOverride = chosen
        ConnectionScout.rememberBest(appContext, winner)
        ConnectionScout.rememberTop(appContext, result.results)
        val winnerKey = ScoutRoutePlanner.routeKey(winner)
        scoutAlternates = result.results.filter {
            LinkIntelligence.isPromotionEligible(it) && ScoutRoutePlanner.routeKey(it) != winnerKey
        }
            .distinctBy(ScoutRoutePlanner::routeKey)
            .sortedByDescending { LinkIntelligence.utility(it) }.toMutableList()
        val pinned = applySavedBest(cfg, chosen)
        // Without the mux the engine dials the configured port itself, so the session core must be started there:
        // no adoption, the pinned edge is dialed fresh.
        val live = liveScout.takeCore()
        if (live != null && ScoutRoutePlanner.routeKey(live.candidate) != winnerKey) {
            liveScout.releaseCore()
            runCatching { live.runner.release() }
            LinkProbe.forgetPort(live.port)
            LogRepository.w("[Controller] the search's winner ${winner.endpoint} has no live core -> connecting fresh on the edge")
            return PreSearch(pinned, false, result)
        }
        val canAdoptWithoutMux = ConnectionStartPolicy.canAdoptMeasuredCoreWithoutMux(cfg.connectionMode)
        if (live != null && (mux?.isActive == true || canAdoptWithoutMux) && adoptCore(live, attemptId)) {
            if (mux?.isActive != true) {
                LogRepository.w("[Controller] user-port mux unavailable -> adopting the measured core on 127.0.0.1:${live.port} and routing the TUN directly to it")
            }
            LogRepository.i("[Controller] session runs on the measured core itself: ${winner.label} ${winner.endpoint} (latency=${winner.latencyMs}ms kbps=${winner.kbps}) on 127.0.0.1:${live.port}, http ${live.httpPort}")
            return PreSearch(pinned.copy(httpPort = live.httpPort.toString()), true, result)
        }
        // The best core is gone or could not be adopted: its measured stand-in is the session instead of a fresh
        // handshake on an edge that was last seen alive 20 seconds ago.
        live?.let { runCatching { it.runner.release() }; LinkProbe.forgetPort(it.port) }
        val standIn = if (mux != null) liveScout.takeStandIn() else null
        if (standIn != null) {
            val alt = ConnectionScout.SavedBest(standIn.candidate.protocol, standIn.candidate.endpoint, standIn.candidate.transport, standIn.candidate.label, standIn.candidate.path)
            val altCfg = applySavedBest(cfg, alt)
            scoutStartOverride = alt
            if (adoptCore(standIn, attemptId)) {
                LogRepository.w("[Controller] the best core did not hold -> session on the runner-up ${standIn.candidate.label} ${standIn.candidate.endpoint} (latency=${standIn.candidate.latencyMs}ms kbps=${standIn.candidate.kbps}) on 127.0.0.1:${standIn.port}, no second handshake")
                // The edge that just lost its core is not a stand-in for the stand-in.
                val standInKey = ScoutRoutePlanner.routeKey(standIn.candidate)
                scoutAlternates = result.results.filter {
                    LinkIntelligence.isPromotionEligible(it) &&
                        ScoutRoutePlanner.routeKey(it) != winnerKey && ScoutRoutePlanner.routeKey(it) != standInKey
                }.distinctBy(ScoutRoutePlanner::routeKey).sortedByDescending { LinkIntelligence.utility(it) }.toMutableList()
                return PreSearch(altCfg.copy(httpPort = standIn.httpPort.toString()), true, result)
            }
            runCatching { standIn.runner.release() }
            LinkProbe.forgetPort(standIn.port)
            scoutStartOverride = chosen
        }
        liveScout.releaseCore()
        LogRepository.i("[Controller] connecting on the strongest measured link: ${winner.label} ${winner.endpoint} (latency=${winner.latencyMs}ms kbps=${winner.kbps})")
        return PreSearch(pinned, false, result)
    }

    /**
     * Makes the search's winning core the session core: its edge carried real traffic a moment ago, the engine
     * (through the mux) now dials its port, and its status events are watched like a started core's.
     */
    private suspend fun adoptCore(live: ConnectionScout.LiveCore, attemptId: Long): Boolean {
        if (activeAttemptId.get() != attemptId) return false
        val st = live.runner.connectionStatus.value
        val up = st == ConnectionStatus.SOCKS_READY || st == ConnectionStatus.RUNNING || st == ConnectionStatus.DATAPLANE_VALIDATED
        // The search just measured this core; one bounded confirmation is enough before falling back to a fresh core.
        val rtt = if (up) LinkProbe.ping(live.port, "adopt", ConnectionScout.VERIFY_TIMEOUT_SEC, retryOnFailure = false) else -1
        if (rtt < 0) {
            LogRepository.w("[Controller] measured core on ${live.candidate.endpoint} no longer answers (status $st) -> connecting fresh on the edge")
            return false
        }
        if (!verifyPortListening("127.0.0.1", live.port)) {
            LogRepository.w("[Controller] measured core's port ${live.port} is not listening -> connecting fresh on the edge")
            return false
        }
        // From here on the measured core is the session's runner (never released by the caller).
        runCatching { runner.release() }
        runner = live.runner
        live.runner.promoteToSession()
        activeCorePort = live.port
        mux?.takeIf { it.isActive }?.setUpstream(live.port)
        httpMux?.takeIf { it.isActive }?.setUpstream(live.httpPort)
        attachRunner(runner)
        publishSessionSocksEndpoint(scoutSessionConfig)
        LogRepository.i("[Controller] Adopting the measured core: ${live.candidate.endpoint} answered in ${rtt}ms -> session on 127.0.0.1:${live.port} (http ${live.httpPort}), no second handshake")
        notifyStatusChanged(appContext, ConnectionStatus.DATAPLANE_VALIDATED)
        notifyStatusChanged(appContext, ConnectionStatus.SOCKS_READY)
        return true
    }

    /** Same light data profile as the search: a smaller download on mobile data. */
    private fun fastestDownloadBytes(): Int = try {
        val cm = appContext.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm?.isActiveNetworkMetered == true) FASTEST_DOWNLOAD_BYTES_METERED else FASTEST_DOWNLOAD_BYTES
    } catch (_: Exception) {
        FASTEST_DOWNLOAD_BYTES_METERED
    }

    /**
     * Flagship/strong mode measurement, shown on the dashboard: median HTTP round-trip and a short download through
     * the live link, plus its exit country. [knownLatencyMs]/[knownKbps] reuse the search's own measurement when
     * there was one, so the user is not charged the data twice.
     */
    private fun measureFastest(attemptId: Long, port: Int, source: String, knownLatencyMs: Int?, knownKbps: Int?) {
        scope.launch {
            Bridge.fastestMeasuring.value = true
            try {
                var latency = -1
                var kbps = -1
                if (knownLatencyMs != null && knownLatencyMs >= 0 && knownKbps != null && knownKbps >= 0) {
                    latency = knownLatencyMs
                    kbps = knownKbps
                } else {
                    val r = LinkProbe.measure(port, fastestDownloadBytes(), "fastest")
                    if (activeAttemptId.get() != attemptId) return@launch
                    if (!r.ok) {
                        LogRepository.w("[Fastest] no answer through 127.0.0.1:$port ($source) -> nothing to show")
                        return@launch
                    }
                    latency = r.latencyMs
                    kbps = r.kbps
                }
                // Through the Psiphon chain the direct core is measured as well: the row shows both, so the user
                // sees what the chain costs (or gains) on this network.
                var directLatency = -1
                var directKbps = -1
                var directAlive: Boolean? = null
                if (source == "psiphon" && activeCorePort > 0 && activeCorePort != port) {
                    val directPort = activeCorePort
                    val d = LinkProbe.measure(directPort, fastestDownloadBytes(), "fastest-direct")
                    if (d.ok && d.latencyMs >= 0) {
                        directLatency = d.latencyMs
                        directKbps = d.kbps
                        directAlive = true
                    } else {
                        // A failed download/latency batch is not by itself a route verdict. Confirm the underlay with
                        // one tiny response before its health counter is allowed to affect recovery.
                        directAlive = LinkProbe.ping(directPort, "fastest-direct-health", timeoutSec = 4, retryOnFailure = false) >= 0
                    }
                }
                val exit = IpInfoRepository.fetchExitCountry("127.0.0.1", port, useProxy = true)
                if (activeAttemptId.get() != attemptId) return@launch
                // The direct core's exit, asked before the chain's road is decided (the egress rule's fallback).
                var directExit: IpInfoRepository.ExitCountry? = null
                if (source == "psiphon" && activeCorePort > 0 && activeCorePort != port) {
                    directExit = IpInfoRepository.fetchExitCountry("127.0.0.1", activeCorePort, useProxy = true)
                    directExit?.countryCode?.uppercase()?.takeIf { it.isNotBlank() }?.let { lastDirectExitCountry = it; noteExitCountry(it) }
                    if (activeAttemptId.get() != attemptId) return@launch
                }
                // Health of the underlay is decided by the small HTTP round-trip (or an extra small ping after a
                // failed batch), never the download rate. A failed/slow transfer cannot stop the Psiphon chain.
                if (source == "psiphon" && Bridge.dualLayerActive.value && directAlive != null) noteDirectAlive(directAlive)
                val result = FastestResult(
                    source = source,
                    countryCode = exit?.countryCode?.uppercase() ?: "",
                    ip = exit?.ip ?: "",
                    pingMs = latency,
                    kbps = kbps,
                    directPingMs = directLatency,
                    directKbps = directKbps,
                )
                if (source == "psiphon") evaluateChainEgress(attemptId, result)
                // The "fastest" row is the road the user's flows ride: the chain's only while it is the primary road,
                // the direct link's while the chain is the side road (the chain's figure would overstate the session).
                val chainIsPrimary = !(mux?.isActive == true) || mux?.isChainPrimary() == true
                Bridge.fastestResult.value = if (source == "psiphon" && !chainIsPrimary && directKbps > 0) {
                    val directExit2 = directExit ?: IpInfoRepository.fetchExitCountry("127.0.0.1", activeCorePort, useProxy = true)
                    result.copy(source = "edge", countryCode = directExit2?.countryCode?.uppercase() ?: result.countryCode, ip = directExit2?.ip ?: result.ip,
                        pingMs = directLatency, kbps = directKbps, directPingMs = -1, directKbps = -1)
                } else result
                LogRepository.i("[Fastest] $source link measured through 127.0.0.1:$port: exit=${result.ip} ${result.countryCode} latency=${latency}ms kbps=$kbps" +
                    (if (directLatency >= 0) " | direct core: latency=${directLatency}ms kbps=$directKbps" else ""))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.w("[Fastest] measurement failed: ${e.localizedMessage}")
            } finally {
                Bridge.fastestMeasuring.value = false
            }
        }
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
        val live = activeAttemptId.get()
        if (live != 0L && live != attemptId) {
            // A connect that a newer connect superseded must not tear the newer session down with it (1.17.0: the
            // stale attempt's failure path stopped the new session's mux, scout and core).
            LogRepository.i("[Controller] teardown of attempt $attemptId skipped: attempt $live owns the session")
            return
        }
        val warmSnapshot = invalidatePreWarm()
        val sessionConfigAtTeardown = scoutSessionConfig
        val sessionCorePortAtTeardown = activeCorePort
        val sessionBindHostAtTeardown = activeBindHost
        val socksMuxPortAtTeardown = mux?.listenPort ?: 0
        val httpMuxPortAtTeardown = httpMux?.listenPort ?: 0
        val listenersToAwait = ArrayList<LocalListenerBinding>().apply {
            addAll(warmSnapshot.listenerBindings())
            val sessionCorePort = warmSnapshot.runnerPort.takeIf { it in 1..65_535 } ?: sessionCorePortAtTeardown
            if (sessionCorePort in 1..65_535) {
                add(LocalListenerBinding(sessionBindHostAtTeardown, sessionCorePort, "session SOCKS"))
            }
            if (warmSnapshot.runnerHttpPort !in 1..65_535 && sessionConfigAtTeardown?.httpProxyEnabled == true) {
                val sessionHttpPort = if (httpMuxPortAtTeardown > 0) {
                    sessionCorePort + ConnectionScout.PROBE_HTTP_PORT_OFFSET
                } else {
                    sessionConfigAtTeardown.httpPort.toIntOrNull() ?: 0
                }
                if (sessionHttpPort in 1..65_535) {
                    add(LocalListenerBinding(sessionBindHostAtTeardown, sessionHttpPort, "session HTTP"))
                }
            }
            if (socksMuxPortAtTeardown in 1..65_535) {
                add(LocalListenerBinding(sessionBindHostAtTeardown, socksMuxPortAtTeardown, "SOCKS mux"))
            }
            if (httpMuxPortAtTeardown in 1..65_535) {
                add(LocalListenerBinding(sessionBindHostAtTeardown, httpMuxPortAtTeardown, "HTTP mux"))
            }
        }
        runner.invalidateControllerAttempt { activeAttemptId.compareAndSet(attemptId, 0L) }
        heartbeatJob?.cancel()
        heartbeatJob = null
        stopScout()
        stopChainWatch()
        chainRetryJob?.cancel()
        chainRetryJob = null
        rescueWatchJob?.cancel()
        rescueWatchJob = null
        rescueRaiseJob?.cancel()
        rescueRaiseJob = null
        Bridge.rescueChainActive.value = false
        Bridge.lastResortActive.value = false
        Bridge.dualLayerActive.value = false
        Bridge.chainStandby.value = false
        Bridge.dualLayerPhase.value = 0
        Bridge.fastestResult.value = null
        Bridge.fastestMeasuring.value = false
        Bridge.chainAutoReleasedRatio.value = 0f
        Bridge.turboSession.value = false
        chainEgressSamples.clear()
        chainEgressCheckJob?.cancel()
        earlyPsiphon = false
        coreSwitching.set(false)
        val runnersToRelease = HashSet<AetherProcessRunner>()
        retiredRunner?.let { runnersToRelease += it }
        runnersToRelease.addAll(drainingRunners)
        drainingRunners.clear()
        retiredRunner = null
        runnersToRelease.filter { it !== runner }.forEach { r ->
            r.port().takeIf { it in 1..65_535 }?.let {
                listenersToAwait += LocalListenerBinding(sessionBindHostAtTeardown, it, "retired-core SOCKS")
            }
            r.httpPort().takeIf { it in 1..65_535 }?.let {
                listenersToAwait += LocalListenerBinding(sessionBindHostAtTeardown, it, "retired-core HTTP")
            }
            runCatching { r.release() }
        }
        mux?.let { m -> runCatching { m.stop() } }
        mux = null
        httpMux?.let { m -> runCatching { m.stop() } }
        httpMux = null
        scoutStartOverride = null
        scoutAlternates = null
        chainRestoreJob?.cancel()
        chainRestoreJob = null
        chainOnDirectBridge = false
        lastFadedAt = 0L
        linkRecoveryGoodStreak.set(0)
        synchronized(muxRefusals) { muxRefusals.clear() }
        Bridge.linkNotice.value = LinkNotice(LinkNoticeKind.NONE)
        Bridge.sessionSocksHost.value = null
        Bridge.sessionSocksPort.value = null
        scoutSessionConfig = null
        LinkProbe.forgetPort(activeCorePort)
        val teardownRunners = (runnersToRelease + runner).toList()
        preWarmLifecycle.withLock { runner.stop() }
        if (!stopAndAwaitRunnerAndListenerBindingsFree(teardownRunners, listenersToAwait, 3_000L, "teardown listener(s)")) {
            LogRepository.w("[Controller] teardown finished with one or more local listeners still unavailable; the next start will remain fail-closed until bind checks pass")
        }
        updateIsWaitingForCode(false)
        runCatching {
            var r = loginCodeChannel.tryReceive()
            while (r.isSuccess) r = loginCodeChannel.tryReceive()
        }
    }

    private fun liveConfig(): AetherConfig = scoutSessionConfig
        ?: runCatching { AetherConfigRepository.getInstance(getSettings(PlatformContext(appContext))).config.value.effectiveZeroTrustConfig() }.getOrNull()
        ?: AetherConfig()

    private fun currentModeLabel(): String = liveConfig().connectionMode.name

    /** TUNNEL mode is the only one where "connected" means a TUN; PROXY_ONLY has no interface to check. */
    private fun tunRequiredForAppMode(): Boolean = liveConfig().connectionMode == ConnectionMode.TUNNEL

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
            if (coreSwitching.get()) return@update current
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
                        // "Core RUNNING" is the core's truth. Whether that is a VPN is the TUN's: in TUNNEL mode the dashboard
                        // shows "connected" only while Bridge.tunActive is set, and the service puts the interface back in
                        // front of a running core that lost it (handleTunLifecycle) — never a ghost "connected".
                        if (!Bridge.tunActive.value && tunRequiredForAppMode()) {
                            LogRepository.w("[Controller] core RUNNING but no TUN is up (mode=${currentModeLabel()}) -> the service re-raises the interface")
                        }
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
