package com.dynova.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dynova.domain.model.DynovaThemeMode
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure non-Material text primitive strictly bound to DYNOVA Typography and Palette.
 */
@Composable
fun DynovaText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = DynovaTheme.typography.body,
    color: Color = DynovaTheme.colors.textPrimary,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign = TextAlign.Start
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color, textAlign = textAlign),
        maxLines = maxLines,
        overflow = overflow
    )
}

/**
 * Custom monochrome vector icon renderer with active subtle radial luminance glow (Section 2.8).
 */
@Composable
fun DynovaIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = DynovaSpacing.IconSizeStandard,
    tint: Color = DynovaTheme.colors.iconActive,
    activeGlow: Boolean = false
) {
    val colors = DynovaTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (activeGlow && !colors.isLight) {
                    Modifier.drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    DynovaPalette.PureWhite.copy(alpha = 0.22f),
                                    Color.Transparent
                                )
                            ),
                            radius = this.size.maxDimension * 0.85f
                        )
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            imageVector = imageVector,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            colorFilter = ColorFilter.tint(tint)
        )
    }
}

/**
 * Spring tactile press feedback (scale -> 0.96, release -> 1.0 spring + CONTEXT_CLICK haptic).
 */
fun Modifier.dynovaPressable(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    hapticOnClick: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val motion = DynovaTheme.motion
    val tick = LocalDynovaHapticTick.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !motion.batterySaverActive && !motion.animationsSuppressed) DynovaMotion.PressScale else 1f,
        animationSpec = if (motion.batterySaverActive || motion.animationsSuppressed) snap() else motion.pressSpring(),
        label = "pressScale"
    )
    this
        .scale(scale)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
            onClick = {
                if (hapticOnClick) tick()
                onClick()
            }
        )
}

/**
 * Staggered choreography wrapper (Section 3.3 — 20..40ms step entrance).
 */
@Composable
fun StaggeredEntrance(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val motion = DynovaTheme.motion
    val progress = remember { Animatable(0f) }
    LaunchedEffect(motion.batterySaverActive, motion.animationsSuppressed) {
        if (motion.batterySaverActive || motion.animationsSuppressed) { progress.snapTo(1f); return@LaunchedEffect }
        val delayMs = (index.coerceIn(0, 8) * motion.staggerStepMs).toLong()
        if (delayMs > 0L) delay(delayMs)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = motion.standardMs,
                easing = DynovaMotion.EmphasizedDecelerate
            )
        )
    }
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 12.dp.toPx()
        }
    ) {
        content()
    }
}

/**
 * 40dp Glass Icon Bubble for settings rows, navigation, and actions (Section 2.8 & 8).
 */
@Composable
fun GlassIconBubble(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = DynovaSpacing.IconBubbleSize,
    iconSize: Dp = DynovaSpacing.IconSizeStandard,
    contentDescription: String? = null,
    accent: Color? = null
) {
    val colors = DynovaTheme.colors
    // Preview accents are optional; neutral callers and light-theme contrast remain unchanged.
    val tint = accent?.takeUnless { colors.isLight }
    val fill = if (active) colors.bubbleActiveFill else colors.bubbleFill
    val borderAlpha = if (active) 0.28f else 0.14f
    val bubbleShape = if (colors.mode == DynovaThemeMode.NOIR_GLASS) RoundedCornerShape(12.dp) else CircleShape
    val iconColor = when {
        tint != null -> lerp(tint, Color.White, 0.18f)
        active && colors.isLight -> colors.textInverse
        active -> colors.iconActive
        else -> colors.iconInactive
    }
    val body = remember(tint, fill, active) {
        val top = tint?.let { lerp(DynovaPalette.Graphite, it, 0.44f) } ?: fill
        val base = tint?.let { lerp(DynovaPalette.DeepCharcoal, it, 0.17f) } ?: fill
        DynovaAngledBrush(168f, 0f to top.copy(alpha = 0.96f),
            0.58f to base.copy(alpha = if (active && tint == null) 0.90f else 0.82f), 1f to base.copy(alpha = 0.72f))
    }
    val shine = if (colors.isLight) 0f else if (active && tint == null) 0.22f else 0.10f

    Box(
        modifier = modifier
            .size(size)
            .clip(bubbleShape)
            .background(body)
            .background(Brush.verticalGradient(0f to Color.White.copy(alpha = shine), 0.42f to Color.Transparent, 1f to Color.Transparent))
            .border(
                width = DynovaSpacing.GlassBorderWidth,
                brush = if (tint != null) Brush.verticalGradient(
                    listOf(lerp(tint, Color.White, 0.4f).copy(alpha = 0.55f), tint.copy(alpha = 0.30f))
                ) else Brush.verticalGradient(
                    colors = listOf(
                        colors.borderStrong.copy(alpha = borderAlpha),
                        Color.Transparent,
                        colors.borderSubtle.copy(alpha = borderAlpha * 0.45f)
                    )
                ),
                shape = bubbleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        DynovaIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            size = iconSize,
            tint = iconColor,
            activeGlow = active && !colors.isLight
        )
    }
}

/**
 * Standard & Hero Liquid Glass Card (Padding 20..24dp, Radius 20..24dp).
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    level: GlassElevationLevel = GlassElevationLevel.Level1,
    cornerRadius: Dp = DynovaRadius.Card,
    contentPadding: PaddingValues = PaddingValues(DynovaSpacing.CardPadding),
    enableAmbientSweep: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val clickableMod = if (onClick != null) {
        modifier.dynovaPressable(onClick = onClick)
    } else {
        modifier
    }
    GlassSurface(
        modifier = clickableMod.fillMaxWidth(),
        cornerRadius = cornerRadius,
        level = level,
        enableAmbientSweep = enableAmbientSweep
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun GlassHeroCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassCard(
        modifier = modifier,
        level = GlassElevationLevel.Level2,
        cornerRadius = DynovaRadius.CardLarge,
        contentPadding = PaddingValues(DynovaSpacing.CardPaddingLarge),
        enableAmbientSweep = true,
        content = content
    )
}

/**
 * Liquid Glass Button (Primary luminous chrome or secondary smoked glass).
 */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true
) {
    val colors = DynovaTheme.colors
    val shape = RoundedCornerShape(DynovaRadius.Button)
    val bgBrush = if (primary) {
        Brush.verticalGradient(
            listOf(
                colors.controlTrackOn,
                colors.controlTrackOn.copy(alpha = 0.88f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                colors.bubbleActiveFill.copy(alpha = 0.90f),
                colors.bubbleFill.copy(alpha = 0.86f)
            )
        )
    }
    val fg = if (primary) colors.textInverse else colors.textHeadline

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .dynovaPressable(enabled = enabled, onClick = onClick)
            .clip(shape)
            .background(bgBrush)
            .border(
                width = DynovaSpacing.GlassBorderWidth,
                brush = Brush.verticalGradient(
                    listOf(
                        colors.borderStrong.copy(alpha = if (primary) 0.35f else 0.20f),
                        colors.borderSubtle.copy(alpha = 0.08f)
                    )
                ),
                shape = shape
            )
            .padding(horizontal = DynovaSpacing.Space16, vertical = DynovaSpacing.Space12),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            DynovaIcon(
                imageVector = icon,
                contentDescription = null,
                size = DynovaSpacing.IconSizeSmall,
                tint = fg
            )
            Spacer(Modifier.width(DynovaSpacing.Space8))
        }
        DynovaText(
            text = text,
            style = DynovaTheme.typography.label,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color? = null
) {
    val colors = DynovaTheme.colors
    val shape = RoundedCornerShape(DynovaRadius.Chip)
    val tint = accent?.takeIf { selected && !colors.isLight }
    val bg = tint?.copy(alpha = 0.18f) ?: if (selected) colors.controlTrackOn else colors.bubbleFill.copy(alpha = 0.88f)
    val fg = tint ?: if (selected) colors.textInverse else colors.textSecondary
    val tick = LocalDynovaHapticTick.current

    Row(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .selectable(selected = selected, role = Role.Checkbox, onClick = { tick(); onClick() })
            .clip(shape)
            .background(bg)
            .border(
                width = DynovaSpacing.GlassBorderWidth,
                color = tint?.copy(alpha = 0.45f) ?: colors.borderStrong.copy(alpha = if (selected) 0.32f else 0.14f),
                shape = shape
            )
            .padding(horizontal = DynovaSpacing.Space12, vertical = DynovaSpacing.Space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
    ) {
        if (icon != null) {
            DynovaIcon(
                imageVector = icon,
                contentDescription = null,
                size = DynovaSpacing.IconSizeSmall,
                tint = fg
            )
        }
        DynovaText(
            text = label,
            style = DynovaTheme.typography.label,
            color = fg,
            maxLines = 1
        )
    }
}

/**
 * Bespoke Liquid Glass Toggle Switch (zero Material widget usage).
 */
private val LocalDynovaToggleLabel = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }

@Composable
fun DynovaToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = DynovaTheme.colors
    val motion = DynovaTheme.motion
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 4.dp,
        animationSpec = motion.capsuleMorphSpring(),
        label = "toggleOffset"
    )
    val trackColor = if (checked) colors.controlTrackOn else colors.controlTrackOff
    val thumbColor = if (checked) colors.controlThumbOn else colors.controlThumbOff

    val label = LocalDynovaToggleLabel.current
    val interaction = remember { MutableInteractionSource() }
    val tick = LocalDynovaHapticTick.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        Box(
            modifier = modifier
                .size(48.dp)
                .alpha(if (enabled) 1f else 0.4f)
                .semantics { if (label != null) contentDescription = label }
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    interactionSource = interaction,
                    indication = null,
                    onValueChange = { tick(); onCheckedChange(it) }
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.width(48.dp).height(28.dp)
                    .clip(CircleShape)
                    .background(trackColor)
                    .border(
                        width = DynovaSpacing.GlassBorderWidth,
                        color = colors.borderStrong.copy(alpha = if (checked) 0.30f else 0.18f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(thumbColor)
                )
            }
        }
    }
}

/**
 * Bespoke Liquid Glass Slider with tabular readout and tactile thumb physics.
 */
@Composable
fun DynovaSlider(
    title: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    subtitle: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val colors = DynovaTheme.colors
    val motion = DynovaTheme.motion
    val tick = LocalDynovaHapticTick.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    val latestOnValueChange = androidx.compose.runtime.rememberUpdatedState(onValueChange)
    val latestRange = androidx.compose.runtime.rememberUpdatedState(valueRange)
    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.22f else 1f,
        animationSpec = motion.pressSpring(),
        label = "sliderThumb"
    )

    fun updateFromPx(xPx: Float) {
        val r = latestRange.value
        val curSpan = (r.endInclusive - r.start).coerceAtLeast(0.0001f)
        val f = (xPx / trackWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val mapped = r.start + f * curSpan
        latestOnValueChange.value(mapped)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.42f),
        verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
        ) {
            if (icon != null) {
                GlassIconBubble(icon = icon, active = dragging)
            }
            Column(modifier = Modifier.weight(1f)) {
                DynovaText(
                    text = title,
                    style = DynovaTheme.typography.body,
                    color = colors.textHeadline,
                    maxLines = 2
                )
                if (!subtitle.isNullOrBlank()) {
                    DynovaText(
                        text = subtitle,
                        style = DynovaTheme.typography.label,
                        color = colors.textSecondary,
                        maxLines = 4
                    )
                }
            }
            DynovaText(
                text = valueText,
                style = DynovaTheme.typography.labelTabular,
                color = colors.textHighlight,
                maxLines = 1
            )
        }

        // Always render slider rail in LTR so drag pointer X matches thumb position 1:1 in both FA & EN
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .semantics {
                        contentDescription = title
                        progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(valueRange), valueRange)
                        if (enabled) setProgress { target ->
                            onValueChange(target.coerceIn(valueRange)); true
                        } else disabled()
                    }
                    .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .then(
                        if (enabled) {
                            Modifier
                                .pointerInput(valueRange) {
                                    detectTapGestures { pos ->
                                        tick()
                                        updateFromPx(pos.x)
                                    }
                                }
                                .pointerInput(valueRange) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { start ->
                                            dragging = true
                                            tick()
                                            updateFromPx(start.x)
                                        },
                                        onDragEnd = { dragging = false },
                                        onDragCancel = { dragging = false },
                                        onHorizontalDrag = { change, _ ->
                                            change.consume()
                                            updateFromPx(change.position.x)
                                        }
                                    )
                                }
                        } else Modifier
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                // Track base
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(DynovaSpacing.Space4)
                        .clip(CircleShape)
                        .background(colors.controlTrackOff.copy(alpha = 0.75f))
                )
                // Active fill
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(DynovaSpacing.Space4)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(colors.seekFillStart, colors.seekFillEnd)
                            )
                        )
                )
                // Chrome glass thumb
                val thumbSize = DynovaSpacing.Space20
                Box(
                    modifier = Modifier
                        .offset {
                            val maxX = (trackWidthPx - thumbSize.toPx()).coerceAtLeast(0f)
                            IntOffset((maxX * fraction).roundToInt(), 0)
                        }
                        .size(thumbSize)
                        .scale(thumbScale)
                        .clip(CircleShape)
                        .background(colors.textHighlight)
                        .border(
                            width = 1.5.dp,
                            color = colors.background.copy(alpha = 0.45f),
                            shape = CircleShape
                        )
                )
            }
        }
    }
}

/**
 * Bespoke Liquid Glass Segmented Control.
 */
@Composable
fun DynovaSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DynovaTheme.colors
    val containerShape = RoundedCornerShape(DynovaRadius.Button)
    val pillShape = RoundedCornerShape(DynovaRadius.Chip)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(colors.bubbleFill.copy(alpha = 0.85f))
            .border(
                width = DynovaSpacing.GlassBorderWidth,
                color = colors.borderStrong.copy(alpha = 0.14f),
                shape = containerShape
            )
            .padding(DynovaSpacing.Space4)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)
    ) {
        val tick = LocalDynovaHapticTick.current
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .selectable(selected = selected, role = Role.Tab, onClick = { tick(); onSelect(idx) })
                    .clip(pillShape)
                    .background(
                        if (selected) colors.controlTrackOn else Color.Transparent
                    )
                    .padding(vertical = DynovaSpacing.Space8, horizontal = DynovaSpacing.Space8),
                contentAlignment = Alignment.Center
            ) {
                DynovaText(
                    text = label,
                    style = DynovaTheme.typography.label,
                    color = if (selected) colors.textInverse else colors.textSecondary,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Standard 64dp Settings Row: 40dp GlassIconBubble + Title/Subtitle + Trailing Control (Section 8).
 */
@Composable
fun DynovaSettingRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    active: Boolean = false,
    onClick: (() -> Unit)? = null,
    accent: Color? = null,
    trailingTag: String? = null,
    trailing: @Composable () -> Unit = {}
) {
    val colors = DynovaTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = DynovaSpacing.SettingRowHeight)
            .then(
                if (onClick != null) Modifier.dynovaPressable(onClick = onClick) else Modifier
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
    ) {
        GlassIconBubble(icon = icon, active = active, accent = accent)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)
        ) {
            DynovaText(
                text = title,
                style = DynovaTheme.typography.body,
                color = colors.textHeadline,
                maxLines = 2
            )
            if (!subtitle.isNullOrBlank()) {
                DynovaText(
                    text = subtitle,
                    style = DynovaTheme.typography.label,
                    color = colors.textSecondary,
                    maxLines = 6
                )
            }
        }
        if (!trailingTag.isNullOrBlank()) {
            DynovaTag(text = trailingTag, accent = colors.iconActive.copy(alpha = 0.7f), modifier = Modifier.padding(end = DynovaSpacing.Space8))
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalDynovaToggleLabel provides title) {
            trailing()
        }
    }
}

@Composable
fun DynovaDivider(modifier: Modifier = Modifier) {
    val colors = DynovaTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(DynovaSpacing.SpecularLineThickness)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color.Transparent,
                        colors.divider.copy(alpha = 0.65f),
                        Color.Transparent
                    )
                )
            )
    )
}

/** Section title with the route's accent marker. Groups with their own colour pass [accent]. */
@Composable
fun DynovaSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    accent: Color? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    val colors = DynovaTheme.colors
    val marker = accent ?: LocalDynovaPageIdentity.current.accent.copy(alpha = 0.7f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = DynovaSpacing.Space4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
    ) {
        Box(Modifier.size(width = if (accent != null) 3.dp else 4.dp, height = if (accent != null) 11.dp else 14.dp)
            .clip(RoundedCornerShape(4.dp)).background(marker))
        DynovaText(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = DynovaTheme.typography.caption,
            color = colors.textSecondary,
            maxLines = 2
        )
        if (trailingText != null && onTrailingClick != null) {
            Box(Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).dynovaPressable(onClick = onTrailingClick),
                contentAlignment = Alignment.CenterEnd) {
                DynovaText(
                    text = trailingText,
                    style = DynovaTheme.typography.caption,
                    color = colors.textHeadline,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Precision Music Seek Bar (Section 5.F):
 * - Track: 3dp height, PureWhite 12%
 * - Fill: Gradient PureWhite 80% -> 100% (adapted for Crystal White)
 * - No thumb in resting state; expands gracefully to 6dp with luminous capsule marker on seek
 * - Tabular elapsed time on left and negative remaining (-mm:ss) on right
 * - Dedicated subtle indeterminate sheen when track duration is unknown
 */
@Composable
fun DynovaMusicSeekBar(
    fraction: Float,
    elapsedLabel: String,
    remainingLabel: String,
    isDurationKnown: Boolean,
    canSeek: Boolean,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DynovaTheme.colors
    val motion = DynovaTheme.motion
    val tick = LocalDynovaHapticTick.current

    var widthPx by remember { mutableFloatStateOf(1f) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(fraction) }
    val latestOnSeek = androidx.compose.runtime.rememberUpdatedState(onSeekFraction)

    val shownFraction = (if (isScrubbing) scrubFraction else fraction).coerceIn(0f, 1f)
    val barHeight by animateDpAsState(
        targetValue = if (isScrubbing) DynovaSpacing.SeekTrackActiveThickness else DynovaSpacing.SeekTrackThickness,
        animationSpec = motion.pressSpring(),
        label = "seekHeight"
    )

    val interactive = canSeek && isDurationKnown

    // Force LTR for music progress rail + elapsed/-remaining so scrub X matches fill 1:1 in both RTL & LTR
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        Column(modifier = modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(DynovaSpacing.SeekTouchTargetHeight)
                    .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .then(
                        if (interactive) {
                            Modifier
                                .pointerInput(Unit) {
                                    detectTapGestures { offset ->
                                        tick()
                                        val target = (offset.x / widthPx).coerceIn(0f, 1f)
                                        latestOnSeek.value(target)
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            isScrubbing = true
                                            tick()
                                            scrubFraction = (start.x / widthPx).coerceIn(0f, 1f)
                                        },
                                        onDragEnd = {
                                            val finalTarget = scrubFraction
                                            isScrubbing = false
                                            latestOnSeek.value(finalTarget)
                                        },
                                        onDragCancel = { isScrubbing = false },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            scrubFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                                        }
                                    )
                                }
                        } else Modifier
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                // Track: 3dp at 12% alpha
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                        .clip(CircleShape)
                        .background(colors.seekTrack.copy(alpha = 0.12f))
                )

                if (isDurationKnown) {
                    // Fill: White 80% -> 100% gradient
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(shownFraction)
                            .height(barHeight)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        colors.seekFillEnd.copy(alpha = 0.80f),
                                        colors.seekFillEnd.copy(alpha = 1.0f)
                                    )
                                )
                            )
                    )
                    // Thumb only materializes during active scrubbing
                    if (isScrubbing) {
                        Box(
                            modifier = Modifier
                                .offset {
                                    val thumbPx = 12.dp.toPx()
                                    val x = ((widthPx - thumbPx).coerceAtLeast(0f) * shownFraction).roundToInt()
                                    IntOffset(x, 0)
                                }
                                .size(DynovaSpacing.Space12)
                                .clip(CircleShape)
                                .background(colors.seekFillEnd)
                        )
                    }
                } else {
                    // Designed live/unknown-duration calm center bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.35f)
                            .height(barHeight)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        colors.seekFillEnd.copy(alpha = 0.35f),
                                        colors.seekFillEnd.copy(alpha = 0.65f),
                                        colors.seekFillEnd.copy(alpha = 0.35f)
                                    )
                                )
                            )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DynovaText(
                    text = elapsedLabel,
                    style = DynovaTheme.typography.captionTabular,
                    color = colors.textSecondary,
                    maxLines = 1
                )
                DynovaText(
                    text = remainingLabel,
                    style = DynovaTheme.typography.captionTabular,
                    color = colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Monochrome 5-to-7 bar rhythmic playback waveform (Section 5.F & 5.G).
 * Animates on ~200ms harmonic cycle ONLY when [isPlaying] == true; instantly rests to calm minimal dots when paused.
 * Note: Decorative rhythmic cadence driven by real playback state (does not require invasive RECORD_AUDIO permission).
 */
@Composable
fun DynovaWaveform(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 5,
    width: Dp = 24.dp,
    height: Dp = 16.dp,
    color: Color = DynovaTheme.colors.iconActive
) {
    val safeBars = barCount.coerceIn(5, 7)
    // Read strictly inside Canvas DrawScope -> 0 Compose recompositions/sec!
    val phaseState = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "dynovaWaveform")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = DynovaMotion.WaveformCycleMs * 3,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavePhase"
        )
    } else {
        null
    }

    val activeLevelState = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = DynovaMotion.MicroBaseMs, easing = FastOutSlowInEasing),
        label = "waveActive"
    )

    val weights = remember(safeBars) {
        floatArrayOf(0.52f, 0.86f, 1.0f, 0.78f, 0.56f, 0.82f, 0.48f)
    }

    Canvas(modifier = modifier.size(width = width, height = height)) {
        val phase = phaseState?.value ?: 0f
        val activeLevel = activeLevelState.value
        val totalW = size.width
        val totalH = size.height
        val barW = (totalW / (safeBars * 2f - 1f)).coerceAtLeast(1.5.dp.toPx())
        val gap = if (safeBars > 1) (totalW - barW * safeBars) / (safeBars - 1) else 0f
        val minBarH = barW.coerceAtLeast(2.5.dp.toPx())
        val corner = CornerRadius(barW * 0.5f, barW * 0.5f)
        val barColor = color.copy(alpha = 0.48f + 0.52f * activeLevel)

        for (i in 0 until safeBars) {
            val primary = sin(phase + i * 1.22f)
            val overtone = sin(phase * 2.0f - i * 0.85f) * 0.42f
            val wave = (((primary + overtone) / 1.42f) + 1f) * 0.5f
            val envelope = weights[i % weights.size]
            val targetRatio = (0.18f + 0.82f * wave * envelope).coerceIn(0.15f, 1f)
            val h = minBarH + (totalH - minBarH) * targetRatio * activeLevel
            val x = i * (barW + gap)
            val y = (totalH - h) * 0.5f
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barW, h),
                cornerRadius = corner
            )
        }
    }
}

/**
 * Monochrome Liquid Glass Search / Text Input field.
 */
@Composable
fun DynovaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    inputLabel: String? = null
) {
    val colors = DynovaTheme.colors
    val shape = RoundedCornerShape(DynovaRadius.Button)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(DynovaSpacing.Space48)
            .clip(shape)
            .background(colors.bubbleFill.copy(alpha = 0.85f))
            .border(
                width = DynovaSpacing.GlassBorderWidth,
                color = colors.borderStrong.copy(alpha = 0.16f),
                shape = shape
            )
            .padding(horizontal = DynovaSpacing.Space16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
    ) {
        if (leadingIcon != null) {
            DynovaIcon(
                imageVector = leadingIcon,
                contentDescription = null,
                size = DynovaSpacing.IconSizeSmall,
                tint = colors.iconInactive
            )
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                DynovaText(
                    text = placeholder,
                    style = DynovaTheme.typography.body,
                    color = colors.textSecondary.copy(alpha = 0.72f),
                    maxLines = 1
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = keyboardOptions,
                textStyle = DynovaTheme.typography.body.copy(color = colors.textHeadline),
                cursorBrush = SolidColor(colors.textHighlight),
                modifier = Modifier.fillMaxWidth().then(
                    if (inputLabel != null) Modifier.semantics { contentDescription = inputLabel } else Modifier
                )
            )
        }
        if (value.isNotEmpty()) {
            DynovaIcon(
                imageVector = DynovaIcons.Close,
                contentDescription = null,
                size = DynovaSpacing.IconSizeSmall,
                tint = colors.iconInactive,
                modifier = Modifier.dynovaPressable { onValueChange("") }
            )
        }
    }
}

/** Quiet note shown where a list has nothing yet, aligned with the cards around it. */
@Composable
fun DynovaEmptyState(
    icon: ImageVector?,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionIcon: ImageVector? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = DynovaTheme.colors
    GlassCard(modifier = modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12),
            verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) DynovaIcon(icon, contentDescription = null, size = 16.dp, tint = colors.iconInactive)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
                DynovaText(title, style = if (icon == null) DynovaTheme.typography.title else DynovaTheme.typography.body,
                    color = colors.textHeadline)
                DynovaText(description, style = DynovaTheme.typography.label, color = colors.textSecondary)
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(DynovaSpacing.Space16))
            GlassButton(text = actionLabel, onClick = onAction, icon = actionIcon, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Glass Skeleton Loading Shimmer (Section 12).
 */
@Composable
fun DynovaGlassSkeleton(
    modifier: Modifier = Modifier,
    rows: Int = 3
) {
    val colors = DynovaTheme.colors
    val motion = DynovaTheme.motion
    val alphaState = if (motion.allowAmbientAnimations) {
        rememberInfiniteTransition(label = "glassSkeleton").animateFloat(
            initialValue = 0.35f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(
                tween(900, easing = FastOutSlowInEasing),
                RepeatMode.Reverse
            ),
            label = "skeletonAlpha"
        )
    } else null

    GlassCard(modifier = modifier) {
        Column(
            modifier = if (alphaState != null) {
                Modifier.graphicsLayer { alpha = alphaState.value }
            } else {
                Modifier.graphicsLayer { alpha = 0.5f }
            },
            verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space16)
        ) {
            repeat(rows) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                ) {
                    Box(
                        modifier = Modifier
                            .size(DynovaSpacing.IconBubbleSize)
                            .clip(CircleShape)
                            .background(colors.bubbleFill)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space8)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(DynovaSpacing.Space12)
                                .clip(CircleShape)
                                .background(colors.bubbleActiveFill)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.35f)
                                .height(DynovaSpacing.Space8)
                                .clip(CircleShape)
                                .background(colors.bubbleFill)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Level-3 Floating Liquid Glass Modal Sheet (Section 2.5).
 */
@Composable
fun DynovaModalSheet(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = DynovaTheme.colors
    val motion = DynovaTheme.motion
    val maxSheetHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.72f)
        .coerceAtLeast(280f).dp

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(motion.standardMs)),
        exit = fadeOut(tween(motion.microMs))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.scrim.copy(alpha = 0.72f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(
                    start = DynovaSpacing.Space16,
                    end = DynovaSpacing.Space16,
                    top = DynovaSpacing.Space32,
                    bottom = 104.dp // Clear floating bottom bar cleanly
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(
                    animationSpec = tween(motion.emphasisMs, easing = DynovaMotion.EmphasizedDecelerate),
                    initialOffsetY = { it / 2 }
                ),
                exit = slideOutVertically(
                    animationSpec = tween(motion.standardMs),
                    targetOffsetY = { it / 2 }
                )
            ) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxSheetHeight)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    cornerRadius = DynovaRadius.Panel,
                    level = GlassElevationLevel.Level3
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(DynovaSpacing.CardPaddingLarge),
                        verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
                    ) {
                        // Pill handle
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width(DynovaSpacing.Space40)
                                .height(DynovaSpacing.Space4)
                                .clip(CircleShape)
                                .background(colors.divider)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            DynovaText(
                                text = title,
                                style = DynovaTheme.typography.title,
                                color = colors.textHeadline
                            )
                            GlassIconBubble(
                                icon = DynovaIcons.Close,
                                size = DynovaSpacing.Space32,
                                iconSize = DynovaSpacing.IconSizeSmall,
                                modifier = Modifier.dynovaPressable(onClick = onDismiss)
                            )
                        }
                        // Scrollable sheet body so tall gesture / app lists never clip on any phone
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4),
                            content = content
                        )
                    }
                }
            }
        }
    }
}

data class DynovaNavItem(
    val id: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Level-3 Floating Liquid Glass Bottom Navigation Bar & Adaptive Landscape Navigation Rail (Section 12).
 */
@Composable
fun DynovaBottomBar(
    items: List<DynovaNavItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DynovaTheme.colors
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = DynovaSpacing.BottomBarHeight),
        cornerRadius = DynovaRadius.Panel,
        level = GlassElevationLevel.Level3
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DynovaSpacing.Space8, vertical = DynovaSpacing.Space8),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val active = item.id == selectedId
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("navigation_${item.id}")
                        .semantics { selected = active }
                        .dynovaPressable(
                            role = Role.Tab,
                            onClick = { onSelect(item.id) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)
                ) {
                    if (colors.mode == DynovaThemeMode.NOIR_GLASS) {
                        Box(Modifier.width(52.dp).height(32.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (active) colors.bubbleActiveFill else Color.Transparent),
                            contentAlignment = Alignment.Center) {
                            DynovaIcon(item.icon, contentDescription = null, size = 19.dp,
                                tint = if (active) colors.iconActive else colors.textSecondary)
                        }
                    } else {
                        GlassIconBubble(icon = item.icon, active = active, size = 36.dp,
                            iconSize = 18.dp, contentDescription = null)
                    }
                    DynovaText(
                        text = item.label,
                        style = DynovaTheme.typography.caption,
                        color = if (active) colors.textHeadline else colors.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun DynovaNavigationRail(
    items: List<DynovaNavItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = DynovaTheme.colors
    GlassSurface(
        modifier = modifier
            .width(DynovaSpacing.NavRailWidth)
            .fillMaxHeight(),
        cornerRadius = DynovaRadius.Panel,
        level = GlassElevationLevel.Level3
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = DynovaSpacing.Space16),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items.forEach { item ->
                val active = item.id == selectedId
                Column(
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("navigation_${item.id}")
                        .semantics { selected = active }.dynovaPressable(
                        role = Role.Tab,
                        onClick = { onSelect(item.id) }
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)
                ) {
                    GlassIconBubble(
                        icon = item.icon,
                        active = active,
                        contentDescription = item.label
                    )
                    DynovaText(
                        text = item.label,
                        style = DynovaTheme.typography.caption,
                        color = if (active) colors.textHeadline else colors.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Monochrome architectural ambient background (Level 0) with sculpted top radial vignette.
 */
@Composable
fun DynovaAmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = DynovaTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.backgroundAccentGlow.copy(
                                alpha = if (colors.isLight) 0.9f else 0.55f
                            ),
                            colors.backgroundSecondary.copy(alpha = 0.45f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.06f),
                        radius = size.maxDimension * 0.62f
                    )
                )
                // A restrained chromatic atmosphere, below content, never a fake blur of other apps.
                // The explicitly monochrome Noir theme remains monochrome.
                if (colors.mode != DynovaThemeMode.NOIR_GLASS) {
                    val liveAccent = if (colors.isLight) DynovaLivePalette.DefaultLight else DynovaLivePalette.MusicDark
                    drawRect(brush = Brush.radialGradient(
                        colors = listOf(liveAccent.copy(alpha = if (colors.isLight) .08f else .12f), Color.Transparent),
                        center = Offset(size.width * .92f, size.height * .15f), radius = size.maxDimension * .48f))
                    val secondAccent = if (colors.isLight) DynovaLivePalette.NoticeLight else DynovaLivePalette.NoticeDark
                    drawRect(brush = Brush.radialGradient(
                        colors = listOf(secondAccent.copy(alpha = if (colors.isLight) .04f else .06f), Color.Transparent),
                        center = Offset(size.width * .05f, size.height * .78f), radius = size.maxDimension * .42f))
                }
            },
        content = content
    )
}
