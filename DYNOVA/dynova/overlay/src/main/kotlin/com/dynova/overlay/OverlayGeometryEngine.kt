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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ActiveOverlayEngine {
    NONE,
    SUPER_STATUS_BAR,
    FLOATING_SAFE
}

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

data class DisplayOverlayMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float,
    val isLandscape: Boolean,
    val statusBarHeightPx: Int,
    val hasCutout: Boolean,
    val cutoutCenterXPx: Int,
    val cutoutCenterYPx: Int = 0,
    val cutoutTopHeightPx: Int,
    val cutoutWidthPx: Int = 0
)

/** Keep a settled window close to its content without exceeding the established safe viewport. */
fun contentBoundExpandedWindowHeight(safeHeightPx: Int, contentHeightPx: Int, compactHeightPx: Int, paddingPx: Int): Int {
    val safe = safeHeightPx.coerceAtLeast(1)
    val minimum = compactHeightPx.coerceIn(1, safe)
    return (contentHeightPx.toLong() + paddingPx.coerceAtLeast(0)).coerceIn(minimum.toLong(), safe.toLong()).toInt()
}

data class OverlayWindowSpec(
    val windowWidthPx: Int,
    val windowHeightPx: Int,
    val xPx: Int,
    val yPx: Int,
    val visible: Boolean,
    val maxIslandWidthDp: Float,
    val cutoutTopClearanceDp: Float,
    val cutoutCenterGapDp: Float,
    val isCoveringStatusBar: Boolean
)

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

    /** W1 geometry is measured from the physical display top. Do not ask Android to
     * fit status/navigation insets a second time. W2 intentionally keeps its existing policy. */
    fun configureWindowInsets(params: WindowManager.LayoutParams, engine: ActiveOverlayEngine) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && engine == ActiveOverlayEngine.SUPER_STATUS_BAR) {
            params.setFitInsetsTypes(0)
        }
    }

    /** Android 12 MIUI/POCO can show a stale surface buffer during horizontal relayout.
     * Keep width fixed there; the compact window remains only one capsule high. */
    fun requiresStableOverlayWidth(sdkInt: Int, manufacturer: String, brand: String): Boolean {
        val vendor = "$manufacturer $brand".lowercase(java.util.Locale.ROOT)
        return sdkInt in 31..32 && listOf("xiaomi", "poco", "redmi").any { vendor.contains(it) }
    }

    /** Bounded feedback for OEMs which place a W1 window below its requested screen Y.
     * This corrects measured window displacement, not the camera cutout rectangle. */
    fun measuredTopCompensationPx(desiredScreenY: Int, actualScreenY: Int, previousCompensation: Int,
        statusBarHeightPx: Int, tolerancePx: Int = 2): Int {
        val error = actualScreenY - desiredScreenY
        if (abs(error) <= tolerancePx) return previousCompensation
        val limit = (statusBarHeightPx * 2).coerceAtLeast(1)
        return (previousCompensation + error).coerceIn(-limit, limit)
    }

    fun resolveTargetEngine(
        islandEnabled: Boolean,
        engineMode: OverlayEngineMode,
        superEngineConnected: Boolean,
        standardOverlayGranted: Boolean
    ): ActiveOverlayEngine {
        if (!islandEnabled) return ActiveOverlayEngine.NONE
        return when (engineMode) {
            OverlayEngineMode.HYBRID_AUTO,
            OverlayEngineMode.SUPER_STATUS_BAR -> when {
                superEngineConnected -> ActiveOverlayEngine.SUPER_STATUS_BAR
                standardOverlayGranted -> ActiveOverlayEngine.FLOATING_SAFE
                else -> ActiveOverlayEngine.NONE
            }
            OverlayEngineMode.FLOATING_SAFE -> when {
                standardOverlayGranted -> ActiveOverlayEngine.FLOATING_SAFE
                superEngineConnected -> ActiveOverlayEngine.SUPER_STATUS_BAR
                else -> ActiveOverlayEngine.NONE
            }
        }
    }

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
    ): OverlayWindowSpec {
        val density = metrics.density.coerceAtLeast(1f)
        val screenW = metrics.widthPx.coerceAtLeast(320)
        val screenH = metrics.heightPx.coerceAtLeast(480)

        val orientationAllowed = !settings.movieModeActive() && !(settings.titanium.enabled && settings.titanium.hideInLandscape && metrics.isLandscape) &&
            (settings.supportLandscape || !metrics.isLandscape)
        val logicallyVisible = settings.islandEnabled &&
            !settings.temporarilyHidden &&
            displayState != IslandDisplayState.HIDDEN &&
            engine != ActiveOverlayEngine.NONE && orientationAllowed
        val shouldShow = orientationAllowed && (logicallyVisible ||
            (forceVisibleForExit && settings.islandEnabled && engine != ActiveOverlayEngine.NONE))

        val marginPx = (12f * density).roundToInt()
        val maxAvailWidthPx = (screenW - marginPx * 2).coerceAtLeast((160f * density).roundToInt())
        val maxAvailWidthDp = maxAvailWidthPx / density

        val coveringStatusBar = engine == ActiveOverlayEngine.SUPER_STATUS_BAR &&
            settings.statusBarPlacement == StatusBarPlacement.COVER_STATUS_BAR

        // Detect whether the top camera hole sits near horizontal center (vs left/right corner hole)
        val screenCenterX = screenW / 2
        val isCenterCutout = metrics.hasCutout &&
            !metrics.isLandscape &&
            metrics.cutoutTopHeightPx > 0 &&
            abs(metrics.cutoutCenterXPx - screenCenterX) <= (screenW * 0.14f).roundToInt()

        val userPillHeightPx = (settings.compactHeightDp.coerceIn(28, 64) * density).roundToInt()
        val cutoutHoleHeightPx = if (isCenterCutout && metrics.cutoutCenterYPx > 0) {
            ((metrics.cutoutTopHeightPx - metrics.cutoutCenterYPx) * 2).coerceIn(0, metrics.cutoutTopHeightPx)
        } else {
            0
        }
        val compactHeightPx = if (coveringStatusBar && settings.autoDetectCutout && cutoutHoleHeightPx > 0) {
            maxOf(userPillHeightPx, cutoutHoleHeightPx + (6f * density).roundToInt())
        } else {
            userPillHeightPx
        }.coerceIn((28f * density).roundToInt(), (68f * density).roundToInt())

        // Base Y anchor:
        // - W1 + COVER_STATUS_BAR: center pill vertically onto the physical camera punch-hole or status bar!
        // - W2 or BELOW_STATUS_BAR: dock cleanly 4dp below status bar (Status-Bar Collision Guard).
        val baseYPx = if (coveringStatusBar) {
            if (settings.autoDetectCutout && isCenterCutout && metrics.cutoutCenterYPx > 0) {
                (metrics.cutoutCenterYPx - userPillHeightPx / 2).coerceAtLeast(0)
            } else {
                ((metrics.statusBarHeightPx - userPillHeightPx) / 2).coerceAtLeast(0)
            }
        } else {
            val safeFloor = maxOf(
                metrics.statusBarHeightPx,
                if (settings.autoDetectCutout && metrics.hasCutout) metrics.cutoutTopHeightPx else 0
            )
            safeFloor + (4f * density).roundToInt()
        }

        // Manual alignment may require negative window coordinates when an OEM adds an inset.
        // Bound it to the existing -32dp control; W2 still never crosses the status bar.
        val minAllowedY = if (coveringStatusBar) (-32f * density).roundToInt() else metrics.statusBarHeightPx
        val maxAllowedY = (screenH * 0.35f).roundToInt().coerceAtLeast(minAllowedY)
        val yPx = (baseYPx + (settings.offsetYDp * density).roundToInt()).coerceIn(minAllowedY, maxAllowedY)

        // Auto micro-align horizontally onto center punch-hole when covering status bar
        val autoDeltaXPx = if (coveringStatusBar && settings.autoDetectCutout && isCenterCutout) {
            metrics.cutoutCenterXPx - screenCenterX
        } else {
            0
        }

        val isExpanded = forceExpandedCanvas ||
            displayState == IslandDisplayState.EXPANDED ||
            displayState == IslandDisplayState.INTERACTIVE

        val scale = settings.compactWidthScale.coerceIn(0.80f, 1.50f)
        val isIdle = presentation != null && presentation.primaryActivity == null && !presentation.showQuickActions
        val isSplit = displayState == IslandDisplayState.MULTI_ACTIVITY && presentation?.secondaryActivity != null

        val compactBasePx = (settings.compactWidthDp.coerceIn(132, 360) * scale * density)
            .roundToInt()
            .coerceAtMost(maxAvailWidthPx)
        // Extra horizontal room for OTP/Notification pills so compact spring morph NEVER clips or triggers WM resize
        val compactActivityPx = ((settings.compactWidthDp.coerceIn(132, 360) + 24) * scale * density)
            .roundToInt()
            .coerceAtMost(maxAvailWidthPx)
        val minHoleIdlePx = if (coveringStatusBar && isCenterCutout && metrics.cutoutWidthPx > 0) {
            metrics.cutoutWidthPx + (68f * density).roundToInt()
        } else {
            (72f * density).roundToInt()
        }
        val idleWidthPx = maxOf(
            (settings.idleWidthDp.coerceIn(72, 260) * scale * density).roundToInt(),
            minHoleIdlePx
        ).coerceAtMost(compactBasePx)

        // Reserve symmetrical space around the centered primary capsule so the secondary
        // droplet fits without moving it. Include camera-gap/OTP growth and an 8dp gap.
        val splitPrimaryPx = (compactBasePx + (44f * density).roundToInt()).coerceAtMost(maxAvailWidthPx)
        val splitWidthPx = (splitPrimaryPx + 2 * (compactHeightPx + (8f * density).roundToInt()))
            .coerceAtMost(maxAvailWidthPx)

        val expandedWidthPx = (maxAvailWidthPx * settings.expandedWidthFraction.coerceIn(0.80f, 0.98f))
            .roundToInt()
            .coerceIn(
                (276f * density).roundToInt().coerceAtMost(maxAvailWidthPx),
                (480f * density).roundToInt().coerceAtMost(maxAvailWidthPx)
            )

        // Medium is a restrained single-row summary card, not a shrunken full panel.
        val mediumWidthPx = maxOf(compactActivityPx,
            (maxAvailWidthPx * 0.78f).roundToInt().coerceIn(
                (224f * density).roundToInt().coerceAtMost(maxAvailWidthPx),
                (320f * density).roundToInt().coerceAtMost(maxAvailWidthPx)))
            .coerceAtMost(maxAvailWidthPx)
        val isMedium = presentation?.isMediumCard == true && !isExpanded
        val mediumHeightPx = (104f * density).roundToInt()
            .coerceIn(compactHeightPx, (screenH * 0.52f).roundToInt().coerceAtLeast(compactHeightPx))

        val targetWindowWidthPx = if (stabilizeWindowWidth) {
            // No horizontal WindowManager relayout on expansion, collapse, idle or split.
            // This costs a wider transparent touch area only on affected Android 12 devices.
            maxOf(expandedWidthPx, splitWidthPx, compactActivityPx)
        } else when {
            isExpanded -> expandedWidthPx
            isMedium -> mediumWidthPx
            isSplit -> splitWidthPx
            isIdle -> idleWidthPx
            else -> compactActivityPx
        }
        // CRITICAL 120Hz FIX: Use deterministic fixed expanded window height instead of WRAP_CONTENT
        // so SurfaceFlinger / BLASTBufferQueue allocates ONCE on expand and NEVER reallocates mid-spring!
        val fixedExpandedHeightPx = run {
            val desiredDp = if (settings.titanium.enabled) {
                if (replyKeyboardActive) 420f else 396f
            } else if (replyKeyboardActive) 332f else 296f
            val maxSafePx = (screenH * if (settings.titanium.enabled) 0.68f else 0.52f).roundToInt().coerceAtLeast(compactHeightPx)
            (desiredDp * density).roundToInt().coerceIn(compactHeightPx, maxSafePx)
        }
        val targetWindowHeightPx = if (isExpanded) {
            fixedExpandedHeightPx
        } else if (isMedium) {
            mediumHeightPx
        } else {
            compactHeightPx
        }

        // Keep one absolute camera anchor across compact, expanded and the latched transition.
        // Clamping against the largest window in *all* states avoids a horizontal jump when
        // WindowManager swaps widths after the spring, including asymmetric camera cutouts.
        val maxShiftX = ((screenW - maxOf(expandedWidthPx, splitWidthPx, compactActivityPx)) / 2).coerceAtLeast(0)
        val rawXPx = autoDeltaXPx + (settings.offsetXDp * density).roundToInt()
        val clampedXPx = rawXPx.coerceIn(-maxShiftX, maxShiftX)

        // Top camera clearance inside expanded card so header text sits cleanly below punch-hole
        val cutoutOverlapPx = if (coveringStatusBar && isCenterCutout && metrics.cutoutTopHeightPx > yPx) {
            (metrics.cutoutTopHeightPx - yPx).coerceAtLeast(0)
        } else {
            0
        }
        val cutoutClearanceDp = if (cutoutOverlapPx > 0) {
            (cutoutOverlapPx / density).coerceIn(0f, 34f)
        } else {
            0f
        }

        // Center camera lens gap for compact dual-wing layout (0 when below status bar or corner camera)
        val centerGapDp = when {
            !coveringStatusBar || metrics.isLandscape || yPx >= metrics.statusBarHeightPx -> 0f
            metrics.hasCutout && !isCenterCutout -> 0f // Left/right corner camera leaves center 100% clear!
            isCenterCutout && metrics.cutoutWidthPx > 0 && settings.autoDetectCutout -> {
                maxOf((metrics.cutoutWidthPx / density) + 8f, settings.cutoutSafeGapDp.toFloat())
                    .coerceIn(0f, 72f)
            }
            else -> settings.cutoutSafeGapDp.toFloat().coerceIn(0f, 72f)
        }

        return OverlayWindowSpec(
            windowWidthPx = targetWindowWidthPx,
            windowHeightPx = targetWindowHeightPx,
            xPx = clampedXPx,
            yPx = yPx,
            visible = shouldShow,
            maxIslandWidthDp = maxAvailWidthDp,
            cutoutTopClearanceDp = cutoutClearanceDp,
            cutoutCenterGapDp = centerGapDp,
            isCoveringStatusBar = coveringStatusBar && yPx < metrics.statusBarHeightPx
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
