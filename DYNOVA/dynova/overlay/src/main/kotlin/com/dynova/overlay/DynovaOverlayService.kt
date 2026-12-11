package com.dynova.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandPresentation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * DYNOVA v4.0 Engine W2 — Standard Safe-Dock Foreground Overlay Service (`TYPE_APPLICATION_OVERLAY`).
 * Docks the Dynamic Island cleanly 4dp below the status bar when Engine W1 is off, and yields
 * automatically the instant Engine W1 connects.
 */
class DynovaOverlayService : Service() {

    companion object {
        const val CHANNEL_ID = "dynova_overlay_engine"
        const val NOTIFICATION_ID = 2001
        const val ACTION_START = "com.dynova.overlay.ACTION_START"
        const val ACTION_STOP = "com.dynova.overlay.ACTION_STOP"
        const val ACTION_TOGGLE_HIDE = "com.dynova.overlay.ACTION_TOGGLE_HIDE"

        fun startSafely(context: Context): Boolean {
            val appCtx = context.applicationContext
            if (!Settings.canDrawOverlays(appCtx)) return false
            return runCatching {
                val intent = Intent(appCtx, DynovaOverlayService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(appCtx, intent)
                true
            }.getOrDefault(false)
        }

        fun stopSafely(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                appCtx.stopService(Intent(appCtx, DynovaOverlayService::class.java))
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: OverlayWindowController? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        promoteToForeground(hidden = false)

        val coord = DynovaOverlayRuntime.coordinator
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (coord == null || wm == null) {
            shutdownCleanly()
            return
        }

        val ctrl = OverlayWindowController(
            hostContext = this,
            windowManager = wm,
            engine = ActiveOverlayEngine.FLOATING_SAFE,
            windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            windowTitle = "DYNOVA_SafeIsland_V4"
        )
        controller = ctrl

        val initialTarget = OverlayGeometryEngine.resolveTargetEngine(
            islandEnabled = coord.settingsRepository.settings.value.islandEnabled,
            engineMode = coord.settingsRepository.settings.value.overlayEngineMode,
            superEngineConnected = DynovaOverlayRuntime.isSuperWindowUsable(),
            standardOverlayGranted = Settings.canDrawOverlays(this)
        )
        if (initialTarget != ActiveOverlayEngine.FLOATING_SAFE) {
            shutdownCleanly()
            return
        }

        ctrl.attach(coord)
        observeStateUpdates(coord, ctrl)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val coord = DynovaOverlayRuntime.coordinator ?: run {
            shutdownCleanly()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    coord.settingsRepository.update { it.copy(islandEnabled = false) }
                    shutdownCleanly()
                }
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_HIDE -> {
                serviceScope.launch {
                    val nowHidden = !coord.settingsRepository.settings.value.temporarilyHidden
                    coord.settingsRepository.update { it.copy(temporarilyHidden = nowHidden) }
                    promoteToForeground(hidden = nowHidden)
                }
            }
            else -> {
                val target = OverlayGeometryEngine.resolveTargetEngine(
                    islandEnabled = coord.settingsRepository.settings.value.islandEnabled,
                    engineMode = coord.settingsRepository.settings.value.overlayEngineMode,
                    superEngineConnected = DynovaOverlayRuntime.isSuperWindowUsable(),
                    standardOverlayGranted = Settings.canDrawOverlays(this)
                )
                if (target != ActiveOverlayEngine.FLOATING_SAFE) {
                    if (!Settings.canDrawOverlays(this)) {
                        coord.diagnostics.log(
                            subsystem = "Overlay.W2",
                            severity = DiagnosticSeverity.WARNING,
                            messageEn = "Overlay permission revoked; closed Safe Engine window",
                            messageFa = "مجوز نمایش شناور لغو شد؛ پنجره موتور ایمن بسته شد"
                        )
                    }
                    shutdownCleanly()
                    return START_NOT_STICKY
                }
                val ctrl = controller
                if (ctrl != null && !ctrl.isAttached) {
                    ctrl.attach(coord)
                }
            }
        }
        return START_STICKY
    }

    private fun observeStateUpdates(coord: IslandCoordinator, ctrl: OverlayWindowController) {
        serviceScope.launch {
            combine(
                coord.settingsRepository.settings,
                coord.presentation,
                coord.batteryMonitor.isScreenInteractive,
                combine(DynovaOverlayRuntime.superEngineConnected, DynovaOverlayRuntime.superWindowFailed) { connected, failed -> superWindowUsable(connected, failed) },
                coord.replyComposerOpen
            ) { s, pres, screenOn, superOn, replyOpen ->
                SafeTick(s, pres, screenOn, superOn, replyOpen)
            }.collect { tick ->
                val target = OverlayGeometryEngine.resolveTargetEngine(
                    islandEnabled = tick.settings.islandEnabled,
                    engineMode = tick.settings.overlayEngineMode,
                    superEngineConnected = tick.superConnected,
                    standardOverlayGranted = Settings.canDrawOverlays(this@DynovaOverlayService)
                )
                if (target != ActiveOverlayEngine.FLOATING_SAFE) {
                    shutdownCleanly()
                    return@collect
                }
                if (!ctrl.isAttached) {
                    ctrl.attach(coord)
                }
                ctrl.sync(
                    coord = coord,
                    settings = tick.settings,
                    presentation = tick.pres,
                    screenInteractive = tick.screenOn,
                    replyKeyboardWanted = tick.replyOpen
                )
            }
        }
    }

    private data class SafeTick(
        val settings: DynovaSettings,
        val pres: IslandPresentation,
        val screenOn: Boolean,
        val superConnected: Boolean,
        val replyOpen: Boolean
    )

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val coord = DynovaOverlayRuntime.coordinator ?: return
        val ctrl = controller ?: return
        if (ctrl.isAttached) {
            ctrl.invalidateMetricsAndApply(
                coord = coord,
                settings = coord.settingsRepository.settings.value,
                displayState = coord.presentation.value.displayState
            )
        }
    }

    private fun shutdownCleanly() {
        controller?.detach()
        controller = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        controller?.detach()
        controller = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "DYNOVA Safe Overlay Engine",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "Keeps DYNOVA's Safe Floating Overlay active when Super Status-Bar Engine is off."
            setShowBadge(false)
            enableVibration(false)
            enableLights(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    private fun promoteToForeground(hidden: Boolean) {
        val openIntent = DynovaOverlayRuntime.mainActivityIntentFactory?.invoke(this)
        val openPi = openIntent?.let {
            PendingIntent.getActivity(
                this,
                10,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val toggleHidePi = PendingIntent.getService(
            this,
            11,
            Intent(this, DynovaOverlayService::class.java).setAction(ACTION_TOGGLE_HIDE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this,
            12,
            Intent(this, DynovaOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isFa = DynovaOverlayRuntime.coordinator?.settingsRepository?.settings?.value?.language ==
            AppLanguage.PERSIAN
        val statusText = when {
            hidden && isFa -> "داینامیک آیلند موقتاً مخفی است"
            hidden -> "Dynamic Island temporarily hidden"
            isFa -> "موتور ایمن داینامیک آیلند فعال است"
            else -> "Dynamic Island Safe Engine active"
        }

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(DynovaOverlayRuntime.notificationSmallIconRes)
            .setContentTitle("DYNOVA")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .apply { if (openPi != null) setContentIntent(openPi) }
            .addAction(
                Notification.Action.Builder(
                    null,
                    when {
                        hidden && isFa -> "نمایش"
                        hidden -> "Show"
                        isFa -> "مخفی"
                        else -> "Hide"
                    },
                    toggleHidePi
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    null,
                    if (isFa) "توقف" else "Stop",
                    stopPi
                ).build()
            )
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }
}
