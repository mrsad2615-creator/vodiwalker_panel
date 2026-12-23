package com.dynova.island

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Build
import android.util.Log
import androidx.core.view.WindowInsetsCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import com.dynova.battery.AndroidBatteryConnectivityMonitor
import com.dynova.core.ArtworkMemoryCache
import com.dynova.core.DeviceCapabilityInspector
import com.dynova.core.HapticEngine
import com.dynova.core.InMemoryDiagnosticsLogger
import com.dynova.core.SystemClockProvider
import com.dynova.data.InstalledAppsRepositoryImpl
import com.dynova.data.NotificationHistoryStore
import com.dynova.data.QuickActionControllerImpl
import com.dynova.data.TimerEngineImpl
import com.dynova.data.LocalTimerCheckpointStore
import com.dynova.data.androidBootCount
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.media.DynovaMediaEngine
import com.dynova.notifications.DynovaNotificationEngine
import com.dynova.notifications.DynovaNotificationListenerService
import com.dynova.overlay.DynovaAccessibilityOverlayService
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.overlay.IslandCoordinator
import com.dynova.permissions.AndroidPermissionRepository
import com.dynova.presentation.DynovaAppDependencies
import com.dynova.presentation.DynovaAppRoot
import com.dynova.settings.DynovaSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Process-scoped application wiring all modular DYNOVA v5.0 Aurora Cinema & Multi-Engine subsystems:
 * - Window Engine W1 (DynovaAccessibilityOverlayService — above Status Bar, Clock & Wi-Fi)
 * - Window Engine W2 (DynovaOverlayService — smart Safe-Dock below Status Bar)
 * - Music Engines M1 + M2 + M3 (MediaSession + Notification Token/Cover + Audio Hardware Guard)
 * - Optical Shield Liquid Glass Renderer (100% solid capsule core + zero screen blur)
 */
class DynovaApplication : Application() {

    lateinit var appDependencies: DynovaAppDependencies
        private set

    internal lateinit var settingsDataStore: DynovaSettingsDataStore
        private set

    internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var batteryMonitor: AndroidBatteryConnectivityMonitor

    override fun onCreate() {
        super.onCreate()

        val clock = SystemClockProvider()
        val diagnostics = InMemoryDiagnosticsLogger(clock)
        val caps = DeviceCapabilityInspector.inspect(this)
        diagnostics.updateHealth {
            it.copy(
                renderEffectSupported = caps.supportsRenderEffect,
                crossWindowBlurSupported = caps.supportsCrossWindowBlur,
                agslShaderSupported = caps.supportsAgslShader,
                isLowRamDevice = caps.isLowRamDevice,
                systemBatterySaverOn = caps.isSystemPowerSave
            )
        }

        val settingsRepo = DynovaSettingsDataStore(this, appScope, clock)
        settingsDataStore = settingsRepo
        val artworkCache = ArtworkMemoryCache(diagnostics = diagnostics)
        val hapticEngine = HapticEngine(this)
        val listenerComponent = ComponentName(this, DynovaNotificationListenerService::class.java)
        val accessibilityComponent = ComponentName(this, DynovaAccessibilityOverlayService::class.java)

        val permissionRepo = AndroidPermissionRepository(
            context = this,
            notificationListenerComponent = listenerComponent,
            accessibilityOverlayComponent = accessibilityComponent,
            isListenerConnectedProvider = { DynovaNotificationListenerService.isConnected }
        )

        val mediaEngine = DynovaMediaEngine(
            context = this,
            listenerComponent = listenerComponent,
            scope = appScope,
            clock = clock,
            settingsRepository = settingsRepo,
            artworkCache = artworkCache,
            hapticEngine = hapticEngine,
            diagnostics = diagnostics
        )

        var volumeSyncCallback: ((Int) -> Unit)? = null
        batteryMonitor = AndroidBatteryConnectivityMonitor(
            context = this,
            scope = appScope,
            clock = clock,
            settingsRepository = settingsRepo,
            diagnostics = diagnostics,
            onHeadphoneRouteChanged = { mediaEngine.notifyHeadphoneEvent() },
            onMediaVolumeChanged = { pct -> volumeSyncCallback?.invoke(pct) }
        ).also { it.start() }

        val historyStore = NotificationHistoryStore(this, appScope)
        val notificationEngine = DynovaNotificationEngine(
            context = this,
            listenerComponent = listenerComponent,
            scope = appScope,
            clock = clock,
            settingsRepository = settingsRepo,
            historyStore = historyStore,
            mediaEngine = mediaEngine,
            artworkCache = artworkCache,
            diagnostics = diagnostics,
            isDeviceLockedProvider = { batteryMonitor.isDeviceLocked.value },
            onPermissionsMightHaveChanged = { permissionRepo.refresh() }
        )
        DynovaNotificationListenerService.registerEngine(notificationEngine)

        val timerEngine = TimerEngineImpl(
            scope = appScope,
            clock = clock,
            settingsRepository = settingsRepo,
            hapticEngine = hapticEngine,
            diagnostics = diagnostics,
            checkpointStore = LocalTimerCheckpointStore(this),
            bootCountProvider = { androidBootCount(this) }
        )

        val quickActions = QuickActionControllerImpl(
            context = this,
            scope = appScope,
            settingsRepository = settingsRepo,
            timerEngine = timerEngine,
            openPlayerCallback = { mediaEngine.openActivePlayerApp() },
            diagnostics = diagnostics
        )

        val coordinator = IslandCoordinator(
            scope = appScope,
            clock = clock,
            settingsRepository = settingsRepo,
            mediaEngine = mediaEngine,
            notificationEngine = notificationEngine,
            timerEngine = timerEngine,
            batteryMonitor = batteryMonitor,
            quickActionController = quickActions,
            artworkCache = artworkCache,
            hapticEngine = hapticEngine,
            diagnostics = diagnostics
        )

        volumeSyncCallback = { pct -> coordinator.syncHardwareVolume(pct) }
        DynovaOverlayRuntime.coordinator = coordinator
        DynovaOverlayRuntime.notificationSmallIconRes = R.drawable.ic_stat_dynova
        DynovaOverlayRuntime.onAccessibilityConnectionListener = { connected ->
            permissionRepo.markAccessibilityOverlayConnected(connected)
        }
        DynovaOverlayRuntime.mainActivityIntentFactory = { ctx ->
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        }

        // Automatically orchestrate seamless W1 <-> W2 handoffs whenever engine mode or master toggle changes
        appScope.launch {
            settingsRepo.initialLoadComplete.await()
            settingsRepo.settings
                .map { it.islandEnabled to it.overlayEngineMode }
                .distinctUntilChanged()
                .collect {
                    DynovaOverlayRuntime.syncEngines(this@DynovaApplication)
                }
        }

        val installedAppsRepo = InstalledAppsRepositoryImpl(this)

        appDependencies = DynovaAppDependencies(
            coordinator = coordinator,
            permissionRepository = permissionRepo,
            installedAppsRepository = installedAppsRepo,
            listenerComponent = listenerComponent,
            accessibilityComponent = accessibilityComponent,
            syncOverlayService = { ctx, _ ->
                DynovaOverlayRuntime.syncEngines(ctx)
            }
        )

        if (permissionRepo.permissions.value.notificationListenerEnabled) {
            mediaEngine.refreshSessions()
        }

        diagnostics.log(
            subsystem = "Core",
            severity = DiagnosticSeverity.INFO,
            messageEn = "DYNOVA v${BuildConfig.VERSION_NAME} Multi-Engine Core online",
            messageFa = "هسته چندموتوره DYNOVA نسخه ${BuildConfig.VERSION_NAME} آماده شد"
        )
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val app = application as DynovaApplication
        val deps = app.appDependencies

        window.decorView.isForceDarkAllowed = false

        // Synchronize active overlay engine once real user DataStore settings have hydrated
        app.appScope.launch {
            withTimeoutOrNull(1_500L) { app.settingsDataStore.initialLoadComplete.await() }
            DynovaOverlayRuntime.syncEngines(this@MainActivity)
        }

        setContent {
            val curSettings = deps.coordinator.settingsRepository.settings.collectAsState().value
            val isLight = curSettings.themeMode == DynovaThemeMode.CRYSTAL_WHITE
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = isLight
                controller.isAppearanceLightNavigationBars = isLight
            }
            DynovaAppRoot(deps = deps)
        }
        scheduleDebugWindowInsetsEvidence()
    }

    /**
     * Read platform-delivered root insets after the edge-to-edge window is attached.
     * This debug-only probe never synthesizes values from the capture fixture and does not
     * install an insets listener or alter Compose's dispatch chain.
     */
    private fun scheduleDebugWindowInsetsEvidence() {
        if (!BuildConfig.DEBUG || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        window.decorView.postDelayed({
            val decor = window.decorView
            val insets = ViewCompat.getRootWindowInsets(decor)
            if (insets == null) {
                Log.e("DYNOVA_INSETS", "rootWindowInsets unavailable; no device inset evidence")
                return@postDelayed
            }
            val statusType = WindowInsetsCompat.Type.statusBars()
            val navigationType = WindowInsetsCompat.Type.navigationBars()
            val barsType = WindowInsetsCompat.Type.systemBars()
            val cutout = insets.displayCutout
            val cutoutRects = org.json.JSONArray()
            cutout?.boundingRects?.forEach { rect ->
                cutoutRects.put(org.json.JSONObject()
                    .put("left", rect.left).put("top", rect.top)
                    .put("right", rect.right).put("bottom", rect.bottom))
            }
            val windowBounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                windowManager.currentWindowMetrics.bounds
            } else {
                android.graphics.Rect(0, 0, decor.width, decor.height)
            }
            val evidence = org.json.JSONObject()
                .put("source", "ViewCompat.getRootWindowInsets")
                .put("apiLevel", Build.VERSION.SDK_INT)
                .put("density", resources.displayMetrics.density.toDouble())
                .put("windowBoundsPx", rectJson(windowBounds))
                .put("decorViewSizePx", org.json.JSONObject()
                    .put("width", decor.width).put("height", decor.height))
                .put("statusBarsPx", insetsJson(insets.getInsetsIgnoringVisibility(statusType)))
                .put("navigationBarsPx", insetsJson(insets.getInsetsIgnoringVisibility(navigationType)))
                .put("systemBarsPx", insetsJson(insets.getInsetsIgnoringVisibility(barsType)))
                .put("visible", org.json.JSONObject()
                    .put("statusBars", insets.isVisible(statusType))
                    .put("navigationBars", insets.isVisible(navigationType)))
                .put("displayCutout", org.json.JSONObject()
                    .put("present", cutoutRects.length() > 0)
                    .put("safeInsetsPx", org.json.JSONObject()
                        .put("left", cutout?.safeInsetLeft ?: 0)
                        .put("top", cutout?.safeInsetTop ?: 0)
                        .put("right", cutout?.safeInsetRight ?: 0)
                        .put("bottom", cutout?.safeInsetBottom ?: 0))
                    .put("boundingRectsPx", cutoutRects))
            Log.i("DYNOVA_INSETS", evidence.toString())
        }, 1_000L)
    }

    private fun insetsJson(value: androidx.core.graphics.Insets) = org.json.JSONObject()
        .put("left", value.left).put("top", value.top)
        .put("right", value.right).put("bottom", value.bottom)

    private fun rectJson(value: android.graphics.Rect) = org.json.JSONObject()
        .put("left", value.left).put("top", value.top)
        .put("right", value.right).put("bottom", value.bottom)
        .put("width", value.width()).put("height", value.height())
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context ?: return
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val app = ctx.applicationContext as? DynovaApplication ?: return
        val pending = goAsync()
        app.appScope.launch {
            try {
                // Wait for persisted DataStore preferences so islandEnabled=false is always respected
                withTimeoutOrNull(2_500L) {
                    app.settingsDataStore.initialLoadComplete.await()
                }
                DynovaOverlayRuntime.syncEngines(app)
            } finally {
                pending.finish()
            }
        }
    }
}
