package com.hadaf.core.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusMotion
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.model.AppLanguage

/**
 * The authored graphics for the MEMORY laboratory.
 *
 * The first attempt at these was rejected, and the reason was not taste: the graphics carried no
 * information. A shape that looks like a "memory" graphic but could be swapped with any other shape
 * without changing what the learner understands is decoration, and decoration on a measurement
 * screen competes with the stimulus.
 *
 * These decks are different in kind. Each one makes the *rule of the protocol* visible:
 *
 * - the **field** shows where the items are, because spatial layout is the content of a pattern or
 *   span trial, and a list would destroy the very thing being measured;
 * - the **ribbon** shows time, because a sequence is temporal and a grid would flatten it;
 * - the **recall rail** shows what has already been recovered, so a person can see progress without
 *   reading a number.
 *
 * Drawing rules, applied everywhere in this file:
 * 1. Never two accents at once. One element is "the thing to look at"; everything else is structure.
 * 2. States differ in **shape and pattern** as well as colour — correct is a filled ring, wrong is a
 *    dashed ring, cued is a hairline halo.
 * 3. Nothing moves while a stimulus is on screen; motion is only ever an answer to a tap.
 * 4. Line weights are two: 1.5 dp structure, 3 dp emphasis.
 *
 * Sources
 * - Gestalt proximity and common region for the lattice grouping.
 * - WCAG 2.2 SC 1.4.1 (use of colour) for the shape-plus-colour rule.
 */
enum class MemoryNodeState { IDLE, CUED, PROBED, CORRECT, WRONG }

/** One item in the memory field. Coordinates are 0..1 of the field's own box. */
data class MemoryNode(
    val x: Float,
    val y: Float,
    val state: MemoryNodeState,
    val glyph: String? = null
)

/**
 * The spatial field: up to 25 nodes on a soft lattice, with one glow at most.
 *
 * @param highlightStrength 0..1, animated only on answer — never on stimulus onset.
 */
@Composable
fun MemoryFieldDeck(
    nodes: List<MemoryNode>,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.luminousHighlight,
    height: Dp = 260.dp,
    /**
     * Tap handling. When present, a tap resolves to the nearest node whose distance is inside the
     * node's own radius — never to a node that merely shares the row, and never to nothing: a tap
     * inside the field that misses every node still reports the *nearest* one, because a person who
     * aims at a node and misses by four pixels meant that node. The hit test uses the same geometry
     * that drew the field, so what you see is what you can hit.
     */
    onNodeTap: ((index: Int) -> Unit)? = null
) {
    val colors = NexusTheme.colors
    val reduced = NexusTheme.isReducedMotion
    val glow by animateFloatAsState(
        targetValue = if (nodes.any { it.state == MemoryNodeState.PROBED }) 1f else 0.45f,
        animationSpec = tween(if (reduced) NexusMotion.instant else NexusMotion.small, easing = NexusMotion.enter),
        label = "memory-field-glow"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(
                if (onNodeTap == null) {
                    Modifier
                } else {
                    Modifier.pointerInput(nodes) {
                        detectTapGestures { offset ->
                            val width = size.width.toFloat()
                            val height = size.height.toFloat()
                            val pad = minOf(width, height) * 0.10f
                            val fieldWidth = width - pad * 2
                            val fieldHeight = height - pad * 2
                            val nearest = nodes.indices.minByOrNull { index ->
                                val dx = pad + fieldWidth * nodes[index].x - offset.x
                                val dy = pad + fieldHeight * nodes[index].y - offset.y
                                dx * dx + dy * dy
                            }
                            nearest?.let(onNodeTap)
                        }
                    }
                }
            )
    ) {
        val pad = size.minDimension * 0.10f
        val fieldWidth = size.width - pad * 2
        val fieldHeight = size.height - pad * 2
        val nodeRadius = (size.minDimension * 0.052f).coerceAtLeast(14f)

        // 1. The field itself: a very quiet grid, so positions read as coordinates rather than dots.
        val gridAlpha = 0.06f
        val columns = 5
        val rows = 5
        for (column in 1 until columns) {
            val x = pad + fieldWidth * column / columns
            drawLine(
                color = colors.inkMuted.copy(alpha = gridAlpha),
                start = Offset(x, pad),
                end = Offset(x, pad + fieldHeight)
            )
        }
        for (row in 1 until rows) {
            val y = pad + fieldHeight * row / rows
            drawLine(
                color = colors.inkMuted.copy(alpha = gridAlpha),
                start = Offset(pad, y),
                end = Offset(pad + fieldWidth, y)
            )
        }

        // 2. Nodes.
        nodes.forEach { node ->
            val center = Offset(pad + fieldWidth * node.x, pad + fieldHeight * node.y)
            when (node.state) {
                MemoryNodeState.IDLE -> {
                    // Structure, not content: a faint ring plus a pinprick, so an empty slot still
                    // reads as a slot.
                    drawCircle(
                        color = colors.inkMuted.copy(alpha = 0.30f),
                        radius = nodeRadius * 0.95f,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    drawCircle(color = colors.inkMuted.copy(alpha = 0.55f), radius = nodeRadius * 0.22f, center = center)
                }
                MemoryNodeState.CUED -> {
                    // A hairline halo: marked, not yet the answer. No strong fill, so it cannot
                    // compete with the probe — only one element glows at a time.
                    drawCircle(color = accentColor.copy(alpha = 0.10f), radius = nodeRadius * 1.25f, center = center)
                    drawCircle(
                        color = accentColor,
                        radius = nodeRadius * 0.95f,
                        center = center,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                MemoryNodeState.PROBED -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(accentColor.copy(alpha = 0.55f * glow), Color.Transparent),
                            center = center,
                            radius = nodeRadius * 2.4f
                        ),
                        radius = nodeRadius * 2.4f,
                        center = center
                    )
                    drawCircle(color = accentColor, radius = nodeRadius * 0.8f, center = center)
                }
                MemoryNodeState.CORRECT -> {
                    drawCircle(
                        color = colors.verifiedMint,
                        radius = nodeRadius * 0.95f,
                        center = center,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                    // A check inside the ring: the state reads without colour.
                    val check = Path().apply {
                        moveTo(center.x - nodeRadius * 0.35f, center.y)
                        lineTo(center.x - nodeRadius * 0.05f, center.y + nodeRadius * 0.30f)
                        lineTo(center.x + nodeRadius * 0.40f, center.y - nodeRadius * 0.28f)
                    }
                    drawPath(check, color = colors.verifiedMint, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
                }
                MemoryNodeState.WRONG -> {
                    // Dashed ring plus a cross, because colour alone would not survive a
                    // colour-blind reader.
                    drawCircle(
                        color = colors.errorCrimson,
                        radius = nodeRadius * 0.95f,
                        center = center,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
                        )
                    )
                    val cross = Path().apply {
                        moveTo(center.x - nodeRadius * 0.22f, center.y - nodeRadius * 0.22f)
                        lineTo(center.x + nodeRadius * 0.22f, center.y + nodeRadius * 0.22f)
                        moveTo(center.x - nodeRadius * 0.22f, center.y + nodeRadius * 0.22f)
                        lineTo(center.x + nodeRadius * 0.22f, center.y - nodeRadius * 0.22f)
                    }
                    drawPath(cross, color = colors.errorCrimson, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
    }
}

/**
 * The temporal ribbon: a sequence as time, not as space.
 *
 * Span trials are ordered; showing them as a horizontal track with a moving head preserves the
 * order and makes the "how many" question answerable at a glance, which a grid cannot do.
 */
@Composable
fun SequenceRibbonDeck(
    marks: List<MemoryNodeState>,
    headIndex: Int,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.luminousHighlight,
    height: Dp = 64.dp
) {
    val colors = NexusTheme.colors
    val lang = NexusTheme.language
    val rtl = lang == AppLanguage.FA

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        if (marks.isEmpty()) return@Canvas
        val stroke = 3.dp.toPx()
        val margin = size.width * 0.06f
        val trackWidth = size.width - margin * 2
        val y = size.height / 2f
        val step = if (marks.size == 1) 0f else trackWidth / (marks.size - 1)

        // Track.
        drawLine(
            color = colors.inkMuted.copy(alpha = 0.22f),
            start = Offset(margin, y),
            end = Offset(margin + trackWidth, y),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        marks.forEachIndexed { index, state ->
            val logicalX = margin + step * index
            val x = if (rtl) size.width - logicalX else logicalX
            val r = size.minDimension * 0.13f
            when (state) {
                MemoryNodeState.IDLE -> drawCircle(
                    color = colors.inkMuted.copy(alpha = 0.65f),
                    radius = r * 0.6f,
                    center = Offset(x, y)
                )
                MemoryNodeState.PROBED -> {
                    drawCircle(color = accentColor.copy(alpha = 0.20f), radius = r * 1.4f, center = Offset(x, y))
                    drawCircle(color = accentColor, radius = r * 0.8f, center = Offset(x, y))
                }
                MemoryNodeState.CUED -> drawCircle(
                    color = accentColor,
                    radius = r * 0.95f,
                    center = Offset(x, y),
                    style = Stroke(width = 2.dp.toPx())
                )
                MemoryNodeState.CORRECT -> drawCircle(
                    color = colors.verifiedMint,
                    radius = r * 0.8f,
                    center = Offset(x, y)
                )
                MemoryNodeState.WRONG -> drawCircle(
                    color = colors.errorCrimson,
                    radius = r * 0.8f,
                    center = Offset(x, y),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
                )
            }
        }

        // The head: a caret above the track. Above, not through, so it points at the item instead of
        // covering it.
        val headX = margin + step * headIndex.coerceIn(0, marks.size - 1)
        val drawHeadX = if (rtl) size.width - headX else headX
        val caretTop = y - size.height * 0.40f
        val caretBottom = y - size.height * 0.22f
        val caret = Path().apply {
            moveTo(drawHeadX - size.minDimension * 0.06f, caretBottom)
            lineTo(drawHeadX + size.minDimension * 0.06f, caretBottom)
            lineTo(drawHeadX, caretBottom + size.minDimension * 0.08f)
            close()
        }
        drawLine(
            color = accentColor,
            start = Offset(drawHeadX, caretTop),
            end = Offset(drawHeadX, caretBottom),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawPath(caret, color = accentColor)
    }
}

/**
 * The recall rail: how much of the list has come back, drawn as a bar of segments.
 * Used instead of a percentage while the person is still recalling — a number that moves during
 * recall invites counting instead of remembering.
 */
@Composable
fun RecallRailDeck(
    total: Int,
    recovered: Int,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.verifiedMint,
    height: Dp = 10.dp
) {
    val colors = NexusTheme.colors
    val safeTotal = total.coerceAtLeast(1)
    val safeRecovered = recovered.coerceIn(0, safeTotal)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val gap = 4.dp.toPx()
        val segmentWidth = (size.width - gap * (safeTotal - 1)) / safeTotal
        repeat(safeTotal) { index ->
            val left = index * (segmentWidth + gap)
            drawRoundRect(
                color = if (index < safeRecovered) accentColor else colors.surfaceRecessed,
                topLeft = Offset(left, 0f),
                size = Size(segmentWidth, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f)
            )
        }
    }
}

/** A small caption under a field, so a graphic is never the only explanation of itself. */
@Composable
fun FieldCaption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = NexusTheme.typography.technicalMetadata,
        color = NexusTheme.colors.inkMuted,
        modifier = modifier.fillMaxWidth(),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
}
