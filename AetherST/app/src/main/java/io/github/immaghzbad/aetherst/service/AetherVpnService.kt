package io.github.immaghzbad.aetherst.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.net.TrafficStats
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import io.github.immaghzbad.aetherst.MainActivity
import io.github.immaghzbad.aetherst.R
import io.github.immaghzbad.aetherst.core.ConnectionController
import io.github.immaghzbad.aetherst.core.ConnectionStartPolicy
import io.github.immaghzbad.aetherst.core.CrashGuard
import io.github.immaghzbad.aetherst.core.DnsMap
import io.github.immaghzbad.aetherst.core.HevEngineSettings
import io.github.immaghzbad.aetherst.core.HevTun2SocksConfig
import io.github.immaghzbad.aetherst.core.HevTun2SocksEngine
import io.github.immaghzbad.aetherst.core.HevTun2SocksNative
import io.github.immaghzbad.aetherst.core.PsiphonController
import io.github.immaghzbad.aetherst.core.TorController
import io.github.immaghzbad.aetherst.core.AdBlockLists
import io.github.immaghzbad.aetherst.core.RoutingEngine
import io.github.immaghzbad.aetherst.shared.core.IranBypass
import io.github.immaghzbad.aetherst.core.SocksTunBridge
import io.github.immaghzbad.aetherst.core.SocksTunBridgeOwner
import io.github.immaghzbad.aetherst.core.SocksTunBridgeOwnerToken
import io.github.immaghzbad.aetherst.platform.PlatformContext
import io.github.immaghzbad.aetherst.platform.getSettings
import io.github.immaghzbad.aetherst.shared.data.ActiveProxyProvider
import io.github.immaghzbad.aetherst.shared.data.AetherConfigRepository
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.ConnectionMode
import io.github.immaghzbad.aetherst.shared.model.ConnectionStatus
import io.github.immaghzbad.aetherst.shared.model.LinkNotice
import io.github.immaghzbad.aetherst.shared.model.LinkNoticeKind
import io.github.immaghzbad.aetherst.shared.i18n.getEffectiveStrings
import io.github.immaghzbad.aetherst.shared.model.RoutingMode
import io.github.immaghzbad.aetherst.shared.model.TunnelEngine
import io.github.immaghzbad.aetherst.shared.platform.Bridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

@Suppress("VpnServicePolicy")
class AetherVpnService : VpnService() {
    @Volatile private var vpnInterface: ParcelFileDescriptor? = null
    @Volatile private var hevEngine: HevTun2SocksEngine? = null
    @Volatile private var socksBridge: SocksTunBridge? = null
    @Volatile private var socksBridgeOwnerToken: SocksTunBridgeOwnerToken? = null
    private var routingEngine: RoutingEngine? = null
    @Volatile private var activeTunnelEngine: TunnelEngine? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private val scope = CrashGuard.ownedScope()
    private val stateMutex = Mutex()
    private val engineSwitchMutex = Mutex()
    private val activeAttemptId = AtomicLong(0)
    private val commandCounter = AtomicLong(0)
    @Volatile private var startupJob: Job? = null
    private var statsJob: Job? = null
    @Volatile private var lastHevUpstream: String? = null
    @Volatile private var lastBridgeUpstream: String? = null

    @Volatile private var isUserInitiatedStop = false
    private var wasEverRunning = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var isNetworkCallbackRegistered = false
    @Volatile private var boundUnderlyingNetwork: Network? = null
    @Volatile private var hasAppliedUnderlyingBinding = false
    @Volatile private var publishedUnderlyingNetwork: Network? = null
    @Volatile private var hasPublishedUnderlyingNetwork = false
    @Volatile private var autoReconnectJob: Job? = null
    private var lastNetworkLostTime: Long = 0L
    private val instanceId: Int = (instanceSeq.incrementAndGet()).toInt().also { liveInstance = it }

    companion object {
        /** Id of the live instance: a late onDestroy must not stop a session a newer instance already owns. */
        @Volatile
        private var liveInstance: Int = 0
        private val instanceSeq = AtomicLong(0)
        private val bridgeOwnerSeq = AtomicLong(0)
        const val ACTION_START = "io.github.immaghzbad.aetherst.ACTION_START"
        const val ACTION_STOP = "io.github.immaghzbad.aetherst.ACTION_STOP"
        const val ACTION_RESTART = "io.github.immaghzbad.aetherst.ACTION_RESTART"
        const val ACTION_SWITCH_HEV = "io.github.immaghzbad.aetherst.SWITCH_HEV"
        const val CHANNEL_ID = "aether_vpn_status_v2"
        const val ALERT_CHANNEL_ID = "aether_vpn_alerts"
        const val NOTIFICATION_ID = 1001
        const val ALERT_NOTIFICATION_ID = 1003
        const val LINK_RECOVERY_NOTIFICATION_ID = 1004

        fun startVpn(context: Context): Boolean = runCatching {
            val intent = Intent(context, AetherVpnService::class.java).apply { action = ACTION_START }
            context.startForegroundService(intent)
            true
        }.getOrElse {
            LogRepository.e("[VpnService] Start failed: ${it.javaClass.simpleName}")
            false
        }

        fun stopVpn(context: Context): Boolean = runCatching {
            val intent = Intent(context, AetherVpnService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
            true
        }.getOrElse {
            LogRepository.e("[VpnService] Stop failed: ${it.javaClass.simpleName}")
            false
        }

        fun restartVpn(context: Context): Boolean = runCatching {
            val intent = Intent(context, AetherVpnService::class.java).apply { action = ACTION_RESTART }
            context.startForegroundService(intent)
            true
        }.getOrElse {
            LogRepository.e("[VpnService] Restart failed: ${it.javaClass.simpleName}")
            false
        }
    }

    private fun getController() = ConnectionController.getInstance(this)

    private fun issueCommand(userStop: Boolean? = null): Long = synchronized(commandCounter) {
        if (userStop != null) isUserInitiatedStop = userStop
        commandCounter.incrementAndGet()
    }

    override fun onCreate() {
        super.onCreate()
        // A fresh instance has no interface yet: the dashboard must not show "connected" for a core that may
        // still be running from before (the TUN is raised again by startAttempt).
        Bridge.tunActive.value = false
        LogRepository.initialize(getSettings(PlatformContext(this)))
        PsiphonController.setVpnService(this)
        TorController.setVpnService(this)
        createNotificationChannel()

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AetherST:VpnWakeLock")

        scope.launch {
            // What the app is doing about the link (searching after a fade, bridged over Psiphon directly) is told in
            // the VPN notification: the user is not in the app when the link dies (1.18.6 log: 88 s of dead link
            // before the user gave up, with nothing on screen saying a replacement was being searched).
            Bridge.linkNotice.collect { notice ->
                CrashGuard.guardSuspend("notification update (link notice)") {
                    when (notice.kind) {
                        LinkNoticeKind.SEARCHING,
                        LinkNoticeKind.NONE_FOUND,
                        LinkNoticeKind.BRIDGED,
                        LinkNoticeKind.PSIPHON_RETRYING,
                        LinkNoticeKind.REPLACED -> LinkRecoveryNotifier.show(this@AetherVpnService, notice)
                        else -> LinkRecoveryNotifier.cancel(this@AetherVpnService)
                    }
                    updateNotification()
                }
            }
        }
        scope.launch {
            ConnectionController.status.collect { status ->
                CrashGuard.guardSuspend("notification update") { updateNotification() }
                CrashGuard.guardSuspend("TUN lifecycle ($status)") { handleTunLifecycle(status) }
                CrashGuard.guardSuspend("auto-reconnect ($status)") { handleAutoReconnectOnStatus(status) }
                CrashGuard.guardSuspend("widget update") { AetherWidgetProvider.updateAllWidgets(this@AetherVpnService) }
            }
        }

        scope.launch {
            AetherConfigRepository.getInstance(getSettings(PlatformContext(this@AetherVpnService))).config.collect {
                routingEngine?.clearCache()
            }
        }
        refreshUnderlyingNetworkBinding("service created")
        registerNetworkMonitor()
    }

    private fun registerNetworkMonitor() {
        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            // Reconnect signals must describe the app's default/underlying path, not an unrelated secondary network.
            // registerNetworkCallback() observes every matching network; its onLost() also fires when a non-default
            // Wi-Fi/cellular network disappears, which used to mark a healthy session RECONNECTING.
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onLost(network: Network) {
                    scope.launch {
                        refreshUnderlyingNetworkBinding("network lost")
                        handleNetworkLost()
                    }
                }
                override fun onAvailable(network: Network) {
                    scope.launch {
                        refreshUnderlyingNetworkBinding("network available")
                        handleNetworkAvailable()
                    }
                }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    scope.launch {
                        refreshUnderlyingNetworkBinding("network capabilities changed")
                        if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                            handleNetworkAvailable()
                        }
                    }
                }
            }
            networkCallback = callback
            cm.registerDefaultNetworkCallback(callback)
            isNetworkCallbackRegistered = true
        } catch (e: Exception) {
            LogRepository.w("[VpnService] Network monitor registration failed: ${e.javaClass.simpleName}")
        }
    }

    private fun unregisterNetworkMonitor() {
        if (!isNetworkCallbackRegistered) {
            networkCallback = null
            return
        }
        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            networkCallback?.let { cm.unregisterNetworkCallback(it) }
        } catch (e: Exception) {
            LogRepository.w("[VpnService] unregisterNetworkCallback failed: ${e.javaClass.simpleName}")
        }
        networkCallback = null
        isNetworkCallbackRegistered = false
    }

    /**
     * Keep sockets created in this app process on Android's physical underlay, never on this service's VPN network.
     * The app is excluded from its own TUN by applyAppRouting(), so this does not interrupt user traffic. Whether
     * child native core processes inherit this binding is platform-dependent and still requires device verification.
     */
    @Suppress("DEPRECATION")
    private fun refreshUnderlyingNetworkBinding(reason: String) {
        runCatching {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            fun isPhysicalWithInternet(network: Network): Boolean {
                val caps = cm.getNetworkCapabilities(network) ?: return false
                return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
            val active = cm.activeNetwork
            val physicalNetworks = cm.allNetworks.filter(::isPhysicalWithInternet)
            // Android does not expose a public getter for the VPN's underlying-network list. Keep the last
            // successfully bound physical network while it remains usable, then choose a validated physical network.
            val selected = active?.takeIf(::isPhysicalWithInternet)
                ?: boundUnderlyingNetwork?.takeIf(::isPhysicalWithInternet)
                ?: physicalNetworks.firstOrNull { network ->
                    cm.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                }
                ?: physicalNetworks.firstOrNull()

            if (selected == boundUnderlyingNetwork && hasAppliedUnderlyingBinding) {
                publishVpnUnderlyingNetwork(selected)
                return@runCatching
            }
            if (selected == null) {
                if (hasAppliedUnderlyingBinding && boundUnderlyingNetwork != null) {
                    if (cm.bindProcessToNetwork(null)) {
                        boundUnderlyingNetwork = null
                        hasAppliedUnderlyingBinding = true
                        LogRepository.w("[VpnService] no physical Internet network is available ($reason); cleared stale process binding")
                    }
                }
                publishVpnUnderlyingNetwork(null)
                return@runCatching
            }

            if (!cm.bindProcessToNetwork(selected)) {
                LogRepository.w("[VpnService] could not bind core/probe sockets to a physical underlay ($reason)")
                return@runCatching
            }
            boundUnderlyingNetwork = selected
            hasAppliedUnderlyingBinding = true
            publishVpnUnderlyingNetwork(selected)
            val caps = cm.getNetworkCapabilities(selected)
            val transport = when {
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "cellular"
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> "Ethernet"
                else -> "physical"
            }
            LogRepository.i("[VpnService] core/scout sockets bound to physical $transport underlay ($reason)")
        }.onFailure {
            LogRepository.w("[VpnService] physical underlay binding refresh failed ($reason): ${it.javaClass.simpleName}")
        }
    }

    private fun publishVpnUnderlyingNetwork(network: Network?) {
        if (vpnInterface == null || (hasPublishedUnderlyingNetwork && publishedUnderlyingNetwork == network)) return
        val configured = runCatching { setUnderlyingNetworks(network?.let { arrayOf(it) }) }
            .onFailure { LogRepository.w("[VpnService] could not publish VPN underlay (${it.javaClass.simpleName})") }
            .getOrDefault(false)
        if (configured) {
            publishedUnderlyingNetwork = network
            hasPublishedUnderlyingNetwork = true
        }
    }

    private fun handleNetworkLost() {
        val status = ConnectionController.status.value
        val config = AetherConfigRepository.getInstance(getSettings(PlatformContext(this))).config.value
        if (!ConnectionStartPolicy.shouldMarkReconnectingOnNetworkLoss(status, config.smartReconnect, isUserInitiatedStop)) return
        lastNetworkLostTime = System.currentTimeMillis()
        LogRepository.w("[VpnService] Default network lost while $status -> RECONNECTING")
        try {
            getController().markReconnecting()
        } catch (e: Exception) {
            LogRepository.w("[VpnService] markReconnecting failed: ${e.javaClass.simpleName}")
            Bridge.statusOverride.value = ConnectionStatus.RECONNECTING
        }
    }

    private fun handleNetworkAvailable() {
        if (commandInFlight || isUserInitiatedStop || startupJob?.isActive == true) return
        val status = ConnectionController.status.value
        val config = AetherConfigRepository.getInstance(getSettings(PlatformContext(this))).config.value
        if (!config.smartReconnect) return
        if (status != ConnectionStatus.RECONNECTING && status != ConnectionStatus.ERROR && status != ConnectionStatus.FAILED) return
        val expectedCommandId = commandCounter.get()
        val reconnectJob = synchronized(commandCounter) {
            if (commandCounter.get() != expectedCommandId || commandInFlight || isUserInitiatedStop) return
            val previous = autoReconnectJob
            previous?.cancel()
            scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                previous?.cancelAndJoin()
                if (commandCounter.get() != expectedCommandId || commandInFlight || isUserInitiatedStop) return@launch
                // Wait for the system to validate the new network by polling instead of a fixed sleep, so a network
                // that is ready right away is used right away.
                var waits = 0
                while (!isNetworkValidated() && waits < 8) {
                    delay(250.milliseconds)
                    if (commandCounter.get() != expectedCommandId || commandInFlight || isUserInitiatedStop) return@launch
                    waits++
                }
                if (!isNetworkValidated()) return@launch
                val cur = ConnectionController.status.value
                if (cur == ConnectionStatus.RECONNECTING || cur == ConnectionStatus.ERROR || cur == ConnectionStatus.FAILED) {
                    LogRepository.i("[VpnService] Network restored -> auto-reconnect from $cur")
                    withContext(Dispatchers.Main) {
                        if (commandCounter.get() != expectedCommandId || commandInFlight || isUserInitiatedStop) return@withContext
                        try {
                            if (vpnInterface == null) {
                                startAttempt(expectedCommandId)
                            } else {
                                hevEngine?.resumeStatsPolling()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            if (commandCounter.get() == expectedCommandId && !commandInFlight && !isUserInitiatedStop) {
                                startAttempt(expectedCommandId)
                            }
                        }
                    }
                    // Give the core a moment to recover by itself; nudge it only if this command still owns recovery.
                    var waited = 0
                    while (waited < 3000) {
                        delay(250.milliseconds)
                        if (commandCounter.get() != expectedCommandId || commandInFlight || isUserInitiatedStop) return@launch
                        waited += 250
                        if (ConnectionController.status.value != ConnectionStatus.RECONNECTING) return@launch
                    }
                    if (commandCounter.get() == expectedCommandId && !commandInFlight && !isUserInitiatedStop &&
                        ConnectionController.status.value == ConnectionStatus.RECONNECTING
                    ) {
                        getController().start()
                    }
                }
            }.also { autoReconnectJob = it }
        }
        reconnectJob.start()
    }

    @Suppress("DEPRECATION")
    private fun isNetworkValidated(): Boolean {
        return try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.allNetworks.any { network ->
                val caps = cm.getNetworkCapabilities(network) ?: return@any false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
        } catch (_: Exception) { false }
    }

    private fun handleAutoReconnectOnStatus(status: ConnectionStatus) {
        if (isUserInitiatedStop || commandInFlight) return
        if (ConnectionController.mimGuardActive) return
        val cfg = AetherConfigRepository.getInstance(getSettings(PlatformContext(this))).config.value
        if (!cfg.smartReconnect) return
        if (status == ConnectionStatus.ERROR || status == ConnectionStatus.FAILED) {
            val expectedCommandId = commandCounter.get()
            val reconnectJob = synchronized(commandCounter) {
                if (commandCounter.get() != expectedCommandId || isUserInitiatedStop || commandInFlight) return
                val previous = autoReconnectJob
                previous?.cancel()
                scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    previous?.cancelAndJoin()
                    var attempts = 0
                    while (attempts < cfg.reconnectRetryLimit && isActive &&
                        commandCounter.get() == expectedCommandId && !isUserInitiatedStop && !commandInFlight
                    ) {
                        if (!isNetworkValidated()) {
                            LogRepository.w("[VpnService] Auto-reconnect waiting for network...")
                            delay(3000.milliseconds)
                            continue
                        }
                        delay((cfg.reconnectSecs * 1000L).coerceAtLeast(2000L).milliseconds)
                        if (commandCounter.get() != expectedCommandId || isUserInitiatedStop || commandInFlight) return@launch
                        val cur = ConnectionController.status.value
                        if (cur != ConnectionStatus.ERROR && cur != ConnectionStatus.FAILED) break
                        attempts++
                        LogRepository.i("[VpnService] Auto-reconnect attempt $attempts/${cfg.reconnectRetryLimit} from $cur")
                        try {
                            getController().start()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            LogRepository.e("[VpnService] Auto-reconnect start failed: ${e.javaClass.simpleName}")
                        }
                        delay(5000.milliseconds)
                    }
                    if (commandCounter.get() == expectedCommandId && attempts >= cfg.reconnectRetryLimit) {
                        LogRepository.e("[VpnService] Auto-reconnect limit reached")
                    }
                }.also { autoReconnectJob = it }
            }
            reconnectJob.start()
        } else if (status == ConnectionStatus.RUNNING || status == ConnectionStatus.STOPPED) {
            synchronized(commandCounter) {
                // Keep the cancelled job reference until a replacement/stop joins it; clearing it here could let a
                // just-finished controller.start() outlive the stop command that follows this status update.
                autoReconnectJob?.cancel()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (!commandInFlight && startupJob?.isActive == true) {
                    LogRepository.i("[VpnService] duplicate start received while attempt ${activeAttemptId.get()} is already bringing the tunnel up -> keeping that attempt")
                    if (!showInitialNotification()) return START_NOT_STICKY
                } else {
                    commandInFlight = true
                    val commandId = issueCommand(userStop = false)
                    if (!showInitialNotification()) {
                        commandInFlight = false
                        return START_NOT_STICKY
                    }
                    startAfterPendingReconnects(commandId)
                }
            }
            ACTION_RESTART -> {
                commandInFlight = true
                if (!showInitialNotification()) {
                    commandInFlight = false
                    return START_NOT_STICKY
                }
                restartTunnel(issueCommand(userStop = false))
            }
            ACTION_STOP -> {
                commandInFlight = true
                showInitialNotification()
                stopVpnService(issueCommand(userStop = true))
            }
            ACTION_SWITCH_HEV -> {
                if (!showInitialNotification()) {
                    ConnectionController.reportEngineSwitchResult(intent.getLongExtra("requestId", 0L), false)
                    return START_NOT_STICKY
                }
                val host = intent.getStringExtra("host") ?: "127.0.0.1"
                val port = intent.getIntExtra("port", Bridge.psiphonProxyPort.value ?: 0)
                val requestId = intent.getLongExtra("requestId", 0L)
                if (port in 1..65_535) {
                    scope.launch {
                        val switched = try {
                            engineSwitchMutex.withLock { switchHevInternal(host, port) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            LogRepository.e("[VpnService] Engine switch failed (${e.javaClass.simpleName})")
                            false
                        }
                        ConnectionController.reportEngineSwitchResult(requestId, switched)
                    }
                } else {
                    LogRepository.e("[VpnService] Ignoring SWITCH_HEV without a valid SDK-confirmed SOCKS port")
                    ConnectionController.reportEngineSwitchResult(requestId, false)
                }
            }
            else -> {
                if (isUserInitiatedStop && intent != null) {
                    stopSelf()
                } else if (intent == null) {
                    // Always-on VPN / reboot: the system started us without an action — bring the
                    // tunnel up on our own so "always-on" really means always-on.
                    LogRepository.i("[VpnService] System-initiated start (always-on VPN) → connecting")
                    commandInFlight = true
                    val commandId = issueCommand(userStop = false)
                    if (!showInitialNotification()) {
                        commandInFlight = false
                        return START_NOT_STICKY
                    }
                    startAfterPendingReconnects(commandId)
                } else {
                    LogRepository.i("[VpnService] Ignored unexpected action ${intent.action}")
                }
            }
        }
        return if (intent == null) START_STICKY else START_NOT_STICKY
    }

    override fun onRevoke() {
        super.onRevoke()
        val revokedStatus = ConnectionController.status.value
        val hadTun = vpnInterface != null
        val revokeCommandId = issueCommand(userStop = false)
        LogRepository.w(
            "[VpnService] Android called onRevoke (the callback gives no cause); status=$revokedStatus " +
                "tunPresent=$hadTun command=$revokeCommandId ${revokeNetworkSnapshot()}",
        )
        val config = CrashGuard.guard("read config on revoke") { AetherConfigRepository.getInstance(getSettings(PlatformContext(this))).config.value }
        val attemptId = activeAttemptId.getAndSet(0)
        val (reconnectToCancel, startupToCancel) = synchronized(commandCounter) {
            val reconnect = autoReconnectJob
            autoReconnectJob = null
            reconnect?.cancel()
            val startup = startupJob
            startup?.cancel()
            reconnect to startup
        }
        stopStatsJob()
        // The dashboard stops saying "connected" this instant, whatever the core does next: without a TUN there is no VPN.
        ConnectionController.markStoppedForUi()
        Bridge.tunActive.value = false
        // Hand the live objects over and tear them down off the main thread (onRevoke runs on it; a blocking
        // wait here used to freeze the UI). A newer command supersedes this asynchronous revoke cleanup.
        val engine = hevEngine
        val bridge = socksBridge
        val bridgeOwnerToken = socksBridgeOwnerToken
        val descriptor = vpnInterface
        // Keep the engine reference until it has drained: a quick reconnect must see the old native-loop owner and
        // wait for it, rather than starting a second loop after this asynchronous cleanup was superseded.
        socksBridge = null
        socksBridgeOwnerToken = null
        vpnInterface = null
        activeTunnelEngine = null
        lastHevUpstream = null
        lastBridgeUpstream = null
        CrashGuard.scope.launch {
            val startupDrained = withTimeoutOrNull(3_000) {
                reconnectToCancel?.cancelAndJoin()
                startupToCancel?.cancelAndJoin()
                true
            } == true
            if (!startupDrained) LogRepository.w("[VpnService] revoke cleanup reached its startup-job wait bound; attempt ids still fence late work")
            val drained = engineSwitchMutex.withLock {
                if (commandCounter.get() != revokeCommandId && hevEngine !== engine) {
                    false
                } else {
                    val stopped = awaitHevLoopStopped(engine, "Android VPN revoke")
                    if (stopped && hevEngine === engine) hevEngine = null
                    stopped
                }
            }
            if (!drained) {
                LogRepository.w("[VpnService] revoke cleanup left the previous HEV loop owned; a replacement will wait for it")
            }
            try {
                if ((bridge != null || bridgeOwnerToken != null) && !SocksTunBridgeOwner.stop(bridge, bridgeOwnerToken)) {
                    LogRepository.w("[VpnService] SOCKS/TUN bridge did not drain within its shutdown bound after revoke; replacement starts remain fenced")
                }
            } finally {
                runCatching { descriptor?.close() }
            }
            if (commandCounter.get() == revokeCommandId) {
                runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
            } else {
                LogRepository.i("[VpnService] revoke cleanup left the wake lock untouched for newer command ${commandCounter.get()}")
            }
            if (descriptor != null) LogRepository.i("[Tun] [attempt=$attemptId] Closed (revoked)")
            if (config == null || config.connectionMode != ConnectionMode.PROXY_ONLY) {
                val stopOwnedSession = stateMutex.withLock {
                    if (commandCounter.get() != revokeCommandId) {
                        false
                    } else {
                        runCatching { withTimeoutOrNull(12_000) { getController().stop() } }
                            .onFailure { LogRepository.e("[VpnService] controller stop after revoke failed: ${it.javaClass.simpleName}") }
                        true
                    }
                }
                if (!stopOwnedSession) {
                    LogRepository.i("[VpnService] revoke teardown superseded by command ${commandCounter.get()} -> leaving the newer session alone")
                    return@launch
                }
                if (ConnectionController.status.value != ConnectionStatus.STOPPED) {
                    LogRepository.w("[VpnService] controller did not reach STOPPED after the revoke -> marking the session stopped for the UI")
                    ConnectionController.markStoppedForUi()
                }
            } else {
                LogRepository.i("[VpnService] Revoked but keeping core alive for Proxy Mode")
            }
            withContext(Dispatchers.Main) {
                if (commandCounter.get() != revokeCommandId) {
                    LogRepository.i("[VpnService] revoke cleanup superseded -> not stopping the service")
                    return@withContext
                }
                leaveForeground()
                runCatching { stopSelf() }
            }
        }
    }

    /** Android does not include a revocation reason; record only the active network state observable at callback time. */
    private fun revokeNetworkSnapshot(): String {
        return try {
            val cm = getSystemService(ConnectivityManager::class.java) ?: return "network snapshot unavailable"
            val network = cm.activeNetwork ?: return "no active network"
            val caps = cm.getNetworkCapabilities(network) ?: return "active network has no capabilities"
            val transports = buildList {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("wifi")
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cellular")
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ethernet")
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("vpn")
            }.ifEmpty { listOf("other") }
            "activeTransports=${transports.joinToString("+")}, internet=${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)}, " +
                "validated=${caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)}"
        } catch (e: Exception) {
            "network snapshot unavailable (${e.javaClass.simpleName})"
        }
    }

    /** Start only after any older reconnect/start coroutine has unwound; a newer command makes this continuation stale. */
    private fun startAfterPendingReconnects(commandId: Long) {
        val (reconnectToCancel, startupToCancel) = synchronized(commandCounter) {
            if (commandCounter.get() != commandId || isUserInitiatedStop) return
            val reconnect = autoReconnectJob
            autoReconnectJob = null
            reconnect?.cancel()
            val startup = startupJob
            startup?.cancel()
            reconnect to startup
        }
        scope.launch {
            reconnectToCancel?.cancelAndJoin()
            startupToCancel?.cancelAndJoin()
            synchronized(commandCounter) {
                if (commandCounter.get() != commandId || isUserInitiatedStop) return@launch
                commandInFlight = false
                val current = ConnectionController.status.value
                val reattach = vpnInterface == null &&
                    (current == ConnectionStatus.RUNNING || current == ConnectionStatus.TUN_ACTIVE)
                startAttempt(commandId, reattach = reattach)
            }
        }
    }

    /**
     * Raises the TUN and its engine, then the core. With [reattach] the core is already running (RUNNING arrived while
     * the interface was gone: a revoke, a destroyed service) and only the TUN is put back in front of it.
     */
    private fun startAttempt(commandId: Long, reattach: Boolean = false) {
        val startupToCancel = synchronized(commandCounter) {
            if (commandCounter.get() != commandId || isUserInitiatedStop) return
            // One bring-up at a time: retain the exact prior job and join it before the replacement touches TUN/core
            // state. Command issuance uses the same monitor, so a stale reconnect can never cancel a newer start.
            startupJob.also { it?.cancel() }
        }
        val newStartupJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            startupToCancel?.cancelAndJoin()
            if (commandCounter.get() != commandId || isUserInitiatedStop) return@launch
            // The status collector may have dropped the foreground state (STOPPED) between the start command and
            // this attempt; never raise a TUN if Android refuses the required foreground state.
            if (!ensureForeground()) {
                LogRepository.e("[VpnService] refusing to raise a TUN without foreground-service ownership")
                synchronized(commandCounter) {
                    if (commandCounter.get() == commandId) {
                        commandInFlight = false
                        runCatching { stopSelf() }
                    }
                }
                return@launch
            }

            val currentStatus = ConnectionController.status.value
            if (!reattach && vpnInterface != null) {
                when (currentStatus) {
                    ConnectionStatus.RUNNING,
                    ConnectionStatus.TUN_ACTIVE,
                    ConnectionStatus.VALIDATING,
                    ConnectionStatus.STARTING,
                    ConnectionStatus.DATAPLANE_VALIDATED,
                    ConnectionStatus.SOCKS_READY,
                    -> return@launch
                    ConnectionStatus.RECONNECTING,
                    ConnectionStatus.ERROR,
                    ConnectionStatus.FAILED,
                    -> {
                        if (commandCounter.get() == commandId && !isUserInitiatedStop) {
                            LogRepository.i("[VpnService] reusing the existing TUN while restarting the core from $currentStatus")
                            try {
                                getController().start()
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (error: Exception) {
                                LogRepository.e("[VpnService] core reconnect on the existing TUN failed: ${error.javaClass.simpleName}")
                            }
                        }
                        return@launch
                    }
                    else -> Unit
                }
            }

            val attemptId = stateMutex.withLock {
                if (commandCounter.get() != commandId) return@launch
                val current = ConnectionController.status.value
                if (!reattach && (current == ConnectionStatus.RUNNING || current == ConnectionStatus.VALIDATING)) return@launch

                val id = System.currentTimeMillis()
                activeAttemptId.set(id)
                id
            }

            runCatching { wakeLock?.acquire(4 * 60 * 60 * 1000L) }.onFailure { LogRepository.w("[VpnService] wakeLock acquire failed: ${it.javaClass.simpleName}") }

            val bridgeOwnerToken = SocksTunBridgeOwnerToken(
                serviceInstanceId = instanceId,
                commandId = commandId,
                attemptId = attemptId,
                ownerGeneration = bridgeOwnerSeq.incrementAndGet(),
            )
            try {
                val previousBridge = socksBridge
                val previousBridgeToken = socksBridgeOwnerToken
                if (!SocksTunBridgeOwner.stopBeforeNewAttempt(previousBridge, previousBridgeToken, bridgeOwnerToken)) {
                    throw IllegalStateException("Previous SOCKS/TUN bridge did not drain; refusing to overlap bridge workers")
                }
                if (socksBridge === previousBridge) {
                    socksBridge = null
                    socksBridgeOwnerToken = null
                }

                val config = AetherConfigRepository.getInstance(getSettings(PlatformContext(this@AetherVpnService))).config.value

                routingEngine = RoutingEngine(config.routingRules)
                startAdBlockLists(config.adBlockEnabled)

                val splitEnforcementNeeded = !config.wholeDeviceRouting && (config.blockedPackages.isNotEmpty() || config.routingRules.any { it.mode == RoutingMode.BLOCK || it.mode == RoutingMode.DIRECT })
                val effectiveEngine = if (
                    config.tunnelEngine == TunnelEngine.HEV_TUN2SOCKS && splitEnforcementNeeded
                ) {
                    LogRepository.i("[VpnService] Effective engine=SOCKS_TUN_BRIDGE reason=split enforcement needs per-UID and per-domain BLOCK and DIRECT")
                    TunnelEngine.SOCKS_TUN_BRIDGE
                } else {
                    if (config.wholeDeviceRouting && config.tunnelEngine == TunnelEngine.HEV_TUN2SOCKS) {
                        LogRepository.i("[VpnService] Effective engine=HEV_TUN2SOCKS reason=whole-device stays on the fast native engine; BLOCK and DIRECT rules (incl. the Iran list) are enforced by the core's routing file")
                    } else {
                        LogRepository.i("[VpnService] Effective engine=${config.tunnelEngine} reason=configured engine kept")
                    }
                    config.tunnelEngine
                }
                activeTunnelEngine = effectiveEngine

                if (!establishVpnTun(attemptId, effectiveEngine)) throw IllegalStateException("TUN establishment failed")
                ensureCurrentAttempt(attemptId)
                val descriptor = vpnInterface ?: throw IllegalStateException("TUN descriptor unavailable")

                if (effectiveEngine == TunnelEngine.HEV_TUN2SOCKS) {
                    if (!HevTun2SocksNative.isAvailable) throw IllegalStateException("HEV Native library not available")

                    val hevSettings = HevEngineSettings(
                        logLevel = config.hevLogLevel,
                        connectTimeoutMs = config.hevConnectTimeoutMs,
                        readWriteTimeoutMs = config.hevReadWriteTimeoutMs,
                        maxSessionCount = config.hevMaxSessionCount,
                        mapdnsCacheSize = config.hevMapdnsCacheSize
                    )
                    LogRepository.i(
                        "[VpnService] HEV settings: log=${hevSettings.logLevel} connectTimeout=${hevSettings.connectTimeoutMs}ms " +
                                "rwTimeout=${hevSettings.readWriteTimeoutMs}ms maxSessions=${if (hevSettings.maxSessionCount == 0) "unlimited" else hevSettings.maxSessionCount.toString()} mapdnsCache=${hevSettings.mapdnsCacheSize} udp=${config.hevUdpMode}"
                    )

                    val (hevHost, hevPort) = resolveEffectiveSocks(config, ActiveProxyProvider.psiphonProxyUrl)
                    val startResult = startHevEngine(
                        descriptor = descriptor,
                        config = config,
                        socksHost = hevHost,
                        socksPort = hevPort,
                        attemptId = attemptId,
                        commandId = commandId,
                        settings = hevSettings,
                    )
                    if (!startResult.started) throw IllegalStateException("HEV engine failed to start mtu=${config.mtu}")
                    if (activeAttemptId.get() != attemptId || commandCounter.get() != commandId) {
                        discardStaleTunResources(attemptId, descriptor, engine = startResult.engine)
                        throw IllegalStateException("Connection attempt invalidated while HEV was starting")
                    }
                } else {
                    val psiphonUrl = ActiveProxyProvider.psiphonProxyUrl
                    val (bridgeHost, bridgePort) = resolveEffectiveSocks(config, psiphonUrl)
                    val newBridge = SocksTunBridge(
                        vpnService = this@AetherVpnService,
                        tunDescriptor = descriptor,
                        socksHost = bridgeHost,
                        socksPort = bridgePort,
                        mtu = tunMtuFor(config),
                        blockedPackagesProvider = { val cfg = AetherConfigRepository.getInstance(getSettings(PlatformContext(this@AetherVpnService))).config.value
                            if (cfg.wholeDeviceRouting) emptySet() else cfg.blockedPackages },
                        routingEngine = routingEngine!!
                    )
                    socksBridge = newBridge
                    socksBridgeOwnerToken = bridgeOwnerToken
                    val started = SocksTunBridgeOwner.start(newBridge, bridgeOwnerToken) {
                        activeAttemptId.get() == attemptId &&
                            commandCounter.get() == commandId &&
                            vpnInterface === descriptor &&
                            !isUserInitiatedStop
                    }
                    if (!started) {
                        if (activeAttemptId.get() != attemptId || commandCounter.get() != commandId) {
                            discardStaleTunResources(
                                attemptId,
                                descriptor,
                                bridge = newBridge,
                                bridgeOwnerToken = bridgeOwnerToken,
                            )
                            throw IllegalStateException("Connection attempt invalidated while the SOCKS bridge was starting")
                        }
                        throw IllegalStateException("Previous SOCKS/TUN bridge did not drain; refusing to overlap bridge workers")
                    }
                    if (activeAttemptId.get() != attemptId || commandCounter.get() != commandId) {
                        discardStaleTunResources(
                            attemptId,
                            descriptor,
                            bridge = newBridge,
                            bridgeOwnerToken = bridgeOwnerToken,
                        )
                        throw IllegalStateException("Connection attempt invalidated while the SOCKS bridge was starting")
                    }
                    lastBridgeUpstream = "$bridgeHost:$bridgePort"
                }

                ensureCurrentAttempt(attemptId)
                // The engine is live in front of the core: from here the TUN counts as active for the dashboard.
                Bridge.tunActive.value = true
                if (activeAttemptId.get() != attemptId) {
                    Bridge.tunActive.value = false
                    throw IllegalStateException("Connection attempt invalidated while enabling the tunnel")
                }
                if (!reattach) {
                    getController().start()
                    // The session is up (or already recovering from a network blip that landed on the last
                    // millisecond of the connect); anything else is a failed start. RECONNECTING counts as up:
                    // its TUN is what the recovery resumes, and tearing it down here killed a core that was
                    // already answering (1.18.0 log: rollback right after "keeping the direct WG link").
                    val afterStart = ConnectionController.status.value
                    if (afterStart != ConnectionStatus.RUNNING && afterStart != ConnectionStatus.RECONNECTING) {
                        throw IllegalStateException("Core failed to start (status $afterStart)")
                    }
                }
                ensureCurrentAttempt(attemptId)

                val torUrl = ActiveProxyProvider.torProxyUrl
                val torChainPending = ConnectionController.torChaining
                if (torChainPending) {
                    LogRepository.i("[VpnService] Tor chain pending, deferring tunnel-active signal until Tor is ready")
                } else if (torUrl != null) {
                    val torProbePort = torUrl.substringAfterLast(":").toIntOrNull() ?: 3081
                    runCatching {
                        val domainCode = probeCoreSocks5("127.0.0.1", torProbePort, domainTarget = "www.cloudflare.com", ipLiteralTarget = null)
                        val ipCode = probeCoreSocks5("127.0.0.1", torProbePort, domainTarget = null, ipLiteralTarget = "1.1.1.1")
                        LogRepository.i("[VpnService] Tor proxy probe: domain-reply=$domainCode ip-literal-reply=$ipCode (0x00=granted)")
                    }.onFailure {
                        LogRepository.e("[VpnService] Tor proxy probe failed (${it.javaClass.simpleName})")
                    }
                    LogRepository.i("[VpnService] VPN tunnel active via local Tor proxy")
                } else {
                    val socksPort = ConnectionController.sessionSocksPort(config.socksPort.toIntOrNull() ?: 1819)
                    runCatching {
                        val sessionSocksHost = ConnectionController.sessionSocksHost(config.socksHost)
                        val domainCode = probeCoreSocks5(sessionSocksHost, socksPort, domainTarget = "www.cloudflare.com", ipLiteralTarget = null)
                        val ipCode = probeCoreSocks5(sessionSocksHost, socksPort, domainTarget = null, ipLiteralTarget = "1.1.1.1")
                        LogRepository.i("[VpnService] Core proxy probe: domain-reply=$domainCode ip-literal-reply=$ipCode (0x00=granted)")
                    }.onFailure {
                        // Informational (how the engine's SOCKS answers a domain and an IP literal): in Psiphon-only mode
                        // there is no core on this port at all, so the probe is refused (1.17.2 logged it as an error).
                        LogRepository.w("[VpnService] Core proxy probe did not answer (${it.javaClass.simpleName})")
                    }
                    LogRepository.i("[VpnService] VPN tunnel active")
                }
                wasEverRunning = true
                startStatsJob()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                if (activeAttemptId.get() == attemptId && commandCounter.get() == commandId) {
                    rollback(attemptId, commandId, throwable.localizedMessage ?: "Startup failed")
                }
            }
        }
        val accepted = synchronized(commandCounter) {
            if (commandCounter.get() == commandId && !isUserInitiatedStop) {
                startupJob = newStartupJob
                true
            } else {
                false
            }
        }
        if (accepted) newStartupJob.start() else newStartupJob.cancel()
    }

    private data class HevEngineStartResult(
        val started: Boolean,
        val engine: HevTun2SocksEngine?,
    )

    /** Stop and drain any previous native loop before claiming the process-wide HEV API for this attempt. */
    private suspend fun startHevEngine(
        descriptor: ParcelFileDescriptor,
        config: AetherConfig,
        socksHost: String,
        socksPort: Int,
        attemptId: Long,
        commandId: Long,
        settings: HevEngineSettings,
    ): HevEngineStartResult = engineSwitchMutex.withLock {
        fun ownsAttempt(): Boolean = activeAttemptId.get() == attemptId &&
            commandCounter.get() == commandId && vpnInterface === descriptor &&
            activeTunnelEngine == TunnelEngine.HEV_TUN2SOCKS

        val mayStart = stateMutex.withLock { ownsAttempt() }
        if (!mayStart) return@withLock HevEngineStartResult(false, null)

        val previous = hevEngine
        if (previous != null) {
            if (!awaitHevLoopStopped(previous, "HEV startup attempt $attemptId")) {
                return@withLock HevEngineStartResult(false, previous)
            }
            stateMutex.withLock {
                if (hevEngine === previous) hevEngine = null
            }
        }

        val engine = HevTun2SocksEngine()
        val installed = stateMutex.withLock {
            if (ownsAttempt() && hevEngine == null) {
                hevEngine = engine
                true
            } else {
                false
            }
        }
        if (!installed) return@withLock HevEngineStartResult(false, null)

        val started = engine.start(
            tunPfd = descriptor,
            socksAddress = socksHost,
            socksPort = socksPort,
            mtu = tunMtuFor(config),
            attemptId = attemptId,
            settings = settings,
            udpMode = config.hevUdpMode,
        )
        val stillOwned = stateMutex.withLock {
            if (started && ownsAttempt() && hevEngine === engine) {
                lastHevUpstream = "$socksHost:$socksPort"
                true
            } else {
                false
            }
        }
        if (stillOwned) return@withLock HevEngineStartResult(true, engine)

        val drained = awaitHevLoopStopped(engine, "HEV startup rollback for attempt $attemptId")
        if (drained) {
            stateMutex.withLock {
                if (hevEngine === engine) hevEngine = null
            }
        }
        HevEngineStartResult(false, engine)
    }

    private suspend fun discardStaleTunResources(
        attemptId: Long,
        descriptor: ParcelFileDescriptor,
        engine: HevTun2SocksEngine? = null,
        bridge: SocksTunBridge? = null,
        bridgeOwnerToken: SocksTunBridgeOwnerToken? = null,
    ) {
        engine?.let {
            val stopped = awaitHevLoopStopped(it, "stale attempt $attemptId")
            if (stopped && hevEngine === it) hevEngine = null
        }
        bridge?.let {
            val drained = SocksTunBridgeOwner.stop(it, bridgeOwnerToken)
            if (!drained) {
                LogRepository.w("[VpnService] SOCKS/TUN bridge did not drain for stale attempt $attemptId; replacement starts remain fenced")
            } else if (socksBridge === it) {
                socksBridge = null
                socksBridgeOwnerToken = null
            }
        }
        if (vpnInterface === descriptor) vpnInterface = null
        runCatching { descriptor.close() }
        LogRepository.i("[VpnService] discarded late TUN resources from stale attempt $attemptId")
    }

    private fun ensureCurrentAttempt(attemptId: Long) {
        if (activeAttemptId.get() != attemptId) throw IllegalStateException("Connection attempt invalidated")
    }

    /** IPv4 stays in the benchmark range; the pure policy orders dual-stack attempts before any IPv4-only fallback. */
    /** Whether the established TUN carries an IPv6 address (false after an IPv4-only fallback). */
    @Volatile
    private var tunHasIpv6 = false

    /** Kernel-level Iran bypass (API 33+): excludes every Iranian network from the TUN through the reflective
     * `excludeRoute(IpPrefix)`; returns how many were excluded, 0 when this device has no such method. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun excludeIranRoutesReflectively(builder: android.net.VpnService.Builder, networks: List<String>): Int {
        var excluded = 0
        runCatching {
            val excludeRoute = builder.javaClass.getMethod("excludeRoute", IpPrefix::class.java)
            for (cidr in networks) {
                val parts = cidr.split('/')
                if (parts.size != 2) continue
                val prefix = parts[1].toIntOrNull() ?: continue
                excludeRoute.invoke(builder, IpPrefix(InetAddress.getByName(parts[0]), prefix))
                excluded++
            }
        }.onFailure {
            excluded = 0
            LogRepository.w("[Tun] Iran bypass: excludeRoute unavailable on this device (${it.javaClass.simpleName}); relying on the core's IP rules")
        }
        return excluded
    }

    /**
     * Makes the ad-block list ready for this session. Loads the saved copy at once, and downloads a fresh one in the
     * background when it is missing or older than a week. A failed download keeps the saved copy and is logged.
     */
    private fun startAdBlockLists(enabled: Boolean) {
        AdBlockLists.setEnabled(enabled)
        if (!enabled) return
        val appContext = applicationContext
        Thread({
            try {
                val loaded = AdBlockLists.loadFromDisk(appContext)
                LogRepository.i("[AdBlock] saved list loaded: $loaded blocked domains", "AdBlock")
                if (AdBlockLists.isStale(appContext)) {
                    AdBlockLists.refresh(appContext).onFailure {
                        LogRepository.w("[AdBlock] list download failed: ${it.javaClass.simpleName}", "AdBlock")
                    }
                }
            } catch (t: Throwable) {
                LogRepository.w("[AdBlock] list setup failed: ${t.javaClass.simpleName}", "AdBlock")
            }
        }, "aetherst-adblock-list").apply { isDaemon = true }.start()
    }

    /** Per-app routing for the TUN: whole-device, bypass-default with a tunneled list, or all-bypass. Iranian
     * apps always stay on the real interface (curated list + custom list + auto-detected `ir.*`). */
    private fun applyAppRouting(builder: android.net.VpnService.Builder, config: AetherConfig) {
        val iranPackages = IranBypass.packages(config) { asset ->
            runCatching { assets.open(asset).bufferedReader().use { it.readText() } }.getOrNull()
        }
        // Automatic layer: every installed app whose package starts with `ir.` (the Iranian reverse-domain
        // prefix) leaves the tunnel as well, so an Iranian app the curated list has never heard of is not
        // routed through the VPN until someone adds it by hand.
        val autoPackages: Set<String> = if (IranBypass.isAppsEnabled(config) && config.iranBypassAutoApps) runCatching {
            val pm = packageManager
            val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                    pm.getInstalledApplications(0)
            }
            installed.map { it.packageName }.filter { IranBypass.isAutoIranPackage(it, packageName) }.toSet()
        }.getOrDefault(emptySet()) else emptySet()
        val iranPackagesAll = iranPackages + autoPackages
        fun disallowIranApps() {
            var disallowed = 0
            for (pkg in iranPackagesAll) {
                if (pkg == packageName) continue
                try {
                    builder.addDisallowedApplication(pkg)
                    disallowed++
                } catch (_: PackageManager.NameNotFoundException) {
                } catch (e: Exception) {
                    LogRepository.w("[Tun] Skipping an Iran-bypass app (${e.javaClass.simpleName})")
                }
            }
            if (disallowed > 0) LogRepository.i("[Tun] Iran bypass: $disallowed Iranian apps use the real interface (curated list + custom ${iranPackages.size}, ir.* auto ${autoPackages.size}; ${iranPackagesAll.size - disallowed} of them not installed)")
        }

        /** Split "bypass-default" mode: the user picked apps to tunnel - Iranian apps are dropped from that list so they stay on the real interface. */
        fun tunneledWithoutIran(pkgs: Set<String>): Set<String> {
            val dropped = pkgs.filter { it != packageName && (it in iranPackagesAll || (config.iranBypassAutoApps && IranBypass.isAutoIranPackage(it, packageName))) }.toSet()
            if (dropped.isNotEmpty()) LogRepository.i("[Tun] Iran bypass: ${dropped.size} Iranian app(s) removed from the tunneled list -> they use the real interface")
            return pkgs - dropped
        }

        if (config.wholeDeviceRouting) {
            try {
                builder.addDisallowedApplication(packageName)
            } catch (e: Exception) {
                LogRepository.w("[Tun] Failed to disallow self: ${e.javaClass.simpleName}")
            }
            runCatching { disallowIranApps() }.onFailure { LogRepository.w("[Tun] Iran bypass: app exclusion skipped: ${it.javaClass.simpleName}") }
            LogRepository.i("[Tun] Whole-device: tunneling all apps except Iranian ones, split lists ignored")
        } else {
            if (config.tunneledPackages.isNotEmpty()) {
                var added = 0
                (if (IranBypass.isAppsEnabled(config)) tunneledWithoutIran(config.tunneledPackages) + config.blockedPackages else config.tunneledPackages + config.blockedPackages)
                    .asSequence()
                    .filterNot { it == packageName }
                    .forEach { pkg ->
                        try {
                            builder.addAllowedApplication(pkg)
                            added++
                        } catch (_: PackageManager.NameNotFoundException) {
                            LogRepository.w("[Tun] Ignoring uninstalled package: $pkg")
                        } catch (e: Exception) {
                            LogRepository.w("[Tun] Skipping a package from VPN routing (${e.javaClass.simpleName})")
                        }
                    }
                LogRepository.i("[Tun] Bypass-default: $added apps tunneled, rest bypass (allowed mode)")
            } else {
                try {
                    builder.addDisallowedApplication(packageName)
                } catch (e: Exception) {
                    LogRepository.w("[Tun] Failed to disallow self: ${e.javaClass.simpleName}")
                }
                try {
                    val pm = packageManager
                    val allPkgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
                    } else {
                        @Suppress("DEPRECATION")
                            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    }
                    var disallowed = 0
                    for (app in allPkgs) {
                        val pkg = app.packageName
                        if (pkg == packageName) continue
                        if (config.blockedPackages.contains(pkg)) continue
                        try {
                            builder.addDisallowedApplication(pkg)
                            disallowed++
                        } catch (_: PackageManager.NameNotFoundException) {
                        } catch (e: Exception) {
                            LogRepository.w("[Tun] Skipping an app exclusion (${e.javaClass.simpleName})")
                        }
                    }
                    LogRepository.i("[Tun] Bypass-default: 0 tunneled, $disallowed apps bypassed (all bypass)")
                } catch (e: Exception) {
                    LogRepository.w("[Tun] Failed to enumerate apps for all-bypass: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    private fun establishVpnTun(attemptId: Long, engine: TunnelEngine): Boolean = runCatching {
        val cfgForMtu = AetherConfigRepository.getInstance(getSettings(PlatformContext(this))).config.value
        val effectiveMtu = tunMtuFor(cfgForMtu)
        val config = AetherConfigRepository.getInstance(getSettings(PlatformContext(this))).config.value
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        var established: ParcelFileDescriptor? = null
        var lastError: Throwable? = null

        for (stack in TunStackPolicy.candidates) {
            if (!TunStackPolicy.mayEstablish(stack, config.ipv6Leak)) {
                LogRepository.w("[Tun] [attempt=$attemptId] Skipping IPv4-only fallback because IPv6 leak protection requires a dual-stack TUN")
                continue
            }
            try {
                val builder = Builder()
                    .addAddress("198.18.0.1", 24)
                    .addRoute("0.0.0.0", 0)
                    .setMtu(effectiveMtu)
                    .setSession("AetherST Tunnel")
                    .setConfigureIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), pendingFlags))
                stack.ipv6?.let { builder.addAddress(it, stack.ipv6Prefix) }

                if (engine == TunnelEngine.HEV_TUN2SOCKS) {
                    builder.addDnsServer(HevTun2SocksConfig.MAP_DNS_ADDRESS)
                } else {
                    builder.addDnsServer("1.1.1.1")
                    builder.addDnsServer("8.8.8.8")
                    if (stack.ipv6 != null) {
                        builder.addDnsServer("2606:4700:4700::1111")
                        builder.addDnsServer("2001:4860:4860::8888")
                    }
                }

                // Leak protection is only satisfied when the full IPv6 route is installed. Do not swallow
                // addRoute failures: reject this stack and try the alternate dual-stack address instead.
                if (config.ipv6Leak) builder.addRoute("::", 0)

                // Iran bypass layer 2 is an optional accelerator: where the device's VpnService.Builder exposes
                // excludeRoute(IpPrefix) the Iranian networks stay out of the TUN at the kernel level. That
                // method only became public in Android 13 - 1.15.0 called it directly, on older phones it threw
                // NoSuchMethodError inside every TUN candidate, so all three candidates were rejected and nothing
                // connected. It is now resolved by reflection inside a helper that older devices never enter,
                // and any failure is swallowed: the core's [direct] IP rules send the same traffic out through
                // the real interface on every device.
                val iranNetworks = IranBypass.networks(config) { asset ->
                    runCatching { assets.open(asset).bufferedReader().use { it.readText() } }.getOrNull()
                }
                if (iranNetworks.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val excluded = excludeIranRoutesReflectively(builder, iranNetworks)
                    if (excluded > 0) LogRepository.i("[Tun] Iran bypass: $excluded Iranian networks excluded from the TUN")
                    else LogRepository.i("[Tun] Iran bypass: kernel-level route exclusion unavailable; Iranian networks go direct through the core's IP rules")
                }
                applyAppRouting(builder, config)

                val pfd = builder.establish()
                if (pfd == null) {
                    val prep = VpnService.prepare(this@AetherVpnService)
                    if (prep != null) {
                        LogRepository.e("[Tun] [attempt=$attemptId] Failed: VPN consent is required (establish returned null, mtu=$effectiveMtu engine=$engine)")
                        return@runCatching false
                    }
                    lastError = IllegalStateException("builder.establish() returned null for ${stack.label}")
                    LogRepository.w("[Tun] [attempt=$attemptId] TUN stack ${stack.label} returned null from establish mtu=$effectiveMtu engine=$engine; trying the next permitted stack")
                    continue
                }
                established = pfd
                tunHasIpv6 = stack.ipv6 != null
                LogRepository.i("[Tun] [attempt=$attemptId] Established mtu=$effectiveMtu engine=$engine stack=${stack.label} ipv6RouteRequested=${config.ipv6Leak}")
                break
            } catch (e: Throwable) {
                lastError = e
                // The exception text and VPN consent state were never logged, so a refusal could not be told apart.
                val msg = e.message.orEmpty().take(160)
                val consent = if (runCatching { VpnService.prepare(this@AetherVpnService) != null }.getOrDefault(false)) "missing" else "present"
                LogRepository.w("[Tun] [attempt=$attemptId] TUN stack ${stack.label} rejected by system (${e.javaClass.simpleName}: $msg; VPN consent $consent)")
            }
        }

        val descriptor = established ?: run {
            val cause = lastError?.javaClass?.simpleName ?: "all permitted TUN address candidates were unavailable"
            val protection = if (config.ipv6Leak) "IPv6 leak protection requires dual-stack; " else ""
            LogRepository.e("[Tun] [attempt=$attemptId] Failed: $protection$cause (no TUN established, mtu=$effectiveMtu engine=$engine)")
            return@runCatching false
        }
        if (activeAttemptId.get() != attemptId) {
            runCatching { descriptor.close() }
            LogRepository.i("[Tun] [attempt=$attemptId] Descriptor established after the attempt was revoked/superseded -> closed")
            return@runCatching false
        }
        vpnInterface = descriptor
        hasPublishedUnderlyingNetwork = false
        refreshUnderlyingNetworkBinding("TUN established")
        if (activeAttemptId.get() != attemptId) {
            if (vpnInterface === descriptor) vpnInterface = null
            runCatching { descriptor.close() }
            LogRepository.i("[Tun] [attempt=$attemptId] Descriptor lost ownership during attach -> closed")
            return@runCatching false
        }

        true
    }.getOrElse {
        LogRepository.e("[Tun] [attempt=$attemptId] Failed (${it.javaClass.simpleName})")
        false
    }

    private suspend fun rollback(attemptId: Long, commandId: Long, reason: String) {
        if (activeAttemptId.get() != attemptId) {
            LogRepository.i("[VpnService] stale rollback for attempt $attemptId ignored; active attempt is ${activeAttemptId.get()}")
            return
        }
        LogRepository.e("[VpnService] Rollback: $reason")
        val status = ConnectionController.status.value
        val pauseOnly = !isUserInitiatedStop &&
                (status == ConnectionStatus.RECONNECTING || status == ConnectionStatus.DATAPLANE_VALIDATED || status == ConnectionStatus.SOCKS_READY)
        if (!cleanupResources(attemptId, expectedCommandId = commandId)) return
        if (wasEverRunning && !isUserInitiatedStop && commandCounter.get() == commandId) {
            showDisconnectionAlert(reason)
        }
        if (!pauseOnly) {
            // A newer connect may arrive as cleanup suspends. Serialize the controller stop with attempt creation so
            // a stale rollback cannot release the new attempt's core (the old rollback/null-runner failure path).
            stateMutex.withLock {
                if (commandCounter.get() != commandId || activeAttemptId.get() != attemptId) {
                    LogRepository.i("[VpnService] rollback stop skipped: attempt $attemptId was superseded")
                    return@withLock
                }
                runCatching { getController().stop() }.onFailure {
                    LogRepository.e("[VpnService] controller stop during rollback failed: ${it.javaClass.simpleName}")
                }
                activeAttemptId.compareAndSet(attemptId, 0L)
            }
        }
    }

    private fun stopVpnService(commandId: Long) {
        Bridge.tunActive.value = false
        // Capture both jobs synchronously with command ownership. A queued reconnect must finish before teardown;
        // otherwise it could start a core after cleanup had already returned.
        val (reconnectToCancel, startupToCancel) = synchronized(commandCounter) {
            val reconnect = autoReconnectJob
            autoReconnectJob = null
            reconnect?.cancel()
            val startup = startupJob
            startup?.cancel()
            reconnect to startup
        }
        scope.launch {
            try {
                reconnectToCancel?.cancelAndJoin()
                startupToCancel?.cancelAndJoin()
                val attemptId = activeAttemptId.get()
                if (!cleanupResources(attemptId, forceTeardown = true, expectedCommandId = commandId)) return@launch

                val stopped = stateMutex.withLock {
                    if (commandCounter.get() != commandId) return@withLock false
                    runCatching { getController().stop() }.onFailure {
                        LogRepository.e("[VpnService] Controller stop failed: ${it.javaClass.simpleName}")
                    }
                    true
                }
                if (!stopped || commandCounter.get() != commandId) return@launch

                // Give a quick re-connect (settings change, double tap) a chance to arrive while the service
                // is still alive: the new start then reuses this instance instead of racing its teardown.
                delay(1_200)
                withContext(Dispatchers.Main) {
                    if (isActive && commandCounter.get() == commandId) {
                        commandInFlight = false
                        leaveForeground(force = true)
                        stopSelf()
                    } else {
                        LogRepository.i("[VpnService] stop superseded by a newer command (${commandCounter.get()} != $commandId) -> not stopping the service")
                    }
                }
            } finally {
                if (commandCounter.get() == commandId) commandInFlight = false
            }
        }
    }

    private fun restartTunnel(commandId: Long) {
        val (reconnectToCancel, startupToCancel) = synchronized(commandCounter) {
            val reconnect = autoReconnectJob
            autoReconnectJob = null
            reconnect?.cancel()
            val startup = startupJob
            startup?.cancel()
            reconnect to startup
        }
        scope.launch {
            try {
                reconnectToCancel?.cancelAndJoin()
                startupToCancel?.cancelAndJoin()
                val attemptId = activeAttemptId.get()
                if (!cleanupResources(attemptId, forceTeardown = true, expectedCommandId = commandId)) return@launch

                val stopped = stateMutex.withLock {
                    if (commandCounter.get() != commandId) return@withLock false
                    runCatching { getController().stop() }.onFailure {
                        LogRepository.e("[VpnService] Controller stop failed during restart: ${it.javaClass.simpleName}")
                    }
                    true
                }
                if (!stopped || commandCounter.get() != commandId || isUserInitiatedStop) {
                    LogRepository.i("[VpnService] restart superseded (command ${commandCounter.get()}) -> not starting")
                    return@launch
                }
                // The service never leaves the foreground across a restart: the new attempt keeps the same
                // foreground state, so no stopForeground()/startForeground() pair can race a system deadline.
                startAttempt(commandId)
            } finally {
                if (commandCounter.get() == commandId) commandInFlight = false
            }
        }
    }

    private suspend fun awaitHevLoopStopped(engine: HevTun2SocksEngine?, reason: String): Boolean {
        if (engine == null) return true
        val stopped = engine.stopAndAwait()
        if (!stopped) {
            LogRepository.e("[VpnService] HEV event loop did not drain within 3000ms during $reason; refusing to overlap it with a replacement")
        }
        return stopped
    }

    private suspend fun cleanupResources(
        attemptId: Long,
        forceTeardown: Boolean = false,
        expectedCommandId: Long? = null,
    ): Boolean = engineSwitchMutex.withLock {
        stateMutex.withLock stateLock@{
            if (expectedCommandId != null && commandCounter.get() != expectedCommandId) {
                LogRepository.i("[VpnService] resource cleanup skipped: command $expectedCommandId was superseded by ${commandCounter.get()}")
                return@stateLock false
            }
            if (!forceTeardown && activeAttemptId.get() != attemptId) {
                LogRepository.i("[VpnService] resource cleanup for stale attempt $attemptId skipped (active=${activeAttemptId.get()})")
                return@stateLock false
            }
            val status = ConnectionController.status.value
            val pauseOnly = !forceTeardown && !isUserInitiatedStop &&
                    (status == ConnectionStatus.RECONNECTING || status == ConnectionStatus.DATAPLANE_VALIDATED || status == ConnectionStatus.SOCKS_READY)
            Bridge.tunActive.value = false
            stopStatsJob()
            if (pauseOnly) {
                LogRepository.i("[VpnService] Reconnect in progress; retaining TUN resources (native HEV pause is unavailable)")
                hevEngine?.suspendStatsPolling()
            } else {
                val engine = hevEngine
                if (awaitHevLoopStopped(engine, "TUN resource cleanup") && hevEngine === engine) {
                    hevEngine = null
                }
                val bridge = socksBridge
                val bridgeOwnerToken = socksBridgeOwnerToken
                if (bridge != null || bridgeOwnerToken != null) {
                    val drained = SocksTunBridgeOwner.stop(bridge, bridgeOwnerToken)
                    if (!drained) {
                        LogRepository.w("[VpnService] SOCKS/TUN bridge did not drain within its shutdown bound; replacement starts remain fenced")
                    } else if (socksBridge === bridge) {
                        socksBridge = null
                        socksBridgeOwnerToken = null
                    }
                }
                closeVpnInterface(attemptId)
                activeTunnelEngine = null
                lastHevUpstream = null
                lastBridgeUpstream = null
                DnsMap.clear()
            }
            runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
            if (forceTeardown) activeAttemptId.compareAndSet(attemptId, 0L)
            true
        }
    }

    private suspend fun handleTunLifecycle(status: ConnectionStatus) {
        when (status) {
            ConnectionStatus.RECONNECTING -> {
                if (!wasEverRunning) return
                stopStatsJob()
                hevEngine?.suspendStatsPolling()
                LogRepository.i("[VpnService] RECONNECTING: TUN resources retained; waiting for core recovery")
            }
            ConnectionStatus.DATAPLANE_VALIDATED, ConnectionStatus.SOCKS_READY -> {
                if (!wasEverRunning) return
                stopStatsJob()
                hevEngine?.suspendStatsPolling()
            }
            ConnectionStatus.RUNNING, ConnectionStatus.TUN_ACTIVE -> {
                // The core runs but the interface is gone (a START_STICKY restart after the process was killed, a
                // destroyed service, a revoked TUN): put it back in front of the core. Nothing else shows "connected".
                if (vpnInterface == null && !isUserInitiatedStop && !commandInFlight && startupJob?.isActive != true) {
                    val mode = CrashGuard.guard("read mode") {
                        AetherConfigRepository.getInstance(getSettings(PlatformContext(this))).config.value.connectionMode
                    }
                    if (mode == ConnectionMode.TUNNEL) {
                        LogRepository.w("[VpnService] RUNNING without a TUN -> putting the interface back in front of the core")
                        startAttempt(commandCounter.get(), reattach = true)
                        return
                    }
                }
                if (!wasEverRunning) return
                val psiphonUrl = ActiveProxyProvider.psiphonProxyUrl
                val cfg = AetherConfigRepository.getInstance(getSettings(PlatformContext(this@AetherVpnService))).config.value
                val (targetHost, targetPort) = resolveEffectiveSocks(cfg, psiphonUrl)
                val target = "$targetHost:$targetPort"
                when (activeTunnelEngine) {
                    TunnelEngine.HEV_TUN2SOCKS -> {
                        if (lastHevUpstream != target && hevEngine != null && vpnInterface != null) {
                            LogRepository.i("[VpnService] restarting HEV for the selected chain")
                            stopStatsJob()
                            // Share the same stop-and-drain path as explicit switches. The former fixed 400ms delay
                            // could start another native loop while the old one still owned the process-wide JNI API.
                            val switched = engineSwitchMutex.withLock { switchHevInternal(targetHost, targetPort) }
                            if (!switched) LogRepository.w("[VpnService] HEV chain change remains pending; the previous loop was not replaced")
                            if (statsJob == null && hevEngine?.state?.value == HevTun2SocksEngine.State.RUNNING) {
                                startStatsJob()
                            }
                        } else {
                            hevEngine?.resumeStatsPolling()
                            if (statsJob == null) startStatsJob()
                            if (lastHevUpstream == null) lastHevUpstream = target
                        }
                    }
                    TunnelEngine.SOCKS_TUN_BRIDGE -> {
                        if (lastBridgeUpstream != target && socksBridge != null) {
                            LogRepository.i("[VpnService] switching SocksTunBridge for the selected chain mtu=${cfg.mtu}")
                            socksBridge?.updateUpstream(targetHost, targetPort)
                            lastBridgeUpstream = target
                            if (statsJob == null) startStatsJob()
                        } else {
                            if (lastBridgeUpstream == null) lastBridgeUpstream = target
                            if (statsJob == null) startStatsJob()
                        }
                    }
                    else -> {
                        if (statsJob == null) startStatsJob()
                    }
                }
                DnsMap.clear()
                routingEngine?.clearCache()
            }
            ConnectionStatus.ERROR, ConnectionStatus.FAILED -> {
                if (!wasEverRunning) return
                stopStatsJob()
                hevEngine?.suspendStatsPolling()
            }
            else -> {}
        }
    }

    private suspend fun switchHevInternal(host: String, port: Int): Boolean {
        val target = "$host:$port"
        if (ConnectionController.chainViaMux() && !Bridge.lastResortActive.value) {
            val muxPort = ConnectionController.sessionSocksPort(port)
            val normalizedHost = host.removeSurrounding("[", "]").lowercase()
            val isLocalHost = normalizedHost in setOf("127.0.0.1", "localhost", "::1", "0.0.0.0")
            if (!ConnectionStartPolicy.isSafeRequiredMuxTarget(muxPort, port, isLocalHost)) {
                LogRepository.e("[VpnService] refusing engine switch while the selected chain requires the fail-closed mux")
                return false
            }
            if (lastHevUpstream == target || lastBridgeUpstream == target) {
                LogRepository.i("[VpnService] chain change already uses the active fail-closed mux; the engine keeps its upstream")
                return true
            }
            LogRepository.i("[VpnService] retargeting the tunnel engine to the active fail-closed mux")
        }
        if (activeTunnelEngine == TunnelEngine.SOCKS_TUN_BRIDGE) {
            if (lastBridgeUpstream == target) return true
            val bridge = socksBridge ?: return false
            if (vpnInterface == null) return false
            LogRepository.i("[VpnService] Switching SocksTunBridge")
            bridge.updateUpstream(host, port)
            lastBridgeUpstream = target
            DnsMap.clear()
            routingEngine?.clearCache()
            if (ActiveProxyProvider.torProxyUrl != null && target == ActiveProxyProvider.torProxyUrl?.substringAfter("socks5://")) {
                LogRepository.i("[VpnService] VPN tunnel active after engine switch")
            }
            return true
        }
        if (lastHevUpstream == target) return true
        val oldEngine = hevEngine ?: return false
        val serviceAttempt = activeAttemptId.get()
        val serviceCommand = commandCounter.get()
        if (serviceAttempt == 0L || vpnInterface == null) return false
        LogRepository.i("[VpnService] Switching HEV upstream")
        stopStatsJob()
        val descriptor = stateMutex.withLock {
            if (hevEngine !== oldEngine || vpnInterface == null || activeAttemptId.get() != serviceAttempt || commandCounter.get() != serviceCommand) {
                null
            } else {
                oldEngine.requestStop()
                vpnInterface
            }
        } ?: return false
        if (!oldEngine.stopAndAwait()) {
            LogRepository.e("[VpnService] Previous HEV event loop did not stop; refusing to start another native engine")
            return false
        }
        if (vpnInterface !== descriptor || activeAttemptId.get() != serviceAttempt || commandCounter.get() != serviceCommand) {
            LogRepository.i("[VpnService] engine switch was superseded while the previous engine stopped")
            return false
        }
        val cfg = AetherConfigRepository.getInstance(getSettings(PlatformContext(this@AetherVpnService))).config.value
        val previousEndpoint = lastHevUpstream
        val hevSettings = HevEngineSettings(
            logLevel = cfg.hevLogLevel,
            connectTimeoutMs = cfg.hevConnectTimeoutMs,
            readWriteTimeoutMs = cfg.hevReadWriteTimeoutMs,
            maxSessionCount = cfg.hevMaxSessionCount,
            mapdnsCacheSize = cfg.hevMapdnsCacheSize
        )
        val newEngine = HevTun2SocksEngine()
        val mayStartNew = stateMutex.withLock {
            if (vpnInterface !== descriptor || activeAttemptId.get() != serviceAttempt || commandCounter.get() != serviceCommand ||
                activeTunnelEngine != TunnelEngine.HEV_TUN2SOCKS || hevEngine !== oldEngine
            ) {
                false
            } else {
                hevEngine = newEngine
                true
            }
        }
        if (!mayStartNew) return false
        val started = newEngine.start(descriptor, host, port, tunMtuFor(cfg), serviceAttempt, hevSettings, cfg.hevUdpMode)
        if (started) {
            val committed = stateMutex.withLock {
                if (vpnInterface !== descriptor || activeAttemptId.get() != serviceAttempt || commandCounter.get() != serviceCommand ||
                    activeTunnelEngine != TunnelEngine.HEV_TUN2SOCKS || hevEngine !== newEngine
                ) {
                    false
                } else {
                    lastHevUpstream = target
                    true
                }
            }
            if (committed) {
                LogRepository.i("[VpnService] HEV switched mtu=${cfg.mtu}")
                DnsMap.clear()
                routingEngine?.clearCache()
                if (statsJob == null) startStatsJob()
                if (ActiveProxyProvider.torProxyUrl != null && target == ActiveProxyProvider.torProxyUrl?.substringAfter("socks5://")) {
                    val torVerify = runCatching { probeCoreSocks5(host, port, domainTarget = null, ipLiteralTarget = "1.1.1.1") }.getOrDefault(-1)
                    if (torVerify == 0) {
                        LogRepository.i("[VpnService] VPN tunnel active after engine switch")
                    } else {
                        LogRepository.e("[VpnService] Tor switch verification failed (reply=$torVerify)")
                    }
                }
                return true
            }
            newEngine.requestStop()
        } else {
            newEngine.requestStop()
        }
        if (!newEngine.stopAndAwait()) {
            LogRepository.e("[VpnService] Failed HEV event loop did not stop; refusing to overlap it with a rollback engine")
            return false
        }
        val mayRollback = stateMutex.withLock {
            if (vpnInterface !== descriptor || activeAttemptId.get() != serviceAttempt || commandCounter.get() != serviceCommand ||
                activeTunnelEngine != TunnelEngine.HEV_TUN2SOCKS || hevEngine !== newEngine
            ) {
                false
            } else {
                true
            }
        }
        if (!mayRollback) {
            LogRepository.i("[VpnService] HEV switch was superseded; not restoring onto a stale TUN")
            return false
        }
        LogRepository.e("[VpnService] HEV switch failed; restoring the previous upstream before returning")
        val oldSeparator = previousEndpoint?.lastIndexOf(':') ?: -1
        val previousHost = if (oldSeparator > 0) {
            previousEndpoint!!.substring(0, oldSeparator)
        } else {
            ConnectionController.sessionSocksHost(cfg.socksHost)
        }
        val previousPort = if (oldSeparator > 0) previousEndpoint!!.substring(oldSeparator + 1).toIntOrNull() else null
        val rollbackPort = previousPort?.takeIf { it in 1..65_535 }
            ?: ConnectionController.sessionSocksPort(cfg.socksPort.toIntOrNull() ?: 1819)
        val rollback = HevTun2SocksEngine()
        val mayStartRollback = stateMutex.withLock {
            if (vpnInterface !== descriptor || activeAttemptId.get() != serviceAttempt || commandCounter.get() != serviceCommand ||
                activeTunnelEngine != TunnelEngine.HEV_TUN2SOCKS || hevEngine !== newEngine
            ) {
                false
            } else {
                hevEngine = rollback
                true
            }
        }
        if (!mayStartRollback) return false
        val rollbackStarted = rollback.start(
            descriptor,
            previousHost,
            rollbackPort,
            tunMtuFor(cfg),
            serviceAttempt,
            hevSettings,
            cfg.hevUdpMode,
        )
        val restored = rollbackStarted && stateMutex.withLock {
            if (vpnInterface !== descriptor || activeAttemptId.get() != serviceAttempt || commandCounter.get() != serviceCommand ||
                activeTunnelEngine != TunnelEngine.HEV_TUN2SOCKS || hevEngine !== rollback
            ) {
                false
            } else {
                lastHevUpstream = "$previousHost:$rollbackPort"
                true
            }
        }
        if (restored) {
            LogRepository.w("[VpnService] Previous HEV upstream restored")
            DnsMap.clear()
            routingEngine?.clearCache()
            if (statsJob == null) startStatsJob()
        } else {
            rollback.stopAndAwait()
            LogRepository.e("[VpnService] Could not restore the previous HEV engine")
        }
        return false
    }

    /**
     * The TUN's MTU for this protocol. The MTU probe's figure is the path MTU minus one tunnel header (60): right
     * for WireGuard or MASQUE alone. GOOL is WireGuard inside WireGuard: every packet pays two tunnel headers
     * (60 + 60) and, when the outer edge is reached over IPv6, a 40-byte outer IP header — with the one-layer
     * figure every full-size packet was bigger than the path and never arrived whole (1.18.7 device log: GOOL,
     * mtu 1350 on a 1410 path, 800 ms HTTP round-trips beside 134 ms pings, "10 MB consumed, 1 MB arrives").
     */
    private fun tunMtuFor(cfg: AetherConfig): Int {
        val base = cfg.mtu.coerceIn(576, 9000)
        return if (cfg.protocol == io.github.immaghzbad.aetherst.shared.model.AetherProtocol.GOOL) (base - 80).coerceAtLeast(1100) else base
    }

    private fun resolveEffectiveSocks(config: io.github.immaghzbad.aetherst.shared.model.AetherConfig, psiphonUrl: String?): Pair<String, Int> {
        val livePsiphonPort = localSocksPort(psiphonUrl) ?: localSocksPort(ActiveProxyProvider.psiphonProxyUrl)
        // The service can raise its engine before Psiphon starts; that configured port is only a bootstrap target.
        // Once the SDK reports its listener, the reported port always wins (including an OS-selected port after conflict).
        val psiphonBootstrapPort = config.psiphonSocksPort.toIntOrNull()?.takeIf { it in 1..65_535 } ?: 3_080
        val psiphonPort = livePsiphonPort ?: Bridge.psiphonProxyPort.value ?: psiphonBootstrapPort
        val configuredCorePort = config.socksPort.toIntOrNull() ?: 1819
        if (Bridge.lastResortActive.value) return "127.0.0.1" to psiphonPort
        // With the mux armed the engine never leaves the user port: the mux routes each flow to the chain or the core
        // by destination (Psiphon or Tor as the chain), and a chain change is not an engine restart (which dropped
        // every open flow).
        if (ConnectionController.chainViaMux()) {
            return ConnectionController.sessionSocksHost(config.socksHost) to ConnectionController.sessionSocksPort(configuredCorePort)
        }
        val torPort = localSocksPort(ActiveProxyProvider.torProxyUrl)
        if (torPort != null) return "127.0.0.1" to torPort
        if (livePsiphonPort != null || config.psiphonOnly) return "127.0.0.1" to psiphonPort
        return config.socksHost to ConnectionController.sessionSocksPort(configuredCorePort)
    }

    /** Accept only a local SOCKS URL from a running provider; do not infer the port from a `3080` substring. */
    private fun localSocksPort(proxyUrl: String?): Int? {
        if (proxyUrl.isNullOrBlank()) return null
        val uri = runCatching { java.net.URI(proxyUrl) }.getOrNull() ?: return null
        if (uri.scheme !in setOf("socks", "socks5") || uri.host?.lowercase() !in setOf("127.0.0.1", "localhost")) return null
        return uri.port.takeIf { it in 1..65_535 }
    }

    private fun closeVpnInterface(attemptId: Long) {
        Bridge.tunActive.value = false
        vpnInterface?.let {
            runCatching { it.close() }
            vpnInterface = null
            LogRepository.i("[Tun] [attempt=$attemptId] Closed")
        }
    }

    private fun startStatsJob() {
        statsJob?.cancel()
        // Every connection attempt is accounted from zero (see logDataAccounting).
        dataBaselineTx = -1L
        dataBaselineRx = -1L
        dataLogTick = 0L
        statsJob = scope.launch {
            while (isActive) {
                delay(1000.milliseconds)
                updateTraffic()
            }
        }
    }

    private fun stopStatsJob() {
        statsJob?.cancel()
        statsJob = null
    }

    /** Per-UID socket-byte baseline when the TUN came up; it is not a device-wide or tunnel-overhead counter. */
    private var dataBaselineTx = -1L
    private var dataBaselineRx = -1L
    private var dataLogTick = 0L
    private var dataTunTx = 0L
    private var dataTunRx = 0L

    /**
     * Side-by-side TUN-engine and Android per-UID socket counters (every 30 s, tag [Data]). UID traffic can include
     * core, probe, and SDK sockets that are outside the TUN counters; the difference is not a measurement of tunnel
     * headers, retransmits, or protocol overhead. These counters alone cannot attribute the observed gap.
     */
    private fun logDataAccounting() {
        val tx = TrafficStats.getUidTxBytes(android.os.Process.myUid())
        val rx = TrafficStats.getUidRxBytes(android.os.Process.myUid())
        if (tx == TrafficStats.UNSUPPORTED.toLong() || rx == TrafficStats.UNSUPPORTED.toLong()) return
        if (dataBaselineTx < 0) {
            dataBaselineTx = tx
            dataBaselineRx = rx
            return
        }
        dataLogTick++
        if (dataLogTick % 30 != 0L) return
        val uidTx = tx - dataBaselineTx
        val uidRx = rx - dataBaselineRx
        val tunTx = dataTunTx
        val tunRx = dataTunRx
        // This comparison is useful for spotting a gap, not for claiming its source or calling it overhead.
        val ratio = if (tunRx > 0) String.format(java.util.Locale.US, "%.2f", uidRx.toDouble() / tunRx.toDouble()) else "n/a"
        LogRepository.i("[Data] since connect: TUN tx ${tunTx / 1024} KB, rx ${tunRx / 1024} KB; app UID TrafficStats tx ${uidTx / 1024} KB, rx ${uidRx / 1024} KB (UID rx / TUN rx = $ratio)")
    }

    private fun updateTraffic() {
        if (activeTunnelEngine == TunnelEngine.HEV_TUN2SOCKS) {
            hevEngine?.stats?.value?.let {
                dataTunTx = it.txBytes
                dataTunRx = it.rxBytes
                getController().setTraffic(it.txBytes, it.rxBytes)
            }
        } else {
            socksBridge?.getStats()?.let {
                dataTunTx = it.txBytes
                dataTunRx = it.rxBytes
                getController().setTraffic(it.txBytes, it.rxBytes)
                logPeriodicTraffic("[VpnService] TUN stats (Bridge): txBytes=${it.txBytes} rxBytes=${it.rxBytes}")
            }
        }
        logDataAccounting()
    }

    private var trafficLogTick = 0L

    private fun logPeriodicTraffic(message: String) {
        trafficLogTick++
        if (trafficLogTick % 5 == 0L) LogRepository.i(message)
    }

    private fun probeCoreSocks5(socksHost: String, socksPort: Int, domainTarget: String?, ipLiteralTarget: String?): Int {
        val socket = Socket()
        val isLoopback = socksHost == "127.0.0.1" || socksHost == "::1" || socksHost == "localhost"
        if (!isLoopback) {
            if (!protect(socket)) {
                LogRepository.w("[VpnService] probe socket protection failed")
            }
        }
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(socksHost, socksPort), 3000)
            socket.soTimeout = 6000
            val ins = socket.getInputStream()
            val out = socket.getOutputStream()

            out.write(byteArrayOf(5, 1, 0))
            out.flush()
            val method = ByteArray(2)
            if (!fillStream(ins, method)) return -255
            if (method[0] != 5.toByte() || method[1] != 0.toByte()) return -254

            val addrPart: ByteArray = if (domainTarget != null) {
                val d = domainTarget.toByteArray()
                val buf = ByteArray(1 + d.size)
                buf[0] = d.size.toByte()
                System.arraycopy(d, 0, buf, 1, d.size)
                buf
            } else {
                InetAddress.getByName(requireNotNull(ipLiteralTarget)).address
            }
            val atyp: Byte = if (domainTarget != null) 3 else 1

            val req = ByteArray(5 + addrPart.size + 2)
            req[0] = 5
            req[1] = 1
            req[2] = 0
            req[3] = atyp
            System.arraycopy(addrPart, 0, req, 4, addrPart.size)
            req[4 + addrPart.size] = (80 shr 8).toByte()
            req[5 + addrPart.size] = 80.toByte()
            out.write(req)
            out.flush()

            val hdr = ByteArray(4)
            if (!fillStream(ins, hdr)) return -253
            when (hdr[3].toInt() and 0xFF) {
                1 -> if (!fillStream(ins, ByteArray(6))) return -252
                4 -> if (!fillStream(ins, ByteArray(18))) return -252
                3 -> {
                    val len = ins.read()
                    if (len <= 0 || !fillStream(ins, ByteArray(len + 2))) return -252
                }
            }
            return hdr[1].toInt() and 0xFF
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun fillStream(ins: InputStream, buffer: ByteArray): Boolean {
        var offset = 0
        while (offset < buffer.size) {
            val n = ins.read(buffer, offset, buffer.size - offset)
            if (n <= 0) return false
            offset += n
        }
        return true
    }

    /**
     * True once startForeground() succeeded and no stopForeground() ran since. The system holds every
     * startForegroundService() call against us until the service is in the foreground for it; a stopForeground()
     * that lands after a new start leaves the service "not foreground" while the system still expects it to be,
     * and Android kills the app with ForegroundServiceDidNotStartInTimeException (1.15.1, the stop-then-connect race).
     */
    @Volatile private var inForeground = false
    /** True from the moment a restart/stop command arrives until its teardown has decided whether a start follows. */
    @Volatile private var commandInFlight = false

    /**
     * Re-asserts the foreground state for an attempt that is already running inside this service (reattach,
     * auto-reconnect, restart). A refused re-assert must abort tunnel bring-up: a VPN session cannot safely outlive
     * the foreground-service requirement that owns it.
     */
    private fun ensureForeground(): Boolean {
        if (inForeground) return true
        try {
            val notification = buildNotification("Connecting...")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            inForeground = true
            LogRepository.i("[VpnService] foreground state re-asserted for the running attempt")
            return true
        } catch (e: Exception) {
            LogRepository.w("[VpnService] foreground re-assert refused: ${e.javaClass.simpleName}")
            return false
        }
    }

    private fun showInitialNotification(): Boolean {
        val text = when (ConnectionController.status.value) {
            ConnectionStatus.RUNNING, ConnectionStatus.TUN_ACTIVE -> "VPN connected"
            ConnectionStatus.RECONNECTING -> "Reconnecting..."
            ConnectionStatus.STOPPING -> "Disconnecting..."
            ConnectionStatus.ERROR, ConnectionStatus.FAILED -> "Connection error"
            else -> "Connecting..."
        }
        try {
            val notification = buildNotification(text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            inForeground = true
            return true
        } catch (e: Exception) {
            inForeground = false
            LogRepository.w("[VpnService] startForeground failed: ${e.javaClass.simpleName}")
            try { stopSelf() } catch (_: Exception) {}
            return false
        }
    }

    /**
     * Leaves the foreground only when no start is pending; a stop that races a new connect must never win.
     * [force] is for the final decision of a stop command itself, which already knows no newer command exists.
     */
    private fun leaveForeground(force: Boolean = false) {
        if (!force && (commandInFlight || startupJob?.isActive == true)) {
            LogRepository.i("[VpnService] a connect is in flight -> keeping the foreground state")
            return
        }
        inForeground = false
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    private fun updateNotification() {
        val status = ConnectionController.status.value
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (status == ConnectionStatus.STOPPED) {
            leaveForeground()
            if (!inForeground) manager.cancel(NOTIFICATION_ID)
            return
        }
        val text = when (status) {
            ConnectionStatus.RUNNING, ConnectionStatus.TUN_ACTIVE -> linkNoticeText(Bridge.linkNotice.value) ?: "VPN connected"
            ConnectionStatus.STARTING, ConnectionStatus.VALIDATING, ConnectionStatus.DATAPLANE_VALIDATED, ConnectionStatus.SOCKS_READY -> "Connecting..."
            ConnectionStatus.RECONNECTING -> "Reconnecting..."
            ConnectionStatus.STOPPING -> "Disconnecting..."
            ConnectionStatus.ERROR, ConnectionStatus.FAILED -> "Connection error"
        }
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    /** The link event in the user's language while it is current (see LinkNotice.isCurrent); null when there is nothing to say. */
    private fun linkNoticeText(n: LinkNotice): String? {
        if (!n.isCurrent()) return null
        val cfg = runCatching { AetherConfigRepository.getInstance(getSettings(PlatformContext(this))).config.value }.getOrNull() ?: return null
        val strings = getEffectiveStrings(cfg.appLanguage)
        return when (n.kind) {
            LinkNoticeKind.SEARCHING -> strings.LINK_NOTICE_SEARCHING
            LinkNoticeKind.REPLACED -> strings.LINK_NOTICE_REPLACED + (n.detail.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
            LinkNoticeKind.BRIDGED -> strings.LINK_NOTICE_BRIDGED
            LinkNoticeKind.NONE_FOUND -> strings.LINK_NOTICE_NONE_FOUND
            LinkNoticeKind.PSIPHON_RETRYING -> strings.LINK_NOTICE_PSIPHON_RETRYING
            LinkNoticeKind.EXIT_LOCAL -> strings.LINK_NOTICE_EXIT_LOCAL
            LinkNoticeKind.NONE -> null
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val stopIntent = PendingIntent.getService(this, 1, Intent(this, AetherVpnService::class.java).apply { action = ACTION_STOP }, flags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AetherST Tunnel")
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_stat_aether)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disconnect", stopIntent)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.O_MR1) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    private fun showDisconnectionAlert(reason: String) {
        try {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val contentIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
            val reconnectIntent = PendingIntent.getService(
                this, 2,
                Intent(this, AetherVpnService::class.java).apply { action = ACTION_START },
                flags
            )

            val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setContentTitle("⚠️ VPN Disconnected")
                .setContentText("Connection lost unexpectedly. Tap to reconnect.")
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("AetherST Tunnel was disconnected unexpectedly.\nReason: $reason\n\nTap 'Reconnect' to restore your secure connection.")
                )
                .setSmallIcon(R.drawable.ic_stat_aether)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .addAction(android.R.drawable.ic_popup_sync, "Reconnect", reconnectIntent)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setColor(0xFFFF3B30.toInt())
                .build()

            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(ALERT_NOTIFICATION_ID, notification)
            LogRepository.i("[VpnService] Disconnection alert notification sent")
        } catch (e: Exception) {
            LogRepository.e("[VpnService] Failed to send disconnection alert: ${e.javaClass.simpleName}")
        }
    }

    private fun createNotificationChannel() {
        val statusChannel = NotificationChannel(CHANNEL_ID, "AetherST Tunnel", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
        }
        val alertChannel = NotificationChannel(ALERT_CHANNEL_ID, "AetherST Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Notifications for route recovery and unexpected disconnections"
            enableVibration(true)
            enableLights(true)
            setShowBadge(true)
        }
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(statusChannel)
        manager.createNotificationChannel(alertChannel)
    }

    override fun onDestroy() {
        autoReconnectJob?.cancel()
        startupJob?.cancel()
        activeAttemptId.getAndSet(0L)
        stopStatsJob()
        val engineToStop = hevEngine
        val bridgeToStop = socksBridge
        val bridgeOwnerToken = socksBridgeOwnerToken
        val descriptorToClose = vpnInterface
        hevEngine = null
        socksBridge = null
        socksBridgeOwnerToken = null
        vpnInterface = null
        activeTunnelEngine = null
        scope.cancel()
        unregisterNetworkMonitor()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        inForeground = false
        manager.cancel(NOTIFICATION_ID)
        manager.cancel(LINK_RECOVERY_NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        Bridge.tunActive.value = false
        // The service is gone, so the TUN and its engine cannot outlive it. Drain the native HEV loop before closing
        // the duplicated descriptor; the process-wide native stop API is not scoped to a service instance.
        val st = ConnectionController.status.value
        val stopOwnedSession = st == ConnectionStatus.RUNNING || st == ConnectionStatus.RECONNECTING ||
            st == ConnectionStatus.VALIDATING || st == ConnectionStatus.STARTING
        if (stopOwnedSession) {
            LogRepository.w("[VpnService] service destroyed while $st -> the session cannot outlive its TUN")
        }
        if (engineToStop != null || bridgeToStop != null || bridgeOwnerToken != null || descriptorToClose != null || stopOwnedSession) {
            CrashGuard.scope.launch {
                engineSwitchMutex.withLock {
                    val drained = awaitHevLoopStopped(engineToStop, "VPN service destruction")
                    if (!drained) LogRepository.w("[VpnService] service destruction left the native HEV owner draining")
                    try {
                        if ((bridgeToStop != null || bridgeOwnerToken != null) &&
                            !SocksTunBridgeOwner.stop(bridgeToStop, bridgeOwnerToken)
                        ) {
                            LogRepository.w("[VpnService] service destruction left SOCKS/TUN bridge workers draining; replacement starts remain fenced")
                        }
                    } finally {
                        runCatching { descriptorToClose?.close() }
                    }
                }
                if (stopOwnedSession) {
                    delay(1_500)
                    if (liveInstance != instanceId) {
                        LogRepository.i("[VpnService] a newer service instance ($liveInstance) owns the session -> leaving the core alone")
                    } else {
                        ConnectionController.markStoppedForUi() // drops "connecting" right away
                        runCatching { withTimeoutOrNull(12_000) { getController().stop() } }
                    }
                }
            }
        }
        if (liveInstance == instanceId) {
            runCatching { (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).bindProcessToNetwork(null) }
            boundUnderlyingNetwork = null
            hasAppliedUnderlyingBinding = false
            hasPublishedUnderlyingNetwork = false
            publishedUnderlyingNetwork = null
        }
        super.onDestroy()
    }
}
