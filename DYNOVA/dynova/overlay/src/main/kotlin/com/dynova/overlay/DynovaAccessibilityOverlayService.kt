package com.dynova.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.dynova.core.DynovaSystemActionBridge
import com.dynova.domain.model.DiagnosticSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * DYNOVA v4.0 Engine W1 — Privacy-Pure Super Status-Bar Hardware Overlay (`TYPE_ACCESSIBILITY_OVERLAY`).
 *
 * - Sits natively on AOSP Z-layer 31 above status-bar Clock/Wi-Fi/Battery and fuses at `#000000`
 *   with the physical selfie punch-hole camera.
 * - Subscribes to ZERO accessibility events and sets `canRetrieveWindowContent="false"` — it can
 *   never inspect text, passwords, apps, or screen contents.
 * - Exposes privacy-safe user-invoked global shortcuts via [DynovaSystemActionBridge]: 1-tap Lock
 *   Screen, Take Screenshot, Open Notification Shade, and Quick Settings.
 */
class DynovaAccessibilityOverlayService : AccessibilityService() {

    private var serviceScope: CoroutineScope? = null
    private var controller: OverlayWindowController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        DynovaOverlayRuntime.onSuperEngineConnectionChanged(this, true)

        DynovaSystemActionBridge.attach { action ->
            when (action) {
                DynovaSystemActionBridge.SystemAction.LOCK_SCREEN -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                    } else false
                }
                DynovaSystemActionBridge.SystemAction.TAKE_SCREENSHOT -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
                    } else false
                }
                DynovaSystemActionBridge.SystemAction.EXPAND_NOTIFICATIONS -> {
                    performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                }
                DynovaSystemActionBridge.SystemAction.EXPAND_QUICK_SETTINGS -> {
                    performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                }
            }
        }

        val coord = DynovaOverlayRuntime.coordinator ?: return
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return

        val ctrl = OverlayWindowController(
            hostContext = this,
            windowManager = wm,
            engine = ActiveOverlayEngine.SUPER_STATUS_BAR,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            windowTitle = "DYNOVA_SuperIsland_V4"
        )
        controller = ctrl

        coord.diagnostics.log(
            subsystem = "Overlay.W1",
            severity = DiagnosticSeverity.INFO,
            messageEn = "Super Status-Bar Engine v4 online (camera-cutout fusion + global shortcuts)",
            messageFa = "موتور فوقانی نوار وضعیت v4 فعال شد (ادغام واقعی با دوربین و میانبرهای سیستمی)"
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope

        scope.launch {
            combine(
                coord.settingsRepository.settings,
                coord.presentation,
                coord.batteryMonitor.isScreenInteractive,
                coord.replyComposerOpen,
                DynovaOverlayRuntime.superWindowFailed
            ) { settings, pres, screenOn, replyOpen, superWindowFailed ->
                SuperTick(settings, pres, screenOn, replyOpen, superWindowFailed)
            }.collect { tick ->
                val target = OverlayGeometryEngine.resolveTargetEngine(
                    islandEnabled = tick.settings.islandEnabled,
                    engineMode = tick.settings.overlayEngineMode,
                    superEngineConnected = !tick.superWindowFailed,
                    standardOverlayGranted = runCatching {
                        Settings.canDrawOverlays(this@DynovaAccessibilityOverlayService)
                    }.getOrDefault(false)
                )
                if (target == ActiveOverlayEngine.SUPER_STATUS_BAR) {
                    // Stop fallback W2 immediately if it was running
                    DynovaOverlayService.stopSafely(this@DynovaAccessibilityOverlayService)
                    if (!ctrl.isAttached && !ctrl.attach(coord)) {
                        DynovaOverlayRuntime.reportSuperWindowFailure(this@DynovaAccessibilityOverlayService)
                        return@collect
                    }
                    ctrl.sync(
                        coord = coord,
                        settings = tick.settings,
                        presentation = tick.pres,
                        screenInteractive = tick.screenOn,
                        replyKeyboardWanted = tick.replyOpen
                    )
                } else if (ctrl.isAttached) {
                    ctrl.detach()
                }
            }
        }
    }

    private data class SuperTick(
        val settings: com.dynova.domain.model.DynovaSettings,
        val pres: com.dynova.domain.model.IslandPresentation,
        val screenOn: Boolean,
        val replyOpen: Boolean,
        val superWindowFailed: Boolean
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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Zero accessibility events processed — 100% privacy locked.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        DynovaSystemActionBridge.detach()
        serviceScope?.cancel()
        serviceScope = null
        controller?.detach()
        controller = null
        DynovaOverlayRuntime.onSuperEngineConnectionChanged(this, false)
    }
}
