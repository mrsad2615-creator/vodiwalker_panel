package com.dynova.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Line art printed on a page header, as in the approved web skin. */
enum class DynovaPageArt { ORBIT, WAVE }

@Immutable
data class DynovaPageIdentity(val accent: Color, val art: DynovaPageArt = DynovaPageArt.ORBIT)

/** One accent per group of routes; the header card and every section marker share it. */
object DynovaPageIdentities {
    val Gold = DynovaPageIdentity(Color(0xFFC7A26A))
    val Mint = DynovaPageIdentity(Color(0xFF67C5A2))
    val Violet = DynovaPageIdentity(Color(0xFFB28FF2), DynovaPageArt.WAVE)
    val Sky = DynovaPageIdentity(Color(0xFF7DB1E6), DynovaPageArt.WAVE)
    val Periwinkle = DynovaPageIdentity(Color(0xFF92AEED))
    val Steel = DynovaPageIdentity(Color(0xFFA0B8D2))
}

val LocalDynovaPageIdentity = staticCompositionLocalOf { DynovaPageIdentities.Gold }

/** Linear gradient measured like CSS: degrees clockwise from "to top", reaching the box corners. */
class DynovaAngledBrush(private val degrees: Float, private vararg val stops: Pair<Float, Color>) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val radians = degrees * PI.toFloat() / 180f
        val dx = sin(radians)
        val dy = -cos(radians)
        val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
        val center = size.center
        return LinearGradientShader(
            from = Offset(center.x - dx * half, center.y - dy * half),
            to = Offset(center.x + dx * half, center.y + dy * half),
            colors = stops.map { it.second },
            colorStops = stops.map { it.first }
        )
    }
}

/** Elliptical radial gradient; centre and radii are fractions of the painted box, as in CSS. */
class DynovaEllipticalBrush(
    private val centerX: Float,
    private val centerY: Float,
    private val radiusX: Float,
    private val radiusY: Float,
    private vararg val stops: Pair<Float, Color>
) : ShaderBrush() {
    override fun createShader(size: Size): Shader = RadialGradientShader(
        center = Offset.Zero,
        radius = 100f,
        colors = stops.map { it.second },
        colorStops = stops.map { it.first }
    ).apply {
        setLocalMatrix(android.graphics.Matrix().apply {
            setScale(
                (radiusX * size.width / 100f).coerceAtLeast(0.001f),
                (radiusY * size.height / 100f).coerceAtLeast(0.001f)
            )
            postTranslate(centerX * size.width, centerY * size.height)
        })
    }
}

/**
 * Page title card with the route accent and its line art.
 *
 * The web prints the art at full strength behind long English titles. Here it fades toward the
 * text so the title stays readable at every length.
 */
@Composable
fun DynovaPageHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    identity: DynovaPageIdentity = LocalDynovaPageIdentity.current,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val colors = DynovaTheme.colors
    val isFa = DynovaTheme.isPersian
    val shape = RoundedCornerShape(18.dp)
    val wash = remember(identity) {
        DynovaAngledBrush(116f, 0f to identity.accent.copy(alpha = 0.18f), 0.76f to identity.accent.copy(alpha = 0.024f),
            1f to identity.accent.copy(alpha = 0.024f))
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(wash)
            .border(1.dp, identity.accent.copy(alpha = 0.46f), shape)
    ) {
        PageHeaderArt(identity, Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().heightIn(min = 112.dp).padding(15.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DynovaSpacing.Space12)
            ) {
                if (onBack != null) {
                    GlassIconBubble(
                        icon = if (isFa) DynovaIcons.ChevronRight else DynovaIcons.ChevronLeft,
                        size = DynovaSpacing.Space48,
                        modifier = Modifier
                            .semantics { contentDescription = if (isFa) "بازگشت" else "Back" }
                            .dynovaPressable(onClick = onBack)
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DynovaSpacing.Space4)) {
                    DynovaText(title, Modifier.semantics { heading() },
                        style = DynovaTheme.typography.titleLarge, color = colors.textHeadline)
                    DynovaText(subtitle, style = DynovaTheme.typography.label, color = colors.textSecondary)
                }
                trailing?.invoke()
            }
            Spacer(Modifier.height(DynovaSpacing.Space12))
            DynovaDivider()
        }
    }
}

@Composable
private fun PageHeaderArt(identity: DynovaPageIdentity, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier.graphicsLayer { alpha = 0.68f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithCache {
            val boxW = size.width * 0.57f
            val left = if (rtl) 0f else size.width - boxW
            val fit = min(boxW / 240f, size.height / 128f)
            val originX = left + (boxW - 240f * fit) / 2f
            val originY = (size.height - 128f * fit) / 2f
            // Text starts on the opposite side, so that is where the lines recede.
            val fade = Brush.horizontalGradient(
                0f to Color.Black.copy(alpha = 0.22f), 0.42f to Color.Black.copy(alpha = 0.45f), 0.62f to Color.Black, 1f to Color.Black,
                startX = if (rtl) boxW else left,
                endX = if (rtl) 0f else size.width
            )
            onDrawBehind {
                withTransform({
                    translate(originX, originY)
                    scale(fit, fit, pivot = Offset.Zero)
                }) {
                    if (identity.art == DynovaPageArt.WAVE) drawWaveArt(identity.accent) else drawOrbitArt(identity.accent)
                }
                drawRect(fade, blendMode = BlendMode.DstIn)
            }
        })
}

private fun DrawScope.drawOrbitArt(ink: Color) {
    val center = Offset(145f, 64f)
    val line = Stroke(1f)
    rotate(-25f, center) { drawOval(ink, Offset(74f, 38f), Size(142f, 52f), alpha = 0.58f, style = line) }
    rotate(33f, center) { drawOval(ink, Offset(90f, 21f), Size(110f, 86f), alpha = 0.36f, style = line) }
    drawCircle(ink, 34f, center, style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 5f))))
    drawCircle(ink, 21f, center, alpha = 0.55f, style = line)
    fun tick(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(ink, Offset(x1, y1), Offset(x2, y2), 1f, alpha = 0.45f)
    tick(145f, 48f, 145f, 80f); tick(129f, 64f, 161f, 64f); tick(62f, 64f, 94f, 64f); tick(198f, 64f, 230f, 64f)
    drawCircle(ink, 4.5f, center)
    drawCircle(ink, 5.5f, Offset(93f, 89f))
}

private val WaveBars = listOf(
    61f to 67f, 56f to 72f, 50f to 78f, 45f to 83f, 35f to 93f, 20f to 108f, 42f to 86f, 49f to 79f,
    33f to 95f, 47f to 81f, 56f to 72f, 52f to 76f, 60f to 68f
)

private fun DrawScope.drawWaveArt(ink: Color) {
    fun rule(x1: Float, x2: Float, y: Float) = drawLine(ink, Offset(x1, y), Offset(x2, y), 1f, StrokeCap.Round, alpha = 0.25f)
    rule(35f, 225f, 64f); rule(50f, 210f, 42f); rule(50f, 210f, 86f)
    WaveBars.forEachIndexed { index, (top, bottom) ->
        val x = 53f + 12f * index
        drawLine(ink, Offset(x, top), Offset(x, bottom), 2f, StrokeCap.Round)
    }
    drawCircle(ink, 51f, Offset(113f, 64f), alpha = 0.5f,
        style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 5f))))
}

/** Trailing chevron of a row that opens another page. */
@Composable
fun DynovaRowChevron(modifier: Modifier = Modifier) {
    val colors = DynovaTheme.colors
    Box(modifier.size(24.dp).clip(CircleShape).background(colors.textHeadline.copy(alpha = 0.043f)),
        contentAlignment = Alignment.Center) {
        DynovaIcon(if (DynovaTheme.isPersian) DynovaIcons.ChevronLeft else DynovaIcons.ChevronRight,
            contentDescription = null, size = 14.dp, tint = colors.iconInactive)
    }
}

/** Small tinted value or status tag, optionally with a leading dot. */
@Composable
fun DynovaTag(text: String, accent: Color, modifier: Modifier = Modifier, dot: Boolean = false) {
    val colors = DynovaTheme.colors
    val ink = if (colors.isLight) colors.textHeadline else accent
    val shape = RoundedCornerShape(8.dp)
    Row(modifier.clip(shape).background(accent.copy(alpha = 0.15f)).border(1.dp, accent.copy(alpha = 0.36f), shape)
        .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot) Box(Modifier.size(5.dp).clip(CircleShape).background(ink))
        DynovaText(text, style = DynovaTheme.typography.captionTabular.copy(fontFamily = DynovaTheme.typography.primaryFamily),
            color = ink, maxLines = 1)
    }
}

/** Opening card of a detail page: washed with the route accent, rimmed with the state colour. */
@Composable
fun DynovaHeroPanel(
    modifier: Modifier = Modifier,
    rim: Color = LocalDynovaPageIdentity.current.accent,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val accent = LocalDynovaPageIdentity.current.accent
    val shape = RoundedCornerShape(24.dp)
    val wash = remember(accent) {
        DynovaAngledBrush(150f, 0f to accent.copy(alpha = 0.15f), 0.64f to accent.copy(alpha = 0f), 1f to accent.copy(alpha = 0f))
    }
    Column(modifier.fillMaxWidth().clip(shape).background(wash)
        .border(1.dp, Brush.verticalGradient(listOf(rim.copy(alpha = 0.34f), rim.copy(alpha = 0.20f))), shape)
        .padding(19.dp), content = content)
}

/** Flat tinted square that names a hero panel. */
@Composable
fun DynovaIconWell(icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
        DynovaIcon(icon, contentDescription = null, size = 20.dp, tint = if (DynovaTheme.colors.isLight) DynovaTheme.colors.textHeadline else accent)
    }
}

/** Thin level bar that ends in the accent colour. */
@Composable
fun DynovaLevelBar(fraction: Float, accent: Color, modifier: Modifier = Modifier) {
    val track = DynovaTheme.colors.textSecondary.copy(alpha = 0.14f)
    val shape = RoundedCornerShape(99.dp)
    Box(modifier.fillMaxWidth().height(4.dp).clip(shape).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp).clip(shape)
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.72f), accent))))
    }
}
