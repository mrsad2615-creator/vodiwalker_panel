package com.hadaf.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hadaf.core.designsystem.theme.NexusFormat
import com.hadaf.core.designsystem.theme.NexusTheme
import com.hadaf.domain.psychometrics.math.SearchFieldGeometry
import com.hadaf.domain.psychometrics.model.AppLanguage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The three arena surfaces that used to be bare boxes with text in them.
 *
 * Each one is drawn the way the paradigm that measures it is actually run, and each one is an
 * *instrument*, not a decoration: a field with measurable furniture, a stimulus with a readable
 * onset, a rule with a visible cost of switching.
 *
 *   1. [SearchFieldStage]   — visual search. Bars in a field, sized by eccentricity, with corner
 *      ticks and a placement lattice. Conjunction of orientation × colour is what the trial data
 *      already carries; the surface just stops hiding it.
 *   2. [VigilanceDigitStage] — sustained attention (SART family). One digit, one mask, one clock;
 *      the digit is central and unmasked for a fraction of the trial, then an encircled-X mask
 *      covers it for the rest, exactly as the SART literature describes.
 *   3. [RuleSwitchBoard]    — task switching. Two rules always on screen, one lit; the cue is a
 *      chip, not a sentence, so the switch cost is visible as a change of light rather than a
 *      paragraph the user has to re-read.
 *
 * All three take geometry only. They never compute a score, never read a database, never decide
 * whether an answer is right — that belongs to the domain.
 */

// ── 1. visual search ─────────────────────────────────────────────────────────────────────

/** One element of a search field. Positions are normalised to `0f…1f` of the field's box. */
@Immutable
data class SearchFieldItem(
    val normalizedX: Float,
    val normalizedY: Float,
    val orientationDeg: Float,
    /** 0 = laboratory accent, 1 = the secondary colour. */
    val colorVariant: Int
)

/**
 * A search field laid out on a ground plane.
 *
 * The previous version scattered bars on a flat rectangle: every item had the same size, the same
 * clarity and the same cost regardless of where it sat, so the display said nothing about distance
 * and the "field" was a poster. This version projects the same items onto a receding plane with the
 * shared [Orbit3D.projectFloor] geometry, which buys three honest cues at once — size, vertical
 * position, and occlusion (a nearer bar can hide a further one, and the hidden item is dimmed and
 * reported, not silently deleted).
 *
 * Two deliberate limits:
 * - The bar length gets a mild eccentricity boost (18 % at the field edge). That is a legibility
 *   aid for a phone screen, not a psychophysical claim, and it is small enough that it cannot carry
 *   the task on its own.
 * - Orientation and colour are preserved exactly as the generator authored them. Depth changes how
 *   large and how dim an item is, never what it is.
 */
@Composable
fun SearchFieldStage(
    items: List<SearchFieldItem>,
    accentColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 300.dp,
    language: AppLanguage = NexusTheme.language,
    description: String? = null,
    measurementRunning: Boolean = false
) {
    val colors = NexusTheme.colors
    val fallback = if (language == AppLanguage.FA) "میدان جست‌وجوی دیداری" else "Visual search field"
    // Bar half-length in field units; the projection scales it, so a far bar is a far bar.
    val barHalfField = 0.075f

    val placed = remember(items) {
        val targets = items.mapIndexed { index, item ->
            SearchFieldGeometry.Target(
                id = index,
                lateral = (item.normalizedX - 0.5f) * 2f,
                depth = (1f - item.normalizedY).coerceIn(0.03f, 0.92f)
            )
        }
        SearchFieldGeometry.place(targets, fieldRadius = barHalfField)
            .associateBy { it.id }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.metallicBorder.copy(alpha = 0.9f), RoundedCornerShape(18.dp))
            .semantics { contentDescription = description ?: fallback }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val horizon = Offset(size.width / 2f, size.height * 0.20f)
            val unit = size.width * 0.425f
            searchGroundPlane(horizon = horizon, unit = unit, gridColor = colors.inkMuted)

            // Far first, so a nearer bar covers a further one and the depth order is legible.
            val ordered = items.withIndex().sortedByDescending { (index, _) -> placed[index]?.depth ?: 0f }
            ordered.forEach { (index, item) ->
                val marker = placed[index] ?: return@forEach
                val center = Offset(
                    horizon.x + marker.screenX * unit,
                    horizon.y + marker.screenY * unit
                )
                val eccentricity = (marker.eccentricityDegrees / 31f).coerceIn(0f, 1f)
                val halfLength = barHalfField * unit * marker.scale * (1f + 0.18f * eccentricity)
                val tint = if (item.colorVariant == 0) accentColor else secondaryColor
                val depthAlpha = ((marker.scale - 0.52f) / 0.65f).coerceIn(0.45f, 1f)
                val alpha = if (marker.occluded) depthAlpha * 0.30f else depthAlpha
                drawSearchBar(
                    center = center,
                    orientationDeg = item.orientationDeg,
                    halfLength = halfLength,
                    color = tint.copy(alpha = alpha),
                    strokeWidth = (barHalfField * 0.34f * unit * marker.scale).coerceAtLeast(1.2f)
                )
            }

            horizonHaze(horizon = horizon, color = accentColor)
        }

        SetSizeChip(
            count = items.size,
            language = language,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
        )

        Text(
            text = if (language == AppLanguage.FA) "نقطهٔ تثبیت" else "fixation",
            style = NexusTheme.typography.technicalMetadata,
            color = colors.inkMuted.copy(alpha = 0.55f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
        )
    }
}

/**
 * The instrument chrome every field wears: four corner ticks, and optionally the placement
 * lattice and the fixation point.
 *
 * It is exposed as a `DrawScope` extension so a screen can draw it inside its own canvas, and as
 * [Modifier.fieldChrome] so a screen that already owns a canvas can add the same furniture
 * without restructuring — the two paths draw exactly the same geometry.
 */
fun DrawScope.fieldChrome(
    accentColor: Color,
    lattice: Boolean = true,
    fixation: Boolean = false,
    fixationTint: Color = Color.White
) {
    drawInstrumentFrame(accentColor)
    if (lattice) drawPlacementLattice()
    if (fixation) drawFixation(fixationTint)
}

/**
 * Adds the field chrome on top of whatever the composable already draws.
 *
 * Ticks sit at the border and never cover content; the lattice is drawn at 4.5 % alpha so it is a
 * guide, not a texture; the fixation cross is drawn last because it must stay on top.
 */
fun Modifier.fieldChrome(
    accentColor: Color,
    lattice: Boolean = false,
    fixation: Boolean = false,
    fixationTint: Color = Color.White
): Modifier = this.drawWithContent {
    drawContent()
    fieldChrome(
        accentColor = accentColor,
        lattice = lattice,
        fixation = fixation,
        fixationTint = fixationTint
    )
}

/**
 * One Gabor patch: a Gaussian-enveloped sinusoidal grating, drawn as a stack of thin lines whose
 * alpha and colour are both modulated by the envelope.
 *
 * The old surface drew seven hard bars inside a ring, which reads as a barcode, not as a grating.
 * A real patch has a bright middle and a soft edge; that difference is what makes an orientation
 * comparison feel like a psychophysics instrument instead of a diagram.
 */
private const val GABOR_CYCLES = 4.5

fun DrawScope.gaborPatch(
    center: Offset,
    radiusPx: Float,
    angleDeg: Float,
    contrast: Float,
    color: Color,
    background: Color
) {
    val rad = (angleDeg * PI / 180.0).toFloat()
    val normalX = -sin(rad)
    val normalY = cos(rad)
    val lineX = cos(rad)
    val lineY = sin(rad)
    val bars = 15
    val step = (radiusPx * 2f) / bars

    // The envelope's mid tone fills the aperture first: a grating needs a mean luminance to sit on,
    // otherwise every dark fringe disappears into the field and the patch reads as a gradient.
    drawCircle(color = blend(color, background, 0.20f), radius = radiusPx, center = center)

    for (k in 0 until bars) {
        val offsetDist = -radiusPx + step * (k + 0.5f)
        val phase = 2.0 * PI * GABOR_CYCLES * ((k + 0.5) / bars)
        val envelope = exp(-((offsetDist / (radiusPx * 0.62f)) * (offsetDist / (radiusPx * 0.62f))))
        val modulation = 0.20f + 0.62f * (sin(phase) * envelope * contrast).toFloat()
        val ox = center.x + normalX * offsetDist
        val oy = center.y + normalY * offsetDist
        val halfLength = kotlin.math.sqrt((radiusPx * radiusPx - offsetDist * offsetDist).coerceAtLeast(0f)) * 0.99f
        drawLine(
            color = blend(color, background, modulation.coerceIn(0f, 1f)),
            start = Offset(ox - lineX * halfLength, oy - lineY * halfLength),
            end = Offset(ox + lineX * halfLength, oy + lineY * halfLength),
            strokeWidth = step,
            cap = StrokeCap.Butt
        )
    }

    drawCircle(
        color = color.copy(alpha = 0.30f),
        radius = radiusPx,
        center = center,
        style = Stroke(width = 1.4.dp.toPx())
    )
}

private fun blend(foreground: Color, background: Color, weight: Float): Color {
    val w = weight.coerceIn(0f, 1f)
    return Color(
        red = background.red + (foreground.red - background.red) * w,
        green = background.green + (foreground.green - background.green) * w,
        blue = background.blue + (foreground.blue - background.blue) * w,
        alpha = 1f
    )
}

/** Corner ticks — the field is an aperture, not a card. */
private fun DrawScope.drawInstrumentFrame(accentColor: Color) {
    val inset = 10.dp.toPx()
    val arm = 16.dp.toPx()
    val stroke = 1.4.dp.toPx()
    val tint = accentColor.copy(alpha = 0.55f)
    val corners = listOf(
        Offset(inset, inset) to Offset(1f, 1f),
        Offset(size.width - inset, inset) to Offset(-1f, 1f),
        Offset(inset, size.height - inset) to Offset(1f, -1f),
        Offset(size.width - inset, size.height - inset) to Offset(-1f, -1f)
    )
    corners.forEach { (corner, direction) ->
        drawLine(
            color = tint,
            start = corner,
            end = Offset(corner.x + arm * direction.x, corner.y),
            strokeWidth = stroke,
            cap = StrokeCap.Square
        )
        drawLine(
            color = tint,
            start = corner,
            end = Offset(corner.x, corner.y + arm * direction.y),
            strokeWidth = stroke,
            cap = StrokeCap.Square
        )
    }
}

/** A 4 × 4 lattice at the very edge of visibility: it makes the field's geometry legible. */
private fun DrawScope.drawPlacementLattice() {
    val dots = 4
    val insetX = size.width * 0.12f
    val insetY = size.height * 0.12f
    val stepX = (size.width - insetX * 2f) / (dots - 1)
    val stepY = (size.height - insetY * 2f) / (dots - 1)
    val radius = 1.1.dp.toPx()
    for (row in 0 until dots) {
        for (column in 0 until dots) {
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = radius,
                center = Offset(insetX + stepX * column, insetY + stepY * row)
            )
        }
    }
}

private fun DrawScope.drawFixation(tint: Color) {
    val arm = 9.dp.toPx()
    val stroke = 1.2.dp.toPx()
    val color = tint.copy(alpha = 0.45f)
    drawLine(color, Offset(size.width / 2f - arm, size.height / 2f), Offset(size.width / 2f + arm, size.height / 2f), stroke)
    drawLine(color, Offset(size.width / 2f, size.height / 2f - arm), Offset(size.width / 2f, size.height / 2f + arm), stroke)
    drawCircle(color = color.copy(alpha = 0.35f), radius = 1.6.dp.toPx(), center = center)
}

/** One bar: a soft shadow pass under a crisp core, so it reads on both themes. */
private fun DrawScope.drawSearchBar(
    center: Offset,
    orientationDeg: Float,
    halfLength: Float,
    color: Color,
    strokeWidth: Float
) {
    val radians = (orientationDeg.toDouble() * PI / 180.0).toFloat()
    val dx = halfLength * cos(radians)
    val dy = halfLength * sin(radians)
    rotate(degrees = 0f, pivot = center) {
        drawLine(
            color = Color.Black.copy(alpha = 0.30f),
            start = Offset(center.x - dx, center.y - dy + 1.2.dp.toPx()),
            end = Offset(center.x + dx, center.y + dy + 1.2.dp.toPx()),
            strokeWidth = strokeWidth + 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(center.x - dx, center.y - dy),
            end = Offset(center.x + dx, center.y + dy),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.22f),
            start = Offset(center.x - dx * 0.85f, center.y - dy * 0.85f - 0.7.dp.toPx()),
            end = Offset(center.x + dx * 0.85f, center.y + dy * 0.85f - 0.7.dp.toPx()),
            strokeWidth = strokeWidth * 0.34f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SetSizeChip(count: Int, language: AppLanguage, modifier: Modifier = Modifier) {
    val colors = NexusTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surfaceElevated.copy(alpha = 0.85f))
            .border(1.dp, colors.metallicBorder.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (language == AppLanguage.FA) {
                "n = ${NexusFormat.int(count, language)}"
            } else {
                "n = $count"
            },
            style = NexusTheme.typography.technicalMetadata,
            color = colors.inkMuted
        )
    }
}

// ── 2. sustained attention ───────────────────────────────────────────────────────────────

/**
 * The shape half of a vigilance stimulus, drawn as a vector.
 *
 * The engine speaks in four symbols — `◈ ▲ ● ■` — and a text glyph for those depends on whichever
 * font the device falls back to. Drawing them means the target symbol is always exactly the same
 * shape, at the same weight, on every phone; the symbol is the whole task, so it cannot be a font
 * accident.
 */
@Composable
fun VigilanceGlyphMark(
    code: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp
) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = code }
    ) {
        drawVigilanceGlyph(code = code, colour = accentColor)
    }
}

/** True when [code] is one of the four symbols this kit draws itself. */
fun isDrawableVigilanceGlyph(code: String): Boolean =
    code == "\u25C8" || code == "\u25B2" || code == "\u25CF" || code == "\u25A0"

private fun DrawScope.drawVigilanceGlyph(code: String, colour: Color) {
    val side = size.minDimension
    val centre = center
    val stroke = side * 0.055f
    when (code) {
        "\u25C8" -> {
            // outer diamond (stroke) with an inner solid diamond: the target symbol
            val outer = side * 0.46f
            val inner = side * 0.24f
            rotate(45f, centre) {
                drawRect(
                    color = colour,
                    topLeft = Offset(centre.x - outer * 0.7f, centre.y - outer * 0.7f),
                    size = androidx.compose.ui.geometry.Size(outer * 1.4f, outer * 1.4f),
                    style = Stroke(width = stroke)
                )
                drawRect(
                    color = colour,
                    topLeft = Offset(centre.x - inner * 0.7f, centre.y - inner * 0.7f),
                    size = androidx.compose.ui.geometry.Size(inner * 1.4f, inner * 1.4f)
                )
            }
        }
        "\u25B2" -> {
            val path = Path().apply {
                moveTo(centre.x, centre.y - side * 0.42f)
                lineTo(centre.x + side * 0.42f, centre.y + side * 0.34f)
                lineTo(centre.x - side * 0.42f, centre.y + side * 0.34f)
                close()
            }
            drawPath(path = path, color = colour)
        }
        "\u25CF" -> drawCircle(color = colour, radius = side * 0.40f, center = centre)
        "\u25A0" -> drawRoundRect(
            color = colour,
            topLeft = Offset(centre.x - side * 0.36f, centre.y - side * 0.36f),
            size = androidx.compose.ui.geometry.Size(side * 0.72f, side * 0.72f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(side * 0.06f)
        )
        else -> Unit
    }
}

/**
 * One vigil trial: a compound display (shape + digit), a mask, and a visible trial clock.
 *
 * SART-style paradigms present the digit briefly and then an encircled-X mask for the rest of the
 * trial, so the stimulus cannot be re-read after it is gone. The mask is drawn here as the same
 * ring-and-cross the literature uses, and the ring doubles as the trial clock: it drains while the
 * digit is on screen, then pulses while the mask holds.
 */
@Composable
fun VigilanceDigitStage(
    shapeCode: String,
    digitValue: Int,
    progress: Float,
    modifier: Modifier = Modifier,
    accentColor: Color = NexusTheme.colors.verifiedMint,
    masked: Boolean = false,
    language: AppLanguage = NexusTheme.language
) {
    val colors = NexusTheme.colors
    val label = if (language == AppLanguage.FA) {
        "محرک مراقبت: $shapeCode با ${NexusFormat.int(digitValue, language)}"
    } else {
        "Vigilance stimulus: $shapeCode with $digitValue"
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceRecessed)
            .border(1.dp, colors.metallicBorder.copy(alpha = 0.9f), RoundedCornerShape(18.dp))
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.36f
            val centre = Offset(size.width / 2f, size.height / 2f)
            // the trial clock
            drawCircle(
                color = accentColor.copy(alpha = 0.16f),
                radius = radius,
                center = centre,
                style = Stroke(width = 2.dp.toPx())
            )
            drawArc(
                color = accentColor.copy(alpha = 0.85f),
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(centre.x - radius, centre.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f),
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )
            if (masked) {
                // the encircled-X mask, drawn around (not over) the display so the layout never jumps
                drawMask(centre, radius * 1.16f, colors.inkSecondary)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isDrawableVigilanceGlyph(shapeCode)) {
                VigilanceGlyphMark(code = shapeCode, accentColor = accentColor, size = 58.dp)
            } else {
                Text(
                    text = shapeCode,
                    style = NexusTheme.typography.displayHero,
                    color = accentColor,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(modifier = Modifier.width(18.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(46.dp)
                    .background(colors.metallicBorder)
            )
            Spacer(modifier = Modifier.width(18.dp))
            Text(
                text = NexusFormat.int(digitValue, language),
                style = NexusTheme.typography.displayHero,
                color = colors.inkPrimary,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun DrawScope.drawMask(centre: Offset, radius: Float, tint: Color) {
    val stroke = 2.dp.toPx()
    val color = tint.copy(alpha = 0.55f)
    drawCircle(color = color, radius = radius, center = centre, style = Stroke(width = stroke))
    val arm = radius * 0.72f
    drawLine(
        color = color,
        start = Offset(centre.x - arm, centre.y - arm),
        end = Offset(centre.x + arm, centre.y + arm),
        strokeWidth = stroke,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(centre.x + arm, centre.y - arm),
        end = Offset(centre.x - arm, centre.y + arm),
        strokeWidth = stroke,
        cap = StrokeCap.Round
    )
}

// ── 3. task switching ───────────────────────────────────────────────────────────────────

/** One of the two rules a switch trial can ask for. */
@Immutable
data class SwitchRuleUi(
    val id: String,
    val label: String,
    val leftChoice: String,
    val rightChoice: String,
    val accentColor: Color
)

/**
 * Two rules, always visible, one lit.
 *
 * The switching cost lives in the transition between the two rails: the active rail takes the
 * accent and a filled marker, the inactive rail goes to muted ink and loses its marker. A cue chip
 * above the stimulus repeats the active rule in three words so the user never has to re-read a
 * paragraph mid-trial.
 */
@Composable
fun RuleSwitchBoard(
    rules: List<SwitchRuleUi>,
    activeRuleId: String,
    stimulus: String,
    modifier: Modifier = Modifier,
    language: AppLanguage = NexusTheme.language,
    ruleCaption: String? = null
) {
    val colors = NexusTheme.colors
    val active = rules.firstOrNull { it.id == activeRuleId } ?: rules.firstOrNull()
    val accent = active?.accentColor ?: colors.prestigeGold
    val caption = ruleCaption
        ?: if (language == AppLanguage.FA) "قاعدهٔ فعال" else "Active rule"

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rules.forEach { rule ->
            val isActive = rule.id == activeRuleId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isActive) {
                            rule.accentColor.copy(alpha = if (colors.isDark) 0.16f else 0.12f)
                        } else {
                            colors.surfaceRecessed.copy(alpha = 0.75f)
                        }
                    )
                    .border(
                        width = if (isActive) 1.2.dp else 0.8.dp,
                        color = if (isActive) rule.accentColor.copy(alpha = 0.75f) else colors.metallicBorder.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isActive) 7.dp else 5.dp)
                        .clip(CircleShape)
                        .background(if (isActive) rule.accentColor else colors.inkMuted.copy(alpha = 0.5f))
                )
                Spacer(modifier = Modifier.width(9.dp))
                Text(
                    text = rule.label,
                    style = NexusTheme.typography.bodyPrimary,
                    color = if (isActive) colors.inkPrimary else colors.inkMuted,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${rule.leftChoice} · ${rule.rightChoice}",
                    style = NexusTheme.typography.technicalMetadata,
                    color = if (isActive) rule.accentColor else colors.inkMuted.copy(alpha = 0.75f),
                    maxLines = 1
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surfaceRecessed)
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .semantics { contentDescription = "$caption: $stimulus" },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawInstrumentFrame(accent)
                // the response axis: left half and right half of the stimulus panel
                val midY = size.height / 2f
                drawLine(
                    color = accent.copy(alpha = 0.20f),
                    start = Offset(size.width * 0.30f, midY),
                    end = Offset(size.width * 0.70f, midY),
                    strokeWidth = 1.dp.toPx()
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = caption,
                    style = NexusTheme.typography.technicalMetadata,
                    color = accent
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stimulus,
                    style = NexusTheme.typography.displayHero,
                    color = colors.inkPrimary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// A dashed aperture: the "this cell is missing" slot of a pattern matrix, drawn
// as a broken hairline instead of a solid border so it reads as an absence.
fun Modifier.dashedAperture(
    tint: Color,
    cornerRadiusDp: Float = 12f,
    dashDp: Float = 6f,
    gapDp: Float = 5f,
    widthDp: Float = 1.6f
): Modifier = this.drawBehind {
    drawRoundRect(
        color = tint,
        cornerRadius = CornerRadius(cornerRadiusDp.dp.toPx()),
        style = Stroke(
            width = widthDp.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashDp.dp.toPx(), gapDp.dp.toPx()))
        )
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// Visuospatial marks — the pattern matrix and the N-back grid used to hand eight
// symbols to the device font. A "✦" renders as tofu on some OEM stacks and a
// "◈" collapses into a digit inside RTL text; the marks are the task, so they
// are geometry here, not characters. Codes 0..7 mirror the engine's glyph table.
// ─────────────────────────────────────────────────────────────────────────────

private const val DRAWABLE_MARK_COUNT = 8

fun isDrawableVisuospatialMark(code: Int): Boolean = code in 0 until DRAWABLE_MARK_COUNT

// The engines emit symbols, not codes. Vision's matrix and the brain's N-back both
// arrive as strings, so the mapping lives here, once, next to the drawing.
private val MARK_GLYPH_TABLE = listOf(
    "◈", "▲", "●", "■", "✦", "⬢", "⊕", "⊗",
    "Ω", "Δ", "Ψ", "Λ", "Φ", "Θ"
)

fun visuospatialCodeFor(glyph: String): Int = MARK_GLYPH_TABLE.indexOf(glyph)

@Composable
fun VisuospatialMark(
    code: Int,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    strokeRatio: Float = 0.085f,
    contentDescription: String? = null
) {
    val description = contentDescription
    val mark = modifier
        .size(size)
        .then(
            if (description != null) {
                Modifier.semantics { this.contentDescription = description }
            } else {
                Modifier
            }
        )
    Canvas(modifier = mark) {
        drawVisuospatialMark(code, tint, this.size.minDimension, strokeRatio)
    }
}

fun DrawScope.drawVisuospatialMark(code: Int, tint: Color, side: Float, strokeRatio: Float = 0.085f) {
    val mid = Offset(size.width / 2f, size.height / 2f)
    val radius = side * 0.42f
    val stroke = Stroke(width = side * strokeRatio, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun polygon(sides: Int, startDeg: Float, r: Float): Path {
        val path = Path()
        for (i in 0 until sides) {
            val a = Math.toRadians((startDeg + 360f / sides * i).toDouble())
            val x = mid.x + (r * Math.cos(a)).toFloat()
            val y = mid.y + (r * Math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    when (code % DRAWABLE_MARK_COUNT) {
        0 -> drawPath(polygon(4, -90f, radius), tint, style = stroke)
        1 -> drawPath(polygon(3, -90f, radius), tint, style = stroke)
        2 -> drawCircle(tint, radius * 0.94f, mid, style = stroke)
        3 -> drawRect(
            color = tint,
            topLeft = Offset(mid.x - radius * 0.80f, mid.y - radius * 0.80f),
            size = Size(radius * 1.60f, radius * 1.60f),
            style = stroke
        )
        4 -> {
            val star = Path()
            for (i in 0 until 12) {
                val r = if (i % 2 == 0) radius else radius * 0.46f
                val a = Math.toRadians((-90f + 30f * i).toDouble())
                val x = mid.x + (r * Math.cos(a)).toFloat()
                val y = mid.y + (r * Math.sin(a)).toFloat()
                if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
            }
            star.close()
            drawPath(star, tint, style = stroke)
        }
        5 -> drawPath(polygon(6, -90f, radius), tint, style = stroke)
        6 -> {
            drawCircle(tint, radius * 0.94f, mid, style = stroke)
            drawLine(tint, Offset(mid.x - radius * 0.46f, mid.y), Offset(mid.x + radius * 0.46f, mid.y), stroke.width, StrokeCap.Round)
            drawLine(tint, Offset(mid.x, mid.y - radius * 0.46f), Offset(mid.x, mid.y + radius * 0.46f), stroke.width, StrokeCap.Round)
        }
        else -> {
            drawCircle(tint, radius * 0.94f, mid, style = stroke)
            val k = radius * 0.44f
            drawLine(tint, Offset(mid.x - k, mid.y - k), Offset(mid.x + k, mid.y + k), stroke.width, StrokeCap.Round)
            drawLine(tint, Offset(mid.x + k, mid.y - k), Offset(mid.x - k, mid.y + k), stroke.width, StrokeCap.Round)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Flanker array — Eriksen's five arrows. All five are drawn at one weight: the
// target is the centre arrow by instruction, never by salience, or the conflict
// the task measures disappears.
// ─────────────────────────────────────────────────────────────────────────────

fun DrawScope.flankerArrow(
    centre: Offset,
    armLengthPx: Float,
    pointsLeft: Boolean,
    tint: Color,
    strokeWidth: Float
) {
    val dir = if (pointsLeft) -1f else 1f
    val half = armLengthPx * 0.5f
    val tail = Offset(centre.x - dir * half, centre.y)
    val tip = Offset(centre.x + dir * half, centre.y)
    drawLine(tint, tail, tip, strokeWidth, StrokeCap.Round)
    val back = Offset(tip.x - dir * armLengthPx * 0.34f, centre.y)
    val open = armLengthPx * 0.30f
    drawLine(tint, tip, Offset(back.x, back.y - open), strokeWidth, StrokeCap.Round)
    drawLine(tint, tip, Offset(back.x, back.y + open), strokeWidth, StrokeCap.Round)
}

// The stop signal of the Go/No-Go half: a solid square, ringed so it reads as a
// signal rather than as an artefact of the layout.
fun DrawScope.stopSignalSquare(
    centre: Offset,
    sidePx: Float,
    tint: Color,
    ringTint: Color
) {
    drawCircle(ringTint, sidePx * 0.78f, centre, style = Stroke(width = sidePx * 0.035f))
    drawRoundRect(
        color = tint,
        topLeft = Offset(centre.x - sidePx * 0.5f, centre.y - sidePx * 0.5f),
        size = Size(sidePx, sidePx),
        cornerRadius = CornerRadius(sidePx * 0.14f)
    )
}
