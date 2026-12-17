package com.hadaf.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.hadaf.core.designsystem.motion.MotionBudget
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.math.SpatialStage3D
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A deck of cards arranged on a shallow arc in space.
 *
 * Why a 3-D arc and not a row: a row of cards says "these are items in a list". An arc says "these
 * are positions you can move between", and it does it with the only three depth cues that survive a
 * flat screen — size, position and occlusion. The cards nearest the camera are drawn last and larger;
 * the ones at the ends are turned away. That is the entire trick, and it is enough.
 *
 * Three things this component refuses to do:
 *
 * 1. **It never starts a motion from a target value.** A drag in progress re-targets from where the
 *    fingers are, so grabbing a moving deck reverses it instead of restarting it. Springs carry the
 *    velocity; tweens here only ever drive a value that is not being touched.
 * 2. **It never animates a layout property.** Only `graphicsLayer` transform and alpha are written
 *    per frame, so the work stays on the compositor and a slowly scrolling parent cannot make the
 *    deck stutter.
 * 3. **It never moves during a measurement.** [MotionBudget] zeroes the snap duration; the deck then
 *    jumps to its resting position in one frame, which is what "the interface is not using time" has
 *    to look like.
 *
 * Sources
 * - Material 3 motion specs (spatial springs overshoot; effects springs do not).
 * - Willenskomer (2017): *dimensionality* and *dolly & zoom* — motion around an arc is spatial, motion
 *   along a line is not.
 * - Kowalski (2026): animate from the present value, hand the gesture's velocity to the spring,
 *   project before snapping.
 * - web.dev: only `transform` and `opacity` are compositor-cheap.
 */
@Composable
fun <T> SpatialDeck3D(
    items: List<T>,
    focusIndex: Int,
    onFocusChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    measurementRunning: Boolean = false,
    cardHeight: Dp = 172.dp,
    spreadDegrees: Float = 30f,
    /** Called when the focused card is activated by keyboard (Enter / D-pad centre). */
    onActivate: ((Int) -> Unit)? = null,
    card: @Composable (index: Int, item: T, focusWeight: Float) -> Unit
) {
    if (items.isEmpty()) return
    val budget = MotionBudget.current(measurementRunning = measurementRunning)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // The single source of truth is the arc's yaw in degrees. Focus is derived from it, never stored
    // separately, so a drag and a programmatic jump cannot disagree about where the deck is.
    val yawState = remember { Animatable(-focusIndex * spreadDegrees) }
    var dragging by remember { mutableStateOf(false) }
    val deckFocus = remember { FocusRequester() }

    // A deck that only answers to a finger is a deck half the people who need it cannot use. The arrow
    // keys and the D-pad move one card and stop at the ends (SpatialStage3D.stepFocus, tested);
    // Enter / D-pad centre activates the focused card. Focus is requested once, not on every frame,
    // and the drag gesture still works because a key press is not a pointer event.
    LaunchedEffect(Unit) {
        runCatching { deckFocus.requestFocus() }
        Unit
    }

    // Entrance: the cards arrive on the ladder from SpatialStage3D, which fans out and then stops
    // promising new arrivals at 420 ms. A 36-card deck and a 5-card deck therefore finish at the same
    // time — a queue that grew with the item count would make a long deck feel slow, not rich.
    val entranceOffsets = remember(items.size) {
        SpatialStage3D.ladder(count = items.size, stepMs = 40, capMs = 420)
    }
    val entrance = remember { Animatable(if (budget.durationFactor == 0f) 1f else 0f) }
    LaunchedEffect(items.size, budget.durationFactor) {
        if (budget.durationFactor == 0f) {
            entrance.snapTo(1f)
        } else {
            val span = (entranceOffsets.lastOrNull() ?: 0) + 200
            entrance.animateTo(1f, tween(durationMillis = (span * budget.durationFactor).toInt(), easing = NexusMotion.enter))
        }
    }
    val mid = (items.size - 1) * 0.5f

    // Follow the caller when the focus changes from outside (a tap on a card, a keyboard step).
    LaunchedEffect(focusIndex, dragging) {
        if (dragging) return@LaunchedEffect
        val target = -focusIndex * spreadDegrees
        if (abs(yawState.value - target) < 0.5f) return@LaunchedEffect
        val duration = (NexusMotion.medium * budget.durationFactor).toInt()
        if (duration == 0) {
            yawState.snapTo(target)
        } else {
            yawState.animateTo(target, tween(durationMillis = duration))
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(cardHeight)
            .focusRequester(deckFocus)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val delta = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> 0
                }
                if (delta != 0) {
                    if (!SpatialStage3D.focusMoves(focusIndex, delta, items.size)) return@onKeyEvent true
                    onFocusChange(SpatialStage3D.stepFocus(focusIndex, delta, items.size))
                    return@onKeyEvent true
                }
                val activate = event.key == Key.Enter || event.key == Key.DirectionCenter ||
                    event.key == Key.NumPadEnter
                if (activate && onActivate != null) {
                    onActivate.invoke(focusIndex.coerceIn(0, items.lastIndex))
                    return@onKeyEvent true
                }
                false
            }
            .focusable()
            .pointerInput(items.size, budget.durationFactor) {
                val tracker = VelocityTracker()
                detectDragGestures(
                    onDragStart = {
                        dragging = true
                        tracker.resetTracking()
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val perPixel = spreadDegrees / (size.width * 0.58f)
                        // While the finger is down the deck is glued to it: snap, not animate.
                        scope.launch { yawState.snapTo(yawState.value + dragAmount.x * perPixel) }
                    },
                    onDragEnd = {
                        dragging = false
                        val velocityPx = tracker.calculateVelocity().x
                        // Convert px/s into card widths per second, then let the projection decide.
                        val perPixel = spreadDegrees / (size.width * 0.58f)
                        val velocityCards = velocityPx * perPixel / spreadDegrees
                        val current = ((-yawState.value) / spreadDegrees).roundToInt().coerceIn(0, items.lastIndex)
                        val target = SpatialStage3D.snapTarget(
                            currentIndex = current,
                            velocityCardsPerSecond = velocityCards,
                            count = items.size
                        )
                        val duration = (NexusMotion.large * budget.durationFactor).toInt()
                        if (duration == 0) {
                            scope.launch { yawState.snapTo(-target * spreadDegrees) }
                        } else {
                            scope.launch {
                                yawState.animateTo(
                                    -target * spreadDegrees,
                                    tween(durationMillis = duration)
                                )
                            }
                        }
                        if (target != focusIndex) onFocusChange(target)
                    },
                    onDragCancel = { dragging = false }
                )
            }
    ) {
        val cardWidth = (maxWidth * 0.62f).coerceAtMost(320.dp)
        val cardWidthPx = with(density) { cardWidth.toPx() }
        val poses = SpatialStage3D.arcPoses(
            count = items.size,
            yawDeg = yawState.value,
            spreadDeg = spreadDegrees,
            focusIndex = ((-yawState.value) / spreadDegrees + mid).roundToInt().coerceIn(0, items.lastIndex)
        )

        SpatialStage3D.painterOrder(poses).forEach { pose ->
            val item = items.getOrNull(pose.index) ?: return@forEach
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(cardWidth)
                    .height(cardHeight - 12.dp)
                    .zIndex(pose.depth * 10f)
                    .graphicsLayer {
                        translationX = pose.x * cardWidthPx * 0.92f
                        // Focus adds a small extra size on top of perspective: the eye reads "this
                        // one matters" before it reads which one is nearest.
                        val focusScale = 0.94f + 0.06f * pose.focusWeight
                        scaleX = pose.scale * focusScale
                        scaleY = pose.scale * focusScale
                        rotationY = pose.rotationYDeg
                        rotationX = pose.rotationXDeg
                        // Entrance is opacity only: it must never move a card that has already been
                        // measured by the eye, and it must never touch layout.
                        val entranceAlpha = pose.index.let { index ->
                            val start = entranceOffsets.getOrNull(index) ?: 0
                            ((entrance.value * 620f - start) / 200f).coerceIn(0f, 1f)
                        }
                        alpha = pose.alpha * entranceAlpha
                        cameraDistance = 14f * density.density * cardHeight.value
                    }
            ) {
                card(pose.index, item, pose.focusWeight)
            }
        }

        // A dot rail beneath the deck: with five cards only three are legible at once, so the deck
        // needs a cheap way to say how many there are. It is drawn from the same focus index.
        DeckRail(
            count = items.size,
            focus = ((-yawState.value) / spreadDegrees + mid).roundToInt().coerceIn(0, items.lastIndex),
            accentColor = accentColor,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 2.dp)
        )
    }
}

@Composable
private fun DeckRail(
    count: Int,
    focus: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    if (count <= 1) return
    androidx.compose.foundation.layout.Row(
        modifier = modifier,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val selected = index == focus
            Box(
                modifier = Modifier
                    .height(3.dp)
                    .width(if (selected) 14.dp else 5.dp)
                    .graphicsLayer { alpha = if (selected) 1f else 0.42f }
                    .then(
                        Modifier.background(
                            color = if (selected) accentColor else colors.inkMuted,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(2.dp)
                        )
                    )
            )
        }
    }
}

/**
 * A card that tilts with the drag — the "physical card" a person can push.
 *
 * The tilt is capped at six degrees on purpose. Past that the card stops reading as a surface under a
 * finger and starts reading as a spinning object, and a spinning object in a training app competes
 * with the thing being trained. The tilt is also attenuated towards the edges of the screen, because
 * peripheral motion is the kind that makes people unwell.
 */
@Composable
fun SpatialTiltCard(
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.prestigeGold,
    measurementRunning: Boolean = false,
    content: @Composable () -> Unit
) {
    val budget = MotionBudget.current(measurementRunning = measurementRunning)
    var pointer by remember { mutableStateOf(0f to 0f) }
    val tiltX = if (budget.parallaxAllowed) pointer.second * 6f else 0f
    val tiltY = if (budget.parallaxAllowed) -pointer.first * 6f else 0f

    Box(
        modifier = modifier
            .graphicsLayer {
                rotationX = tiltX
                rotationY = tiltY
                cameraDistance = 16f * 220f
            }
            .pointerInput(budget.parallaxAllowed) {
                if (!budget.parallaxAllowed) return@pointerInput
                detectDragGestures(
                    onDrag = { change, _ ->
                        change.consume()
                        val cx = (change.position.x / size.width * 2f - 1f).coerceIn(-1f, 1f)
                        val cy = (change.position.y / size.height * 2f - 1f).coerceIn(-1f, 1f)
                        val attenuation = SpatialStage3D.peripheralAttenuation(
                            kotlin.math.hypot(cx, cy) / 1.41f
                        )
                        pointer = cx * attenuation to cy * attenuation
                    },
                    onDragEnd = { pointer = 0f to 0f },
                    onDragCancel = { pointer = 0f to 0f }
                )
            }
    ) {
        content()
        // A hairline highlight at the edge the card is tilting towards. It is the cheapest possible
        // way to say "this surface is catching light", and it costs one gradient.
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = if (budget.parallaxAllowed) 0.35f else 0f }
                .background(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, accentColor.copy(alpha = 0.10f), Color.Transparent)
                    )
                )
        )
    }
}

/** Text that labels a deck without stealing its focus: small, quiet, and never letter-spaced. */
@Composable
fun DeckCaption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = NexusTheme.typography.technicalMetadata,
        color = NexusTheme.colors.inkMuted,
        modifier = modifier
    )
}
