package com.dynova.overlay

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dynova.designsystem.DynovaMotion
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.ActivityMotionDesign
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandMotionStyle
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.NotificationEntryStyle
import com.dynova.domain.model.activityMotionDesign
import com.dynova.domain.model.activitySpring
import com.dynova.domain.model.profileFor

/**
 * Shell motion controllers extracted from [DynovaIslandCapsule]. Each controller owns its own
 * composition/launched-effect frame so the public capsule composable stays small and keeps very
 * few live locals across suspension/lambda boundaries (API 31 ART register-pressure mitigation).
 */
internal class IslandPresenceState(
    val anim: Animatable<Float, AnimationVector1D>,
    val isFullyHiddenOut: State<Boolean>
)

@Composable
internal fun rememberIslandPresence(
    logicalHidden: Boolean,
    isReducedMotion: Boolean,
    openMotion: IslandMotionStyle?,
    closeMotion: IslandMotionStyle?,
    titaniumEnabled: Boolean
): IslandPresenceState {
    // Smooth camera-hole presence animation (0f = tucked inside camera hole, 1f = full island)
    val presenceAnim = remember { Animatable(if (logicalHidden) 0f else 1f) }
    var hadHiddenPhase by remember { mutableStateOf(logicalHidden) }
    LaunchedEffect(logicalHidden, isReducedMotion) {
        if (logicalHidden) {
            hadHiddenPhase = true
            if (isReducedMotion) {
                presenceAnim.snapTo(0f)
            } else {
                presenceAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = when (closeMotion) {
                            IslandMotionStyle.EXPRESSIVE -> 280
                            IslandMotionStyle.FLUID -> 220
                            else -> 170
                        },
                        easing = FastOutSlowInEasing
                    )
                )
            }
        } else {
            if (hadHiddenPhase && !isReducedMotion && presenceAnim.value < 0.25f) {
                presenceAnim.snapTo(0.42f)
            }
            hadHiddenPhase = false
            if (isReducedMotion) {
                presenceAnim.snapTo(1f)
            } else if (titaniumEnabled) {
                presenceAnim.animateTo(1f, animationSpec = tween(200, easing = FastOutSlowInEasing))
            } else {
                presenceAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = when (openMotion) {
                            IslandMotionStyle.EXPRESSIVE -> 0.60f
                            IslandMotionStyle.SOFT -> 1f
                            else -> 0.77f
                        },
                        stiffness = when (openMotion) {
                            IslandMotionStyle.EXPRESSIVE -> 260f
                            IslandMotionStyle.SOFT -> 520f
                            else -> 315f
                        }
                    )
                )
            }
        }
    }
    val isFullyHiddenOut = remember { derivedStateOf { presenceAnim.value <= 0.01f } }
    return IslandPresenceState(presenceAnim, isFullyHiddenOut)
}

internal class IslandMorphController(
    val anim: Animatable<Float, AnimationVector1D>,
    val activityDesign: ActivityMotionDesign,
    val showCompactSlot: State<Boolean>,
    val showExpandedSlot: State<Boolean>,
    val splitReady: State<Boolean>
)

@Composable
internal fun rememberIslandMorphController(
    isExpanded: Boolean,
    activeSize: IslandVisualSize,
    category: ActivityVisualCategory?,
    outgoingCategory: ActivityVisualCategory?,
    settings: DynovaSettings,
    visualProfileMotionEnabled: Boolean?,
    isReducedMotion: Boolean
): IslandMorphController {
    // Unified, velocity-preserving, mid-flight-interruptible 2-axis Morph Controller (0f = compact, 1f = expanded)
    val morphTarget = if (isExpanded) 1f else 0f
    val morphAnim = remember { Animatable(morphTarget) }
    var previousMorphSize by remember { mutableStateOf(activeSize) }
    // Retain the outgoing panel's identity throughout a collapse or interrupted transition.
    val hasOutgoingPanel by remember { derivedStateOf { morphAnim.value > 0.01f } }
    val motionCategory = if (!isExpanded && hasOutgoingPanel) outgoingCategory ?: category else category
    val activityDesign = activityMotionDesign(motionCategory)
    val visualProfile = category?.let { settings.profileFor(it, activeSize) }
    LaunchedEffect(morphTarget, isReducedMotion, visualProfileMotionEnabled) {
        val target = morphTarget
        val opening = target > morphAnim.value
        val transitionCategory = if (opening) category else outgoingCategory ?: category
        val transitionProfile = if (opening) {
            visualProfile
        } else {
            transitionCategory?.let { settings.profileFor(it, previousMorphSize) }
        }
        val selectedMotion = if (opening) transitionProfile?.openMotion else transitionProfile?.closeMotion
        previousMorphSize = activeSize
        if (transitionProfile?.motionEnabled == false || isReducedMotion || !ValueAnimator.areAnimatorsEnabled()) {
            // No spatial morph, bounce or scaling when reduced motion is requested.
            morphAnim.snapTo(target)
        } else if (settings.titanium.enabled && !settings.titanium.useActivityMotion) {
            // Explicit Titanium preference: uniform, low-bounce motion.
            morphAnim.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 1f, stiffness = 620f, visibilityThreshold = 0.002f)
            )
        } else {
            val spec = activitySpring(activityMotionDesign(transitionCategory), selectedMotion, opening)
            morphAnim.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = spec.dampingRatio,
                    stiffness = spec.stiffness,
                    visibilityThreshold = 0.002f
                )
            )
        }
    }

    // Both slots overlap throughout the fade. Their alpha values add to one.
    val showCompactSlot = remember { derivedStateOf { morphAnim.value < 0.85f } }
    val showExpandedSlot = remember { derivedStateOf { morphAnim.value > 0.05f } }
    // Do not add a second Row child while the wide panel is still collapsing: doing so
    // changes its constraints and makes the shell jump sideways. Detach only near rest.
    val splitReady = remember { derivedStateOf { morphAnim.value < 0.05f } }
    return IslandMorphController(morphAnim, activityDesign, showCompactSlot, showExpandedSlot, splitReady)
}

internal class IslandTactilePhysics(
    val pressScaleX: State<Float>,
    val pressScaleY: State<Float>,
    val smoothDragX: State<Float>,
    val smoothDragY: State<Float>,
    val onPressedChange: (Boolean) -> Unit,
    val onRubberBandDrag: (Float, Float) -> Unit
)

@Composable
internal fun rememberIslandTactilePhysics(
    isExpanded: Boolean,
    titaniumEnabled: Boolean,
    isReducedMotion: Boolean
): IslandTactilePhysics {
    val motion = DynovaTheme.motion
    // Tactile gel squish + restrained rubber-band follow on compact pill press
    var isPressed by remember { mutableStateOf(false) }
    var dragRubberX by remember { mutableFloatStateOf(0f) }
    var dragRubberY by remember { mutableFloatStateOf(0f) }

    val pressScaleXState = animateFloatAsState(
        targetValue = if (isPressed && !isExpanded && !titaniumEnabled && !isReducedMotion) 1.032f else 1f,
        animationSpec = if (isReducedMotion) snap() else motion.pressSpring(),
        label = "gelScaleX"
    )
    val pressScaleYState = animateFloatAsState(
        targetValue = if (isPressed && !isExpanded && !titaniumEnabled && !isReducedMotion) 0.968f else 1f,
        animationSpec = if (isReducedMotion) snap() else motion.pressSpring(),
        label = "gelScaleY"
    )
    val smoothDragXState = animateFloatAsState(
        targetValue = if (isReducedMotion) 0f else dragRubberX,
        animationSpec = if (isReducedMotion) snap() else motion.pressSpring(),
        label = "rubberDragX"
    )
    val smoothDragYState = animateFloatAsState(
        targetValue = if (isReducedMotion) 0f else dragRubberY,
        animationSpec = if (isReducedMotion) snap() else motion.pressSpring(),
        label = "rubberDragY"
    )
    return IslandTactilePhysics(
        pressScaleX = pressScaleXState,
        pressScaleY = pressScaleYState,
        smoothDragX = smoothDragXState,
        smoothDragY = smoothDragYState,
        onPressedChange = {
            isPressed = it
            if (!it) {
                dragRubberX = 0f
                dragRubberY = 0f
            }
        },
        onRubberBandDrag = { rx, ry ->
            dragRubberX = rx
            dragRubberY = ry
        }
    )
}

internal class IslandArrivalEffects(
    val edgeGlow: Animatable<Float, AnimationVector1D>,
    val arrivalComet: Animatable<Float, AnimationVector1D>,
    val entryAmpX: Float,
    val entryAmpY: Float,
    val enableArrivalSweep: Boolean
)

@Composable
internal fun rememberIslandArrivalEffects(
    activePres: IslandPresentation,
    canAnimateAmbient: Boolean,
    activityLightEnabled: Boolean,
    entryStyle: NotificationEntryStyle,
    lightSweepEnabled: Boolean
): IslandArrivalEffects {
    // Transient optical edge glow on fresh activity arrival (read strictly in DrawScope!)
    val edgeGlowAnim = remember { Animatable(0f) }
    var handledGlowToken by remember { mutableLongStateOf(0L) }
    LaunchedEffect(activePres.edgeGlowTriggerToken, canAnimateAmbient, activityLightEnabled) {
        val isNew = activePres.edgeGlowTriggerToken != handledGlowToken
        handledGlowToken = activePres.edgeGlowTriggerToken
        if (isNew && activePres.edgeGlowTriggerToken > 0L &&
            activityLightEnabled &&
            canAnimateAmbient
        ) {
            edgeGlowAnim.snapTo(0.82f)
            edgeGlowAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 760, easing = DynovaMotion.EmphasizedDecelerate)
            )
        } else edgeGlowAnim.snapTo(0f)
    }

    // Choreographed Arrival Bloom + Dual-Comet Perimeter Sweep (read strictly in GPU layer & DrawScope!)
    val arrivalCometAnim = remember { Animatable(0f) }
    var handledArrivalToken by remember { mutableLongStateOf(0L) }
    LaunchedEffect(activePres.arrivalToken, canAnimateAmbient) {
        val isNew = activePres.arrivalToken != handledArrivalToken
        handledArrivalToken = activePres.arrivalToken
        if (isNew && activePres.arrivalToken > 0L && canAnimateAmbient) {
            arrivalCometAnim.snapTo(0.01f)
            arrivalCometAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = when (entryStyle) {
                        NotificationEntryStyle.LIQUID_BLOOM -> 660
                        NotificationEntryStyle.ELASTIC_POP -> 540
                        NotificationEntryStyle.SILK_GLIDE -> 360
                    },
                    easing = DynovaMotion.EmphasizedDecelerate
                )
            )
            arrivalCometAnim.snapTo(0f)
        } else arrivalCometAnim.snapTo(0f)
    }

    val entryAmpX = when (entryStyle) {
        NotificationEntryStyle.ELASTIC_POP -> 0.065f
        NotificationEntryStyle.LIQUID_BLOOM -> 0.045f
        NotificationEntryStyle.SILK_GLIDE -> 0f
    }
    val entryAmpY = when (entryStyle) {
        NotificationEntryStyle.ELASTIC_POP -> 0.034f
        NotificationEntryStyle.LIQUID_BLOOM -> 0.026f
        NotificationEntryStyle.SILK_GLIDE -> 0f
    }
    val isArrivalSweepActive by remember {
        derivedStateOf { arrivalCometAnim.value in 0.005f..0.995f }
    }
    val enableArrivalSweep = activityLightEnabled &&
        lightSweepEnabled &&
        entryStyle != NotificationEntryStyle.SILK_GLIDE &&
        isArrivalSweepActive

    return IslandArrivalEffects(
        edgeGlow = edgeGlowAnim,
        arrivalComet = arrivalCometAnim,
        entryAmpX = entryAmpX,
        entryAmpY = entryAmpY,
        enableArrivalSweep = enableArrivalSweep
    )
}
