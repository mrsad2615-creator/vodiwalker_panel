package com.dynova.overlay
import androidx.compose.ui.semantics.selected
import com.dynova.domain.model.DynovaThemeMode

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawBehind
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dynova.core.ArtworkMemoryCache
import com.dynova.core.TimeFormatter
import com.dynova.designsystem.ConcertPalette
import com.dynova.designsystem.DynovaDivider
import com.dynova.designsystem.DynovaIcon
import com.dynova.designsystem.DynovaIcons
import com.dynova.designsystem.DynovaInlineVolumeBar
import com.dynova.designsystem.activitySurfacePalette
import com.dynova.designsystem.DynovaIslandSignals
import com.dynova.designsystem.DynovaLiquidScrubBar
import com.dynova.designsystem.DynovaMusicAuroraBackdrop
import com.dynova.designsystem.PanelAuroraVeil
import com.dynova.designsystem.DynovaMusicVisualizer
import com.dynova.designsystem.DynovaRadialProgressRing
import com.dynova.designsystem.DynovaRadius
import com.dynova.designsystem.DynovaSpinningVinylDisc
import com.dynova.designsystem.DynovaText
import com.dynova.designsystem.DynovaTheme
import com.dynova.designsystem.DynovaMotion
import com.dynova.designsystem.LocalDynovaHapticTick
import com.dynova.designsystem.DynovaWaveform
import com.dynova.designsystem.GlassChip
import com.dynova.designsystem.GlassElevationLevel
import com.dynova.designsystem.GlassSurface
import com.dynova.designsystem.dynovaEdgeLightShow
import com.dynova.designsystem.dynovaMetaballBackdrop
import com.dynova.designsystem.dynovaPressable
import com.dynova.domain.engine.PlaybackPositionCalculator
import com.dynova.domain.engine.resolveExpandedPanelWidthDp
import com.dynova.domain.model.usableMediaArtist
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.ActivityAccent
import com.dynova.domain.model.visualCategory
import com.dynova.domain.model.visualSize
import com.dynova.domain.model.profileFor
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.activeMovieDurationMinutes
import com.dynova.domain.model.EdgeLightShowMode
import com.dynova.domain.model.GestureAction
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.MediaCustomActionKind
import com.dynova.domain.model.MusicVisualizerStyle
import com.dynova.domain.model.PlugType
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.QuickActionType
import com.dynova.domain.model.TimerMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// Calibrated Apple iOS 18 semantic functional signal accents (used strictly as crisp status indicators
// against the #000000 OLED capsule — emerald for Charging/Call/Connected, coral for Silent/Decline/Low,
// warm amber for Timer/Flashlight, cool ice for OTP/Volume, royal violet for Focus/DND, aurora rose/cyan for Music).
private val SignalEmerald = DynovaIslandSignals.Emerald
private val SignalCoral = DynovaIslandSignals.Coral
private val SignalAmber = DynovaIslandSignals.Amber
private val SignalIce = DynovaIslandSignals.Ice
private val SignalViolet = DynovaIslandSignals.Violet
private val SignalRose = DynovaIslandSignals.Rose
private val SignalCyan = DynovaIslandSignals.Cyan

internal const val SLOT_COMPACT = "compact"
internal const val SLOT_EXPANDED = "expanded"

/**
 * Hardware-accelerated dynamic rounded-rect shape whose corner radius interpolates smoothly in the
 * GPU layer update phase without triggering Compose recomposition.
 */
private class MorphCapsuleShape(
    private val morphState: State<Float>,
    private val compactRadiusPx: Float,
    private val expandedRadiusPx: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val m = morphState.value.coerceIn(0f, 1f)
        val raw = compactRadiusPx + (expandedRadiusPx - compactRadiusPx) * m
        val maxR = minOf(size.width, size.height) * 0.5f
        val r = raw.coerceIn(0f, maxR)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(r, r)
            )
        )
    }
}

/**
 * DYNOVA v6.0 Zero-Reflow 120Hz Hardware-Fused Dynamic Island Capsule.
 *
 * Architectural standards:
 * 1. Synchronized 2-axis Top-Center Spring Morph (`morphAnim`): width, height, and corner radius
 *    interpolate in lockstep from a single interruptible `Animatable` while the expanded subtree
 *    measures ONCE at its full final `expandedTargetWidth` — ZERO text re-wrapping, ZERO button
 *    squishing, ZERO height snapping, and ZERO mid-spring recompositions.
 * 2. Smooth Camera-Cutout Wake & Auto-Hide (`presenceAnim`): blooms out of the camera hole on
 *    activity arrival and shrinks cleanly back into the lens on idle before `View.GONE` (0% CPU/GPU).
 * 3. Pure `#000000` 0.00-nit AMOLED hardware camera fusion on compact capsules + camera-safe
 *    dual-wing geometry (`cutoutCenterGapDp`), transitioning smoothly to a specular Liquid Glass
 *    studio card when expanded.
 * 4. Strict draw-phase / layer-phase animation state reads across all shaders, rims, and physics.
 */
@Composable
fun DynovaIslandCapsule(
    presentation: IslandPresentation,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    quickActionState: QuickActionState,
    screenInteractive: Boolean,
    maxAvailableWidth: Dp,
    modifier: Modifier = Modifier,
    isInlinePreview: Boolean = false,
    allowExitAnimation: Boolean = false,
    cutoutTopClearanceDp: Dp = 0.dp,
    cutoutCenterGapDp: Dp = 0.dp,
    liveBatteryPercent: Int? = null,
    onOpenDynovaSettings: (() -> Unit)? = null,
    onDragWindowStart: (() -> Unit)? = null,
    onDragWindowEnd: (() -> Unit)? = null,
    onExpandedHeightMeasured: ((Int) -> Unit)? = null
) {
    val logicalHidden = presentation.displayState == IslandDisplayState.HIDDEN && !isInlinePreview
    if (logicalHidden && !allowExitAnimation) return

    val colors = DynovaTheme.colors
    val motion = DynovaTheme.motion
    val density = LocalDensity.current
    val isFa = DynovaTheme.isPersian
    // Keep outgoing activity/size preferences until its exit transition has finished.
    var cachedVisiblePres by remember { mutableStateOf(presentation) }
    if (!logicalHidden) cachedVisiblePres = presentation
    val activePres = if (logicalHidden) cachedVisiblePres else presentation
    val activeSize = activePres.visualSize()
    val category = activePres.primaryActivity?.visualCategory()
    val visualProfile = category?.let { settings.profileFor(it, activeSize) }
    val isReducedMotion = motion.batterySaverActive || motion.animationsSuppressed || settings.batterySaverMode ||
        !android.animation.ValueAnimator.areAnimatorsEnabled() || visualProfile?.motionEnabled == false
    val canAnimateAmbient = screenInteractive && !isReducedMotion
    val activityLightEnabled = settings.edgeGlowEnabled && visualProfile?.lightEnabled != false
    val activityLightMode = visualProfile?.lightMode ?: settings.edgeLightShowMode
    val activityLightIntensity = (visualProfile?.intensity ?: settings.lightShowIntensity).coerceIn(0.2f, 1f) *
        if (settings.titanium.enabled) 0.55f else 1f

    // Smooth camera-hole presence animation (0f = tucked inside camera hole, 1f = full island)
    val presence = rememberIslandPresence(
        logicalHidden = logicalHidden,
        isReducedMotion = isReducedMotion,
        openMotion = visualProfile?.openMotion,
        closeMotion = visualProfile?.closeMotion,
        titaniumEnabled = settings.titanium.enabled
    )
    val presenceAnim = presence.anim
    if (logicalHidden && presence.isFullyHiddenOut.value) return

    val artworkVersion by artworkCache.version.collectAsState()
    val replyOpen by coordinator.replyComposerOpen.collectAsState()
    val copiedOtp by coordinator.lastCopiedOtp.collectAsState()

    val isExpanded = !logicalHidden && (
        activePres.displayState == IslandDisplayState.EXPANDED ||
            activePres.displayState == IslandDisplayState.INTERACTIVE
        )

    val isCard = isExpanded

    // Preserve last expanded presentation so collapsing from 1f -> 0f fades out the exact card cleanly
    var cachedExpandedPres by remember { mutableStateOf(activePres) }
    if (isExpanded) {
        cachedExpandedPres = activePres
    }

    // Unified, velocity-preserving, mid-flight-interruptible 2-axis Morph Controller (0f = compact, 1f = expanded)
    val morphController = rememberIslandMorphController(
        isExpanded = isExpanded,
        activeSize = activeSize,
        category = category,
        outgoingCategory = cachedExpandedPres.primaryActivity?.visualCategory(),
        settings = settings,
        visualProfileMotionEnabled = visualProfile?.motionEnabled,
        isReducedMotion = isReducedMotion
    )
    val morphAnim = morphController.anim
    val activityDesign = morphController.activityDesign

    // Both slots overlap throughout the fade. Their alpha values add to one.
    val composeCompact = !isCard || morphController.showCompactSlot.value
    val composeExpanded = isExpanded || morphController.showExpandedSlot.value

    // Smooth secondary droplet retention during detach & re-merge
    val liveSecondary = activePres.secondaryActivity
    var cachedSecondary by remember { mutableStateOf(liveSecondary) }
    if (liveSecondary != null) {
        cachedSecondary = liveSecondary
    }
    val isSplit = !isCard &&
        !logicalHidden &&
        activePres.displayState == IslandDisplayState.MULTI_ACTIVITY &&
        liveSecondary != null

    val compactHeight = settings.compactHeightDp.coerceIn(28, 64).dp
    val primary = activePres.primaryActivity

    // Smart activity-aware compact width (symmetric around center camera cutout when present)
    val cutoutBoost = if (!isInlinePreview && cutoutCenterGapDp > 24.dp && primary != null) {
        (cutoutCenterGapDp - 24.dp).coerceAtMost(28.dp)
    } else {
        0.dp
    }
    val targetCompactWidth = resolveCompactTargetWidth(settings, primary, cutoutBoost, maxAvailableWidth)

    // Smooth compact-to-compact width glide (when switching activities in compact mode)
    val animatedCompactWidth by animateDpAsState(
        targetValue = targetCompactWidth,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.85f, stiffness = 460f)
        },
        label = "compactPillWidth"
    )

    val configuration = LocalConfiguration.current
    val notificationHasQuickOtp = (primary as? IslandActivity.Notification)?.let { notification ->
        notification.otpCode != null && !notification.isContentRedacted && settings.otpQuickCopyEnabled
    } == true
    val expandedTargetWidth = resolveExpandedPanelWidthDp(
        category = category,
        settings = settings,
        maxAvailableWidthDp = maxAvailableWidth.value,
        screenWidthDp = configuration.screenWidthDp.toFloat(),
        callStatus = (primary as? IslandActivity.Call)?.callStatus,
        notificationHasQuickOtp = notificationHasQuickOtp,
        connectivityKind = (primary as? IslandActivity.Connectivity)?.kind
    ).dp

    val compactHeightPx = with(density) { compactHeight.roundToPx().coerceAtLeast(1) }
    val compactWidthPx = with(density) { animatedCompactWidth.roundToPx().coerceAtLeast(1) }
    val expandedWidthPx = with(density) {
        expandedTargetWidth.roundToPx().coerceAtLeast(compactWidthPx)
    }
    val defaultExpandedHeightPx = with(density) { 188.dp.roundToPx().coerceAtLeast(compactHeightPx) }
    val cachedExpandedHeightPx = remember { mutableIntStateOf(defaultExpandedHeightPx) }

    val compactRadiusPx = compactHeightPx * 0.5f
    val expandedRadiusPx = with(density) { DynovaRadius.CapsuleExpanded.toPx() }
    val morphState = morphAnim.asState()
    val morphShape = remember(morphState, compactRadiusPx, expandedRadiusPx) {
        MorphCapsuleShape(morphState, compactRadiusPx, expandedRadiusPx)
    }

    val showSplitDroplet = isSplit && morphController.splitReady.value
    val dropletGap by animateDpAsState(
        targetValue = if (showSplitDroplet) 8.dp else 0.dp,
        animationSpec = if (isReducedMotion) snap() else motion.metaballDetachSpring(),
        label = "dropletGap"
    )
    val dropletSize by animateDpAsState(
        targetValue = if (showSplitDroplet) compactHeight else 0.dp,
        animationSpec = if (isReducedMotion) snap() else motion.metaballDetachSpring(),
        label = "dropletSize"
    )

    // Tactile gel squish + restrained rubber-band follow on compact pill press
    val tactile = rememberIslandTactilePhysics(
        isExpanded = isExpanded,
        titaniumEnabled = settings.titanium.enabled,
        isReducedMotion = isReducedMotion
    )

    // Dynamic accent color + 3-color Concert Palette (resolved by pure helpers in IslandShellPalette.kt)
    val accentColor: Color? = remember(primary, settings.adaptiveAlbumAccent, settings.titanium.enabled, settings.titanium.colorfulEffects) {
        resolveIslandAccentColor(
            primary = primary,
            adaptiveAlbumAccent = settings.adaptiveAlbumAccent,
            titaniumEnabled = settings.titanium.enabled,
            titaniumColorfulEffects = settings.titanium.colorfulEffects
        )
    }

    val concertPalette: ConcertPalette = remember(
        primary?.activityKey,
        (primary as? IslandActivity.Music)?.trackSignature,
        (primary as? IslandActivity.Music)?.accentColorArgb,
        settings.adaptiveAlbumAccent,
        visualProfile?.accent,
        (primary as? IslandActivity.Battery)?.isLowBattery,
        (primary as? IslandActivity.Connectivity)?.kind,
        settings.titanium.enabled, settings.titanium.colorfulEffects
    ) {
        resolveIslandConcertPalette(
            primary = primary,
            adaptiveAlbumAccent = settings.adaptiveAlbumAccent,
            titaniumEnabled = settings.titanium.enabled,
            titaniumColorfulEffects = settings.titanium.colorfulEffects,
            profileAccent = visualProfile?.accent,
            accentColor = accentColor
        )
    }

    // Static panel colour is independent from animation/light switches and can be disabled.
    val surfacePalette = category?.let { cat ->
        activitySurfacePalette(cat, visualProfile?.accent ?: ActivityAccent.AUTO,
            albumColor = (primary as? IslandActivity.Music)?.accentColorArgb
                ?.takeIf { settings.adaptiveAlbumAccent }?.let { Color(it) },
            lowBattery = (primary as? IslandActivity.Battery)?.let { it.isLowBattery && !it.isCharging } == true)
    }

    // Transient edge glow + arrival bloom/comet sweep (read strictly in DrawScope / GPU layer!)
    val arrivalEffects = rememberIslandArrivalEffects(
        activePres = activePres,
        canAnimateAmbient = canAnimateAmbient,
        activityLightEnabled = activityLightEnabled,
        entryStyle = settings.notificationEntryStyle,
        lightSweepEnabled = settings.notificationLightSweepEnabled
    )

    // Is live concert music edge light-show active right now?
    val isMusicLightShowActive = !logicalHidden &&
        primary != null &&
        activityLightEnabled &&
        screenInteractive &&
        activityLightMode != EdgeLightShowMode.OFF

    // Unified gesture modifier (compact: tap/long-press/swipe/pull-down; expanded: empty-space tap & swipe-up collapse)
    val capsuleInputModifier = buildIslandGestureModifier(
        isExpanded = isCard,
        replyOpen = replyOpen,
        isInlinePreview = isInlinePreview,
        settings = settings,
        coordinator = coordinator,
        onPressedChange = tactile.onPressedChange,
        onRubberBandDrag = tactile.onRubberBandDrag,
        onDragWindowStart = onDragWindowStart,
        onDragWindowEnd = onDragWindowEnd
    )

    val effectiveCenterGap = if (!isInlinePreview) cutoutCenterGapDp else 0.dp
    val dropletVisible = dropletSize > 2.dp && cachedSecondary != null && !isExpanded
    val showMetaballGoo = !colors.isLight &&
        settings.agslLiquidShaderEnabled &&
        settings.pureOledBlackCapsule &&
        dropletVisible

    // Pre-resolved capsule glass fill & specular border colors (0 allocations per frame!)
    val capsuleSurfaceColors = rememberCapsuleSurfaceColors(settings.pureOledBlackCapsule)
    val shellSurfaceStyle = IslandMorphSurfaceStyle(
        morphState = morphState,
        edgeGlowState = arrivalEffects.edgeGlow.asState(),
        arrivalSweepState = arrivalEffects.arrivalComet.asState(),
        compactSweepEnabled = canAnimateAmbient && activityLightEnabled && settings.activityColorsEnabled,
        activityCategory = category,
        compactRadiusPx = compactRadiusPx,
        expandedRadiusPx = expandedRadiusPx,
        surfaceColors = capsuleSurfaceColors,
        colors = colors,
        isNotificationPrimary = primary is IslandActivity.Notification,
        glassOpacity = settings.glassOpacity,
        activityColorsEnabled = settings.activityColorsEnabled,
        surfacePalette = surfacePalette,
        metallicRim = settings.titanium.enabled || settings.legacyAdditions.metallicRim,
        rimIntensity = (if (settings.titanium.enabled) settings.titanium.edgeIntensity else settings.legacyAdditions.rimIntensity).coerceIn(0f, 1f),
        accentColor = accentColor,
        titaniumDarkShell = settings.titanium.enabled && !colors.isLight &&
            colors.mode != DynovaThemeMode.NOIR_GLASS
    )
    val expandedMeasureMaxHeightPx = with(density) { 420.dp.roundToPx() }
    val hasExpandedHeightCallback = onExpandedHeightMeasured != null
    val morphMeasurePolicy = remember(
        compactWidthPx, compactHeightPx, expandedWidthPx,
        expandedMeasureMaxHeightPx, hasExpandedHeightCallback, activityDesign
    ) {
        IslandMorphMeasurePolicy(
            morphState = morphState,
            compactWidthPx = compactWidthPx,
            compactHeightPx = compactHeightPx,
            expandedWidthPx = expandedWidthPx,
            cachedExpandedHeightPx = cachedExpandedHeightPx,
            hasExpandedHeightCallback = hasExpandedHeightCallback,
            expandedMeasureMaxHeightPx = expandedMeasureMaxHeightPx,
            activityDesign = activityDesign
        )
    }

    // Root container — all physics read strictly inside graphicsLayer (ZERO composition invalidations!)
    Box(
        modifier = modifier.graphicsLayer {
            val presence = presenceAnim.value.coerceIn(0f, 1.08f)
            val m = morphState.value.coerceIn(0f, 1f)
            val arrival = arrivalEffects.arrivalComet.value
            val wave = if (arrival in 0.01f..0.99f) {
                sin(arrival * PI.toFloat()) * (1f - 0.55f * m)
            } else {
                0f
            }
            val dx = tactile.smoothDragX.value
            val dy = tactile.smoothDragY.value
            val rubberX = (abs(dx) / 300f).coerceIn(0f, 0.036f)
            val rubberY = (dy.coerceAtLeast(0f) / 220f).coerceIn(0f, 0.055f)
            val presenceScaleX = 0.48f + 0.52f * presence
            val presenceScaleY = 0.42f + 0.58f * presence

            transformOrigin = TransformOrigin(0.5f, 0f)
            alpha = (presence / 0.72f).coerceIn(0f, 1f)
            scaleX = (tactile.pressScaleX.value + wave * arrivalEffects.entryAmpX + rubberX) * presenceScaleX
            scaleY = (tactile.pressScaleY.value + wave * arrivalEffects.entryAmpY + rubberY) * presenceScaleY
            translationX = dx
            translationY = dy
        },
        contentAlignment = Alignment.TopCenter
    ) {
        // Layer A: Android 13+ AGSL Metaball Liquid-Mercury Bridge during Multi-Island split/merge
        if (showMetaballGoo) {
            MetaballSplitBackdrop(
                animatedCompactWidth = animatedCompactWidth,
                compactHeight = compactHeight,
                dropletGap = dropletGap,
                dropletSize = dropletSize
            )
        }

        // The primary shell is centered independently of the secondary droplet. A Row
        // centered as a group shifts the shell by half the droplet width on every split.
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Layout(
                modifier = Modifier
                    .testTag("dynova_morph_shell")
                    .semantics {
                        if (activePres.isTestModeActive) {
                            stateDescription = if (isFa) "سناریوی نمونه شبیه‌سازی‌شده" else "Simulated sample scenario"
                        }
                    }
                    .graphicsLayer {
                        clip = true
                        shape = morphShape
                    }
                    .islandMorphSurface(shellSurfaceStyle)
                    .dynovaEdgeLightShow(
                        cornerRadius = DynovaRadius.CapsuleExpanded,
                        mode = if (isMusicLightShowActive) activityLightMode else EdgeLightShowMode.OFF,
                        palette = concertPalette,
                        isMusicDancing = isMusicLightShowActive,
                        intensity = activityLightIntensity,
                        isCompactPill = !isExpanded,
                        arrivalSweepState = if (arrivalEffects.enableArrivalSweep) arrivalEffects.arrivalComet.asState() else null,
                        dynamicCornerRadiusPx = {
                            val m = morphState.value.coerceIn(0f, 1f)
                            compactRadiusPx + (expandedRadiusPx - compactRadiusPx) * m
                        },
                        animateContinuously = canAnimateAmbient,
                        agslEnabled = settings.agslLiquidShaderEnabled
                    )
                    .then(capsuleInputModifier),
                content = {
                    if (composeCompact) {
                        Box(
                            modifier = Modifier
                                .layoutId(SLOT_COMPACT)
                                .fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CompactCapsuleContent(
                                activity = primary,
                                settings = settings,
                                coordinator = coordinator,
                                artworkCache = artworkCache,
                                artworkVersion = artworkVersion,
                                palette = concertPalette,
                                copiedOtp = copiedOtp,
                                totalNotificationCount = activePres.totalNotificationCount,
                                compactHeight = compactHeight,
                                centerCameraGap = effectiveCenterGap,
                                liveBatteryPercent = liveBatteryPercent,
                                screenInteractive = screenInteractive,
                                isFa = isFa
                            )
                        }
                    }

                    if (composeExpanded) {
                        ExpandedPanelSlot(
                            activePres = activePres,
                            cachedExpandedPres = cachedExpandedPres,
                            isExpanded = isExpanded,
                            settings = settings,
                            coordinator = coordinator,
                            artworkCache = artworkCache,
                            artworkVersion = artworkVersion,
                            quickActionState = quickActionState,
                            replyOpen = replyOpen,
                            copiedOtp = copiedOtp,
                            concertPalette = concertPalette,
                            activityLightIntensity = activityLightIntensity,
                            activityLightEnabled = activityLightEnabled,
                            canAnimateAmbient = canAnimateAmbient,
                            screenInteractive = screenInteractive,
                            isInlinePreview = isInlinePreview,
                            cutoutTopClearanceDp = cutoutTopClearanceDp,
                            isFa = isFa,
                            onOpenDynovaSettings = onOpenDynovaSettings,
                            onCollapsePanel = { coordinator.collapseToCompact() },
                            onExpandedHeightMeasured = onExpandedHeightMeasured
                        )
                    }
                },
                measurePolicy = morphMeasurePolicy
            )

            // Detached Secondary Liquid Droplet (smoothly pops out AND merges back!)
            val dropAct = liveSecondary ?: cachedSecondary
            if (dropletVisible && dropAct != null && dropletSize >= 12.dp) {
                val dropletFrac = (dropletSize / compactHeight).coerceIn(0f, 1f)
                GlassSurface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .absoluteOffset(x = animatedCompactWidth / 2 + dropletGap + dropletSize / 2)
                        .size(dropletSize)
                        .graphicsLayer { alpha = (dropletFrac * 1.15f).coerceIn(0f, 1f) }
                        .then(
                            if (isSplit) {
                                Modifier.dynovaPressable(onClick = { coordinator.onSecondaryPillTap() })
                            } else {
                                Modifier
                            }
                        ),
                    cornerRadius = dropletSize / 2,
                    level = GlassElevationLevel.Level4,
                    isCapsule = true,
                    isCompactHardwarePill = true,
                    drawOuterShadow = false
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        SecondaryDropletGlyph(
                            activity = dropAct,
                            artworkCache = artworkCache,
                            artworkVersion = artworkVersion,
                            dropletSize = dropletSize,
                            screenInteractive = screenInteractive
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedPanelSlot(
    activePres: IslandPresentation,
    cachedExpandedPres: IslandPresentation,
    isExpanded: Boolean,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    quickActionState: QuickActionState,
    replyOpen: Boolean,
    copiedOtp: String?,
    concertPalette: ConcertPalette,
    activityLightIntensity: Float,
    activityLightEnabled: Boolean,
    canAnimateAmbient: Boolean,
    screenInteractive: Boolean,
    isInlinePreview: Boolean,
    cutoutTopClearanceDp: Dp,
    isFa: Boolean,
    onOpenDynovaSettings: (() -> Unit)?,
    onCollapsePanel: () -> Unit,
    onExpandedHeightMeasured: ((Int) -> Unit)?
) {
    val colors = DynovaTheme.colors
    val auroraActivity = if (isExpanded) activePres.primaryActivity else cachedExpandedPres.primaryActivity
    // Music obeys its own aurora switch. Other live activities use the existing
    // edge-glow switch and a softer activity-coloured ambient wash.
    val showExpandedAurora = !colors.isLight && auroraActivity != null &&
        if (auroraActivity is IslandActivity.Music) settings.musicAuroraBackdrop && activityLightEnabled else activityLightEnabled
    val expSnap = if (isExpanded) activePres else cachedExpandedPres
    val expAct = expSnap.primaryActivity
    var titaniumMovieRevealed by remember(isExpanded, settings.titanium.enabled, expAct?.activityKey) { mutableStateOf(false) }
    val observeMovieHold = settings.titanium.enabled && isExpanded && !replyOpen && !titaniumMovieRevealed
    val showMovieButton = !replyOpen && if (settings.titanium.enabled) titaniumMovieRevealed else settings.legacyAdditions.movieButtonInPanel
    val showSampleBadge = expSnap.isTestModeActive && !(expSnap.showQuickActions || expAct == null)
    var movieChooserOpen by remember(expAct?.activityKey) { mutableStateOf(false) }
    DisposableEffect(movieChooserOpen) {
        if (movieChooserOpen) coordinator.onUserControlDragChanged(true)
        onDispose { if (movieChooserOpen) coordinator.onUserControlDragChanged(false) }
    }
    LaunchedEffect(isExpanded) { if (!isExpanded) movieChooserOpen = false }
    val topPad = when {
        expAct is IslandActivity.Timer && isInlinePreview -> 7.dp
        expAct is IslandActivity.Timer -> 7.dp + cutoutTopClearanceDp
        isInlinePreview -> 14.dp
        else -> 14.dp + cutoutTopClearanceDp
    }

    Box(
        modifier = Modifier
            .layoutId(SLOT_EXPANDED)
            .testTag("activity_panel_${expAct?.visualCategory()?.name ?: "QUICK_ACTIONS"}")
            .pointerInput(observeMovieHold) {
                if (!observeMovieHold) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val endedEarly = withTimeoutOrNull(2_000L) {
                        var stillHolding = true
                        while (stillHolding) {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val tracked = event.changes.firstOrNull { it.id == down.id }
                            stillHolding = tracked != null && tracked.pressed && !tracked.isConsumed &&
                                (tracked.position - down.position).getDistance() <= viewConfiguration.touchSlop &&
                                event.changes.count { it.pressed } == 1
                        }
                        true
                    }
                    if (endedEarly == null) titaniumMovieRevealed = true
                }
            }
            .fillMaxWidth()
            .onSizeChanged { onExpandedHeightMeasured?.invoke(it.height) }
    ) {
        // Preview parity: every expanded panel sits on a tinted glass veil, not only music. The
        // preview's PanelAuroraVeil uses the activity accent as primary and the next palette stop as
        // secondary. Music keeps the richer mesh backdrop it already had; everything else gets the
        // veil so a call panel and a timer panel are no longer flat sheets.
        if (showExpandedAurora && expAct is IslandActivity.Music) {
            DynovaMusicAuroraBackdrop(
                palette = concertPalette,
                isPlaying = expAct.isPlaying && screenInteractive && isExpanded,
                animateContinuously = canAnimateAmbient && isExpanded,
                intensity = activityLightIntensity * if (colors.mode == com.dynova.domain.model.DynovaThemeMode.NOIR_GLASS) 0.22f else 1f,
                agslEnabled = settings.agslLiquidShaderEnabled,
                modifier = Modifier.matchParentSize()
            )
        } else if (activityLightEnabled || expAct == null) {
            PanelAuroraVeil(
                primary = concertPalette.primary,
                secondary = concertPalette.secondary,
                intensity = activityLightIntensity * if (colors.mode == com.dynova.domain.model.DynovaThemeMode.NOIR_GLASS) 0.30f else 0.75f,
                animate = canAnimateAmbient && isExpanded,
                modifier = Modifier.matchParentSize().clip(RoundedCornerShape(28.dp))
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expAct is IslandActivity.Music || settings.titanium.enabled || movieChooserOpen || settings.legacyAdditions.fullNotificationBody && expAct is IslandActivity.Notification) Modifier.heightIn(max = 396.dp).verticalScroll(rememberScrollState()) else Modifier)
                .padding(
                    start = if (expAct is IslandActivity.Timer) 15.dp else 16.dp,
                    end = if (expAct is IslandActivity.Timer) 15.dp else 16.dp,
                    top = topPad,
                    bottom = if (expAct is IslandActivity.Timer) 11.dp else 14.dp
                )
                .testTag("expanded_panel_scroll_viewport")
        ) {
            if (movieChooserOpen) {
                MovieModeChooser(settings.activeMovieDurationMinutes(), isFa,
                    onCancel = { movieChooserOpen = false },
                    onConfirm = { minutes -> movieChooserOpen = false; coordinator.startMovieModeWithDuration(minutes) })
            } else {
                // Preview parity: the panel opens with a datum row naming the activity, an orb in
                // its accent colour and an in-panel collapse control. Before this the panel began
                // with content and the only way out was the gesture.
                val datum = when (expAct) {
                    is IslandActivity.Timer -> {
                        val t = expAct
                        if (t.mode == TimerMode.COUNTDOWN && t.totalDurationMs > 0L) {
                            val remaining = computeTimerDisplayMs(t, coordinator.clock.elapsedRealtime())
                            val end = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                                .format(java.util.Date(coordinator.clock.currentTimeMillis() + remaining))
                            if (isFa) "پایان $end" else "Ends $end"
                        } else null
                    }
                    else -> null
                }
                val timerActivity = expAct is IslandActivity.Timer
                PanelDatumRow(
                    activity = expAct,
                    accent = concertPalette.primary,
                    isFa = isFa,
                    onCollapse = { coordinator.notifyUserInteraction(); onCollapsePanel() },
                    trailingDatum = datum,
                    height = if (timerActivity) 39.dp else 24.dp,
                    sampleBadge = if (timerActivity && showSampleBadge) {
                        { SampleScenarioBadge(isFa = isFa) }
                    } else null
                )
                Spacer(Modifier.height(6.dp))
                ExpandedPanelTopBar(
                    showMovieButton = showMovieButton,
                    reserveMovieRow = settings.titanium.enabled && !replyOpen && !timerActivity,
                    showSampleBadge = showSampleBadge && !timerActivity,
                    isFa = isFa,
                    onMovieModeClick = { coordinator.notifyUserInteraction(); movieChooserOpen = true }
                )
                ExpandedActivityBody(
                    expSnap = expSnap,
                    expAct = expAct,
                    settings = settings,
                    coordinator = coordinator,
                    artworkCache = artworkCache,
                    artworkVersion = artworkVersion,
                    quickActionState = quickActionState,
                    replyOpen = replyOpen,
                    copiedOtp = copiedOtp,
                    concertPalette = concertPalette,
                    screenInteractive = screenInteractive,
                    sceneMotion = canAnimateAmbient && isExpanded,
                    sceneLight = activityLightEnabled,
                    isExpanded = isExpanded,
                    isFa = isFa,
                    onOpenDynovaSettings = onOpenDynovaSettings
                )

                // Multi-activity quick-switch strip when 2+ live events exist
                if (expSnap.allActiveActivities.size >= 2 && !replyOpen) {
                    Spacer(modifier = Modifier.height(8.dp))
                    MultiActivitySwitcherFooter(
                        activities = expSnap.allActiveActivities,
                        activeKey = expAct?.activityKey,
                        onSwitch = {
                            coordinator.executeGesture(GestureAction.SWITCH_ACTIVITY)
                        },
                        isFa = isFa
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedPanelTopBar(
    showMovieButton: Boolean,
    reserveMovieRow: Boolean,
    showSampleBadge: Boolean,
    isFa: Boolean,
    onMovieModeClick: () -> Unit
) {
    if (showMovieButton || showSampleBadge || reserveMovieRow) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = if (reserveMovieRow) 48.dp else 0.dp).testTag("expanded_panel_top_bar"),
            horizontalArrangement = if (showMovieButton) Arrangement.SpaceBetween else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showSampleBadge) {
                SampleScenarioBadge(isFa = isFa)
            }
            if (showMovieButton) {
                IslandPillButton(label = if (isFa) "حالت فیلم" else "Movie mode",
                    icon = DynovaIcons.EyeOff, accent = null, filled = false,
                    onClick = onMovieModeClick)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ExpandedActivityBody(
    expSnap: IslandPresentation,
    expAct: IslandActivity?,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    quickActionState: QuickActionState,
    replyOpen: Boolean,
    copiedOtp: String?,
    concertPalette: ConcertPalette,
    screenInteractive: Boolean,
    sceneMotion: Boolean,
    sceneLight: Boolean,
    isExpanded: Boolean,
    isFa: Boolean,
    onOpenDynovaSettings: (() -> Unit)?
) {
    when {
        expSnap.showQuickActions || expAct == null -> {
            ExpandedQuickActionsContent(
                settings = settings,
                quickActionState = quickActionState,
                coordinator = coordinator,
                recentOtpCode = expSnap.lastOtpCode,
                recentOtpKey = expSnap.lastOtpKey,
                copiedOtp = copiedOtp,
                isFa = isFa,
                onOpenDynovaSettings = onOpenDynovaSettings
            )
        }
        expAct is IslandActivity.Call -> {
            ExpandedCallContent(
                call = expAct,
                coordinator = coordinator,
                artworkCache = artworkCache,
                artworkVersion = artworkVersion,
                screenInteractive = screenInteractive && isExpanded,
                sceneMotion = sceneMotion,
                sceneLight = sceneLight,
                isFa = isFa
            )
        }
        expAct is IslandActivity.Music -> {
            ExpandedMusicContent(
                music = expAct,
                displayState = expSnap.displayState,
                settings = settings,
                coordinator = coordinator,
                artworkCache = artworkCache,
                artworkVersion = artworkVersion,
                palette = concertPalette,
                screenInteractive = screenInteractive && isExpanded,
                isFa = isFa
            )
        }
        expAct is IslandActivity.Notification -> {
            ExpandedNotificationContent(
                notif = expAct,
                settings = settings,
                coordinator = coordinator,
                artworkCache = artworkCache,
                artworkVersion = artworkVersion,
                replyOpen = replyOpen && isExpanded,
                copiedOtp = copiedOtp,
                notifIndex = expSnap.activeNotificationIndex,
                notifCount = expSnap.totalNotificationCount,
                isFa = isFa
            )
        }
        expAct is IslandActivity.Timer -> {
            ExpandedTimerContent(
                timer = expAct,
                coordinator = coordinator,
                screenInteractive = screenInteractive && isExpanded,
                isFa = isFa,
                sampleMode = expSnap.isTestModeActive || expAct.isTestSimulation
            )
        }
        expAct is IslandActivity.Battery -> {
            ExpandedBatteryContent(
                battery = expAct,
                sceneMotion = sceneMotion,
                isFa = isFa
            )
        }
        expAct is IslandActivity.Connectivity -> {
            ExpandedConnectivityContent(
                conn = expAct,
                coordinator = coordinator,
                sceneMotion = sceneMotion,
                isFa = isFa
            )
        }
    }
}

@Composable
private fun MetaballSplitBackdrop(
    animatedCompactWidth: Dp,
    compactHeight: Dp,
    dropletGap: Dp,
    dropletSize: Dp
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.dynovaMetaballBackdrop(
                enabled = true,
                blurRadiusDp = 7.dp,
                fillColor = Color.Black
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.width(dropletGap + dropletSize))
            Box(
                modifier = Modifier
                    .width(animatedCompactWidth)
                    .height(compactHeight)
                    .clip(CircleShape)
                    .background(Color.Black)
            )
            if (dropletGap > 0.dp) {
                Spacer(modifier = Modifier.width(dropletGap))
            }
            Box(
                modifier = Modifier
                    .size(dropletSize)
                    .clip(CircleShape)
                    .background(Color.Black)
            )
        }
    }
}
/**
 * Non-interactive disclosure pill shown on the floating overlay whenever a simulated Test Lab
 * scenario is being rendered over other apps. Shares the existing top action row in Titanium /
 * movie-button panels so settled Titanium panel heights remain unchanged.
 */
@Composable
private fun SampleScenarioBadge(isFa: Boolean, modifier: Modifier = Modifier) {
    val colors = DynovaTheme.colors
    val accent = SignalAmber
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .testTag("island_sample_badge")
            .clip(shape)
            .background(accent.copy(alpha = if (colors.isLight) 0.18f else 0.16f))
            .border(0.75.dp, accent.copy(alpha = 0.55f), shape)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(5.dp))
        DynovaText(
            text = if (isFa) "نمونه" else "SAMPLE",
            style = DynovaTheme.typography.caption,
            color = accent,
            maxLines = 1
        )
    }
}

// ============================================================================================
// COMPACT DUAL-WING HARDWARE-FUSED PILL VIEWS (CAMERA-CUTOUT SAFE!)
// ============================================================================================

/**
 * Hardware camera-safe compact shell: renders [leading] in the left wing and [trailing] in the
 * right wing, leaving the exact physical punch-hole center (`centerCameraGap`) 100% pure `#000000`
 * when overlapping a center selfie camera, or rendering an optional [centerLabel] when below the
 * status bar / on corner-camera devices.
 */
@Composable
private fun CompactWingFrame(
    centerCameraGap: Dp,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    centerLabel: String? = null,
    centerColor: Color = DynovaTheme.colors.textHeadline
) {
    // Physical camera cutout lives at geometric horizontal center in LTR screen space
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (centerCameraGap > 0.dp) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    leading()
                }
                // Pure #000000 camera lens void — zero pixels ever obstruct the physical camera!
                Spacer(modifier = Modifier.width(centerCameraGap))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    trailing()
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                leading()
                if (!centerLabel.isNullOrBlank()) {
                    DynovaText(
                        text = centerLabel,
                        style = DynovaTheme.typography.label,
                        color = centerColor,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                trailing()
            }
        }
    }
}

@Composable
private fun SmallCapsuleContent(
    activity: IslandActivity,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    compactHeight: Dp,
    centerCameraGap: Dp,
    screenInteractive: Boolean
) {
    val value = when (activity) {
        is IslandActivity.Battery -> "${activity.percentage}%"
        is IslandActivity.Connectivity -> activity.batteryPercent?.let { "$it%" } ?: "•"
        is IslandActivity.Music -> if (activity.isPlaying) "♪" else "Ⅱ"
        is IslandActivity.Call -> "●"
        is IslandActivity.Timer -> "◷"
        is IslandActivity.Notification -> "•"
    }
    CompactWingFrame(
        centerCameraGap = centerCameraGap,
        leading = {
            SecondaryDropletGlyph(activity, artworkCache, artworkVersion,
                (compactHeight - 8.dp).coerceAtLeast(24.dp), screenInteractive)
        },
        trailing = {
            DynovaText(text = value, style = DynovaTheme.typography.captionTabular,
                color = DynovaTheme.colors.textHeadline, maxLines = 1)
        }
    )
}

@Composable
private fun CompactCapsuleContent(
    activity: IslandActivity?,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    palette: ConcertPalette,
    copiedOtp: String?,
    totalNotificationCount: Int,
    compactHeight: Dp,
    centerCameraGap: Dp,
    liveBatteryPercent: Int?,
    screenInteractive: Boolean,
    isFa: Boolean
) {

    when (activity) {
        null -> {
            CompactIdlePill(
                settings = settings,
                coordinator = coordinator,
                screenInteractive = screenInteractive,
                centerCameraGap = centerCameraGap,
                liveBatteryPercent = liveBatteryPercent
            )
        }
        is IslandActivity.Music -> {
            CompactMusicPill(
                compactHeight = compactHeight,
                activity = activity,
                settings = settings,
                artworkCache = artworkCache,
                artworkVersion = artworkVersion,
                palette = palette,
                screenInteractive = screenInteractive,
                centerCameraGap = centerCameraGap,
            )
        }
        is IslandActivity.Call -> {
            CompactCallPill(
                activity = activity,
                coordinator = coordinator,
                screenInteractive = screenInteractive,
                isFa = isFa,
                centerCameraGap = centerCameraGap
            )
        }
        is IslandActivity.Timer -> {
            CompactTimerPill(
                compactHeight = compactHeight,
                activity = activity,
                coordinator = coordinator,
                screenInteractive = screenInteractive,
                isFa = isFa,
                centerCameraGap = centerCameraGap,
            )
        }
        is IslandActivity.Battery -> {
            CompactBatteryPill(
                activity = activity,
                isFa = isFa,
                centerCameraGap = centerCameraGap
            )
        }
        is IslandActivity.Connectivity -> {
            CompactConnectivityPill(
                compactHeight = compactHeight,
                activity = activity,
                isFa = isFa,
                centerCameraGap = centerCameraGap,
            )
        }
        is IslandActivity.Notification -> {
            CompactNotificationPill(
                compactHeight = compactHeight,
                activity = activity,
                settings = settings,
                coordinator = coordinator,
                artworkCache = artworkCache,
                artworkVersion = artworkVersion,
                copiedOtp = copiedOtp,
                totalNotificationCount = totalNotificationCount,
                screenInteractive = screenInteractive,
                isFa = isFa,
                centerCameraGap = centerCameraGap,
            )
        }
    }
}


@Composable
private fun CompactIdlePill(
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    screenInteractive: Boolean,
    centerCameraGap: Dp,
    liveBatteryPercent: Int?
) {
    val colors = DynovaTheme.colors
    if (settings.showClockWhenIdle) {
        val timeText = rememberLiveClockLabel(coordinator, screenInteractive)
        CompactWingFrame(
            centerCameraGap = centerCameraGap,
            leading = {
                DynovaText(
                    text = timeText,
                    style = DynovaTheme.typography.captionTabular,
                    color = colors.textHeadline.copy(alpha = 0.90f),
                    maxLines = 1
                )
            },
            trailing = {
                if (liveBatteryPercent != null) {
                    DynovaText(
                        text = "$liveBatteryPercent%",
                        style = DynovaTheme.typography.captionTabular,
                        color = colors.textSecondary,
                        maxLines = 1
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.textSecondary.copy(alpha = 0.55f))
                    )
                }
            }
        )
    } else {
        // Stealth iPhone 16 Pro resting hardware capsule — minimalist optical lens dot
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(colors.borderStrong.copy(alpha = 0.28f))
            )
        }
    }
}

@Composable
private fun CompactMusicPill(
    compactHeight: Dp,
    activity: IslandActivity.Music,
    settings: DynovaSettings,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    palette: ConcertPalette,
    screenInteractive: Boolean,
    centerCameraGap: Dp
) {
    val colors = DynovaTheme.colors
    val badgeSize = (compactHeight - 12.dp).coerceIn(20.dp, 30.dp)
    val animateLive = activity.isPlaying && screenInteractive && !DynovaTheme.motion.batterySaverActive && !settings.batterySaverMode
    CompactWingFrame(
        centerCameraGap = centerCameraGap,
        centerLabel = activity.title ?: activity.appName,
        leading = {
            if (settings.showAlbumArtwork) {
                if (settings.musicVisualizerStyle == MusicVisualizerStyle.VINYL_STUDIO) {
                    DynovaSpinningVinylDisc(
                        size = badgeSize,
                        isPlaying = activity.isPlaying && screenInteractive,
                        palette = palette,
                        animateContinuously = animateLive
                    ) { labelSize ->
                        MusicArtworkView(
                            artworkKey = activity.artworkCacheKey,
                            trackSignature = "${activity.trackSignature}_$artworkVersion",
                            artworkCache = artworkCache,
                            size = labelSize,
                            cornerRadius = labelSize / 2,
                            rotate = false,
                            showSoftHalo = false
                        )
                    }
                } else {
                    MusicArtworkView(
                        artworkKey = activity.artworkCacheKey,
                        trackSignature = "${activity.trackSignature}_$artworkVersion",
                        artworkCache = artworkCache,
                        size = badgeSize,
                        cornerRadius = (badgeSize / 3).coerceAtLeast(6.dp),
                        rotate = false,
                        showSoftHalo = false
                    )
                }
            } else {
                DynovaIcon(
                    imageVector = DynovaIcons.MusicNote,
                    contentDescription = null,
                    tint = palette.primary,
                    size = 16.dp
                )
            }
        },
        trailing = {
            if (settings.musicWingMode == 0 && settings.companionEnabled) {
                val phase = if (animateLive && !DynovaTheme.motion.animationsSuppressed && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                    val transition = rememberInfiniteTransition(label = "companionWing")
                    val value by transition.animateFloat(-1f, 1f,
                        infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "wingMotion")
                    value
                } else 0f
                Image(painter = painterResource(R.drawable.pixel_companion_face), contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier.size(badgeSize).graphicsLayer { rotationZ = phase * 3f })
            } else if (settings.musicWingMode == 2 && settings.showAlbumArtwork) {
                MusicArtworkView(artworkKey = activity.artworkCacheKey,
                    trackSignature = "${activity.trackSignature}_wing_$artworkVersion", artworkCache = artworkCache,
                    size = badgeSize, cornerRadius = (badgeSize / 3).coerceAtLeast(6.dp),
                    rotate = false, showSoftHalo = false)
            } else if (settings.waveformEnabled && activity.isTestSimulation) {
                DynovaMusicVisualizer(
                    isPlaying = activity.isPlaying && screenInteractive,
                    style = settings.musicVisualizerStyle,
                    palette = palette,
                    modifier = Modifier.size(width = 25.dp, height = 16.dp),
                    trackSeed = activity.trackSignature.hashCode(),
                    compact = true,
                    animateContinuously = animateLive
                )
            } else {
                DynovaIcon(
                    imageVector = if (activity.isPlaying) DynovaIcons.Pause else DynovaIcons.Play,
                    contentDescription = null,
                    tint = colors.iconActive,
                    size = 15.dp
                )
            }
        }
    )
}

@Composable
private fun CompactCallPill(
    activity: IslandActivity.Call,
    coordinator: IslandCoordinator,
    screenInteractive: Boolean,
    isFa: Boolean,
    centerCameraGap: Dp
) {
    val nowMs = rememberOneSecondTicker(
        coordinator = coordinator,
        enabled = screenInteractive && activity.callStatus == CallStatus.ACTIVE && activity.callStartElapsedMs != null
    )
    val durationLabel = if (activity.callStatus == CallStatus.INCOMING) {
        if (isFa) "تماس" else "Call"
    } else {
        val start = activity.callStartElapsedMs ?: nowMs
        TimeFormatter.formatDuration((nowMs - start).coerceAtLeast(0L))
    }
    CompactWingFrame(
        centerCameraGap = centerCameraGap,
        centerLabel = activity.callerLabel ?: activity.appName,
        leading = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                DynovaIcon(
                    imageVector = DynovaIcons.Phone,
                    contentDescription = null, tint = SignalEmerald,
                    size = 15.dp
                )
                if (centerCameraGap > 0.dp && activity.callStatus == CallStatus.ACTIVE) {
                    DynovaText(
                        text = durationLabel,
                        style = DynovaTheme.typography.captionTabular,
                        color = SignalEmerald,
                        maxLines = 1
                    )
                }
            }
        },
        trailing = {
            if (centerCameraGap > 0.dp && activity.callStatus == CallStatus.ACTIVE && activity.isTestSimulation) {
                DynovaWaveform(
                    isPlaying = screenInteractive,
                    barCount = 5,
                    width = 19.dp,
                    height = 13.dp,
                    color = SignalEmerald
                )
            } else {
                DynovaText(
                    text = durationLabel,
                    style = DynovaTheme.typography.captionTabular,
                    color = SignalEmerald,
                    maxLines = 1
                )
            }
        }
    )
}

@Composable
private fun CompactTimerPill(
    compactHeight: Dp,
    activity: IslandActivity.Timer,
    coordinator: IslandCoordinator,
    screenInteractive: Boolean,
    isFa: Boolean,
    centerCameraGap: Dp
) {
    val badgeSize = (compactHeight - 12.dp).coerceIn(20.dp, 30.dp)
    val nowMs = rememberOneSecondTicker(
        coordinator = coordinator,
        enabled = screenInteractive && activity.isRunning && !activity.isFinished
    )
    val displayMs = computeTimerDisplayMs(activity, nowMs)
    val label = if (activity.isFinished) {
        if (isFa) "پایان" else "00:00"
    } else {
        TimeFormatter.formatDuration(displayMs)
    }
    val timerFraction = if (activity.mode == TimerMode.COUNTDOWN && activity.totalDurationMs > 0L) {
        (displayMs.toFloat() / activity.totalDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        ((displayMs % 60_000L).toFloat() / 60_000f).coerceIn(0.08f, 1f)
    }
    CompactWingFrame(
        centerCameraGap = centerCameraGap,
        centerLabel = activity.label,
        leading = {
            DynovaRadialProgressRing(
                progress = if (activity.isFinished) 1f else timerFraction,
                color = SignalAmber,
                size = badgeSize,
                strokeWidth = 2.4.dp
            ) {
                DynovaIcon(
                    imageVector = DynovaIcons.Timer,
                    contentDescription = null,
                    tint = SignalAmber,
                    size = 12.dp
                )
            }
        },
        trailing = {
            DynovaText(
                text = label,
                style = DynovaTheme.typography.labelTabular,
                color = SignalAmber,
                maxLines = 1
            )
        }
    )
}

@Composable
private fun CompactBatteryPill(
    activity: IslandActivity.Battery,
    isFa: Boolean,
    centerCameraGap: Dp
) {
    val colors = DynovaTheme.colors
    val tone = if (activity.isLowBattery && !activity.isCharging) SignalCoral else SignalEmerald
    val leftText = when {
        activity.isFull -> if (isFa) "کامل" else "Full"
        activity.isCharging && (activity.chargingWatts ?: 0f) >= 20f ->
            "${activity.chargingWatts?.roundToInt() ?: 0}W"
        activity.isCharging -> if (isFa) "شارژ" else "Charging"
        activity.isLowBattery -> if (isFa) "کم" else "Low"
        else -> if (isFa) "قطع شارژ" else "Unplugged"
    }
    CompactWingFrame(
        centerCameraGap = centerCameraGap,
        centerLabel = leftText,
        leading = {
            DynovaText(
                text = leftText,
                style = DynovaTheme.typography.caption,
                color = colors.textHeadline,
                maxLines = 1
            )
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                DynovaText(
                    text = "${activity.percentage}%",
                    style = DynovaTheme.typography.labelTabular,
                    color = tone,
                    maxLines = 1
                )
                DynovaIcon(
                    imageVector = if (activity.isCharging) {
                        DynovaIcons.Bolt
                    } else {
                        DynovaIcons.Battery
                    },
                    contentDescription = null, tint = tone,
                    size = 15.dp
                )
            }
        }
    )
}

@Composable
private fun CompactConnectivityPill(
    compactHeight: Dp,
    activity: IslandActivity.Connectivity,
    isFa: Boolean,
    centerCameraGap: Dp
) {
    val colors = DynovaTheme.colors
    val badgeSize = (compactHeight - 12.dp).coerceIn(20.dp, 30.dp)
    val (icon, tint, shortTag) = connectivityVisuals(activity, isFa)
    if (activity.kind == ConnectivityEventKind.VOLUME_CHANGED) {
        val volPct = (activity.batteryPercent ?: 0).coerceIn(0, 100)
        val animVol by animateFloatAsState(
            targetValue = volPct / 100f,
            animationSpec = DynovaTheme.motion.pressSpring(),
            label = "compactVolBar"
        )
        CompactWingFrame(
            centerCameraGap = centerCameraGap,
            centerLabel = if (centerCameraGap == 0.dp) null else null,
            leading = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(badgeSize)
                            .clip(CircleShape)
                            .background(if (volPct == 0) SignalCoral.copy(alpha = 0.22f) else tint.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        DynovaIcon(
                            imageVector = if (volPct == 0) DynovaIcons.Silent else icon,
                            contentDescription = null,
                            tint = if (volPct == 0) SignalCoral else tint,
                            size = 14.dp
                        )
                    }
                    if (centerCameraGap == 0.dp) {
                        Box(
                            modifier = Modifier
                                .width(66.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(colors.textHeadline.copy(alpha = 0.15f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animVol.coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(listOf(SignalIce, SignalViolet))
                                    )
                            )
                        }
                    }
                }
            },
            trailing = {
                DynovaText(
                    text = if (volPct == 0) (if (isFa) "قطع" else "Mute") else "$volPct%",
                    style = DynovaTheme.typography.captionTabular,
                    color = if (volPct == 0) SignalCoral else colors.textHeadline,
                    maxLines = 1
                )
            }
        )
    } else {
        CompactWingFrame(
            centerCameraGap = centerCameraGap,
            centerLabel = activity.deviceName ?: shortTag,
            leading = {
                Box(
                    modifier = Modifier
                        .size(badgeSize)
                        .clip(CircleShape)
                        .background(
                            when (activity.kind) {
                                ConnectivityEventKind.RINGER_SILENT -> SignalCoral
                                ConnectivityEventKind.DND_ON -> SignalViolet
                                else -> tint.copy(alpha = 0.18f)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    DynovaIcon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = when (activity.kind) {
                            ConnectivityEventKind.RINGER_SILENT,
                            ConnectivityEventKind.DND_ON -> Color.White
                            else -> tint
                        },
                        size = 14.dp
                    )
                }
            },
            trailing = {
                val pct = activity.batteryPercent
                if (pct != null) {
                    BluetoothBatteryRingBadge(percent = pct, color = SignalEmerald)
                } else {
                    DynovaText(
                        text = shortTag,
                        style = DynovaTheme.typography.caption,
                        color = when (activity.kind) {
                            ConnectivityEventKind.RINGER_SILENT -> SignalCoral
                            ConnectivityEventKind.DND_ON -> SignalViolet
                            else -> colors.textHeadline
                        },
                        maxLines = 1
                    )
                }
            }
        )
    }
}

@Composable
private fun CompactNotificationPill(
    compactHeight: Dp,
    activity: IslandActivity.Notification,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    copiedOtp: String?,
    totalNotificationCount: Int,
    screenInteractive: Boolean,
    isFa: Boolean,
    centerCameraGap: Dp
) {
    val colors = DynovaTheme.colors
    val badgeSize = (compactHeight - 12.dp).coerceIn(20.dp, 30.dp)
    val otp = activity.otpCode?.takeIf { !activity.isContentRedacted }
    val isOtpCopied = otp != null && copiedOtp == otp
    val avatarBmp = remember(activity.avatarCacheKey, artworkVersion) {
        artworkCache.getArtwork(activity.avatarCacheKey)
    }
    CompactWingFrame(
        centerCameraGap = centerCameraGap,
        centerLabel = when {
            activity.isContentRedacted -> activity.appName
            otp != null -> activity.title ?: activity.appName
            else -> activity.title ?: activity.body ?: activity.appName
        },
        leading = {
            if (!settings.titanium.enabled && !settings.legacyAdditions.notificationAppIcon && avatarBmp != null && !avatarBmp.isRecycled) {
                Image(
                    bitmap = avatarBmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(badgeSize)
                        .clip(CircleShape)
                )
            } else {
                AppPackageBadge(
                    packageName = activity.packageName,
                    artworkCache = artworkCache,
                    size = badgeSize,
                    fallbackIcon = if (activity.isContentRedacted) {
                        DynovaIcons.Lock
                    } else {
                        DynovaIcons.Bell
                    }
                )
            }
        },
        trailing = {
            when {
                otp != null -> {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isOtpCopied) SignalEmerald.copy(alpha = 0.22f)
                                else SignalIce.copy(alpha = 0.18f)
                            )
                            .dynovaPressable(
                                enabled = !activity.isTestSimulation,
                                onClick = { coordinator.onCopyOtpCode(activity.notificationKey, otp, activity.isTestSimulation) }
                            )
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        DynovaIcon(
                            imageVector = if (activity.isTestSimulation) DynovaIcons.Lock else if (isOtpCopied) DynovaIcons.Check else DynovaIcons.Copy,
                            contentDescription = null, tint = if (isOtpCopied) SignalEmerald else SignalIce,
                            size = 11.dp
                        )
                        DynovaText(
                            text = otp,
                            style = DynovaTheme.typography.captionTabular,
                            color = if (isOtpCopied) SignalEmerald else SignalIce,
                            maxLines = 1
                        )
                    }
                }
                activity.hasProgress -> {
                    val pct = ((activity.progressCurrent * 100f) / activity.progressMax.coerceAtLeast(1))
                        .roundToInt().coerceIn(0, 100)
                    DynovaText(
                        text = "$pct%",
                        style = DynovaTheme.typography.captionTabular,
                        color = colors.textHeadline,
                        maxLines = 1
                    )
                }
                centerCameraGap > 0.dp -> {
                    DynovaText(
                        text = if (activity.isContentRedacted) {
                            if (isFa) "خصوصی" else "Private"
                        } else {
                            (activity.title ?: activity.appName).take(10)
                        },
                        style = DynovaTheme.typography.caption,
                        color = colors.textHeadline,
                        maxLines = 1
                    )
                }
                totalNotificationCount > 1 -> {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(SignalViolet.copy(alpha = 0.22f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        DynovaText(
                            text = "$totalNotificationCount",
                            style = DynovaTheme.typography.captionTabular,
                            color = SignalViolet,
                            maxLines = 1
                        )
                    }
                }
                settings.notificationCountdownArc && !activity.isTestSimulation && activity.alertDurationMs > 0L -> {
                    val nowTick = rememberOneSecondTicker(
                        coordinator = coordinator,
                        enabled = screenInteractive
                    )
                    val remFrac = ((activity.alertUntilElapsedMs - nowTick).toFloat() /
                        activity.alertDurationMs.toFloat()).coerceIn(0.05f, 1f)
                    DynovaRadialProgressRing(
                        progress = remFrac,
                        color = if (activity.canInlineReply) SignalViolet else SignalIce,
                        size = 20.dp,
                        strokeWidth = 2.dp
                    ) {
                        if (activity.canInlineReply) {
                            DynovaIcon(
                                imageVector = DynovaIcons.Reply,
                                contentDescription = null,
                                tint = colors.textHeadline,
                                size = 10.dp
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(4.5.dp)
                                    .clip(CircleShape)
                                    .background(SignalIce)
                            )
                        }
                    }
                }
                activity.canInlineReply -> {
                    DynovaIcon(
                        imageVector = DynovaIcons.Reply,
                        contentDescription = null, tint = SignalViolet,
                        size = 14.dp
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(SignalIce)
                    )
                }
            }
        }
    )
}


@Composable
private fun BluetoothBatteryRingBadge(percent: Int, color: Color) {
    Box(
        modifier = Modifier.size(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 2.2.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = color.copy(alpha = 0.22f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * (percent.coerceIn(0, 100) / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        DynovaIcon(
            imageVector = DynovaIcons.Headphones,
            contentDescription = null, tint = Color.White,
            size = 11.dp
        )
    }
}

@Composable
private fun SecondaryDropletGlyph(
    activity: IslandActivity,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    dropletSize: Dp,
    screenInteractive: Boolean
) {
    when (activity) {
        is IslandActivity.Music -> {
            val bmp = remember(activity.artworkCacheKey, artworkVersion) {
                artworkCache.getArtwork(activity.artworkCacheKey)
            }
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size((dropletSize - 8.dp).coerceAtLeast(18.dp))
                        .clip(CircleShape)
                )
            } else if (activity.isTestSimulation) {
                DynovaWaveform(
                    isPlaying = activity.isPlaying && screenInteractive,
                    barCount = 5,
                    width = 16.dp,
                    height = 12.dp,
                    color = activity.accentColorArgb?.let { Color(it) } ?: DynovaTheme.colors.iconActive
                )
            } else {
                DynovaIcon(DynovaIcons.MusicNote, contentDescription = null,
                    tint = DynovaTheme.colors.iconActive, size = 16.dp)
            }
        }
        is IslandActivity.Timer -> DynovaIcon(imageVector = DynovaIcons.Timer, contentDescription = null, tint = SignalAmber, size = 16.dp)
        is IslandActivity.Call -> DynovaIcon(imageVector = DynovaIcons.Phone, contentDescription = null, tint = SignalEmerald, size = 16.dp)
        is IslandActivity.Battery -> DynovaIcon(imageVector = if (activity.isCharging) DynovaIcons.Bolt else DynovaIcons.Battery, contentDescription = null, tint = SignalEmerald, size = 16.dp)
        is IslandActivity.Connectivity -> {
            val (icon, tint, _) = connectivityVisuals(activity, isFa = false)
            DynovaIcon(imageVector = icon, contentDescription = null, tint = tint, size = 16.dp)
        }
        is IslandActivity.Notification -> DynovaIcon(imageVector = DynovaIcons.Bell, contentDescription = null, tint = SignalIce, size = 16.dp)
    }
}

// ============================================================================================
// EXPANDED FLAGSHIP ACTIVITY STUDIOS
// ============================================================================================

/** Compact Titanium player. Removed secondary controls are retained in the legacy player only. */
@Composable
private fun TitaniumMusicContent(
    music: IslandActivity.Music,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    palette: ConcertPalette,
    screenInteractive: Boolean,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val volume by (if (music.isTestSimulation) coordinator.sampleMusicVolumePercent else coordinator.mediaVolumePercent).collectAsState()
    Column(Modifier.fillMaxWidth().testTag("titanium_music_panel"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(palette.primary.copy(alpha = .15f), colors.textHeadline.copy(alpha = .035f))))
            .padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (settings.showAlbumArtwork) {
                MusicArtworkView(artworkKey = music.artworkCacheKey,
                    trackSignature = "${music.trackSignature}_$artworkVersion", artworkCache = artworkCache,
                    size = 60.dp, cornerRadius = 15.dp, rotate = false, showSoftHalo = false,
                    accentBorderColor = palette.primary,
                    modifier = Modifier.dynovaPressable(onClick = { coordinator.openPrimarySourceApp() }))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DynovaText(music.title ?: if (isFa) "در حال پخش" else "Now Playing",
                    style = DynovaTheme.typography.title, color = colors.textHeadline, maxLines = 2)
                DynovaText(usableMediaArtist(music.artist) ?: music.appName, style = DynovaTheme.typography.label,
                    color = colors.textSecondary, maxLines = 1)
                val playback = if (music.isPlaying) (if (isFa) "در حال پخش" else "Playing") else (if (isFa) "مکث" else "Paused")
                DynovaText(playback,
                    style = DynovaTheme.typography.caption, color = colors.textSecondary, maxLines = 1)
            }
            if (settings.waveformEnabled && music.isPlaying && music.isTestSimulation) {
                DynovaMusicVisualizer(isPlaying = screenInteractive,
                    style = if (settings.musicVisualizerStyle == MusicVisualizerStyle.VINYL_STUDIO)
                        MusicVisualizerStyle.HARMONIC_BARS else settings.musicVisualizerStyle,
                    palette = palette, modifier = Modifier.size(width = 24.dp, height = 20.dp),
                    trackSeed = music.trackSignature.hashCode(), compact = true,
                    animateContinuously = !settings.batterySaverMode)
            }
        }
        MusicScrubTimeline(music, settings, coordinator, palette, screenInteractive, isFa)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                IslandCircleControl(DynovaIcons.SkipPrevious, 48.dp, 21.dp,
                    music.capabilities.canSkipPrevious, false, { coordinator.onMusicPrevious() },
                    if (isFa) "آهنگ قبلی" else "Previous track",
                    onLongClick = if (music.capabilities.canSeek && music.isDurationKnown) ({ coordinator.onMusicSeekBy(-10_000L) }) else null,
                    longClickLabel = if (isFa) "۱۰ ثانیه عقب" else "Back 10 seconds")
                Spacer(Modifier.width(18.dp))
                IslandCircleControl(if (music.isPlaying) DynovaIcons.Pause else DynovaIcons.Play, 54.dp, 24.dp,
                    music.capabilities.hasPlayOrPause, true, { coordinator.onMusicTogglePlayPause() },
                    if (music.isPlaying) (if (isFa) "مکث" else "Pause") else (if (isFa) "پخش" else "Play"))
                Spacer(Modifier.width(18.dp))
                IslandCircleControl(DynovaIcons.SkipNext, 48.dp, 21.dp,
                    music.capabilities.canSkipNext, false, { coordinator.onMusicNext() },
                    if (isFa) "آهنگ بعدی" else "Next track",
                    onLongClick = if (music.capabilities.canSeek && music.isDurationKnown) ({ coordinator.onMusicSeekBy(10_000L) }) else null,
                    longClickLabel = if (isFa) "۱۰ ثانیه جلو" else "Forward 10 seconds")
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DynovaIcon(DynovaIcons.VolumeUp, contentDescription = null, tint = colors.textSecondary, size = 16.dp)
                DynovaInlineVolumeBar(volumePercent = volume, accentColor = palette.primary,
                    onVolumeChange = { coordinator.onSetIslandMusicVolume(it, music.isTestSimulation) },
                    onDragStateChanged = coordinator::onUserControlDragChanged,
                    modifier = Modifier.weight(1f).semantics {
                        contentDescription = if (isFa) "صدای رسانه" else "Media volume"
                        progressBarRangeInfo = ProgressBarRangeInfo(volume.toFloat(), 0f..100f)
                        setProgress { v -> coordinator.onSetIslandMusicVolume(v.toInt(), music.isTestSimulation); true }
                    })
                DynovaText("$volume%", style = DynovaTheme.typography.captionTabular, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun ExpandedMusicContent(
    music: IslandActivity.Music,
    displayState: IslandDisplayState,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    palette: ConcertPalette,
    screenInteractive: Boolean,
    isFa: Boolean
) {
    val isReducedMotion = DynovaTheme.motion.batterySaverActive || DynovaTheme.motion.animationsSuppressed || settings.batterySaverMode || !screenInteractive
    val artBitmap = remember(music.artworkCacheKey, music.trackSignature, artworkVersion) {
        artworkCache.getArtwork(music.artworkCacheKey)
    }
    var volumeDrawerOpen by remember {
        mutableStateOf(settings.titanium.enabled || displayState == IslandDisplayState.INTERACTIVE)
    }
    LaunchedEffect(displayState) {
        if (displayState == IslandDisplayState.INTERACTIVE) {
            volumeDrawerOpen = true
        }
    }

    // Apple Music signature cover breathing: full 1.00 scale while playing, calm 0.90 scale when paused
    val artScaleState = animateFloatAsState(
        targetValue = if (music.isPlaying) 1f else 0.90f,
        animationSpec = if (isReducedMotion) {
            androidx.compose.animation.core.snap()
        } else {
            spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "musicCoverBreath"
    )

    val liveVolumePercent by (if (music.isTestSimulation) coordinator.sampleMusicVolumePercent else coordinator.mediaVolumePercent).collectAsState()
    val companionSettingsScope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ExpandedMusicHeaderRow(
            music = music,
            settings = settings,
            coordinator = coordinator,
            artworkCache = artworkCache,
            artworkVersion = artworkVersion,
            artBitmap = artBitmap,
            artScaleState = artScaleState,
            palette = palette,
            isReducedMotion = isReducedMotion,
            screenInteractive = screenInteractive,
            isFa = isFa
        )

        if (settings.companionEnabled) {
            PixelCompanionStage(
                playing = music.isPlaying,
                screenOn = screenInteractive,
                batterySaver = settings.batterySaverMode,
                height = if (settings.shigureDuetEnabled) 204.dp else 182.dp,
                stageFx = settings.companionStageFx,
                intensity = settings.companionIntensity,
                accent = palette.primary,
                secondaryAccent = palette.secondary,
                tertiaryAccent = palette.tertiary,
                bpm = music.bpm ?: 0,
                sectionLabel = music.title?.takeIf { it.isNotBlank() } ?: if (isFa) "استراحت" else "REST",
                phraseLabel = "AABA",
                duetOn = settings.shigureDuetEnabled,
                positionMs = music.basePositionMs,
                onToggleDuet = { enabled ->
                    companionSettingsScope.launch {
                        coordinator.settingsRepository.update { it.copy(shigureDuetEnabled = enabled) }
                    }
                },
                onTapStage = { coordinator.openPrimarySourceApp() }
            )
        }

        // Row 2: Isolated Leaf Timeline (ticks smoothly without EVER recomposing cover/title/transport!)
        MusicScrubTimeline(
            music = music,
            settings = settings,
            coordinator = coordinator,
            palette = palette,
            screenInteractive = screenInteractive,
            isFa = isFa
        )


        MusicScoreCueRail(music = music, coordinator = coordinator, palette = palette, isFa = isFa)

        ExpandedMusicTransportConsole(
            music = music,
            coordinator = coordinator,
            palette = palette,
            liveVolumePercent = liveVolumePercent,
            volumeDrawerOpen = volumeDrawerOpen,
            onToggleVolumeDrawer = {
                coordinator.hapticEngine.tick()
                coordinator.notifyUserInteraction()
                volumeDrawerOpen = !volumeDrawerOpen
            },
            isFa = isFa
        )

        ExpandedMusicVolumeDrawer(
            music = music,
            coordinator = coordinator,
            palette = palette,
            liveVolumePercent = liveVolumePercent,
            volumeDrawerOpen = volumeDrawerOpen,
            isFa = isFa
        )

        MusicSessionSwitcher(music = music, coordinator = coordinator)
    }
}

@Composable
private fun ExpandedMusicHeaderRow(
    music: IslandActivity.Music,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    artBitmap: Bitmap?,
    artScaleState: State<Float>,
    palette: ConcertPalette,
    isReducedMotion: Boolean,
    screenInteractive: Boolean,
    isFa: Boolean,
) {
    val colors = DynovaTheme.colors
    // Row 1: Studio Artwork / Spinning Vinyl + Track/Artist/Route Metadata + Visualizer & Collapse
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (settings.showAlbumArtwork) {
            if (settings.musicVisualizerStyle == MusicVisualizerStyle.VINYL_STUDIO ||
                settings.rotateArtworkSubtly
            ) {
                DynovaSpinningVinylDisc(
                    size = 58.dp,
                    isPlaying = music.isPlaying && screenInteractive,
                    palette = palette,
                    animateContinuously = !isReducedMotion,
                    modifier = Modifier.dynovaPressable(onClick = { coordinator.openPrimarySourceApp() })
                ) { labelSize ->
                    if (artBitmap != null && !artBitmap.isRecycled) {
                        Image(
                            bitmap = artBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(labelSize)
                                .clip(CircleShape)
                        )
                    } else {
                        DynovaIcon(
                            imageVector = DynovaIcons.MusicNote,
                            contentDescription = null,
                            tint = palette.primary,
                            size = 14.dp
                        )
                    }
                }
            } else {
                MusicArtworkView(
                    artworkKey = music.artworkCacheKey,
                    trackSignature = "${music.trackSignature}_$artworkVersion",
                    artworkCache = artworkCache,
                    size = 58.dp,
                    cornerRadius = 15.dp,
                    rotate = false,
                    showSoftHalo = false,
                    accentBorderColor = palette.primary,
                    modifier = Modifier
                        .graphicsLayer {
                            val s = artScaleState.value
                            scaleX = s
                            scaleY = s
                        }
                        .dynovaPressable(onClick = { coordinator.openPrimarySourceApp() })
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .dynovaPressable(onClick = { coordinator.openPrimarySourceApp() }),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            DynovaText(
                text = music.title ?: (if (isFa) "در حال پخش" else "Now Playing"),
                style = DynovaTheme.typography.title,
                color = colors.textHeadline,
                maxLines = 1
            )
            DynovaText(
                text = buildString {
                    append(usableMediaArtist(music.artist) ?: music.appName)
                    if (settings.showAlbumName &&
                        !music.album.isNullOrBlank() &&
                        !music.album.equals(music.artist, ignoreCase = true)
                    ) {
                        append(" · ")
                        append(music.album)
                    }
                },
                style = DynovaTheme.typography.label,
                color = colors.textSecondary,
                maxLines = 1
            )
            if (settings.showPlayerBadge || !music.audioRouteName.isNullOrBlank() || !music.isPlaying) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                if (music.isPlaying) palette.primary
                                else colors.textSecondary.copy(alpha = 0.55f)
                            )
                    )
                    val metaBadge = buildString {
                        if (settings.showPlayerBadge) append(music.appName)
                        val route = music.audioRouteName?.takeIf { it.isNotBlank() }
                        if (route != null) {
                            if (isNotEmpty()) append(" · ")
                            append(route)
                        } else if (!music.isPlaying) {
                            if (isNotEmpty()) append(" · ")
                            append(if (isFa) "متوقف" else "Paused")
                        }
                    }
                    DynovaText(
                        text = metaBadge,
                        style = DynovaTheme.typography.caption,
                        color = if (music.isHeadphonesConnected) {
                            palette.secondary.copy(alpha = 0.92f)
                        } else {
                            colors.textSecondary.copy(alpha = 0.76f)
                        },
                        maxLines = 1
                    )
                }
            }
        }

        // Trailing cluster: Live Equalizer (while playing) + Paused Dismiss / Smooth Collapse button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (settings.waveformEnabled && music.isPlaying && music.isTestSimulation) {
                DynovaMusicVisualizer(
                    isPlaying = screenInteractive,
                    style = if (settings.musicVisualizerStyle == MusicVisualizerStyle.VINYL_STUDIO) {
                        MusicVisualizerStyle.HARMONIC_BARS
                    } else {
                        settings.musicVisualizerStyle
                    },
                    palette = palette,
                    modifier = Modifier.size(width = 30.dp, height = 22.dp),
                    trackSeed = music.trackSignature.hashCode(),
                    compact = false,
                    animateContinuously = !isReducedMotion
                )
            } else if (!music.isPlaying) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.textHeadline.copy(alpha = 0.09f))
                        .dynovaPressable(onClick = { coordinator.onDismissPausedMusic() }),
                    contentAlignment = Alignment.Center
                ) {
                    DynovaIcon(
                        imageVector = DynovaIcons.Close,
                        contentDescription = if (isFa) "بستن پخش‌کننده" else "Dismiss player",
                        tint = colors.textSecondary,
                        size = 13.dp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.textHeadline.copy(alpha = 0.09f))
                    .dynovaPressable(onClick = { coordinator.collapseToCompact() }),
                contentAlignment = Alignment.Center
            ) {
                DynovaIcon(
                    imageVector = DynovaIcons.ChevronUp,
                    contentDescription = if (isFa) "جمع کردن" else "Collapse",
                    tint = colors.textSecondary,
                    size = 14.dp
                )
            }
        }
    }
}

/**
 * `MusicScoreCueRail` — the preview's 22dp cue rail under the scrub bar: ten small controls
 * (metadata badge · jump-to-drop · loop A · loop B · A/B loop · clear · quantize · EQ · WAV ·
 * trim) each 22dp tall with 6dp radius. The app has no TrackScore grid, so the rail is wired to
 * the controls that DO have real state: EQ toggle (musicEqEnabled), WAV action (opens nothing here —
 * the WAV flow lives in the MUSIC settings screen), loop controls on the MediaSession when the
 * player supports it, and the quantize cycle. Buttons whose capability is absent stay dimmed.
 */
@Composable
private fun MusicScoreCueRail(
    music: IslandActivity.Music,
    coordinator: IslandCoordinator,
    palette: ConcertPalette,
    isFa: Boolean
) {
    val coroutineScope = rememberCoroutineScope()
    val loop by coordinator.musicLoop.collectAsState()
    val settings by coordinator.settingsRepository.settings.collectAsState()
    val canSeek = music.capabilities.canSeek && music.isDurationKnown
    val loopArmed = loop?.enabled == true && loop?.endMs != null
    val loopHasStart = loop != null && loop?.sessionKey == music.sessionKey
    val quantizeMode = settings.trackScoreQuantizeMode.coerceIn(0, 2)
    val quantizeLabel = when (quantizeMode) {
        0 -> "Q×"
        1 -> "Q♪"
        else -> "Q|"
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        CueChip(label = if (isFa) "متادیتا" else "Meta", active = true, tint = palette.primary, onClick = null)
        CueChip(label = "♪", active = music.isPlaying, tint = palette.primary,
            onClick = if (music.capabilities.hasPlayOrPause) ({ coordinator.onMusicTogglePlayPause() }) else null)
        CueChip(label = "A", active = loopHasStart, tint = palette.primary,
            onClick = if (canSeek) ({ coordinator.markMusicLoopStart(); coordinator.hapticEngine.tick() }) else null)
        CueChip(label = "B", active = loop?.endMs != null, tint = palette.primary,
            onClick = if (canSeek) ({ coordinator.markMusicLoopEnd(); coordinator.hapticEngine.tick() }) else null)
        CueChip(label = if (isFa) "لوپ A/B" else "A/B", active = loopArmed, tint = palette.secondary,
            onClick = if (loop?.endMs != null) ({ coordinator.toggleMusicLoop(); coordinator.hapticEngine.tick() }) else null)
        CueChip(label = "×", active = false, tint = palette.secondary,
            onClick = if (loop != null) ({ coordinator.clearMusicLoop(); coordinator.hapticEngine.tick() }) else null)
        CueChip(label = quantizeLabel, active = quantizeMode != 0, tint = palette.primary,
            onClick = {
                coordinator.hapticEngine.tick()
                val next = (quantizeMode + 1) % 3
                coroutineScope.launch {
                    coordinator.settingsRepository.update { it.copy(trackScoreQuantizeMode = next) }
                }
            })
        CueChip(label = "EQ", active = settings.musicEqEnabled, tint = palette.primary,
            onClick = {
                coordinator.hapticEngine.tick()
                coroutineScope.launch {
                    coordinator.settingsRepository.update { it.copy(musicEqEnabled = !settings.musicEqEnabled) }
                }
            })
        CueChip(label = "WAV", active = false, tint = palette.secondary, onClick = null)
        CueChip(label = "${settings.trackScoreLatencyTrimMs}", active = settings.trackScoreLatencyTrimMs != 0, tint = palette.secondary, onClick = null)
    }
}

@Composable
private fun CueChip(
    label: String,
    active: Boolean,
    tint: Color,
    onClick: (() -> Unit)?
) {
    val colors = DynovaTheme.colors
    Box(
        modifier = Modifier
            .height(22.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) tint.copy(alpha = 0.24f) else colors.textHeadline.copy(alpha = 0.06f))
            .then(
                if (active) Modifier.border(0.75.dp, tint.copy(alpha = 0.40f), RoundedCornerShape(6.dp))
                else Modifier
            )
            .then(if (onClick != null) Modifier.dynovaPressable(onClick = onClick) else Modifier)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        DynovaText(
            text = label,
            style = DynovaTheme.typography.caption.copy(fontSize = 9.sp),
            color = if (active) tint else colors.textSecondary,
            maxLines = 1)
    }
}

@Composable
private fun ExpandedMusicTransportConsole(
    music: IslandActivity.Music,
    coordinator: IslandCoordinator,
    palette: ConcertPalette,
    liveVolumePercent: Int,
    volumeDrawerOpen: Boolean,
    onToggleVolumeDrawer: () -> Unit,
    isFa: Boolean,
) {
    val colors = DynovaTheme.colors
    // Row 3: Universal Forced-LTR 5-Slot Pro Transport Console
    // [Like/Shuffle/Repeat/-10s]  [Prev]  [Hero Play/Pause]  [Next]  [Volume & Output]
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val primaryCustom = remember(music.customActions) {
                music.customActions.firstOrNull { it.kind == MediaCustomActionKind.LIKE }
                    ?: music.customActions.firstOrNull { it.kind == MediaCustomActionKind.SHUFFLE }
                    ?: music.customActions.firstOrNull { it.kind == MediaCustomActionKind.REPEAT }
                    ?: music.customActions.firstOrNull()
            }
            if (primaryCustom != null) {
                val (actionIcon, activeTint) = when (primaryCustom.kind) {
                    MediaCustomActionKind.LIKE -> DynovaIcons.Heart to SignalRose
                    MediaCustomActionKind.SHUFFLE -> DynovaIcons.Shuffle to palette.primary
                    MediaCustomActionKind.REPEAT -> DynovaIcons.Repeat to palette.secondary
                    MediaCustomActionKind.SKIP_BACK -> DynovaIcons.Rewind to colors.textHeadline
                    MediaCustomActionKind.SKIP_FORWARD -> DynovaIcons.FastForward to colors.textHeadline
                    MediaCustomActionKind.GENERIC -> DynovaIcons.Sparkle to palette.primary
                }
                val isOn = primaryCustom.isActive
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (isOn) activeTint.copy(alpha = 0.22f)
                            else colors.textHeadline.copy(alpha = 0.09f)
                        )
                        .then(
                            if (isOn) {
                                Modifier.border(0.75.dp, activeTint.copy(alpha = 0.38f), CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .dynovaPressable(
                            onClick = { coordinator.onMusicCustomAction(primaryCustom.actionId) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    DynovaIcon(
                        imageVector = actionIcon,
                        contentDescription = primaryCustom.label,
                        tint = if (isOn) {
                            activeTint
                        } else if (primaryCustom.kind == MediaCustomActionKind.LIKE) {
                            SignalRose.copy(alpha = 0.88f)
                        } else {
                            colors.textHeadline.copy(alpha = 0.90f)
                        },
                        size = 17.dp
                    )
                }
            } else {
                IslandCircleControl(
                    icon = DynovaIcons.Rewind,
                    size = 38.dp,
                    iconSize = 17.dp,
                    enabled = music.capabilities.canSeek && music.isDurationKnown,
                    prominent = false,
                    onClick = { coordinator.onMusicSeekBy(-10_000L) }
                )
            }

            IslandCircleControl(
                icon = DynovaIcons.SkipPrevious,
                size = 42.dp,
                iconSize = 21.dp,
                enabled = music.capabilities.canSkipPrevious,
                prominent = false,
                onClick = { coordinator.onMusicPrevious() },
                description = if (isFa) "آهنگ قبلی" else "Previous track",
                onLongClick = if (music.capabilities.canSeek && music.isDurationKnown) ({ coordinator.onMusicSeekBy(-10_000L) }) else null,
                longClickLabel = if (isFa) "۱۰ ثانیه عقب" else "Back 10 seconds"
            )

            IslandCircleControl(
                icon = if (music.isPlaying) DynovaIcons.Pause else DynovaIcons.Play,
                size = 52.dp,
                iconSize = 24.dp,
                enabled = music.capabilities.hasPlayOrPause,
                prominent = true,
                onClick = { coordinator.onMusicTogglePlayPause() }
            )

            IslandCircleControl(
                icon = DynovaIcons.SkipNext,
                size = 42.dp,
                iconSize = 21.dp,
                enabled = music.capabilities.canSkipNext,
                prominent = false,
                onClick = { coordinator.onMusicNext() },
                description = if (isFa) "آهنگ بعدی" else "Next track",
                onLongClick = if (music.capabilities.canSeek && music.isDurationKnown) ({ coordinator.onMusicSeekBy(10_000L) }) else null,
                longClickLabel = if (isFa) "۱۰ ثانیه جلو" else "Forward 10 seconds"
            )

            // Slot 5: Audio Output / Inline Volume Console Toggle
            val volIcon = when {
                liveVolumePercent == 0 -> DynovaIcons.Silent
                music.isHeadphonesConnected -> DynovaIcons.Headphones
                else -> DynovaIcons.SpeakerOutput
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (volumeDrawerOpen) palette.secondary.copy(alpha = 0.24f)
                        else colors.textHeadline.copy(alpha = 0.09f)
                    )
                    .border(
                        width = 0.7.dp,
                        color = if (volumeDrawerOpen) {
                            palette.secondary.copy(alpha = 0.42f)
                        } else {
                            colors.borderStrong.copy(alpha = 0.18f)
                        },
                        shape = CircleShape
                    )
                    .dynovaPressable(
                        onClick = onToggleVolumeDrawer
                    ),
                contentAlignment = Alignment.Center
            ) {
                DynovaIcon(
                    imageVector = volIcon,
                    contentDescription = if (isFa) "صدا و خروجی" else "Volume & Output",
                    tint = if (volumeDrawerOpen || music.isHeadphonesConnected) {
                        palette.secondary
                    } else {
                        colors.textHeadline.copy(alpha = 0.90f)
                    },
                    size = 17.dp
                )
            }
        }
    }
}

@Composable
private fun ExpandedMusicVolumeDrawer(
    music: IslandActivity.Music,
    coordinator: IslandCoordinator,
    palette: ConcertPalette,
    liveVolumePercent: Int,
    volumeDrawerOpen: Boolean,
    isFa: Boolean,
) {
    val colors = DynovaTheme.colors
    // Row 4 (On-demand): Inline Studio Volume Slider + System Audio Output Chooser + ±10s Quick Seek
    AnimatedVisibility(
        visible = volumeDrawerOpen,
        enter = fadeIn(tween(150)) + expandVertically(tween(180)),
        exit = fadeOut(tween(110)) + shrinkVertically(tween(140))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DynovaIcon(
                        imageVector = if (liveVolumePercent == 0) DynovaIcons.Silent else DynovaIcons.VolumeUp,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        size = 14.dp
                    )
                    DynovaInlineVolumeBar(
                        volumePercent = liveVolumePercent,
                        accentColor = palette.secondary,
                        onVolumeChange = { pct -> coordinator.onSetIslandMusicVolume(pct, music.isTestSimulation) },
                        onDragStateChanged = { dragging -> coordinator.onUserControlDragChanged(dragging) },
                        modifier = Modifier.weight(1f)
                    )
                    DynovaText(
                        text = "$liveVolumePercent%",
                        style = DynovaTheme.typography.captionTabular,
                        color = colors.textSecondary,
                        maxLines = 1,
                        modifier = Modifier.widthIn(min = 30.dp)
                    )
                    if (!music.isTestSimulation) Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.secondary.copy(alpha = 0.16f))
                            .dynovaPressable(onClick = { coordinator.onOpenAudioOutputSwitcher() })
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            DynovaIcon(
                                imageVector = DynovaIcons.SpeakerOutput,
                                contentDescription = if (isFa) "خروجی صدا" else "Audio Output",
                                tint = palette.secondary,
                                size = 13.dp
                            )
                            DynovaText(
                                text = if (isFa) "خروجی" else "Output",
                                style = DynovaTheme.typography.caption,
                                color = palette.secondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Distribute actions within the panel width; long player labels are ellipsized.
            if ((music.capabilities.canSeek && music.isDurationKnown) || music.capabilities.canOpenApp || music.customActions.size > 1) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (music.capabilities.canSeek && music.isDurationKnown) {
                            GlassChip(label = "−10s", selected = false, modifier = Modifier.weight(1f),
                                onClick = { coordinator.onMusicSeekBy(-10_000L) })
                            GlassChip(label = "+10s", selected = false, modifier = Modifier.weight(1f),
                                onClick = { coordinator.onMusicSeekBy(10_000L) })
                        }
                        music.customActions.getOrNull(1)?.let { action ->
                            GlassChip(label = action.label, selected = action.isActive, modifier = Modifier.weight(1f),
                                onClick = { coordinator.onMusicCustomAction(action.actionId) })
                        }
                        if (music.capabilities.canOpenApp) {
                            GlassChip(label = if (isFa) "باز کردن" else "Open", selected = false,
                                modifier = Modifier.weight(1f), onClick = { coordinator.openPrimarySourceApp() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicSessionSwitcher(
    music: IslandActivity.Music,
    coordinator: IslandCoordinator,
) {
    // Keep all player sessions reachable; on ordinary screens up to three fit in one row.
    if (music.availableSessions.size > 1) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            music.availableSessions.chunked(3).forEach { sessions ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sessions.forEach { session ->
                        GlassChip(label = session.appName, selected = session.isSelected, modifier = Modifier.weight(1f),
                            onClick = { coordinator.onSelectMusicSession(session.sessionKey) })
                    }
                }
            }
        }
    }
}


/**
 * Isolated leaf composable for real-time track progress & interactive liquid scrubbing.
 * Keeps playback clock ticks 100% confined to this small leaf so cover art, title, aurora backdrop,
 * and transport buttons NEVER recompose while music plays!
 */
@Composable
private fun MusicScrubTimeline(
    music: IslandActivity.Music,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    palette: ConcertPalette,
    screenInteractive: Boolean,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    var scrubPreviewFrac by remember(music.trackSignature) { mutableStateOf<Float?>(null) }
    var showRemainingTime by remember { mutableStateOf(true) }

    var nowMs by remember(music.trackSignature, music.basePositionMs, music.status) {
        mutableLongStateOf(coordinator.clock.elapsedRealtime())
    }
    LaunchedEffect(music.isPlaying, screenInteractive, music.trackSignature, music.basePositionMs) {
        nowMs = coordinator.clock.elapsedRealtime()
        if (music.isPlaying && screenInteractive && music.isDurationKnown) {
            while (isActive) {
                delay(250L)
                nowMs = coordinator.clock.elapsedRealtime()
            }
        }
    }

    val snapProgress = PlaybackPositionCalculator.compute(music, nowMs)
    val durMs = music.durationMs ?: 0L
    val activePreview = scrubPreviewFrac

    val shownElapsed = if (activePreview != null && durMs > 0L) {
        TimeFormatter.formatDuration((durMs * activePreview).toLong().coerceIn(0L, durMs))
    } else {
        TimeFormatter.formatDuration(snapProgress.currentPositionMs)
    }
    val shownRight = when {
        !snapProgress.isDurationKnown -> if (isFa) "زنده" else "LIVE"
        activePreview != null && durMs > 0L -> {
            val rem = (durMs - (durMs * activePreview).toLong()).coerceAtLeast(0L)
            if (showRemainingTime) TimeFormatter.formatRemaining(rem) else TimeFormatter.formatDuration(durMs)
        }
        showRemainingTime -> TimeFormatter.formatRemaining(snapProgress.remainingMs)
        else -> TimeFormatter.formatDuration(durMs)
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        DynovaLiquidScrubBar(
            fraction = snapProgress.fraction,
            enabled = music.capabilities.canSeek && music.isDurationKnown,
            palette = palette,
            useColorFill = settings.adaptiveAlbumAccent || settings.edgeLightShowMode != EdgeLightShowMode.OFF,
            onPreviewFraction = { p -> scrubPreviewFrac = p },
            onScrubStateChanged = { dragging -> coordinator.onUserControlDragChanged(dragging) },
            onSeekCommit = { f -> coordinator.onMusicSeekFraction(f) }
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DynovaText(
                    text = shownElapsed,
                    style = DynovaTheme.typography.captionTabular,
                    color = if (activePreview != null) palette.primary else colors.textSecondary,
                    maxLines = 1
                )
                DynovaText(
                    text = shownRight,
                    style = DynovaTheme.typography.captionTabular,
                    color = if (activePreview != null) palette.secondary else colors.textSecondary,
                    maxLines = 1,
                    modifier = if (snapProgress.isDurationKnown) {
                        Modifier.dynovaPressable(
                            onClick = {
                                coordinator.hapticEngine.tick()
                                coordinator.notifyUserInteraction()
                                showRemainingTime = !showRemainingTime
                            }
                        )
                    } else {
                        Modifier
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandedCallContent(
    call: IslandActivity.Call,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    screenInteractive: Boolean,
    sceneMotion: Boolean,
    sceneLight: Boolean,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val incoming = call.callStatus == CallStatus.INCOMING
    val now = rememberOneSecondTicker(coordinator, enabled = screenInteractive && !incoming && call.callStartElapsedMs != null)
    val subtitle = if (incoming) {
        "${call.appName} · ${if (isFa) "تماس ورودی" else "Incoming call"}"
    } else {
        val elapsed = (now - (call.callStartElapsedMs ?: now)).coerceAtLeast(0L)
        "${call.appName} · ${TimeFormatter.formatDuration(elapsed)}"
    }
    val avatar = remember(call.avatarCacheKey, call.isPrivateRedacted, artworkVersion) {
        if (call.isPrivateRedacted) null else artworkCache.getArtwork(call.avatarCacheKey)
    }
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Preview structure: a 58dp ringing avatar orb with the caller's initial, then the name and
        // a pulse-dot status line, then a 22-bar ring trace. The old layout was a generic phone icon
        // in a rounded square, so an incoming call and an answered one looked the same.
        val callerLabel = when {
            call.isPrivateRedacted -> if (isFa) "تماس خصوصی" else "Private call"
            !call.callerLabel.isNullOrBlank() -> call.callerLabel.orEmpty()
            else -> call.appName
        }
        val initial = if (call.isPrivateRedacted) "?" else callerLabel.trim().take(1).ifEmpty { "?" }
        val callAccent = SignalEmerald
        val openSource = Modifier.dynovaPressable(enabled = call.canOpenCall && !call.isPrivateRedacted && !call.isTestSimulation,
            onClick = { coordinator.openPrimarySourceApp() })
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).callSignalField(callAccent, incoming, sceneLight), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            if (avatar != null && !avatar.isRecycled) {
                Image(bitmap = avatar.asImageBitmap(), contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(58.dp).clip(CircleShape)
                        .border(1.dp, callAccent.copy(alpha = .55f), CircleShape)
                        .then(openSource))
            } else {
                CallAvatarStage(initial = initial, accent = callAccent, ringing = incoming && sceneMotion, modifier = openSource)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                DynovaText(callerLabel, style = DynovaTheme.typography.title,
                    color = colors.textHeadline, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PanelPulseDot(color = callAccent, size = 5.5.dp, active = sceneMotion)
                    DynovaText(
                        text = if (incoming) (if (isFa) "تماس ورودی" else "Incoming call")
                            else (if (isFa) "در تماس" else "In call"),
                        style = DynovaTheme.typography.label,
                        color = callAccent.copy(alpha = .98f), maxLines = 1
                    )
                }
                // CallRingTrace: a sine wave of 22 levels that travels while ringing.
                if (incoming) {
                    val levels = remember(screenInteractive) {
                        (0 until 22).map { i ->
                            val s = i / 21f
                            val g = Math.pow(kotlin.math.sin(s * Math.PI).toDouble(), 0.75).toFloat()
                            (0.14f + g * (0.5f + 0.42f * kotlin.math.sin(s * 11f))).coerceIn(0.06f, 1f)
                        }
                    }
                    PanelWaveBars(levels = levels, color = callAccent, width = 96.dp, height = 13.dp, gap = 1.5.dp)
                } else {
                    DynovaText(subtitle, style = DynovaTheme.typography.caption,
                        color = colors.textSecondary, maxLines = 1)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // The preview's incoming-call hierarchy is action-first: wide Decline, then Answer.
            if (incoming && call.canEnd) CallActionButton(
                label = if (isFa) "رد تماس" else "Decline",
                icon = DynovaIcons.PhoneOff,
                accent = SignalCoral,
                modifier = Modifier.weight(1f),
                onClick = { if (!coordinator.onEndCall()) android.widget.Toast.makeText(context,
                    if (isFa) "عملیات انجام نشد؛ از برنامهٔ تماس استفاده کنید" else "Action failed; use the call app",
                    android.widget.Toast.LENGTH_SHORT).show() })
            if (incoming && call.canAnswer) CallActionButton(
                label = if (isFa) "پاسخ" else "Answer",
                icon = DynovaIcons.Phone,
                accent = SignalEmerald,
                modifier = Modifier.weight(1f),
                onClick = { if (!coordinator.onAnswerCall()) android.widget.Toast.makeText(context,
                    if (isFa) "عملیات انجام نشد؛ از برنامهٔ تماس استفاده کنید" else "Action failed; use the call app",
                    android.widget.Toast.LENGTH_SHORT).show() })
            if (!incoming && call.canEnd) CallActionButton(
                label = if (isFa) "پایان تماس" else "End call",
                icon = DynovaIcons.PhoneOff,
                accent = SignalCoral,
                modifier = Modifier.weight(1f),
                onClick = { if (!coordinator.onEndCall()) android.widget.Toast.makeText(context,
                    if (isFa) "عملیات انجام نشد؛ از برنامهٔ تماس استفاده کنید" else "Action failed; use the call app",
                    android.widget.Toast.LENGTH_SHORT).show() })
            if (call.canOpenCall && !call.isTestSimulation && !call.isPrivateRedacted &&
                (!incoming || !call.canAnswer || !call.canEnd)) IslandPillButton(
                if (isFa) "صفحهٔ تماس" else "Open call", DynovaIcons.ExternalLink, null, false,
                onClick = { coordinator.openPrimarySourceApp() })
        }
    }
}

@Composable
private fun CallActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier.height(48.dp).clip(RoundedCornerShape(15.dp))
            .background(accent.copy(alpha = .88f))
            .dynovaPressable(onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        DynovaIcon(icon, contentDescription = null, tint = Color.White, size = 17.dp)
        Spacer(Modifier.width(7.dp))
        DynovaText(label, style = DynovaTheme.typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White, maxLines = 1)
    }
}

@Composable
private fun ExpandedNotificationContent(
    notif: IslandActivity.Notification,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    artworkVersion: Long,
    replyOpen: Boolean,
    copiedOtp: String?,
    notifIndex: Int,
    notifCount: Int,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    var draftText by remember(notif.notificationKey) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(replyOpen, notif.notificationKey) {
        if (replyOpen) {
            delay(80L)
            runCatching { focusRequester.requestFocus() }
        }
    }

    val otp = notif.otpCode?.takeIf { !notif.isContentRedacted && settings.otpQuickCopyEnabled }
    val isOtpCopied = otp != null && copiedOtp == otp

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ExpandedNotificationHeader(
            notif = notif,
            settings = settings,
            coordinator = coordinator,
            artworkCache = artworkCache,
            notifIndex = notifIndex,
            notifCount = notifCount,
            isFa = isFa
        )

        // OtpCodeDisplay from the preview: the code is the hero of an OTP notification, shown at
        // 30sp with tabular figures and 4dp letter spacing so it can be read at a glance across a
        // room. Android only had it embedded in a button label ("Copy 482915"), which is both hard
        // to read and buried under the action row.
        if (otp != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SignalIce.copy(alpha = 0.10f))
                    .border(0.75.dp, SignalIce.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                    .padding(vertical = 12.dp, horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                DynovaText(
                    text = otp.chunked(3).joinToString(" "),
                    style = DynovaTheme.typography.displayCompact.copy(
                        fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = 4.sp
                    ),
                    color = colors.textHeadline,
                    maxLines = 1
                )
            }
        }

        // Optional determinate download / delivery progress bar
        if (notif.hasProgress) {
            val frac = (notif.progressCurrent.toFloat() / notif.progressMax.coerceAtLeast(1)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(colors.textHeadline.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(colors.textHeadline)
                )
            }
        }

        // Inline RemoteInput Quick Reply Input Box (when opened)
        if (replyOpen && notif.canInlineReply && !notif.isContentRedacted) {
            ExpandedNotificationReplyComposer(
                notif = notif,
                coordinator = coordinator,
                draftText = draftText,
                onDraftChange = { draftText = it },
                focusRequester = focusRequester,
                isFa = isFa
            )
        } else {
            ExpandedNotificationActions(
                notif = notif,
                settings = settings,
                coordinator = coordinator,
                otp = otp,
                isOtpCopied = isOtpCopied,
                isFa = isFa
            )
        }
    }
}

@Composable
private fun ExpandedNotificationHeader(
    notif: IslandActivity.Notification,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    artworkCache: ArtworkMemoryCache,
    notifIndex: Int,
    notifCount: Int,
    isFa: Boolean,
) {
    val colors = DynovaTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppPackageBadge(
            packageName = notif.packageName,
            artworkCache = artworkCache,
            size = 42.dp,
            fallbackIcon = if (notif.isContentRedacted) DynovaIcons.Lock else DynovaIcons.Bell
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (notif.canOpen) {
                        Modifier.dynovaPressable(onClick = { coordinator.openPrimarySourceApp() })
                    } else Modifier
                ),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            DynovaText(text = notif.appName, style = DynovaTheme.typography.caption,
                color = colors.textSecondary, maxLines = 1)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DynovaText(
                    text = when {
                        notif.isContentRedacted -> notif.appName
                        !notif.title.isNullOrBlank() -> notif.title.orEmpty()
                        else -> notif.appName
                    },
                    style = DynovaTheme.typography.title,
                    color = colors.textHeadline,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                if (notifCount > 1) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SignalViolet.copy(alpha = 0.16f))
                                .dynovaPressable(onClick = { coordinator.onStepNotificationPage(1) })
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            DynovaText(
                                text = "${notifIndex + 1}/$notifCount",
                                style = DynovaTheme.typography.captionTabular,
                                color = SignalViolet,
                                maxLines = 1
                            )
                            DynovaIcon(
                                imageVector = DynovaIcons.ChevronRight,
                                contentDescription = null,
                                tint = SignalViolet,
                                size = 11.dp
                            )
                        }
                    }
                } else {
                    DynovaText(
                        text = notif.conversationTitle ?: notif.appName,
                        style = DynovaTheme.typography.caption,
                        color = colors.textSecondary.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }
            }

            val body = when {
                notif.isContentRedacted -> if (isFa) "محتوای اعلان برای حفظ حریم خصوصی مخفی شد" else "Notification content hidden"
                !notif.body.isNullOrBlank() -> notif.body.orEmpty()
                else -> ""
            }
            if (body.isNotEmpty()) {
                DynovaText(
                    text = body,
                    style = DynovaTheme.typography.body,
                    color = colors.textSecondary,
                    maxLines = if (settings.titanium.enabled || settings.legacyAdditions.fullNotificationBody) 100 else 3
                )
            }
        }

        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(colors.textHeadline.copy(alpha = 0.08f))
                .dynovaPressable(onClick = { coordinator.dismissTransientPrimary() }),
            contentAlignment = Alignment.Center
        ) {
            DynovaIcon(imageVector = DynovaIcons.Close, contentDescription = null, tint = colors.textSecondary, size = 14.dp)
        }
    }
}

@Composable
private fun ExpandedNotificationReplyComposer(
    notif: IslandActivity.Notification,
    coordinator: IslandCoordinator,
    draftText: String,
    onDraftChange: (String) -> Unit,
    focusRequester: FocusRequester,
    isFa: Boolean,
) {
    val colors = DynovaTheme.colors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.textHeadline.copy(alpha = 0.10f))
                .border(
                    width = 0.75.dp,
                    color = colors.borderStrong.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (draftText.isEmpty()) {
                    DynovaText(
                        text = notif.replyLabel ?: (if (isFa) "پاسخ خود را بنویسید…" else "Type a reply…"),
                        style = DynovaTheme.typography.body,
                        color = colors.textSecondary.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = draftText,
                    onValueChange = { if (it.length <= 400) onDraftChange(it) },
                    singleLine = true,
                    textStyle = DynovaTheme.typography.body.copy(color = colors.textHeadline),
                    cursorBrush = SolidColor(colors.textHeadline),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (draftText.isNotBlank()) {
                                coordinator.onSendInlineReply(notif.notificationKey, draftText)
                                onDraftChange("")
                            }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            val canSend = draftText.isNotBlank()
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (canSend) colors.textHeadline else colors.textHeadline.copy(alpha = 0.12f)
                    )
                    .dynovaPressable(
                        enabled = canSend,
                        onClick = {
                            coordinator.onSendInlineReply(notif.notificationKey, draftText)
                            onDraftChange("")
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                DynovaIcon(
                    imageVector = DynovaIcons.Send,
                    contentDescription = null, tint = if (canSend) colors.background else colors.textSecondary.copy(alpha = 0.72f),
                    size = 16.dp
                )
            }
        }
}

@Composable
private fun ExpandedNotificationActions(
    notif: IslandActivity.Notification,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    otp: String?,
    isOtpCopied: Boolean,
    isFa: Boolean,
) {
    val colors = DynovaTheme.colors
        // v6.0 Instant 1-Tap Smart Reply Chips: prioritizes native app RemoteInput.choices, else clean bilingual suggestions
        val showSmartReplies = notif.canInlineReply &&
            settings.inlineReplyEnabled &&
            settings.smartReplyChipsEnabled &&
            !notif.isContentRedacted &&
            otp == null
        if (showSmartReplies) {
            val quickReplies = remember(notif.systemSmartReplies, isFa) {
                notif.systemSmartReplies.takeIf { it.isNotEmpty() } ?: if (isFa) {
                    listOf("باشه 👍", "مرسی 🙏", "الان میام", "تماس می‌گیرم")
                } else {
                    listOf("Sounds good 👍", "Thanks 🙏", "On my way", "Call soon")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickReplies.forEach { suggestion ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.textHeadline.copy(alpha = 0.08f))
                            .border(
                                width = 0.65.dp,
                                color = colors.borderStrong.copy(alpha = 0.20f),
                                shape = CircleShape
                            )
                            .dynovaPressable(
                                onClick = { coordinator.onSendInlineReply(notif.notificationKey, suggestion) }
                            )
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        DynovaText(
                            text = suggestion,
                            style = DynovaTheme.typography.caption,
                            color = colors.textHeadline.copy(alpha = 0.92f),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Action Row: 1-Tap OTP Copy + Custom Keyboard Reply + Native Notification Actions + Open
        if (otp != null && notif.isTestSimulation) DynovaText(
            if (isFa) "کد نمونه است و کپی نمی‌شود" else "Sample code; not copied to the clipboard",
            style = DynovaTheme.typography.caption, color = colors.textSecondary
        )
        val hasAnyAction = (otp != null && !notif.isTestSimulation) ||
            (notif.canInlineReply && settings.inlineReplyEnabled && !notif.isContentRedacted) ||
            notif.actions.isNotEmpty() ||
            notif.canOpen
        if (hasAnyAction) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (otp != null && !notif.isTestSimulation) {
                    IslandPillButton(
                        label = if (isOtpCopied) {
                            if (isFa) "کپی شد · $otp" else "Copied · $otp"
                        } else {
                            if (isFa) "کپی کد $otp" else "Copy $otp"
                        },
                        icon = if (isOtpCopied) DynovaIcons.Check else DynovaIcons.Copy,
                        accent = if (isOtpCopied) SignalEmerald else SignalIce,
                        filled = true,
                        onClick = { coordinator.onCopyOtpCode(notif.notificationKey, otp, notif.isTestSimulation) }
                    )
                }
                if (notif.canInlineReply && settings.inlineReplyEnabled && !notif.isContentRedacted) {
                    IslandPillButton(
                        label = if (isFa) "پاسخ سریع" else "Reply",
                        icon = DynovaIcons.Reply,
                        accent = SignalViolet,
                        filled = true,
                        onClick = { coordinator.openReplyComposer() }
                    )
                }
                notif.actions.take(if (otp != null) 1 else 2).forEach { act ->
                    IslandPillButton(
                        label = act.title,
                        icon = null,
                        accent = null,
                        filled = false,
                        onClick = { coordinator.onNotificationAction(notif.notificationKey, act.index) }
                    )
                }
                if (notif.canOpen && otp == null && notif.actions.isEmpty()) {
                    IslandPillButton(
                        label = if (isFa) "باز کردن" else "Open",
                        icon = DynovaIcons.ExternalLink,
                        accent = null,
                        filled = false,
                        onClick = { coordinator.openPrimarySourceApp() }
                    )
                }
            }
        }
}


@Composable
private fun ExpandedTimerContent(
    timer: IslandActivity.Timer,
    coordinator: IslandCoordinator,
    screenInteractive: Boolean,
    isFa: Boolean,
    sampleMode: Boolean
) {
    val colors = DynovaTheme.colors
    var sampleInteractionCount by remember(timer.timerId) { mutableIntStateOf(0) }
    var sampleRunning by remember(timer.timerId) { mutableStateOf(timer.isRunning) }
    var sampleBaseDisplayMs by remember(timer.timerId) {
        mutableLongStateOf(computeTimerDisplayMs(timer, coordinator.clock.elapsedRealtime()))
    }
    var sampleAnchorElapsedMs by remember(timer.timerId) {
        mutableLongStateOf(coordinator.clock.elapsedRealtime())
    }
    val isRunning = if (sampleMode) sampleRunning else timer.isRunning
    val nowMs = rememberOneSecondTicker(
        coordinator = coordinator,
        enabled = screenInteractive && isRunning && !timer.isFinished
    )
    val sampleDeltaMs = (nowMs - sampleAnchorElapsedMs).coerceAtLeast(0L)
    val displayMs = if (sampleMode) {
        if (!isRunning) sampleBaseDisplayMs.coerceAtLeast(0L)
        else if (timer.mode == TimerMode.COUNTDOWN) (sampleBaseDisplayMs - sampleDeltaMs).coerceAtLeast(0L)
        else sampleBaseDisplayMs + sampleDeltaMs
    } else {
        computeTimerDisplayMs(timer, nowMs)
    }
    val isFinished = timer.isFinished || (sampleMode && timer.mode == TimerMode.COUNTDOWN && isRunning && displayMs <= 0L)
    val subtitle = when {
        isFinished -> if (isFa) "زمان به پایان رسید" else "Timer Complete"
        timer.mode == TimerMode.STOPWATCH -> timer.label ?: (if (isFa) "کرنومتر" else "Stopwatch")
        else -> timer.label ?: (if (isFa) "تایمر معکوس" else "Timer")
    }

    val isCountdown = timer.mode == TimerMode.COUNTDOWN && timer.totalDurationMs > 0L
    val remainingFrac = if (isCountdown) {
        if (isFinished) 0f
        else (displayMs.toFloat() / timer.totalDurationMs.toFloat()).coerceIn(0f, 1f)
    } else ((displayMs % 60_000L).toFloat() / 60_000f).coerceIn(0.08f, 1f)
    Column(
        Modifier.fillMaxWidth().testTag("timer_console"),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Spacer(Modifier.size(0.dp).testTag("timer_action_revision_$sampleInteractionCount"))
        // Match the web ChronoConsole hierarchy: activity title/status, a wide time stage,
        // three compact readings, a linear remaining-time spine, then the action row.
        Row(Modifier.fillMaxWidth().testTag("timer_header"), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            DynovaText(subtitle, style = DynovaTheme.typography.title.copy(fontSize = 14.sp, lineHeight = 17.sp),
                color = colors.textHeadline, maxLines = 1)
            Box(Modifier.clip(RoundedCornerShape(999.dp))
                .background((if (isFinished) SignalEmerald else SignalAmber).copy(alpha = .12f))
                .border(1.dp, (if (isFinished) SignalEmerald else SignalAmber).copy(alpha = .35f), RoundedCornerShape(999.dp))
                .padding(horizontal = 11.dp, vertical = 5.dp)) {
                DynovaText(
                    text = if (isFinished) (if (isFa) "پایان" else "COMPLETE")
                        else if (isRunning) (if (isFa) "در حال اجرا" else "RUNNING")
                        else (if (isFa) "مکث" else "PAUSED"),
                    style = DynovaTheme.typography.caption.copy(fontSize = 10.sp),
                    color = if (isFinished) SignalEmerald else SignalAmber, maxLines = 1)
            }
        }
        Box(
            Modifier.fillMaxWidth().height(158.dp).testTag("timer_gauge").clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(
                    colors.surfaceBase.copy(alpha = .82f), colors.surfaceElevated, colors.surfaceBase.copy(alpha = .82f)
                ))),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.matchParentSize()) {
                // Subtle diagonal instrument streaks from the web timer's glass time stage.
                val spacing = 22.dp.toPx()
                for (i in -8..8) {
                    val x = size.width * .5f + i * spacing
                    drawLine(Color.White.copy(alpha = .025f), Offset(x - size.height, size.height),
                        Offset(x + size.height, 0f), strokeWidth = 9.dp.toPx())
                }
            }
            Column(
                Modifier.clip(RoundedCornerShape(8.dp)).background(com.dynova.designsystem.DynovaStudioPalette.InstrumentBlack.copy(alpha = .72f))
                    .border(1.dp, Color.White.copy(alpha = .18f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DynovaText(TimeFormatter.formatDuration(displayMs), style = DynovaTheme.typography.displayCompact.copy(
                    fontSize = 40.sp,
                    lineHeight = 44.sp,
                    letterSpacing = 1.5.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                    color = Color.White, maxLines = 1, modifier = Modifier.testTag("timer_time_readout"))
                DynovaText(if (isCountdown) (if (isFa) "باقی‌مانده" else "REMAINING")
                    else (if (isFa) "سپری‌شده" else "ELAPSED"), style = DynovaTheme.typography.caption,
                    color = Color.LightGray, maxLines = 1)
            }
        }

        // Three measured values, with unavailable fields represented as an em dash rather than inferred.
        val metrics = if (isCountdown) {
            val elapsed = (timer.totalDurationMs - displayMs).coerceIn(0L, timer.totalDurationMs)
            listOf(
                (if (isFa) "سپری‌شده" else "ELAPSED") to TimeFormatter.formatDuration(elapsed),
                (if (isFa) "مدت کل" else "SET DURATION") to TimeFormatter.formatDuration(timer.totalDurationMs),
                (if (isFa) "باقی‌مانده" else "REMAINING") to "${(remainingFrac * 100).roundToInt()}%"
            )
        } else {
            listOf(
                (if (isFa) "سپری‌شده" else "ELAPSED") to TimeFormatter.formatDuration(displayMs),
                (if (isFa) "وضعیت" else "STATE") to if (isRunning) (if (isFa) "درحال اجرا" else "Running") else (if (isFa) "مکث" else "Paused"),
                (if (isFa) "حالت" else "MODE") to (if (isFa) "کرنومتر" else "Stopwatch")
            )
        }
        Row(Modifier.fillMaxWidth().testTag("timer_telemetry"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            metrics.forEachIndexed { index, (label, value) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                        .background(colors.textHeadline.copy(alpha = .055f))
                        .padding(horizontal = 7.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    DynovaText(label, style = DynovaTheme.typography.caption.copy(fontSize = 8.sp),
                        color = colors.textSecondary, maxLines = 1)
                    DynovaText(value, style = DynovaTheme.typography.captionTabular,
                        color = colors.textHeadline, maxLines = 1,
                        modifier = if (isCountdown && index == 1) Modifier.testTag("timer_duration_value") else Modifier)
                }
            }
        }

        val spineFraction = if (isCountdown) remainingFrac else ((displayMs % 60_000L).toFloat() / 60_000f).coerceIn(0f, 1f)
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surfaceBase)
                .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(8.dp))
                .padding(horizontal = 4.dp, vertical = 3.dp)
                .testTag("timer_progress_spine"),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Canvas(Modifier.fillMaxWidth().height(9.dp).testTag("timer_progress_track")) {
                val centerY = size.height / 2f
                drawLine(Color.White.copy(alpha = .15f), Offset(0f, centerY), Offset(size.width, centerY), 8.dp.toPx())
                drawLine(SignalAmber, Offset(0f, centerY), Offset(size.width * spineFraction, centerY), 8.dp.toPx())
                for (tick in 0..20) {
                    val x = size.width * tick / 20f
                    val major = tick % 5 == 0
                    drawLine(Color.White.copy(alpha = if (major) .72f else .32f),
                        Offset(x, centerY - if (major) 6.dp.toPx() else 3.dp.toPx()),
                        Offset(x, centerY + if (major) 6.dp.toPx() else 3.dp.toPx()),
                        if (major) 1.dp.toPx() else .6.dp.toPx())
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("0", "25", "50", "75", "100").forEach { mark ->
                    DynovaText(mark, style = DynovaTheme.typography.captionTabular.copy(fontSize = 9.sp),
                        color = colors.textSecondary, maxLines = 1)
                }
            }
        }

        // Button row.
        Row(Modifier.fillMaxWidth().testTag("timer_actions"), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (!isFinished) {
                TimerToggleButton(
                    label = if (isRunning) (if (isFa) "مکث" else "Pause") else (if (isFa) "ادامه" else "Resume"),
                    icon = if (isRunning) DynovaIcons.Pause else DynovaIcons.Play,
                    accent = SignalAmber, filled = true,
                    testTag = if (isRunning) "timer_button_pause" else "timer_button_resume",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        sampleInteractionCount++
                        if (sampleMode) {
                            sampleBaseDisplayMs = displayMs
                            sampleAnchorElapsedMs = coordinator.clock.elapsedRealtime()
                            sampleRunning = !sampleRunning
                        } else coordinator.timerEngine.pauseOrResume()
                    })
            }
            if (isCountdown && !isFinished) {
                TimerToggleButton(
                    label = if (isFa) "۱ دقیقه" else "+1 min",
                    icon = DynovaIcons.Plus, accent = SignalAmber, filled = false,
                    testTag = "timer_button_add_minute",
                    modifier = Modifier.width(85.dp),
                    horizontalPadding = 8.dp,
                    onClick = {
                        sampleInteractionCount++
                        if (sampleMode) {
                            sampleBaseDisplayMs = (sampleBaseDisplayMs + 60_000L).coerceAtMost(timer.totalDurationMs)
                            sampleAnchorElapsedMs = coordinator.clock.elapsedRealtime()
                        } else coordinator.timerEngine.addOneMinute()
                    })
            }
            IslandCircleControl(
                icon = DynovaIcons.Close,
                size = 44.dp, iconSize = 17.dp, enabled = true, prominent = false,
                description = if (isFa) "توقف" else "Stop",
                onClick = {
                    sampleInteractionCount++
                    if (sampleMode) coordinator.stopTestMode() else coordinator.timerEngine.stopAndClear()
                })
        }
    }
}

/** Preview `TimerToggleButton`: rounded timer action with a stable automation identity. */
@Composable
private fun TimerToggleButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    filled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    horizontalPadding: androidx.compose.ui.unit.Dp = 14.dp,
    onClick: () -> Unit
) {
    val colors = DynovaTheme.colors
    val motion = DynovaTheme.motion
    val tick = LocalDynovaHapticTick.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !motion.batterySaverActive && !motion.animationsSuppressed) DynovaMotion.PressScale else 1f,
        animationSpec = if (motion.batterySaverActive || motion.animationsSuppressed) snap() else motion.pressSpring(),
        label = "timerButtonPressScale"
    )
    Row(
        modifier = modifier
            .height(44.dp)
            .scale(pressScale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = androidx.compose.ui.semantics.Role.Button
            ) {
                tick()
                onClick()
            }
            .clip(RoundedCornerShape(999.dp))
            .background(if (filled) accent.copy(alpha = 0.90f) else accent.copy(alpha = 0.14f))
            .then(if (!filled) Modifier.border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(999.dp)) else Modifier)
            .padding(horizontal = horizontalPadding)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DynovaIcon(imageVector = icon, contentDescription = null,
            tint = if (filled) colors.background else accent, size = 13.dp)
        DynovaText(text = label, style = DynovaTheme.typography.label.copy(fontSize = 13.sp),
            color = if (filled) colors.background else accent, maxLines = 1)
    }
}

@Composable
private fun ExpandedBatteryContent(
    battery: IslandActivity.Battery,
    sceneMotion: Boolean,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val tone = if (battery.isLowBattery && !battery.isCharging) SignalCoral else SignalEmerald
    val watts = battery.chargingWatts
    val headline = when {
        battery.isFull -> if (isFa) "شارژ کامل شد" else "Fully Charged"
        battery.isCharging && watts != null ->
            if (isFa) "در حال شارژ · حدود ${watts.roundToInt()} وات" else "Charging · approx. ${watts.roundToInt()}W"
        battery.isCharging && battery.plugType == PlugType.WIRELESS ->
            if (isFa) "شارژ بی‌سیم" else "Wireless Charging"
        battery.isCharging -> if (isFa) "در حال شارژ" else "Charging"
        battery.isLowBattery -> if (isFa) "هشدار کاهش باتری" else "Low Battery"
        else -> if (isFa) "شارژر جدا شد" else "Charger disconnected"
    }
    val plugLabel = when (battery.plugType) {
        PlugType.AC -> if (isFa) "آداپتور" else "AC adapter"
        PlugType.WIRELESS -> if (isFa) "بی‌سیم" else "Wireless"
        PlugType.USB -> "USB"
        PlugType.DOCK -> "Dock"
        PlugType.NONE -> if (isFa) "باتری" else "Battery"
    }
    val chargingMetrics = listOf(
        (if (isFa) "توان تقریبی" else "EST. POWER") to (watts?.takeIf { it > 0f }?.let { String.format(Locale.US, "%.1f W", it) } ?: "—"),
        (if (isFa) "دما" else "TEMP") to (battery.temperatureTenthsC?.let { String.format(Locale.US, "%.1f°C", it / 10f) } ?: "—"),
        (if (isFa) "منبع" else "SOURCE") to plugLabel
    )

    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            // ChargingOrb: 52dp radial orb with a orbiting conic arc while current is flowing, so a
            // live charge reads as live rather than as a static battery glyph.
            val orbSpin by if (battery.isCharging && sceneMotion) {
                val t = rememberInfiniteTransition(label = "chargeArc")
                t.animateFloat(0f, 360f,
                    infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "arc")
            } else {
                remember { mutableFloatStateOf(0f) }
            }
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colorStops = arrayOf(
                                0.00f to tone.copy(alpha = 0.50f),
                                0.54f to tone.copy(alpha = 0.16f),
                                1.00f to colors.background.copy(alpha = 0.85f)
                            ),
                            center = Offset(52 * 0.34f, 52 * 0.26f),
                            radius = 52f
                        )
                    )
                    .border(1.dp, tone.copy(alpha = 0.50f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (battery.isCharging) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = orbSpin }
                            .drawBehind {
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        listOf(Color.Transparent, tone.copy(alpha = 0.42f), Color.Transparent)
                                    ),
                                    startAngle = 0f, sweepAngle = 96f, useCenter = false,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.minDimension * 0.5f)
                                )
                            }
                    )
                }
                DynovaIcon(
                    imageVector = if (battery.isLowBattery && !battery.isCharging) DynovaIcons.Battery else DynovaIcons.Bolt,
                    contentDescription = null, tint = tone, size = 23.dp
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    DynovaText("${battery.percentage}",
                        style = DynovaTheme.typography.displayCompact.copy(fontSize = 32.sp, lineHeight = 36.sp),
                        color = colors.textHeadline, maxLines = 1)
                    DynovaText("%", style = DynovaTheme.typography.label.copy(fontSize = 16.sp),
                        color = tone, maxLines = 1)
                }
                DynovaText(headline, style = DynovaTheme.typography.label, color = tone, maxLines = 1)
            }
            if (watts != null && watts > 0f) {
                // ChargingWattBadge
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(tone.copy(alpha = 0.15f))
                        .border(0.75.dp, tone.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DynovaIcon(DynovaIcons.Bolt, contentDescription = null, tint = tone, size = 13.dp)
                    DynovaText("${watts.roundToInt()}W", style = DynovaTheme.typography.labelTabular,
                        color = tone, maxLines = 1)
                }
            }
        }
        // 10-cell charge gauge, preview geometry: filled cells in the charge tone, the boundary cell
        // half-lit so a mid-cell percentage still reads.
        Row(Modifier.fillMaxWidth().height(26.dp), horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom) {
            val cells = 10
            val full = battery.percentage.coerceIn(0, 100) / 100f * cells
            repeat(cells) { i ->
                val alpha = .10f + (full - i).coerceIn(0f, 1f) * .90f
                Box(
                    Modifier
                        .weight(1f)
                        .height(26.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tone.copy(alpha = alpha))
                )
            }
        }
        // Three instrument cells show the telemetry source values; unavailable measurements stay explicit.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            chargingMetrics.forEach { (label, value) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                        .background(colors.textHeadline.copy(alpha = .055f))
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    DynovaText(label, style = DynovaTheme.typography.caption.copy(fontSize = 8.sp),
                        color = colors.textSecondary, maxLines = 1)
                    DynovaText(value, style = DynovaTheme.typography.captionTabular,
                        color = colors.textHeadline, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ExpandedConnectivityContent(
    conn: IslandActivity.Connectivity,
    coordinator: IslandCoordinator,
    sceneMotion: Boolean,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val (icon, tint, title) = connectivityExpandedVisuals(conn, isFa)

    // Preview parity: DND and ringer are not volume events and were previously falling through to a
    // generic row. The preview gives DND a pulsing iris with channel chips, and the ringer a
    // three-position selector. Both are rendered here so the panel matches the reference.
    // AccessoryLinkFrame from the preview: a headphone/Bluetooth connection is an accessory card
    // with the device name, its battery, the codec and the reported link latency — not a generic
    // connectivity row. The preview's AccessoryInstrumentation and AccessoryBatteryPill live here.
    if (conn.kind == ConnectivityEventKind.HEADPHONES_CONNECTED ||
        conn.kind == ConnectivityEventKind.BLUETOOTH_CONNECTED ||
        conn.kind == ConnectivityEventKind.HEADPHONES_DISCONNECTED ||
        conn.kind == ConnectivityEventKind.BLUETOOTH_DISCONNECTED
    ) {
        AccessoryLinkPanel(conn = conn, coordinator = coordinator, sceneMotion = sceneMotion, isFa = isFa)
        return
    }

    if (conn.kind == ConnectivityEventKind.DND_ON || conn.kind == ConnectivityEventKind.DND_OFF) {
        FocusMoonPanel(conn = conn, coordinator = coordinator, sceneMotion = sceneMotion, isFa = isFa)
        return
    }
    if (conn.kind == ConnectivityEventKind.RINGER_SILENT ||
        conn.kind == ConnectivityEventKind.RINGER_VIBRATE ||
        conn.kind == ConnectivityEventKind.RINGER_NORMAL
    ) {
        RingerSelectorPanel(conn = conn, coordinator = coordinator, sceneMotion = sceneMotion, isFa = isFa)
        return
    }

    if (conn.kind == ConnectivityEventKind.FLASHLIGHT_ON ||
        conn.kind == ConnectivityEventKind.FLASHLIGHT_OFF
    ) {
        var sampleTorch by remember(conn.eventId) { mutableStateOf(conn.kind == ConnectivityEventKind.FLASHLIGHT_ON) }
        val torchOn = if (conn.isTestSimulation) sampleTorch else conn.kind == ConnectivityEventKind.FLASHLIGHT_ON
        var torchLevel by remember { mutableIntStateOf(2) }
        val torchAccent = Color.LightGray
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(com.dynova.designsystem.DynovaStudioPalette.InstrumentBlack.copy(alpha = 0.42f))
                .border(0.75.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                .padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            TorchProductScene(on = torchOn, level = torchLevel, animate = sceneMotion)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TorchLevelSelector(
                    level = torchLevel,
                    on = torchOn,
                    accent = torchAccent,
                    labels = listOf(
                        if (isFa) "کم" else "Low",
                        if (isFa) "متوسط" else "Mid",
                        if (isFa) "زیاد" else "High"
                    ),
                    onSelect = { torchLevel = it })
                TorchPowerButton(
                    on = torchOn,
                    accent = torchAccent,
                    description = if (torchOn) (if (isFa) "خاموش کردن چراغ‌قوه" else "Turn off flashlight")
                        else (if (isFa) "روشن کردن چراغ‌قوه" else "Turn on flashlight"),
                    onClick = {
                        if (conn.isTestSimulation) sampleTorch = !sampleTorch else coordinator.onToggleTorch()
                    })
            }
            DynovaText(if (isFa) "سطح فقط شکل پرتو را تغییر می‌دهد" else "Level changes the visual beam only",
                style = DynovaTheme.typography.caption, color = colors.textSecondary)

        }
        return
    }

    if (conn.kind == ConnectivityEventKind.VOLUME_CHANGED) {
        var sampleVolume by remember(conn.eventId) { mutableIntStateOf((conn.batteryPercent ?: 0).coerceIn(0, 100)) }
        val volPct = if (conn.isTestSimulation) sampleVolume else (conn.batteryPercent ?: 0).coerceIn(0, 100)
        val animFrac by animateFloatAsState(
            targetValue = volPct / 100f,
            animationSpec = if (sceneMotion) DynovaTheme.motion.pressSpring() else androidx.compose.animation.core.snap(),
            label = "expVolBar"
        )
        // Preview parity — measured geometry of «صدای رسانه»:
        //  - row: VolumeDialFrame 46x46, device name 13px, «76%» 12px, VolumeOutputButton 32x32
        //  - VolumeFaderDeck (r=14, p=9 11 10): tick ruler 9dp, VolumeHudSlider 29dp (13dp track,
        //    21dp thumb), scale 0/50/100 at 7px
        // The slider writes back through the same media-volume path the hardware event came from.
        val dialTint = if (volPct == 0) SignalCoral else SignalIce
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VolumeDialFrame(
                    icon = if (volPct == 0) DynovaIcons.Silent else icon,
                    tint = dialTint,
                    onClick = if (conn.isTestSimulation) null else ({ coordinator.onOpenAudioOutputSwitcher() }),
                    description = if (isFa) "خروجی صدا" else "Audio output")
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DynovaText(
                            text = conn.deviceName ?: title,
                            style = DynovaTheme.typography.title.copy(fontSize = 13.sp),
                            color = colors.textHeadline, maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false))
                        DynovaText(
                            text = "$volPct%",
                            style = DynovaTheme.typography.labelTabular.copy(fontSize = 12.sp),
                            color = dialTint, maxLines = 1)
                    }
                    DynovaText(
                        text = if (isFa) "صدای رسانه" else "Media volume",
                        style = DynovaTheme.typography.caption.copy(fontSize = 9.5.sp),
                        color = colors.textSecondary, maxLines = 1)
                }
                if (!conn.isTestSimulation) Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(SignalIce.copy(alpha = 0.14f))
                        .border(0.75.dp, SignalIce.copy(alpha = 0.35f), CircleShape)
                        .dynovaPressable(onClick = { coordinator.onOpenAudioOutputSwitcher() }),
                    contentAlignment = Alignment.Center
                ) {
                    DynovaIcon(imageVector = DynovaIcons.SpeakerOutput, contentDescription = null,
                        tint = SignalIce, size = 15.dp)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(com.dynova.designsystem.DynovaStudioPalette.InstrumentBlack.copy(alpha = 0.42f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
                    .padding(start = 11.dp, end = 11.dp, top = 9.dp, bottom = 10.dp)
            ) {
                VolumeHudSlider(
                    fraction = animFrac,
                    accent = SignalIce,
                    onFractionChange = { f ->
                        val level = (f * 100f).roundToInt().coerceIn(0, 100)
                        if (conn.isTestSimulation) sampleVolume = level else coordinator.onSetMusicVolume(level)
                    })
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    when (conn.kind) {
                        ConnectivityEventKind.RINGER_SILENT -> SignalCoral
                        ConnectivityEventKind.DND_ON -> SignalViolet
                        else -> tint.copy(alpha = 0.18f)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            DynovaIcon(
                imageVector = icon,
                contentDescription = null,
                tint = when (conn.kind) {
                    ConnectivityEventKind.RINGER_SILENT,
                    ConnectivityEventKind.DND_ON -> Color.White
                    else -> tint
                },
                size = 21.dp
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            DynovaText(
                text = conn.deviceName ?: title,
                style = DynovaTheme.typography.title,
                color = colors.textHeadline,
                maxLines = 1
            )
            val sub = when {
                conn.batteryPercent != null ->
                    if (isFa) "$title · باتری ${conn.batteryPercent}%" else "$title · Battery ${conn.batteryPercent}%"
                conn.deviceName != null -> title
                conn.kind == ConnectivityEventKind.FLASHLIGHT_ON ->
                    if (isFa) "برای خاموش کردن لمس کنید" else "Tap to turn off beam"
                else -> if (isFa) "وضعیت سیستم" else "System Profile"
            }
            DynovaText(
                text = sub,
                style = DynovaTheme.typography.label,
                color = colors.textSecondary,
                maxLines = 1
            )
        }

        when {
            conn.batteryPercent != null -> {
                DynovaText(
                    text = "${conn.batteryPercent}%",
                    style = DynovaTheme.typography.title,
                    color = SignalEmerald,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ExpandedQuickActionsContent(
    settings: DynovaSettings,
    quickActionState: QuickActionState,
    coordinator: IslandCoordinator,
    recentOtpCode: String?,
    recentOtpKey: String?,
    copiedOtp: String?,
    isFa: Boolean,
    onOpenDynovaSettings: (() -> Unit)?
) {
    val colors = DynovaTheme.colors
    val actions = remember(settings.quickActions, quickActionState.superActionsAvailable) {
        settings.quickActions.filter { qa ->
            when (qa) {
                QuickActionType.LOCK_SCREEN, QuickActionType.SCREENSHOT ->
                    quickActionState.superActionsAvailable
                QuickActionType.FLASHLIGHT -> quickActionState.flashlightAvailable
                else -> true
            }
        }.ifEmpty {
            listOf(
                QuickActionType.TIMER_5_MIN,
                QuickActionType.AUDIO_OUTPUT,
                QuickActionType.FOCUS_MODE,
                QuickActionType.RINGER_STATUS
            )
        }.take(4)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DynovaText(
                text = if (isFa) "مرکز فرمان DYNOVA" else "DYNOVA Command Hub",
                style = DynovaTheme.typography.label,
                color = colors.textHeadline,
                maxLines = 1
            )
            if (onOpenDynovaSettings != null) {
                DynovaIcon(
                    imageVector = DynovaIcons.Sliders,
                    contentDescription = null, tint = colors.textSecondary,
                    size = 17.dp,
                    modifier = Modifier.dynovaPressable(onClick = onOpenDynovaSettings)
                )
            } else {
                DynovaIcon(
                    imageVector = DynovaIcons.SpeakerOutput,
                    contentDescription = if (isFa) "خروجی صدا" else "Audio Output",
                    tint = SignalIce,
                    size = 17.dp,
                    modifier = Modifier.dynovaPressable(onClick = { coordinator.onOpenAudioOutputSwitcher() })
                )
            }
        }

        // Recent OTP Rescue Pill (1-tap copy if a verification code arrived in the past 10 minutes!)
        if (!recentOtpCode.isNullOrBlank()) {
            val isCopied = copiedOtp == recentOtpCode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background((if (isCopied) SignalEmerald else SignalIce).copy(alpha = 0.14f))
                    .border(
                        width = 0.7.dp,
                        color = (if (isCopied) SignalEmerald else SignalIce).copy(alpha = 0.28f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .dynovaPressable(
                        onClick = { coordinator.onCopyOtpCode(recentOtpKey.orEmpty(), recentOtpCode) }
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DynovaText(
                    text = if (isCopied) {
                        if (isFa) "کد تایید کپی شد" else "Code copied"
                    } else {
                        if (isFa) "آخرین کد تایید" else "Recent OTP code"
                    },
                    style = DynovaTheme.typography.caption,
                    color = colors.textSecondary,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DynovaIcon(
                        imageVector = if (isCopied) DynovaIcons.Check else DynovaIcons.Copy,
                        contentDescription = null,
                        tint = if (isCopied) SignalEmerald else SignalIce,
                        size = 13.dp
                    )
                    DynovaText(
                        text = recentOtpCode,
                        style = DynovaTheme.typography.labelTabular,
                        color = if (isCopied) SignalEmerald else SignalIce,
                        maxLines = 1
                    )
                }
            }
        }

        // Preview parity: a row of 86dp instrument keys, not 44dp circles. Each key carries the
        // label under a 19dp icon, a status dot, and its own accent colour.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            actions.forEach { qa ->
                val (icon, label, active) = quickActionMeta(qa, quickActionState, isFa)
                KeypadKey(
                    label = label,
                    icon = icon,
                    accent = quickActionAccent(qa),
                    active = active,
                    onClick = { coordinator.triggerQuickAction(qa) }
                )
            }
        }

        // Timer presets, preview geometry: count and unit as separate runs inside a 38dp capsule,
        // with the 25-minute option highlighted. The old chip mashed the unit into the number
        // ("۲۵د پومودورو"), which is not what the preview shows.
        DynovaDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val presets = listOf(
                Triple(60_000L, if (isFa) "۱" else "1", if (isFa) "دقیقه" else "min"),
                Triple(300_000L, if (isFa) "۵" else "5", if (isFa) "دقیقه" else "min"),
                Triple(1_500_000L, if (isFa) "۲۵" else "25", if (isFa) "دقیقه" else "min")
            )
            val presetTitles = if (isFa) listOf("تایمر سریع", "استراحت", "پومودورو")
                else listOf("Quick", "Break", "Pomodoro")
            presets.forEachIndexed { index, (dur, number, unit) ->
                QuickTimerPreset(
                    number = number,
                    unit = unit,
                    highlighted = dur == 1_500_000L,
                    onClick = { coordinator.onStartInstantTimer(dur, presetTitles[index]) }
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(SignalAmber.copy(alpha = 0.14f))
                    .dynovaPressable(
                        onClick = {
                            coordinator.onStartInstantStopwatch(
                                if (isFa) "کرنومتر" else "Stopwatch"
                            )
                        }
                    )
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                DynovaIcon(
                    imageVector = DynovaIcons.Timer,
                    contentDescription = if (isFa) "کرنومتر" else "Stopwatch",
                    tint = SignalAmber,
                    size = 13.dp
                )
            }
        }
    }
}

@Composable
private fun MultiActivitySwitcherFooter(
    activities: List<IslandActivity>,
    activeKey: String?,
    onSwitch: () -> Unit,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    DynovaDivider()
    Spacer(modifier = Modifier.height(6.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .dynovaPressable(onClick = onSwitch),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            activities.take(5).forEach { item ->
                val selected = item.activityKey == activeKey
                Box(
                    modifier = Modifier
                        .width(if (selected) 16.dp else 5.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) colors.textHeadline else colors.textSecondary.copy(alpha = 0.72f).copy(alpha = 0.5f)
                        )
                )
            }
        }
        DynovaText(
            text = if (isFa) "فعالیت بعدی (${activities.size})" else "Switch (${activities.size})",
            style = DynovaTheme.typography.captionTabular,
            color = colors.textSecondary,
            maxLines = 1
        )
    }
}

// ============================================================================================
// REUSABLE ISLAND CONTROLS, ARTWORK, BADGES, TIMERS & UNIFIED GESTURE ENGINE
// ============================================================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IslandCircleControl(
    icon: ImageVector,
    size: Dp,
    iconSize: Dp,
    enabled: Boolean,
    prominent: Boolean,
    onClick: () -> Unit,
    description: String? = null,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null
) {
    val colors = DynovaTheme.colors
    Box(
        modifier = Modifier
            .size(size)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .clip(CircleShape)
            .background(
                when {
                    prominent -> colors.textHeadline
                    else -> colors.textHeadline.copy(alpha = 0.09f)
                }
            )
            .then(if (onLongClick == null) Modifier.dynovaPressable(enabled = enabled, onClick = onClick)
                else Modifier.combinedClickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button,
                    onLongClickLabel = longClickLabel, onLongClick = onLongClick, onClick = onClick)),
        contentAlignment = Alignment.Center
    ) {
        DynovaIcon(
            imageVector = icon,
            contentDescription = null, tint = when {
                prominent -> colors.background
                enabled -> colors.textHeadline
                else -> colors.textSecondary.copy(alpha = 0.40f)
            },
            size = iconSize
        )
    }
}

/** Local, keyboard-free duration picker: exact to a minute, 1 minute to 23h59m, or manual. */
@Composable
private fun MovieModeChooser(initialMinutes: Int, isFa: Boolean, onCancel: () -> Unit, onConfirm: (Int) -> Unit) {
    val colors = DynovaTheme.colors
    var minutes by remember { mutableIntStateOf(initialMinutes.coerceIn(1, 1439)) }
    var manual by remember { mutableStateOf(initialMinutes == 0) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DynovaText(if (isFa) "مدت حالت فیلم" else "Movie mode duration",
            style = DynovaTheme.typography.title, color = colors.textHeadline)
        DynovaText(if (isFa) "جزیره و نمایش تماس و اعلان در آن پنهان می‌شود." else "The island, including call and notification displays, will be hidden.",
            style = DynovaTheme.typography.caption, color = colors.textSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(30, 60, 120).forEach { n ->
                IslandPillButton(if (isFa) "$n دقیقه" else "$n min", null, null, !manual && minutes == n,
                    onClick = { minutes = n; manual = false })
            }
        }
        DynovaText(if (manual) (if (isFa) "تا پایان دستی" else "Until manually ended")
            else if (isFa) "${minutes / 60} ساعت و ${minutes % 60} دقیقه" else "${minutes / 60} h ${minutes % 60} min",
            style = DynovaTheme.typography.body, color = colors.textHeadline)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IslandPillButton(if (isFa) "− ساعت" else "− hour", null, null, false,
                onClick = { minutes = (minutes - 60).coerceAtLeast(1); manual = false })
            IslandPillButton(if (isFa) "+ ساعت" else "+ hour", null, null, false,
                onClick = { minutes = (minutes + 60).coerceAtMost(1439); manual = false })
            IslandPillButton(if (isFa) "− دقیقه" else "− min", null, null, false,
                onClick = { minutes = (minutes - 1).coerceAtLeast(1); manual = false })
            IslandPillButton(if (isFa) "+ دقیقه" else "+ min", null, null, false,
                onClick = { minutes = (minutes + 1).coerceAtMost(1439); manual = false })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IslandPillButton(if (isFa) "تا پایان دستی" else "Manual", null, null, manual,
                onClick = { manual = true })
            IslandPillButton(if (isFa) "انصراف" else "Cancel", null, null, false, onClick = onCancel)
            IslandPillButton(if (isFa) "شروع" else "Start", DynovaIcons.Check, null, true,
                onClick = { onConfirm(if (manual) 0 else minutes) })
        }
    }
}

@Composable
private fun IslandPillButton(
    label: String,
    icon: ImageVector?,
    accent: Color?,
    filled: Boolean,
    onClick: () -> Unit
) {
    val colors = DynovaTheme.colors
    val bg = when {
        filled && accent != null -> accent.copy(alpha = 0.22f)
        filled -> colors.textHeadline
        else -> colors.textHeadline.copy(alpha = 0.10f)
    }
    val fg = when {
        filled && accent != null -> accent
        filled -> colors.background
        accent != null -> accent
        else -> colors.textHeadline
    }
    Row(
        modifier = Modifier
            .widthIn(min = 56.dp)
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(bg)
            .border(
                width = 0.75.dp,
                color = (accent ?: colors.borderStrong).copy(alpha = if (filled && accent == null) 0f else 0.25f),
                shape = CircleShape
            )
            .dynovaPressable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            DynovaIcon(imageVector = icon, contentDescription = null, tint = fg, size = 14.dp)
        }
        DynovaText(
            text = label,
            style = DynovaTheme.typography.labelTabular,
            color = fg,
            maxLines = 1
        )
    }
}

/**
 * Conflict-free single-pass touch gesture state machine:
 * - Compact mode (default): simultaneously supports gel-squish press feedback, Short Tap,
 *   calibrated Long Press, Swipe Left, Swipe Right, and Swipe Up with ZERO gesture theft!
 * - Compact mode (`allowDragToMove == true`): dedicated smooth Position Calibration Drag + Tap.
 * - Expanded mode: Swipe Up anywhere on header/body collapses smoothly without ever stealing
 *   child button taps, seek-bar scrubbing, or Quick Reply typing.
 */
@Composable
private fun buildIslandGestureModifier(
    isExpanded: Boolean,
    replyOpen: Boolean,
    isInlinePreview: Boolean,
    settings: DynovaSettings,
    coordinator: IslandCoordinator,
    onPressedChange: (Boolean) -> Unit,
    onRubberBandDrag: (Float, Float) -> Unit = { _, _ -> },
    onDragWindowStart: (() -> Unit)?,
    onDragWindowEnd: (() -> Unit)?
): Modifier {
    val density = LocalDensity.current
    val latestSettings by rememberUpdatedState(settings)
    val latestReplyOpen by rememberUpdatedState(replyOpen)
    val latestOnPressed by rememberUpdatedState(onPressedChange)
    val latestOnRubber by rememberUpdatedState(onRubberBandDrag)

    if (!isExpanded && !isInlinePreview && settings.allowDragToMove) {
        var accumX by remember { mutableFloatStateOf(0f) }
        var accumY by remember { mutableFloatStateOf(0f) }
        return Modifier.pointerInput(Unit) {
            detectTapGestures(onTap = { coordinator.onShortTap() })
        }.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = {
                    accumX = 0f
                    accumY = 0f
                    latestOnPressed(true)
                    onDragWindowStart?.invoke()
                },
                onDragEnd = {
                    latestOnPressed(false)
                    val dxDp = (accumX / density.density).roundToInt()
                    val dyDp = (accumY / density.density).roundToInt()
                    if (dxDp != 0 || dyDp != 0) {
                        coordinator.applyDragDeltaDp(dxDp, dyDp)
                    }
                    onDragWindowEnd?.invoke()
                },
                onDragCancel = {
                    latestOnPressed(false)
                    onDragWindowEnd?.invoke()
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    accumX += dragAmount.x
                    accumY += dragAmount.y
                }
            )
        }
    }

    if (isExpanded) {
        // Non-intrusive expanded gesture handler:
        // 1. Any touch inside card refreshes the auto-collapse inactivity timer.
        // 2. Upward swipe on non-slider space smoothly collapses back to compact.
        // 3. Clean unconsumed tap on empty card background smoothly collapses (never steals child clicks/sliders/IME!).
        return Modifier.pointerInput(Unit) {
            val swipePx = with(density) { 26.dp.toPx() }
            val slopPx = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                coordinator.notifyUserInteraction()
                if (down.isConsumed) return@awaitEachGesture

                val start = down.position
                val downTime = down.uptimeMillis
                var movedBeyondSlop = false
                var anyConsumedByChild = false
                var swipeTriggered = false
                var cleanReleaseUpTime = 0L

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) {
                        anyConsumedByChild = true
                        break
                    }
                    val dx = change.position.x - start.x
                    val dy = change.position.y - start.y
                    if (hypot(dx, dy) > slopPx) {
                        movedBeyondSlop = true
                    }
                    if (!swipeTriggered && dy < -swipePx && abs(dy) > abs(dx) * 1.25f) {
                        swipeTriggered = true
                        change.consume()
                        coordinator.collapseToCompact()
                        break
                    }
                    if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                        cleanReleaseUpTime = change.uptimeMillis
                        change.consume()
                        break
                    }
                }

                val tapElapsed = cleanReleaseUpTime - downTime
                if (!swipeTriggered &&
                    !anyConsumedByChild &&
                    !movedBeyondSlop &&
                    !latestReplyOpen &&
                    tapElapsed in 1L..380L
                ) {
                    coordinator.onShortTap()
                }
            }
        }
    }

    // Compact unified gesture engine: gel press + tap + long-press + directional swipes
    return Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            val s = latestSettings
            val swipeThresholdPx = with(density) { s.gestureSensitivity.swipeThresholdDp.dp.toPx() }
            val slopPx = viewConfiguration.touchSlop
            val startPos = down.position
            latestOnPressed(true)

            var swipeFired = false
            var movedBeyondSlop = false

            val releasedBeforeLongPress = withTimeoutOrNull(s.gestureSensitivity.longPressTimeoutMs) {
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                    if (!ch.pressed) {
                        ch.consume()
                        return@withTimeoutOrNull true
                    }
                    val dx = ch.position.x - startPos.x
                    val dy = ch.position.y - startPos.y
                    if (hypot(dx, dy) > slopPx) {
                        movedBeyondSlop = true
                        // Apple iOS rubber-band damping: 24% elastic follow capped at ±14px X / -8..+12px Y
                        latestOnRubber(
                            (dx * 0.24f).coerceIn(-14f, 14f),
                            (dy * 0.22f).coerceIn(-8f, 12f)
                        )
                    }
                    if (!swipeFired) {
                        if (abs(dx) >= swipeThresholdPx && abs(dx) > abs(dy) * 1.15f) {
                            swipeFired = true
                            latestOnRubber(0f, 0f)
                            ch.consume()
                            if (dx < 0f) coordinator.onSwipeLeft() else coordinator.onSwipeRight()
                            return@withTimeoutOrNull true
                        } else if (dy <= -swipeThresholdPx * 0.85f && abs(dy) > abs(dx)) {
                            swipeFired = true
                            latestOnRubber(0f, 0f)
                            ch.consume()
                            coordinator.onSwipeUp()
                            return@withTimeoutOrNull true
                        } else if (dy >= swipeThresholdPx * 0.88f && abs(dy) > abs(dx) * 1.15f) {
                            // Liquid pull-down-to-expand gesture!
                            swipeFired = true
                            latestOnRubber(0f, 0f)
                            ch.consume()
                            coordinator.setDisplayState(IslandDisplayState.EXPANDED)
                            return@withTimeoutOrNull true
                        }
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                true
            }

            if (releasedBeforeLongPress == true) {
                latestOnPressed(false)
                if (!swipeFired && !movedBeyondSlop) {
                    coordinator.onShortTap()
                }
            } else {
                // Held still past long-press threshold -> fire long press unless user was mid-swipe
                if (!movedBeyondSlop && !swipeFired) {
                    latestOnPressed(false)
                    coordinator.onLongPress()
                    // Drain remaining pointer until finger lifts
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        ch.consume()
                        if (!ch.pressed) break
                    }
                } else {
                    // Continue watching for swipe completion until lift
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        val dx = ch.position.x - startPos.x
                        val dy = ch.position.y - startPos.y
                        if (!swipeFired) {
                            if (abs(dx) >= swipeThresholdPx && abs(dx) > abs(dy) * 1.15f) {
                                swipeFired = true
                                ch.consume()
                                if (dx < 0f) coordinator.onSwipeLeft() else coordinator.onSwipeRight()
                            } else if (dy <= -swipeThresholdPx * 0.85f && abs(dy) > abs(dx)) {
                                swipeFired = true
                                ch.consume()
                                coordinator.onSwipeUp()
                            }
                        }
                    }
                    latestOnPressed(false)
                }
            }
        }
    }
}

@Composable
private fun rememberOneSecondTicker(coordinator: IslandCoordinator, enabled: Boolean): Long {
    var tick by remember { mutableLongStateOf(coordinator.clock.elapsedRealtime()) }
    LaunchedEffect(enabled) {
        tick = coordinator.clock.elapsedRealtime()
        if (enabled) {
            while (isActive) {
                delay(1_000L)
                tick = coordinator.clock.elapsedRealtime()
            }
        }
    }
    return tick
}

@Composable
private fun rememberLiveClockLabel(coordinator: IslandCoordinator, enabled: Boolean): String {
    val formatter = remember { SimpleDateFormat("HH:mm", Locale.US) }
    var label by remember { mutableStateOf(formatter.format(Date(coordinator.clock.currentTimeMillis()))) }
    LaunchedEffect(enabled) {
        label = formatter.format(Date(coordinator.clock.currentTimeMillis()))
        if (enabled) {
            while (isActive) {
                val now = coordinator.clock.currentTimeMillis()
                label = formatter.format(Date(now))
                val waitMs = (60_000L - (now % 60_000L)).coerceIn(1_000L, 60_000L)
                delay(waitMs)
            }
        }
    }
    return label
}

private fun computeTimerDisplayMs(timer: IslandActivity.Timer, nowElapsedMs: Long): Long {
    return if (timer.mode == TimerMode.COUNTDOWN) {
        if (timer.isFinished) 0L
        else if (timer.isRunning) (timer.targetElapsedMs - nowElapsedMs).coerceAtLeast(0L)
        else timer.accumulatedMs.coerceAtLeast(0L)
    } else {
        if (timer.isRunning) {
            timer.accumulatedMs + (nowElapsedMs - timer.startElapsedMs).coerceAtLeast(0L)
        } else {
            timer.accumulatedMs.coerceAtLeast(0L)
        }
    }
}

private fun connectivityVisuals(
    conn: IslandActivity.Connectivity,
    isFa: Boolean
): Triple<ImageVector, Color, String> = when (conn.kind) {
    ConnectivityEventKind.RINGER_SILENT ->
        Triple(DynovaIcons.Silent, SignalCoral, if (isFa) "بی‌صدا" else "Silent")
    ConnectivityEventKind.RINGER_VIBRATE ->
        Triple(DynovaIcons.Vibrate, Color.White, if (isFa) "لرزش" else "Vibrate")
    ConnectivityEventKind.RINGER_NORMAL ->
        Triple(DynovaIcons.Volume, SignalEmerald, if (isFa) "صدادار" else "Ring")
    ConnectivityEventKind.FLASHLIGHT_ON ->
        Triple(DynovaIcons.Flashlight, SignalAmber, if (isFa) "روشن" else "On")
    ConnectivityEventKind.FLASHLIGHT_OFF ->
        Triple(DynovaIcons.Flashlight, Color.White, if (isFa) "خاموش" else "Off")
    ConnectivityEventKind.BLUETOOTH_CONNECTED ->
        Triple(DynovaIcons.Headphones, SignalEmerald, if (isFa) "متصل" else "Connected")
    ConnectivityEventKind.BLUETOOTH_DISCONNECTED ->
        Triple(DynovaIcons.Bluetooth, DynovaIslandSignals.NeutralMuted, if (isFa) "قطع" else "Off")
    ConnectivityEventKind.HEADPHONES_CONNECTED ->
        Triple(DynovaIcons.Headphones, SignalEmerald, if (isFa) "متصل" else "Audio")
    ConnectivityEventKind.HEADPHONES_DISCONNECTED ->
        Triple(DynovaIcons.Headphones, DynovaIslandSignals.NeutralMuted, if (isFa) "قطع" else "Unplugged")
    ConnectivityEventKind.CHARGER_CONNECTED ->
        Triple(DynovaIcons.Bolt, SignalEmerald, if (isFa) "شارژ" else "Charging")
    ConnectivityEventKind.CHARGER_DISCONNECTED ->
        Triple(DynovaIcons.Battery, DynovaIslandSignals.NeutralMuted, conn.deviceName ?: "")
    ConnectivityEventKind.VOLUME_CHANGED ->
        Triple(
            if (conn.deviceName != null) DynovaIcons.Headphones else DynovaIcons.VolumeUp,
            SignalIce,
            "${conn.batteryPercent ?: 0}%"
        )
    ConnectivityEventKind.DND_ON ->
        Triple(DynovaIcons.Moon, SignalViolet, if (isFa) "تمرکز" else "Focus")
    ConnectivityEventKind.DND_OFF ->
        Triple(DynovaIcons.Moon, SignalIce, if (isFa) "عادی" else "Off")
}

private fun connectivityExpandedVisuals(
    conn: IslandActivity.Connectivity,
    isFa: Boolean
): Triple<ImageVector, Color, String> = when (conn.kind) {
    ConnectivityEventKind.RINGER_SILENT ->
        Triple(DynovaIcons.Silent, SignalCoral, if (isFa) "حالت بی‌صدا" else "Silent Mode")
    ConnectivityEventKind.RINGER_VIBRATE ->
        Triple(DynovaIcons.Vibrate, Color.White, if (isFa) "حالت لرزش" else "Vibrate Mode")
    ConnectivityEventKind.RINGER_NORMAL ->
        Triple(DynovaIcons.Volume, SignalEmerald, if (isFa) "حالت صدادار" else "Ring Mode")
    ConnectivityEventKind.FLASHLIGHT_ON ->
        Triple(DynovaIcons.Flashlight, SignalAmber, if (isFa) "چراغ‌قوه روشن" else "Flashlight On")
    ConnectivityEventKind.FLASHLIGHT_OFF ->
        Triple(DynovaIcons.Flashlight, Color.White, if (isFa) "چراغ‌قوه خاموش" else "Flashlight Off")
    ConnectivityEventKind.BLUETOOTH_CONNECTED ->
        Triple(DynovaIcons.Headphones, SignalEmerald, if (isFa) "بلوتوث متصل شد" else "Connected")
    ConnectivityEventKind.BLUETOOTH_DISCONNECTED ->
        Triple(DynovaIcons.Bluetooth, DynovaIslandSignals.NeutralMuted, if (isFa) "بلوتوث قطع شد" else "Disconnected")
    ConnectivityEventKind.HEADPHONES_CONNECTED ->
        Triple(DynovaIcons.Headphones, SignalEmerald, if (isFa) "هدفون متصل شد" else "Headphones Connected")
    ConnectivityEventKind.HEADPHONES_DISCONNECTED ->
        Triple(DynovaIcons.Headphones, DynovaIslandSignals.NeutralMuted, if (isFa) "هدفون جدا شد" else "Headphones Removed")
    ConnectivityEventKind.CHARGER_CONNECTED ->
        Triple(DynovaIcons.Bolt, SignalEmerald, if (isFa) "شارژر متصل شد" else "Charger Connected")
    ConnectivityEventKind.CHARGER_DISCONNECTED ->
        Triple(DynovaIcons.Battery, DynovaIslandSignals.NeutralMuted, if (isFa) "شارژر جدا شد" else "Unplugged")
    ConnectivityEventKind.VOLUME_CHANGED ->
        Triple(
            if (conn.deviceName != null) DynovaIcons.Headphones else DynovaIcons.VolumeUp,
            SignalIce,
            if (isFa) "صدای رسانه" else "Media Volume"
        )
    ConnectivityEventKind.DND_ON ->
        Triple(DynovaIcons.Moon, SignalViolet, if (isFa) "حالت مزاحم نشوید فعال" else "Focus · Do Not Disturb")
    ConnectivityEventKind.DND_OFF ->
        Triple(DynovaIcons.Moon, SignalIce, if (isFa) "پایان حالت تمرکز" else "Focus Off")
}

/**
 * Per-action keycap accent, from the preview's keypad mapping:
 * torch amber, timer/player violet, audio/ringer cyan, focus mint, lock/shot ice, hide coral.
 *
 * The circles these replace were a single colour, so an active key differed only by fill. Colour is
 * what makes the preview's keypad readable at 86dp.
 */
private fun quickActionAccent(qa: QuickActionType): Color = when (qa) {
    QuickActionType.FLASHLIGHT -> com.dynova.designsystem.DynovaStudioPalette.SignalAmber
    QuickActionType.TIMER_5_MIN -> com.dynova.designsystem.DynovaStudioPalette.StudioViolet
    QuickActionType.OPEN_PLAYER -> com.dynova.designsystem.DynovaStudioPalette.StudioViolet
    QuickActionType.AUDIO_OUTPUT -> com.dynova.designsystem.DynovaStudioPalette.ElectricCyan
    QuickActionType.RINGER_STATUS -> com.dynova.designsystem.DynovaStudioPalette.ElectricCyan
    QuickActionType.FOCUS_MODE -> com.dynova.designsystem.DynovaStudioPalette.ActiveGreen
    QuickActionType.LOCK_SCREEN -> com.dynova.designsystem.DynovaStudioPalette.IceCyan
    QuickActionType.SCREENSHOT -> com.dynova.designsystem.DynovaStudioPalette.IceCyan
    QuickActionType.HIDE_ISLAND -> com.dynova.designsystem.DynovaStudioPalette.StudioCoral
}

private fun quickActionMeta(
    type: QuickActionType,
    state: QuickActionState,
    isFa: Boolean
): Triple<ImageVector, String, Boolean> = when (type) {
    QuickActionType.FLASHLIGHT ->
        Triple(DynovaIcons.Flashlight, if (isFa) "چراغ‌قوه" else "Torch", state.flashlightOn)
    QuickActionType.TIMER_5_MIN ->
        Triple(DynovaIcons.Timer, if (isFa) "تایمر ۵د" else "5m Timer", state.timerActive)
    QuickActionType.FOCUS_MODE ->
        Triple(DynovaIcons.Moon, if (isFa) "تمرکز دستی" else "Manual focus", state.focusModeOn)
    QuickActionType.OPEN_PLAYER ->
        Triple(DynovaIcons.MusicNote, if (isFa) "پخش‌کننده" else "Player", false)
    QuickActionType.AUDIO_OUTPUT ->
        Triple(DynovaIcons.SpeakerOutput, if (isFa) "خروجی صدا" else "Output", false)
    QuickActionType.RINGER_STATUS -> {
        val ic = when (state.ringerMode) {
            0 -> DynovaIcons.Silent
            1 -> DynovaIcons.Vibrate
            else -> DynovaIcons.Volume
        }
        Triple(ic, if (isFa) state.ringerModeLabelFa else state.ringerModeLabelEn, state.ringerMode == 1)
    }
    QuickActionType.LOCK_SCREEN ->
        Triple(DynovaIcons.LockScreen, if (isFa) "قفل صفحه" else "Lock", false)
    QuickActionType.SCREENSHOT ->
        Triple(DynovaIcons.Screenshot, if (isFa) "اسکرین‌شات" else "Shot", false)
    QuickActionType.HIDE_ISLAND ->
        Triple(DynovaIcons.EyeOff, if (isFa) "مخفی" else "Hide", false)
}

/**
 * Shared Hi-DPI Album Artwork view with optional vinyl slow rotation & studio placeholder.
 */
@Composable
fun MusicArtworkView(
    artworkKey: String?,
    trackSignature: String,
    artworkCache: ArtworkMemoryCache,
    size: Dp,
    cornerRadius: Dp,
    rotate: Boolean,
    @Suppress("UNUSED_PARAMETER")
    showSoftHalo: Boolean,
    modifier: Modifier = Modifier,
    accentBorderColor: Color? = null
) {
    val colors = DynovaTheme.colors
    val version by artworkCache.version.collectAsState()
    val bitmap: Bitmap? = remember(artworkKey, trackSignature, version) {
        artworkCache.getArtwork(artworkKey)
    }

    // Read strictly inside graphicsLayer so spinning vinyl causes ZERO Compose recompositions!
    val angleState = if (rotate) {
        val transition = rememberInfiniteTransition(label = "vinylSpin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 22_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "vinylDeg"
        )
    } else {
        null
    }

    val shape = if (rotate) CircleShape else RoundedCornerShape(cornerRadius)
    val rimColor = accentBorderColor?.copy(alpha = 0.28f) ?: colors.borderStrong.copy(alpha = 0.22f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        (accentBorderColor ?: colors.textHeadline).copy(alpha = 0.18f),
                        colors.textHeadline.copy(alpha = 0.05f)
                    )
                )
            )
            .border(
                width = 0.75.dp,
                color = rimColor,
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null && !bitmap.isRecycled) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (angleState != null) {
                            Modifier.graphicsLayer { rotationZ = angleState.value }
                        } else {
                            Modifier
                        }
                    )
            )
        } else {
            DynovaIcon(
                imageVector = DynovaIcons.MusicNote,
                contentDescription = null,
                tint = accentBorderColor ?: colors.textHeadline,
                size = (size * 0.44f).coerceIn(13.dp, 26.dp)
            )
        }
    }
}

/**
 * Shared real Android application icon badge with sleek monochrome vector fallback.
 */
@Composable
fun AppPackageBadge(
    packageName: String,
    artworkCache: ArtworkMemoryCache,
    size: Dp,
    fallbackIcon: ImageVector
) {
    val context = LocalContext.current
    val colors = DynovaTheme.colors
    val bmp = remember(packageName) {
        if (packageName.startsWith("com.dynova.test")) {
            null
        } else {
            artworkCache.getOrLoadAppIcon(context, packageName, sizePx = 96)
        }
    }

    if (bmp != null && !bmp.isRecycled) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(colors.textHeadline.copy(alpha = 0.12f))
                .border(
                    width = 0.65.dp,
                    color = colors.borderStrong.copy(alpha = 0.20f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            DynovaIcon(
                imageVector = fallbackIcon,
                contentDescription = null, tint = colors.textHeadline,
                size = (size * 0.50f).coerceIn(12.dp, 20.dp)
            )
        }
    }
}


/**
 * `FocusIris` from the preview: a 96dp iris that contracts while focus is active and lists which
 * channels are being held back.
 *
 * Before this, DND arrived as a generic connectivity row with a moon icon — indistinguishable from a
 * headphone connection change.
 */
@Composable
private fun FocusMoonPanel(
    conn: IslandActivity.Connectivity,
    coordinator: IslandCoordinator,
    sceneMotion: Boolean,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val context = LocalContext.current
    var sampleActive by remember(conn.eventId) { mutableStateOf(conn.kind == ConnectivityEventKind.DND_ON) }
    val active = if (conn.isTestSimulation) sampleActive else conn.kind == ConnectivityEventKind.DND_ON
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FocusMoonScene(active = active, animate = sceneMotion)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DynovaText(
                text = if (active) (if (isFa) "مزاحم نشوید" else "Do Not Disturb")
                    else (if (isFa) "تمرکز غیرفعال است" else "Focus is off"),
                modifier = Modifier.weight(1f), style = DynovaTheme.typography.title, color = colors.textHeadline
            )
            IslandPillButton(
                label = if (active) (if (isFa) "پایان تمرکز" else "End focus") else (if (isFa) "شروع تمرکز" else "Start focus"),
                icon = if (active) DynovaIcons.FocusMoon else DynovaIcons.Bell,
                accent = null, filled = !active,
                onClick = {
                    if (conn.isTestSimulation) {
                        sampleActive = !sampleActive
                    } else if (!coordinator.hasDndPolicyAccess()) {
                        android.widget.Toast.makeText(
                            context,
                            if (isFa) "برای تغییر مزاحم‌نشدن، دسترسی سیاست اعلان لازم است؛ تنظیمات اندروید باز می‌شود." else "Notification Policy Access is required to control Do Not Disturb. Android Settings will open.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                        coordinator.openDndPolicySettings()
                    } else if (!coordinator.setDndEnabled(!active)) {
                        android.widget.Toast.makeText(
                            context,
                            if (isFa) "حالت مزاحم‌نشدن تغییر نکرد؛ تنظیم فعلی اندروید حفظ شد." else "Do Not Disturb was not changed; the current Android mode was preserved.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            )
        }
    }
}

/**
 * `RingerModeSelector` from the preview: three positions, the current one lit, each a tap target.
 *
 * The Android panel had no ringer selector at all; changing the ringer meant leaving the island.
 */
@Composable
private fun RingerSelectorPanel(
    conn: IslandActivity.Connectivity,
    coordinator: IslandCoordinator,
    sceneMotion: Boolean,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val context = LocalContext.current
    var sampleMode by remember(conn.eventId) { mutableStateOf(conn.kind) }
    val current = if (conn.isTestSimulation) sampleMode else conn.kind
    val position = when (current) {
        ConnectivityEventKind.RINGER_SILENT -> 0
        ConnectivityEventKind.RINGER_VIBRATE -> 1
        else -> 2
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RingerGlassScene(position = position, animate = sceneMotion)
        DynovaText(if (isFa) "حالت صدا" else "Sound mode",
            style = DynovaTheme.typography.label, color = colors.textSecondary, maxLines = 1)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            data class Mode(val kind: ConnectivityEventKind, val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String)
            val modes = listOf(
                Mode(ConnectivityEventKind.RINGER_SILENT, DynovaIcons.Silent, if (isFa) "بی‌صدا" else "Silent"),
                Mode(ConnectivityEventKind.RINGER_VIBRATE, DynovaIcons.Vibrate, if (isFa) "لرزش" else "Vibrate"),
                Mode(ConnectivityEventKind.RINGER_NORMAL, DynovaIcons.Volume, if (isFa) "صدادار" else "Ring")
            )
            modes.forEach { mode ->
                val selected = mode.kind == current
                val accent = colors.textHeadline
                Box(
                    Modifier
                        .weight(1f)
                        .height(62.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) accent.copy(alpha = 0.18f)
                            else colors.textHeadline.copy(alpha = 0.05f)
                        )
                        .border(
                            width = if (selected) 1.dp else 0.65.dp,
                            color = if (selected) accent.copy(alpha = 0.60f)
                            else colors.borderStrong.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .semantics { this.selected = selected }
                        .dynovaPressable(onClick = {
                            if (conn.isTestSimulation) sampleMode = mode.kind
                            else if (!coordinator.setRingerMode(mode.kind)) android.widget.Toast.makeText(
                                context,
                                if (isFa) "تغییر حالت صدا توسط اندروید مجاز نیست؛ مجوز مزاحم نشوید را بررسی کنید" else "Android refused the ringer change; check Do Not Disturb access",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        DynovaIcon(mode.icon, contentDescription = null,
                            tint = if (selected) accent else colors.textSecondary, size = 19.dp)
                        DynovaText(mode.label, style = DynovaTheme.typography.caption,
                            color = if (selected) accent else colors.textSecondary, maxLines = 1)
                    }
                }
            }
        }
    }
}


/**
 * `AccessoryLinkFrame` / `AccessoryInstrumentation` / `AccessoryBatteryPill` from the preview.
 *
 * The preview treats a connected headset as an accessory card: name, connection state, battery, then
 * a three-column instrumentation strip (codec / latency / link) and a now-playing line. Android
 * rendered every connectivity event through one generic row, so plugging in headphones and toggling
 * the torch looked like the same kind of event.
 *
 * What this can and cannot claim: [AccessoryInfo] fields come from the engine when the platform
 * reports them. Codec and latency are Bluetooth A2DP properties that are often null on real devices;
 * the strip shows "—" rather than inventing a number.
 */
@Composable
private fun AccessoryLinkPanel(
    conn: IslandActivity.Connectivity,
    coordinator: IslandCoordinator,
    sceneMotion: Boolean,
    isFa: Boolean
) {
    val colors = DynovaTheme.colors
    val connected = conn.kind == ConnectivityEventKind.HEADPHONES_CONNECTED ||
        conn.kind == ConnectivityEventKind.BLUETOOTH_CONNECTED
    val accent = if (connected) SignalEmerald else colors.textSecondary
    val info = remember(conn.eventId, conn.isTestSimulation, connected) {
        if (connected && !conn.isTestSimulation) coordinator.accessoryInfo() else null
    }
    val deviceLabel = conn.deviceName?.takeIf { it.isNotBlank() }
        ?: info?.deviceName
        ?: if (isFa) "هدفون" else "Headphones"

    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(0.75.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                DynovaIcon(DynovaIcons.Headphones, contentDescription = null, tint = accent, size = 22.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DynovaText(deviceLabel, style = DynovaTheme.typography.title,
                    color = colors.textHeadline, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PanelPulseDot(color = accent, size = 5.dp, active = connected && sceneMotion)
                    DynovaText(
                        text = if (connected) {
                            if (conn.kind == ConnectivityEventKind.BLUETOOTH_CONNECTED) {
                                if (isFa) "بلوتوث متصل شد" else "Bluetooth connected"
                            } else if (isFa) "هدفون متصل شد" else "Headphones connected"
                        } else {
                            if (isFa) "قطع شد" else "Disconnected"
                        },
                        style = DynovaTheme.typography.label, color = colors.textSecondary, maxLines = 1)
                }
            }
            // AccessoryBatteryPill
            val battery = conn.batteryPercent ?: info?.batteryPercent
            if (connected && battery != null) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.13f))
                        .border(0.65.dp, accent.copy(alpha = 0.32f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    DynovaIcon(DynovaIcons.Battery, contentDescription = null, tint = accent, size = 12.dp)
                    DynovaText("$battery%", style = DynovaTheme.typography.captionTabular,
                        color = accent, maxLines = 1)
                }
            }
        }

        if (connected) {
            // AccessoryInstrumentation: three labelled columns. Em-dash when the platform gives us
            // nothing, because a fabricated codec string would be a lie the user could act on.
            val columns = listOf(
                (if (isFa) "کدک" else "Codec") to (info?.codec ?: "—"),
                (if (isFa) "تأخیر" else "Latency") to (info?.latencyMs?.let { "$it ms" } ?: "—"),
                (if (isFa) "پیوند" else "Link") to (info?.linkLabel
                    ?: if (isFa) "فعال" else "Active")
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                columns.forEach { (label, value) ->
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(colors.textHeadline.copy(alpha = 0.05f))
                            .padding(vertical = 7.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        DynovaText(value, style = DynovaTheme.typography.captionTabular,
                            color = colors.textHeadline, maxLines = 1)
                        DynovaText(label, style = DynovaTheme.typography.caption.copy(fontSize = 9.sp),
                            color = colors.textSecondary, maxLines = 1)
                    }
                }
            }
            if (!conn.isTestSimulation) IslandPillButton(
                label = if (isFa) "خروجی صدا" else "Audio output",
                icon = DynovaIcons.SpeakerOutput,
                accent = SignalIce, filled = false,
                onClick = { coordinator.onOpenAudioOutputSwitcher() }
            )
        }
    }
}
