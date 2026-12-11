package com.dynova.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.dynova.core.DeviceCapabilityInspector
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.DiagnosticSeverity
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.forIslandRendering
import com.dynova.domain.model.movieModeActive
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation

internal class OverlayComposeLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    private var initialized = false

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun resume() {
        if (!initialized) {
            savedState.performAttach()
            savedState.performRestore(Bundle())
            registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            initialized = true
        }
        if (registry.currentState != Lifecycle.State.RESUMED) {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
    }

    fun pause() {
        if (initialized && registry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
    }

    fun destroy() {
        if (initialized && registry.currentState != Lifecycle.State.DESTROYED) {
            registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            initialized = false
        }
    }
}

/**
 * DYNOVA v4.0 Hardware-Accelerated Discrete Window Controller (shared by Engines W1 and W2).
 *
 * Key production guarantees:
 * 1. ZERO per-frame `WindowManager.updateViewLayout`: discrete window sizing runs ONLY on state
 *    changes (expand opens canvas immediately; collapse waits 320ms so the 120Hz spring finishes
 *    inside RenderThread without Binder IPC or BLASTBufferQueue reallocation jank).
 * 2. ZERO `FLAG_LAYOUT_NO_LIMITS`: true hardware horizontal centering on Samsung One UI, Xiaomi
 *    HyperOS, Pixel, OnePlus, and Nothing across portrait & landscape rotations.
 * 3. On-demand soft keyboard focus exclusively during inline `RemoteInput` quick reply;
 *    compact W1 input uses a narrower proxy window. OEM touch behavior still needs device testing.
 * 4. Drops Compose lifecycle to `ON_PAUSE` whenever screen turns off or island hides (0% idle CPU).
 */
class OverlayWindowController(
    private val hostContext: Context,
    private val windowManager: WindowManager,
    val engine: ActiveOverlayEngine,
    private val windowType: Int,
    private val windowTitle: String
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val useStableWindowWidth = OverlayGeometryEngine.requiresStableOverlayWidth(
        Build.VERSION.SDK_INT, Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty()
    )
    private val glassQuality = run {
        val c = DeviceCapabilityInspector.inspect(hostContext)
        when {
            c.isLowRamDevice -> 0.72f
            c.supportsAgslShader -> 1.0f
            c.supportsRenderEffect -> 0.94f
            else -> 0.86f
        }
    }

    private var lifecycleOwner: OverlayComposeLifecycleOwner? = null
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    // W1 uses a separate compact-sized input window over an untouchable, stable-width visual
    // window. This leaves the transparent left/right margins available to the status bar.
    private var compactInputView: View? = null
    private var compactInputParams: WindowManager.LayoutParams? = null

    private var cachedMetrics: DisplayOverlayMetrics? = null
    private var expandedCanvasLatched = false
    private var exitHideLatched = false
    private var wasLogicallyShown = false
    private var isDragging = false
    private var wantsKeyboardFocus = false

    private val maxIslandWidthDpState = mutableFloatStateOf(360f)
    private val cutoutTopClearanceDpState = mutableFloatStateOf(0f)
    private val cutoutCenterGapDpState = mutableFloatStateOf(0f)

    private var lastW = -1
    private var lastH = -1
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var lastFlags = 0
    private var pendingShrinkCoord: IslandCoordinator? = null
    // Window height is initially spacious for the morph, then contracts to the measured panel.
    private var measuredExpandedHeightPx = 0
    private var pendingMeasuredHeightPx = 0
    private var measuredHeightCoord: IslandCoordinator? = null
    private val applyMeasuredHeightRunnable = Runnable {
        val coord = measuredHeightCoord ?: return@Runnable
        if (!isAttached) return@Runnable
        val pres = coord.presentation.value
        if (pres.displayState == IslandDisplayState.EXPANDED || pres.displayState == IslandDisplayState.INTERACTIVE) {
            measuredExpandedHeightPx = pendingMeasuredHeightPx
            applyGeometry(coord, coord.settingsRepository.settings.value, pres, coord.batteryMonitor.isScreenInteractive.value)
        }
    }

    private fun onExpandedHeightMeasured(coord: IslandCoordinator, heightPx: Int) {
        if (!isAttached || heightPx <= 0) return
        val pres = coord.presentation.value
        if (pres.displayState != IslandDisplayState.EXPANDED && pres.displayState != IslandDisplayState.INTERACTIVE) return
        if (heightPx == pendingMeasuredHeightPx) return
        pendingMeasuredHeightPx = heightPx
        measuredHeightCoord = coord
        mainHandler.removeCallbacks(applyMeasuredHeightRunnable)
        if (measuredExpandedHeightPx > 0 && heightPx > measuredExpandedHeightPx) {
            // Growing content must not wait for a collapsed window to reveal it.
            mainHandler.post(applyMeasuredHeightRunnable)
        } else {
            // Avoid window resizing on animation frames; wait for opening to settle.
            mainHandler.postDelayed(applyMeasuredHeightRunnable, COLLAPSE_SETTLE_MS)
        }
    }
    private var measuredTopCompensation = 0
    private var measuredTopAttempted = false
    private var desiredScreenTop = 0
    private var calibrationJob: Runnable? = null

    private val releaseExpandedCanvasRunnable = Runnable {
        val coord = pendingShrinkCoord ?: return@Runnable
        if (!isAttached) return@Runnable
        val pres = coord.presentation.value
        val s = coord.settingsRepository.settings.value
        val stillExpanded = pres.displayState == IslandDisplayState.EXPANDED ||
            pres.displayState == IslandDisplayState.INTERACTIVE
        if (!stillExpanded) {
            expandedCanvasLatched = false
            measuredExpandedHeightPx = 0
            pendingMeasuredHeightPx = 0
            mainHandler.removeCallbacks(applyMeasuredHeightRunnable)
            applyGeometry(coord, s, pres, screenInteractive = coord.batteryMonitor.isScreenInteractive.value)
        }
    }

    private val finalizeHideWindowRunnable = Runnable {
        val coord = pendingShrinkCoord ?: return@Runnable
        if (!isAttached) return@Runnable
        val pres = coord.presentation.value
        val s = coord.settingsRepository.settings.value
        if (pres.displayState == IslandDisplayState.HIDDEN || !s.islandEnabled || s.temporarilyHidden) {
            exitHideLatched = false
            expandedCanvasLatched = false
            wasLogicallyShown = false
            composeView?.let { v -> if (v.visibility != View.GONE) v.visibility = View.GONE }
            compactInputView?.visibility = View.GONE
            lifecycleOwner?.pause()
        }
    }

    var isAttached: Boolean = false
        private set

    @SuppressLint("ClickableViewAccessibility")
    fun attach(coord: IslandCoordinator): Boolean {
        if (isAttached) return true
        return try {
            val metrics = OverlayGeometryEngine.inspectMetrics(hostContext, windowManager)
            cachedMetrics = metrics
            publishCutoutHealth(coord, metrics)

            val initSettings = coord.settingsRepository.settings.value.forIslandRendering()
            val initPres = coord.presentation.value
            val startExpanded = initPres.displayState == IslandDisplayState.EXPANDED ||
                initPres.displayState == IslandDisplayState.INTERACTIVE
            expandedCanvasLatched = startExpanded
            wantsKeyboardFocus = coord.replyComposerOpen.value && startExpanded

            val spec = OverlayGeometryEngine.computePlacement(
                metrics = metrics,
                settings = initSettings,
                displayState = initPres.displayState,
                engine = engine,
                presentation = initPres,
                forceExpandedCanvas = expandedCanvasLatched,
                forceVisibleForExit = false,
                replyKeyboardActive = wantsKeyboardFocus && startExpanded,
                stabilizeWindowWidth = useStableWindowWidth
            )
            wasLogicallyShown = spec.visible
            maxIslandWidthDpState.floatValue = spec.maxIslandWidthDp
            cutoutTopClearanceDpState.floatValue = spec.cutoutTopClearanceDp
            cutoutCenterGapDpState.floatValue = spec.cutoutCenterGapDp

            val flags = computeWindowFlags(wantsKeyboardFocus && startExpanded)
            val lp = WindowManager.LayoutParams(
                spec.windowWidthPx,
                spec.windowHeightPx,
                windowType,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = spec.xPx
                y = spec.yPx
                dimAmount = 0f
                windowAnimations = 0
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                title = windowTitle
                OverlayGeometryEngine.configureWindowInsets(this, engine)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    blurBehindRadius = 0
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }

            val owner = OverlayComposeLifecycleOwner().also {
                if (spec.visible) it.resume()
            }
            val view = ComposeView(hostContext).apply {
                setBackgroundColor(Color.TRANSPARENT)
                outlineProvider = null
                elevation = 0f
                clipChildren = false
                clipToPadding = false
                isHapticFeedbackEnabled = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    isForceDarkAllowed = false
                }
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                visibility = if (spec.visible) View.VISIBLE else View.GONE

                setOnTouchListener { _, ev ->
                    if (ev?.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                        coord.onOutsideTouch()
                    }
                    false
                }

                setContent {
                    val liveSettings by coord.settingsRepository.settings.collectAsState()
                    val islandSettings = liveSettings.forIslandRendering()
                    val livePres by coord.presentation.collectAsState()
                    val quickState by coord.quickActionState.collectAsState()
                    val screenOn by coord.batteryMonitor.isScreenInteractive.collectAsState()
                    val sysSaver by coord.batteryMonitor.isSystemBatterySaver.collectAsState()
                    val battery by coord.batteryMonitor.batteryState.collectAsState()

                    DynovaTheme(
                        settings = islandSettings,
                        glassQualityFactor = glassQuality,
                        systemBatterySaverOn = sysSaver,
                        animateThemeTransition = false,
                        onHapticTick = { coord.hapticEngine.tick() }
                    ) {
                        val isOpenCanvas = livePres.displayState == IslandDisplayState.EXPANDED ||
                            livePres.displayState == IslandDisplayState.INTERACTIVE
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (isOpenCanvas) {
                                        Modifier.pointerInput(Unit) {
                                            detectTapGestures(onTap = { coord.onOutsideTouch() })
                                        }
                                    } else {
                                        Modifier
                                    }
                                ),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            DynovaIslandCapsule(
                                presentation = livePres,
                                settings = islandSettings,
                                coordinator = coord,
                                artworkCache = coord.artworkCache,
                                quickActionState = quickState,
                                screenInteractive = screenOn,
                                maxAvailableWidth = maxIslandWidthDpState.floatValue.dp,
                                isInlinePreview = false,
                                allowExitAnimation = true,
                                cutoutTopClearanceDp = cutoutTopClearanceDpState.floatValue.dp,
                                cutoutCenterGapDp = cutoutCenterGapDpState.floatValue.dp,
                                liveBatteryPercent = battery?.percentage,
                                onExpandedHeightMeasured = { height -> onExpandedHeightMeasured(coord, height) },
                                onDragWindowStart = { isDragging = true },
                                onDragWindowEnd = {
                                    isDragging = false
                                    applyGeometry(coord, liveSettings, livePres, screenOn)
                                }
                            )
                        }
                    }
                }
            }

            windowManager.addView(view, lp)
            lifecycleOwner = owner
            composeView = view
            layoutParams = lp
            isAttached = true
            desiredScreenTop = spec.yPx
            lastW = spec.windowWidthPx
            lastH = spec.windowHeightPx
            lastX = spec.xPx
            lastY = spec.yPx
            lastFlags = flags

            if (engine == ActiveOverlayEngine.SUPER_STATUS_BAR) {
                attachCompactInput(coord, spec)
            }
            scheduleMeasuredTopCalibration(coord, initSettings, metrics, view)
            DynovaOverlayRuntime.reportEngineWindowAttached(engine, true)
            coord.diagnostics.log(
                subsystem = "Overlay.${engine.name}",
                severity = DiagnosticSeverity.INFO,
                messageEn = "Attached ${engine.name} at y=${spec.yPx}px (cutoutGap=${spec.cutoutCenterGapDp.toInt()}dp)",
                messageFa = "پنجره ${engine.name} متصل شد (y=${spec.yPx}px، فاصله دوربین=${spec.cutoutCenterGapDp.toInt()}dp)"
            )
            true
        } catch (err: Exception) {
            isAttached = false
            lifecycleOwner?.destroy()
            lifecycleOwner = null
            composeView = null
            layoutParams = null
            DynovaOverlayRuntime.reportEngineWindowAttached(engine, false)
            coord.diagnostics.log(
                subsystem = "Overlay.${engine.name}",
                severity = DiagnosticSeverity.ERROR,
                messageEn = "Overlay attach failed: ${err.javaClass.simpleName}",
                messageFa = "خطا در اتصال پنجره شناور: ${err.javaClass.simpleName}"
            )
            false
        }
    }

    fun sync(
        coord: IslandCoordinator,
        settings: DynovaSettings,
        presentation: IslandPresentation,
        screenInteractive: Boolean,
        replyKeyboardWanted: Boolean = false
    ) {
        if (!isAttached) return
        wantsKeyboardFocus = replyKeyboardWanted
        applyGeometry(coord, settings, presentation, screenInteractive)
    }

    fun onScreenInteractiveChanged(
        interactive: Boolean,
        coord: IslandCoordinator,
        settings: DynovaSettings,
        displayState: IslandDisplayState
    ) {
        if (!isAttached) return
        val pres = coord.presentation.value.let {
            if (it.displayState == displayState) it else it.copy(displayState = displayState)
        }
        applyGeometry(coord, settings, pres, interactive)
    }

    fun invalidateMetricsAndApply(
        coord: IslandCoordinator,
        settings: DynovaSettings,
        displayState: IslandDisplayState
    ) {
        if (!isAttached) return
        calibrationJob?.let(mainHandler::removeCallbacks)
        calibrationJob = null
        measuredTopCompensation = 0
        measuredTopAttempted = false
        val fresh = OverlayGeometryEngine.inspectMetrics(hostContext, windowManager)
        cachedMetrics = fresh
        publishCutoutHealth(coord, fresh)
        lastW = -1
        val pres = coord.presentation.value.let {
            if (it.displayState == displayState) it else it.copy(displayState = displayState)
        }
        applyGeometry(coord, settings, pres, coord.batteryMonitor.isScreenInteractive.value)
    }

    private fun applyGeometry(
        coord: IslandCoordinator,
        sourceSettings: DynovaSettings,
        presentation: IslandPresentation,
        screenInteractive: Boolean
    ) {
        val settings = sourceSettings.forIslandRendering()
        val view = composeView ?: return
        val lp = layoutParams ?: return
        val metrics = cachedMetrics ?: OverlayGeometryEngine.inspectMetrics(hostContext, windowManager)
            .also { cachedMetrics = it }

        // Landscape/movie suppression is immediate and must not leave an invisible touch proxy behind.
        if (settings.movieModeActive() ||
            (settings.titanium.enabled && settings.titanium.hideInLandscape && metrics.isLandscape)) {
            mainHandler.removeCallbacks(finalizeHideWindowRunnable)
            mainHandler.removeCallbacks(releaseExpandedCanvasRunnable)
            exitHideLatched = false
            expandedCanvasLatched = false
            wasLogicallyShown = false
            if (view.visibility != View.GONE) view.visibility = View.GONE
            compactInputView?.visibility = View.GONE
            if (coord.replyComposerOpen.value) coord.closeReplyComposer()
            lifecycleOwner?.pause()
            return
        }
        if (!screenInteractive) {
            mainHandler.removeCallbacks(finalizeHideWindowRunnable)
            exitHideLatched = false
            lifecycleOwner?.pause()
            return
        }

        val wantsShown = settings.islandEnabled &&
            !settings.temporarilyHidden &&
            presentation.displayState != IslandDisplayState.HIDDEN &&
            (settings.supportLandscape || !metrics.isLandscape)

        if (wantsShown) {
            mainHandler.removeCallbacks(finalizeHideWindowRunnable)
            exitHideLatched = false
            wasLogicallyShown = true
        } else if (wasLogicallyShown && settings.islandEnabled && !settings.temporarilyHidden) {
            // Gracefully animate capsule shrinking into camera hole for 250ms, then go View.GONE (0% CPU/GPU)!
            if (!exitHideLatched) {
                exitHideLatched = true
                pendingShrinkCoord = coord
                mainHandler.removeCallbacks(finalizeHideWindowRunnable)
                mainHandler.postDelayed(finalizeHideWindowRunnable, HIDE_EXIT_MS)
            }
        } else {
            mainHandler.removeCallbacks(finalizeHideWindowRunnable)
            exitHideLatched = false
            wasLogicallyShown = false
        }

        val nowExpanded = wantsShown && (
            presentation.displayState == IslandDisplayState.EXPANDED ||
                presentation.displayState == IslandDisplayState.INTERACTIVE
            )

        if (nowExpanded) {
            mainHandler.removeCallbacks(releaseExpandedCanvasRunnable)
            expandedCanvasLatched = true
        } else if (expandedCanvasLatched && !isDragging) {
            pendingShrinkCoord = coord
            mainHandler.removeCallbacks(releaseExpandedCanvasRunnable)
            mainHandler.postDelayed(releaseExpandedCanvasRunnable, COLLAPSE_SETTLE_MS)
        }

        val baseSpec = OverlayGeometryEngine.computePlacement(
            metrics = metrics,
            settings = settings,
            displayState = presentation.displayState,
            engine = engine,
            presentation = presentation,
            forceExpandedCanvas = expandedCanvasLatched,
            forceVisibleForExit = exitHideLatched,
            replyKeyboardActive = wantsKeyboardFocus && nowExpanded,
            stabilizeWindowWidth = useStableWindowWidth
        )
        val spec = if (expandedCanvasLatched && measuredExpandedHeightPx > 0) {
            baseSpec.copy(windowHeightPx = contentBoundExpandedWindowHeight(
                baseSpec.windowHeightPx, measuredExpandedHeightPx,
                (settings.compactHeightDp.coerceIn(28, 64) * metrics.density).toInt(),
                (4f * metrics.density).toInt()))
        } else baseSpec

        maxIslandWidthDpState.floatValue = spec.maxIslandWidthDp
        cutoutTopClearanceDpState.floatValue = spec.cutoutTopClearanceDp
        cutoutCenterGapDpState.floatValue = spec.cutoutCenterGapDp

        if (!spec.visible) {
            mainHandler.removeCallbacks(releaseExpandedCanvasRunnable)
            mainHandler.removeCallbacks(finalizeHideWindowRunnable)
            expandedCanvasLatched = false
            exitHideLatched = false
            wasLogicallyShown = false
            if (view.visibility != View.GONE) view.visibility = View.GONE
            compactInputView?.visibility = View.GONE
            lifecycleOwner?.pause()
            return
        }

        if (view.visibility != View.VISIBLE) view.visibility = View.VISIBLE
        lifecycleOwner?.resume()
        desiredScreenTop = spec.yPx
        scheduleMeasuredTopCalibration(coord, settings, metrics, view)
        val correctedY = spec.yPx - activeTopCompensation(settings, metrics)

        // Only the small proxy is touchable while compact. In expanded/reply state the
        // main Compose window receives input directly (and can request keyboard focus).
        val compactProxyActive = syncCompactInput(coord, settings, presentation, metrics, spec,
            compactInputView != null && !nowExpanded)
        val targetFlags = computeWindowFlags(wantsKeyboardFocus && nowExpanded) or
            if (compactProxyActive) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0
        if (spec.windowWidthPx == lastW &&
            spec.windowHeightPx == lastH &&
            spec.xPx == lastX &&
            correctedY == lastY &&
            targetFlags == lastFlags
        ) {
            return
        }

        lp.width = spec.windowWidthPx
        lp.height = spec.windowHeightPx
        lp.x = spec.xPx
        lp.y = correctedY
        lp.flags = targetFlags
        lastW = spec.windowWidthPx
        lastH = spec.windowHeightPx
        lastX = spec.xPx
        lastY = correctedY
        lastFlags = targetFlags
        runCatching { windowManager.updateViewLayout(view, lp) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachCompactInput(coord: IslandCoordinator, initial: OverlayWindowSpec) {
        val proxy = View(hostContext).apply {
            setBackgroundColor(Color.TRANSPARENT)
            visibility = View.GONE
            setOnTouchListener { source, event ->
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                    coord.onOutsideTouch()
                    true
                } else {
                    val destination = composeView
                    if (destination != null && destination.visibility == View.VISIBLE) {
                        val sourcePos = IntArray(2)
                        val destPos = IntArray(2)
                        source.getLocationOnScreen(sourcePos)
                        destination.getLocationOnScreen(destPos)
                        OverlayTouchGeometry.forwardTouch(destination, event,
                            (sourcePos[0] - destPos[0]).toFloat(), (sourcePos[1] - destPos[1]).toFloat())
                    }
                    true
                }
            }
        }
        val lp = WindowManager.LayoutParams(initial.windowWidthPx, initial.windowHeightPx, windowType,
            computeWindowFlags(false), PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = initial.xPx
            y = initial.yPx
            title = "${windowTitle}_Input"
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            OverlayGeometryEngine.configureWindowInsets(this, engine)
        }
        try {
            windowManager.addView(proxy, lp)
            compactInputView = proxy
            compactInputParams = lp
        } catch (err: Exception) {
            // Fail open: leave the original Compose window touchable if OEM rejects proxy.
            coord.diagnostics.log("Overlay.Touch", DiagnosticSeverity.WARNING,
                "Compact input window unavailable: ${err.javaClass.simpleName}",
                "پنجره لمس فشرده فعال نشد: ${err.javaClass.simpleName}")
        }
    }

    private fun syncCompactInput(coord: IslandCoordinator, settings: DynovaSettings,
        presentation: IslandPresentation, metrics: DisplayOverlayMetrics,
        spec: OverlayWindowSpec, active: Boolean): Boolean {
        val proxy = compactInputView ?: return false
        val lp = compactInputParams ?: return false
        if (!active) {
            if (proxy.visibility != View.GONE) proxy.visibility = View.GONE
            return false
        }
        val compact = OverlayGeometryEngine.computePlacement(metrics, settings,
            presentation.displayState, engine, presentation = presentation,
            stabilizeWindowWidth = useStableWindowWidth)
        // The visual window can stay POCO-stable and wider; the touch proxy must use
        // the actual medium card bounds, not the old split-capsule reservation.
        val w = if (presentation.isMediumCard) OverlayGeometryEngine.computePlacement(
            metrics, settings, presentation.displayState, engine, presentation = presentation,
            stabilizeWindowWidth = false).windowWidthPx.coerceAtMost(spec.windowWidthPx)
        else OverlayTouchGeometry.compactTouchWidthPx(settings, presentation, metrics.density, spec.windowWidthPx)
        if (lp.width != w || lp.height != compact.windowHeightPx || lp.x != spec.xPx || lp.y != spec.yPx - activeTopCompensation(settings, metrics)) {
            lp.width = w
            lp.height = compact.windowHeightPx
            lp.x = spec.xPx
            lp.y = spec.yPx - activeTopCompensation(settings, metrics)
            val updated = runCatching { windowManager.updateViewLayout(proxy, lp) }.onFailure {
                coord.diagnostics.log("Overlay.Touch", DiagnosticSeverity.WARNING,
                    "Compact input layout failed: ${it.javaClass.simpleName}",
                    "خطا در تنظیم ناحیه لمس: ${it.javaClass.simpleName}")
            }.isSuccess
            if (!updated) {
                runCatching { windowManager.removeViewImmediate(proxy) }
                compactInputView = null
                compactInputParams = null
                return false
            }
        }
        if (proxy.visibility != View.VISIBLE) proxy.visibility = View.VISIBLE
        return true
    }

    private fun activeTopCompensation(settings: DynovaSettings, metrics: DisplayOverlayMetrics): Int =
        if (useStableWindowWidth && engine == ActiveOverlayEngine.SUPER_STATUS_BAR && !metrics.isLandscape &&
            settings.statusBarPlacement == com.dynova.domain.model.StatusBarPlacement.COVER_STATUS_BAR)
            measuredTopCompensation else 0

    /** One bounded, verified correction for the Android 12 Xiaomi family. Both W1
     * visual and touch-proxy windows receive the same correction; never poll each frame.
     * A vendor may clamp negative y, so revert if the observed error did not improve. */
    private fun scheduleMeasuredTopCalibration(coord: IslandCoordinator, settings: DynovaSettings,
        metrics: DisplayOverlayMetrics, view: View) {
        if (measuredTopAttempted || calibrationJob != null || !useStableWindowWidth ||
            engine != ActiveOverlayEngine.SUPER_STATUS_BAR || metrics.isLandscape ||
            settings.statusBarPlacement != com.dynova.domain.model.StatusBarPlacement.COVER_STATUS_BAR ||
            view.visibility != View.VISIBLE || !isAttached) return
        val task = Runnable {
            calibrationJob = null
            if (!isAttached || view.visibility != View.VISIBLE || isDragging) return@Runnable
            val beforeTarget = desiredScreenTop
            val point = IntArray(2)
            view.getLocationOnScreen(point)
            val beforeError = kotlin.math.abs(point[1] - beforeTarget)
            val before = measuredTopCompensation
            measuredTopAttempted = true
            val proposed = OverlayGeometryEngine.measuredTopCompensationPx(beforeTarget, point[1], before,
                metrics.statusBarHeightPx, (metrics.density * 1f).toInt().coerceAtLeast(2))
            if (proposed == before) return@Runnable
            measuredTopCompensation = proposed
            applyGeometry(coord, coord.settingsRepository.settings.value, coord.presentation.value,
                coord.batteryMonitor.isScreenInteractive.value)
            val verify = Runnable verify@{
                calibrationJob = null
                if (!isAttached || view.visibility != View.VISIBLE || desiredScreenTop != beforeTarget) return@verify
                val pos = IntArray(2)
                view.getLocationOnScreen(pos)
                val afterError = kotlin.math.abs(pos[1] - desiredScreenTop)
                if (afterError >= beforeError) {
                    measuredTopCompensation = before
                    applyGeometry(coord, coord.settingsRepository.settings.value, coord.presentation.value,
                        coord.batteryMonitor.isScreenInteractive.value)
                    coord.diagnostics.log("Overlay.Alignment", DiagnosticSeverity.WARNING,
                        "Window top correction was rejected by the system; use manual alignment.",
                        "اصلاح خودکار جایگاه توسط سیستم پذیرفته نشد؛ تنظیم دستی را امتحان کنید.")
                }
            }
            calibrationJob = verify
            mainHandler.postDelayed(verify, 180L)
        }
        calibrationJob = task
        mainHandler.postDelayed(task, 180L)
    }

    @Suppress("DEPRECATION")
    private fun computeWindowFlags(keyboardFocusable: Boolean): Int {
        val common = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        return if (keyboardFocusable) common else common or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    }

    private fun publishCutoutHealth(coord: IslandCoordinator, metrics: DisplayOverlayMetrics) {
        coord.diagnostics.updateHealth {
            it.copy(
                statusBarHeightPx = metrics.statusBarHeightPx,
                cutoutDetected = metrics.hasCutout,
                cutoutCenterXPx = metrics.cutoutCenterXPx,
                cutoutTopHeightPx = metrics.cutoutTopHeightPx,
                cutoutWidthPx = metrics.cutoutWidthPx
            )
        }
    }

    fun detach() {
        calibrationJob?.let(mainHandler::removeCallbacks)
        calibrationJob = null
        measuredTopCompensation = 0
        measuredTopAttempted = false
        mainHandler.removeCallbacks(releaseExpandedCanvasRunnable)
        mainHandler.removeCallbacks(finalizeHideWindowRunnable)
        mainHandler.removeCallbacks(applyMeasuredHeightRunnable)
        measuredHeightCoord = null
        measuredExpandedHeightPx = 0
        pendingMeasuredHeightPx = 0
        pendingShrinkCoord = null
        if (!isAttached) return
        val v = composeView
        compactInputView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        compactInputView = null
        compactInputParams = null
        runCatching { if (v != null) windowManager.removeViewImmediate(v) }
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        composeView = null
        layoutParams = null
        isAttached = false
        expandedCanvasLatched = false
        exitHideLatched = false
        wasLogicallyShown = false
        wantsKeyboardFocus = false
        lastW = -1
        lastH = -1
        DynovaOverlayRuntime.reportEngineWindowAttached(engine, false)
    }

    private companion object {
        const val COLLAPSE_SETTLE_MS = 580L
        const val HIDE_EXIT_MS = 350L
    }
}
