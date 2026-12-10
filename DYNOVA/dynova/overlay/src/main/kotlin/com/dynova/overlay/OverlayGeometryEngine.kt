package com.dynova.overlay

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import android.view.DisplayCutout
import android.view.WindowInsets
import android.view.WindowManager
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.movieModeActive
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.OverlayEngineMode
import com.dynova.domain.model.StatusBarPlacement
import com.dynova.domain.model.ActiveOverlayEngine
import com.dynova.domain.engine.IslandPlacementEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt


/** Describes observed state, not just a permission toggle. */
enum class StatusBarIntegration { DISABLED, ACCESS_REQUIRED, DISCONNECTED, SAFE_ENGINE_SELECTED, SUPER_WINDOW_FAILED, BELOW_SELECTED, WINDOW_PENDING, ACTIVE }

fun statusBarIntegration(
    islandEnabled: Boolean,
    accessibilityEnabled: Boolean,
    accessibilityConnected: Boolean,
    selectedEngine: OverlayEngineMode,
    placement: StatusBarPlacement,
    attachedEngine: ActiveOverlayEngine,
    superWindowFailed: Boolean = false
): StatusBarIntegration = when {
    !islandEnabled -> StatusBarIntegration.DISABLED
    superWindowFailed -> StatusBarIntegration.SUPER_WINDOW_FAILED
    selectedEngine == OverlayEngineMode.FLOATING_SAFE && attachedEngine == ActiveOverlayEngine.FLOATING_SAFE -> StatusBarIntegration.SAFE_ENGINE_SELECTED
    !accessibilityConnected && !accessibilityEnabled -> StatusBarIntegration.ACCESS_REQUIRED
    !accessibilityConnected -> StatusBarIntegration.DISCONNECTED
    placement == StatusBarPlacement.BELOW_STATUS_BAR -> StatusBarIntegration.BELOW_SELECTED
    attachedEngine != ActiveOverlayEngine.SUPER_STATUS_BAR -> StatusBarIntegration.WINDOW_PENDING
    else -> StatusBarIntegration.ACTIVE
}




/**
 * Process-scoped Dual-Engine Overlay Orchestrator coordinating seamless zero-flicker handoff
 * between Engine W1 (`SUPER_STATUS_BAR` — `TYPE_ACCESSIBILITY_OVERLAY`, AOSP Z-layer 31 above
 * status bar & front camera hole) and Engine W2 (`FLOATING_SAFE` — `TYPE_APPLICATION_OVERLAY`
 * safely docked 4dp below the status bar).
 */
object DynovaOverlayRuntime {

    @Volatile
    var coordinator: IslandCoordinator? = null

    @Volatile
    var notificationSmallIconRes: Int = android.R.drawable.ic_dialog_info

    @Volatile
    var mainActivityIntentFactory: ((Context) -> Intent)? = null

    @Volatile
    var onAccessibilityConnectionListener: ((Boolean) -> Unit)? = null

    private val _superEngineConnected = MutableStateFlow(false)
    val superEngineConnected: StateFlow<Boolean> = _superEngineConnected.asStateFlow()

    // A connected accessibility service is not necessarily able to attach a window.
    // Keep this separate from accessibility connection and fall back only when attach fails.
    private val _superWindowFailed = MutableStateFlow(false)
    val superWindowFailed: StateFlow<Boolean> = _superWindowFailed.asStateFlow()
    fun isSuperWindowUsable(): Boolean = superWindowUsable(_superEngineConnected.value, _superWindowFailed.value)

    fun reportSuperWindowFailure(context: Context) {
        if (!_superWindowFailed.value) {
            _superWindowFailed.value = true
            syncEngines(context)
        }
    }

    fun retrySuperWindow(context: Context) {
        _superWindowFailed.value = false
        syncEngines(context)
    }

    private val _activeEngine = MutableStateFlow(ActiveOverlayEngine.NONE)
    val activeEngine: StateFlow<ActiveOverlayEngine> = _activeEngine.asStateFlow()

    fun onSuperEngineConnectionChanged(context: Context, connected: Boolean) {
        if (connected) _superWindowFailed.value = false
        _superEngineConnected.value = connected
        onAccessibilityConnectionListener?.invoke(connected)
        coordinator?.diagnostics?.updateHealth { it.copy(superOverlayConnected = connected) }
        syncEngines(context)
    }

    fun reportEngineWindowAttached(engine: ActiveOverlayEngine, attached: Boolean) {
        if (attached) {
            _activeEngine.value = engine
        } else if (_activeEngine.value == engine) {
            _activeEngine.value = ActiveOverlayEngine.NONE
        }
        val label = when (_activeEngine.value) {
            ActiveOverlayEngine.SUPER_STATUS_BAR -> "W1_SUPER"
            ActiveOverlayEngine.FLOATING_SAFE -> "W2_SAFE"
            ActiveOverlayEngine.NONE -> "STANDBY"
        }
        coordinator?.diagnostics?.updateHealth {
            it.copy(
                overlayServiceRunning = _activeEngine.value != ActiveOverlayEngine.NONE,
                overlayWindowAttached = _activeEngine.value != ActiveOverlayEngine.NONE,
                activeOverlayEngine = label
            )
        }
    }

    fun syncEngines(context: Context) {
        val appCtx = context.applicationContext
        val coord = coordinator ?: return
        val settings = coord.settingsRepository.settings.value
        val overlayGranted = runCatching { Settings.canDrawOverlays(appCtx) }.getOrDefault(false)
        val target = OverlayGeometryEngine.resolveTargetEngine(
            islandEnabled = settings.islandEnabled,
            engineMode = settings.overlayEngineMode,
            superEngineConnected = isSuperWindowUsable(),
            standardOverlayGranted = overlayGranted
        )
        when (target) {
            ActiveOverlayEngine.FLOATING_SAFE -> if (!DynovaOverlayService.startSafely(appCtx)) {
                coord.diagnostics.log("Overlay.W2", com.dynova.domain.model.DiagnosticSeverity.WARNING,
                    "Could not start the floating service; check overlay permission and background restrictions.",
                    "شروع سرویس شناور ممکن نشد؛ مجوز نمایش و محدودیت پس‌زمینه را بررسی کنید.")
            }
            ActiveOverlayEngine.SUPER_STATUS_BAR,
            ActiveOverlayEngine.NONE -> DynovaOverlayService.stopSafely(appCtx)
        }
    }
}

/** The accessibility service may be connected while its overlay window fails to attach. */
fun superWindowUsable(connected: Boolean, attachFailed: Boolean): Boolean = connected && !attachFailed

/**
 * Pure, deterministic Hardware Camera-Cutout & Discrete Window Geometry Engine (v4.0).
 *
 * Engineering highlights:
 * - Vertically aligns the compact Dynamic Island's centerline directly onto the physical selfie
 *   punch-hole's center Y (`cutoutCenterYPx - pillHeight / 2`) in `SUPER_STATUS_BAR` + `COVER_STATUS_BAR`
 *   mode, so the camera lens fuses inside the `#000000` capsule out-of-the-box with zero manual tuning.
 * - Computes `cutoutCenterGapDp` for center punch-hole phones so compact left/right content wings
 *   frame the physical lens symmetrically and NEVER render text over the selfie glass.
 * - Computes exact discrete window widths for Idle, Compact, Split-Droplet, and Expanded states so
 *   `WindowManager.updateViewLayout` NEVER runs per animation frame (zero SurfaceFlinger jank), while
 *   keeping the left/right status bar areas 100% open for system taps and notification-shade pull-down.
 * - Enforces an airtight status-bar collision guard (`y >= statusBarHeightPx`) whenever running on
 *   Engine W2 (`FLOATING_SAFE`).
 */
object OverlayGeometryEngine {
    // The placement maths now lives in domain, where it can be tested without an SDK.
    // These forwarders keep every existing call site (and the pixel tests) working as before.
    fun requiresStableOverlayWidth(sdkInt: Int, manufacturer: String, brand: String): Boolean =
        IslandPlacementEngine.requiresStableOverlayWidth(sdkInt, manufacturer, brand)

    /** Bounded feedback for OEMs which place a W1 window below its requested screen Y.
     * This corrects measured window displacement, not the camera cutout rectangle. */
    fun measuredTopCompensationPx(desiredScreenY: Int, actualScreenY: Int, previousCompensation: Int,
        statusBarHeightPx: Int, tolerancePx: Int = 2): Int =
        IslandPlacementEngine.measuredTopCompensationPx(
            desiredScreenY, actualScreenY, previousCompensation, statusBarHeightPx, tolerancePx)

    fun resolveTargetEngine(
        islandEnabled: Boolean,
        engineMode: OverlayEngineMode,
        superEngineConnected: Boolean,
        standardOverlayGranted: Boolean
    ): ActiveOverlayEngine =
        IslandPlacementEngine.resolveTargetEngine(
            islandEnabled, engineMode, superEngineConnected, standardOverlayGranted)

    fun computePlacement(
        metrics: DisplayOverlayMetrics,
        settings: DynovaSettings,
        displayState: IslandDisplayState,
        engine: ActiveOverlayEngine,
        presentation: IslandPresentation? = null,
        forceExpandedCanvas: Boolean = false,
        forceVisibleForExit: Boolean = false,
        replyKeyboardActive: Boolean = false,
        stabilizeWindowWidth: Boolean = false
    ): OverlayWindowSpec = IslandPlacementEngine.computePlacement(
        metrics, settings, displayState, engine, presentation, forceExpandedCanvas,
        forceVisibleForExit, replyKeyboardActive, stabilizeWindowWidth)


    /** W1 geometry is measured from the physical display top. Do not ask Android to
     * fit status/navigation insets a second time. W2 intentionally keeps its existing policy. */
    fun configureWindowInsets(params: WindowManager.LayoutParams, engine: ActiveOverlayEngine) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && engine == ActiveOverlayEngine.SUPER_STATUS_BAR) {
            params.setFitInsetsTypes(0)
        }
    }

    /** Android 12 MIUI/POCO can show a stale surface buffer during horizontal relayout.
     * Keep width fixed there; the compact window remains only one capsule high. */


    /** Bounded feedback for OEMs which place a W1 window below its requested screen Y.
     * This corrects measured window displacement, not the camera cutout rectangle. */




    fun inspectMetrics(context: Context, windowManager: WindowManager): DisplayOverlayMetrics {
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)
        var widthPx = dm.widthPixels.coerceAtLeast(320)
        var heightPx = dm.heightPixels.coerceAtLeast(480)
        var statusBarPx = readResourceStatusBarPx(context, density)
        var cutout: DisplayCutout? = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val wm = windowManager.currentWindowMetrics
                val b = wm.bounds
                if (b.width() > 0 && b.height() > 0) {
                    widthPx = b.width()
                    heightPx = b.height()
                }
                val insets = wm.windowInsets
                val sb = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars())
                if (sb.top > 0) statusBarPx = sb.top
                cutout = insets.displayCutout
            }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                cutout = windowManager.defaultDisplay?.cutout
            }
        }

        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            widthPx > heightPx
        val topCutout = findPrimaryTopCutout(cutout, widthPx, heightPx)
        val safeTop = topCutout?.bottom ?: 0
        val resolvedStatusBar = maxOf(statusBarPx, if (!isLandscape) safeTop else 0)
            .coerceAtLeast((24f * density).roundToInt())

        return DisplayOverlayMetrics(
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
            isLandscape = isLandscape,
            statusBarHeightPx = resolvedStatusBar,
            hasCutout = topCutout != null,
            cutoutCenterXPx = topCutout?.centerX() ?: (widthPx / 2),
            cutoutCenterYPx = topCutout?.centerY() ?: (resolvedStatusBar / 2),
            cutoutTopHeightPx = safeTop,
            cutoutWidthPx = topCutout?.width() ?: 0
        )
    }



    private fun readResourceStatusBarPx(context: Context, density: Float): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else (28f * density).roundToInt()
    }

    private fun findPrimaryTopCutout(cutout: DisplayCutout?, widthPx: Int, heightPx: Int): Rect? {
        val rects = cutout?.boundingRects?.filter { !it.isEmpty }.orEmpty()
        if (rects.isEmpty()) return null
        val topLimit = (heightPx * 0.12f).roundToInt().coerceAtLeast(96)
        val centerX = widthPx / 2
        return rects
            .filter { it.top <= topLimit }
            .minByOrNull { abs(it.centerX() - centerX) }
    }
}
