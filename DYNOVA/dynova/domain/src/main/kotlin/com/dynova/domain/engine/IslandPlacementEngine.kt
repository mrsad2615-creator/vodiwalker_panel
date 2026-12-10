package com.dynova.domain.engine

import com.dynova.domain.model.ActiveOverlayEngine
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.OverlayEngineMode
import com.dynova.domain.model.StatusBarPlacement
import com.dynova.domain.model.movieModeActive
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where the island window goes, and how big it is — with no Android in sight.
 *
 * This was `OverlayGeometryEngine.computePlacement` and its neighbours, living inside the
 * `overlay` module next to the window code. The maths itself never touched the platform: it
 * reads a plain [DisplayOverlayMetrics] and a plain [DynovaSettings] and returns a plain
 * [OverlayWindowSpec]. Living there meant ~300 lines of the product's most consequential
 * decisions — where the camera hole is, whether the pill covers the status bar, how a
 * 120 Hz morph avoids a relayout — could only be exercised on a device.
 *
 * Moved here unchanged. Behaviour is identical; only the package differs.
 */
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

/** Placement maths. Pure: same inputs, same spec, no side effects. */
object IslandPlacementEngine {
    fun requiresStableOverlayWidth(sdkInt: Int, manufacturer: String, brand: String): Boolean {
        val vendor = "$manufacturer $brand".lowercase(java.util.Locale.ROOT)
        return sdkInt in 31..32 && listOf("xiaomi", "poco", "redmi").any { vendor.contains(it) }
    }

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
}
