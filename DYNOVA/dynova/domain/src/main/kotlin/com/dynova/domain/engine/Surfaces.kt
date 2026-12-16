package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Surfaces: elevation, blur, and the arithmetic behind glass.
 *
 * The app's glass is a gradient with two stops and a 1 dp border. It looks like glass
 * because the designer was careful, and it behaves like a flat panel because nothing about
 * it is computed. Real glass has four properties that all have numbers:
 *
 *  * **Elevation** — how far above the surface beneath it the pane sits. That decides the
 *    shadow's blur, spread and offset, and those three are not independent.
 *  * **Opacity** — a pane at rest and a pane picked up are the same pane; the difference is
 *    how much of what is behind it shows through, and how sharp that showing-through is.
 *  * **Backdrop blur** — the amount by which what is behind is defocused. A pane that
 *    blurs its content by zero is translucent plastic, not glass.
 *  * **The rim** — an edge catches light from a direction. A 1 dp hairline at uniform alpha
 *    is a stroke, not a rim: the real one is brighter where the light is.
 *
 * Everything here is arithmetic on those four, so a glass surface is a function of its
 * elevation and the light rather than a hand-drawn gradient.
 */
object Surfaces {

    // ---- elevation ---------------------------------------------------------------------

    /**
     * The elevations the interface uses.
     *
     * A fixed ladder rather than arbitrary dp values, because the relationship between
     * levels is what reads as depth; a random 6 dp shadow next to a random 14 dp one reads
     * as a mistake rather than as hierarchy.
     */
    enum class Elevation(val dp: Float) {
        /** Flat on the surface, with a hairline instead of a shadow. */
        FLAT(0f),

        /** A card at rest. */
        RESTING(1f),

        /** A card that is being interacted with. */
        RAISED(3f),

        /** A floating control. */
        FLOATING(6f),

        /** A sheet. */
        SHEET(12f),

        /** A dialog, above everything. */
        DIALOG(24f)
    }

    /** The parameters of one shadow at one elevation, for one light direction. */
    data class Shadow(
        val blurDp: Float,
        val spreadDp: Float,
        val offsetXDp: Float,
        val offsetYDp: Float,
        val alpha: Float
    ) {
        /** How far past its own bounds the shadow reaches. */
        val extentDp: Float get() = max(blurDp, abs(offsetXDp)) + max(blurDp, abs(offsetYDp)) + spreadDp

        /**
         * Whether the shadow is strong enough to read.
         *
         * Below an alpha of about 0.04 a shadow is invisible on a phone panel in daylight,
         * whatever its blur, which is how an elevation ladder ends up with levels that do
         * not differ.
         */
        val isVisible: Boolean get() = alpha >= 0.04f && blurDp > 0f
    }

    /**
     * The default light: above and slightly behind the viewer.
     *
     * Shared by every surface because two surfaces lit from different directions read as
     * two different scenes. Angles are measured clockwise from straight down, so -60 is
     * up-and-right.
     */
    const val LIGHT_ANGLE_DEGREES = -60f

    /**
     * The shadow for an elevation.
     *
     * Blur grows super-linearly with elevation — a 2 dp shadow is barely different from a
     * 1 dp one, while a 24 dp shadow has to be far softer than 12 — and alpha grows more
     * slowly, because a high shadow is soft rather than dark.
     */
    fun shadowFor(
        elevation: Elevation,
        lightAngleDegrees: Float = LIGHT_ANGLE_DEGREES,
        scale: Float = 1f
    ): Shadow {
        if (elevation == Elevation.FLAT) return Shadow(0f, 0f, 0f, 0f, 0f)
        val e = elevation.dp
        val blur = 2f + e.pow(1.35f) * 0.42f
        val spread = -(e * 0.06f) - 0.5f
        val distance = e * 0.42f
        val radians = Math.toRadians(lightAngleDegrees.toDouble())
        val offsetX = (cos(radians) * distance).toFloat()
        val offsetY = (sin(radians) * distance).toFloat() * -1f
        val alpha = (0.035f + e * 0.0105f).coerceAtMost(0.22f)
        return Shadow(blur * scale, spread * scale, offsetX * scale, offsetY * scale, alpha)
    }

    /**
     * A two-layer shadow, which is what real elevation looks like.
     *
     * One shadow cannot do both jobs: the contact shadow is tight and dark and says the
     * object is touching, while the ambient shadow is broad and faint and says the object is
     * above. Using one layer gives either a hard edge or a floating nothing.
     */
    fun layeredShadow(elevation: Elevation, scale: Float = 1f): Pair<Shadow, Shadow> {
        val contact = shadowFor(elevation, LIGHT_ANGLE_DEGREES, scale)
        val ambientBlur = contact.blurDp * 2.4f
        val ambient = Shadow(
            blurDp = ambientBlur,
            spreadDp = contact.spreadDp * 2f,
            offsetXDp = 0f,
            offsetYDp = contact.offsetYDp * 0.5f,
            alpha = contact.alpha * 0.45f
        )
        return contact to ambient
    }

    // ---- blur --------------------------------------------------------------------------

    /**
     * The blur radius that corresponds to a visual "amount".
     *
     * Blur is specified as a radius, but the perceived softness is closer to its square
     * root, which is why a linear slider over radius feels wrong at the top and useless at
     * the bottom. This maps a `0..1` amount onto a radius with the right feel.
     */
    fun blurRadiusFor(amount: Float, maximumRadiusDp: Float = 32f): Float {
        val a = amount.coerceIn(0f, 1f)
        return (a * a * maximumRadiusDp)
    }

    /**
     * The approximate cost of a blur, in arbitrary units, for deciding whether to run it.
     *
     * A blur is separable and therefore linear in radius rather than quadratic, but it is
     * still the most expensive thing on a screen: a 32 dp blur across a full-width pane
     * costs more than everything else in the frame combined.
     */
    fun blurCost(radiusDp: Float, areaDp2: Float): Float {
        if (radiusDp <= 0f || areaDp2 <= 0f) return 0f
        // two passes over the area, each touching 2r + 1 samples
        return areaDp2 * (2f * radiusDp + 1f) * 2f
    }

    /**
     * The blur radius a battery-saving profile should use, given a requested one.
     *
     * Battery saver reduces the radius rather than removing the blur, because a glass pane
     * with no blur is not glass — it is a translucent rectangle, which is a different design.
     */
    fun saverBlur(radiusDp: Float, factor: Float = 0.4f): Float =
        (radiusDp * factor.coerceIn(0f, 1f)).coerceAtLeast(0f)

    // ---- glass -------------------------------------------------------------------------

    /** How transparent a pane is, and how much it blurs what is behind it. */
    data class Glass(
        /** The pane's own fill opacity, `0..1`. */
        val opacity: Float,
        /** The backdrop blur radius in dp. */
        val backdropBlurDp: Float,
        /** The rim's alpha at its brightest point. */
        val rimAlpha: Float,
        /** The specular highlight's alpha. */
        val specularAlpha: Float,
        /** How far the rim's bright point has travelled from the light, `0..1`. */
        val rimPhase: Float
    ) {
        init {
            require(opacity in 0f..1f) { "opacity must be 0..1, was $opacity" }
            require(rimAlpha in 0f..1f) { "rimAlpha must be 0..1, was $rimAlpha" }
        }

        /** Whether this pane is actually translucent. */
        val isTranslucent: Boolean get() = opacity < 0.99f

        /** Whether this pane actually blurs what is behind it. */
        val isFrosted: Boolean get() = backdropBlurDp > 0.5f
    }

    /**
     * The glass for an elevation.
     *
     * Higher panes are more opaque *and* more frosted, which is the opposite of what a naive
     * "more glassy = more transparent" rule gives. A dialog that is 40 % opaque and heavily
     * blurred is unreadable; a card at rest that is 95 % opaque is a solid panel. The
     * relationship that holds is that elevation increases both, because elevation means the
     * pane is closer to the viewer and away from what is behind it.
     */
    fun glassFor(elevation: Elevation, reduceMotion: Boolean = false, saver: Boolean = false): Glass {
        val e = elevation.dp
        val opacity = (0.82f + e * 0.006f).coerceAtMost(0.97f)
        val blur = (6f + e * 0.9f).coerceAtMost(28f)
        val rim = (0.22f + e * 0.004f).coerceAtMost(0.34f)
        val specular = (1.05f + e * 0.006f).coerceAtMost(1.25f)
        return Glass(
            opacity = opacity,
            backdropBlurDp = if (saver) saverBlur(blur) else blur,
            rimAlpha = rim,
            specularAlpha = specular,
            rimPhase = 0f
        )
    }

    /**
     * The rim's alpha at a given angle around the pane.
     *
     * A rim is not a uniform stroke: it is brightest where the surface curves toward the
     * light and falls to almost nothing on the far side. This is the function that makes the
     * difference between a stroke and a glass edge, and it is one cosine.
     */
    fun rimAlphaAt(
        angleRadians: Float,
        lightAngleDegrees: Float = LIGHT_ANGLE_DEGREES,
        peakAlpha: Float = 0.3f,
        floorAlpha: Float = 0.04f
    ): Float {
        val light = Math.toRadians(lightAngleDegrees.toDouble()).toFloat()
        val delta = angleRadians - light
        // half-cosine: 1 at the light, 0 opposite, and never negative
        val lobe = (cos(delta) + 1f) / 2f
        return floorAlpha + (peakAlpha - floorAlpha) * lobe
    }

    /**
     * The specular highlight's position along a pane, `0..1`.
     *
     * A highlight that sits exactly at the light's angle looks like a decal; shifting it
     * slightly toward the pane's centre is what real glass does, because the pane's
     * curvature refracts before it reflects.
     */
    fun specularPosition(paneWidth: Float, paneHeight: Float, lightAngleDegrees: Float = LIGHT_ANGLE_DEGREES): Pair<Float, Float> {
        if (paneWidth <= 0f || paneHeight <= 0f) return 0f to 0f
        val radians = Math.toRadians(lightAngleDegrees.toDouble())
        val x = (0.5f + (cos(radians) * 0.28f).toFloat()).coerceIn(0.06f, 0.94f)
        val y = (0.5f + (sin(radians) * 0.28f).toFloat() * -1f).coerceIn(0.06f, 0.94f)
        return x to y
    }

    /**
     * How a pane's fill should be blended with what is behind it.
     *
     * The fill is not a flat colour: a glass pane picks up the colour of what it hides, which
     * is why the same pane over a photo and over a document looks different and both look
     * right. This returns the mix weight of the pane's own colour.
     */
    fun fillWeight(opacity: Float, backdropBlurDp: Float): Float {
        // a heavily blurred backdrop contributes less detail, so the pane's own colour can
        // carry more of the result without looking like a flat rectangle
        val blurContribution = (backdropBlurDp / 40f).coerceIn(0f, 0.35f)
        return (opacity + blurContribution).coerceIn(0f, 1f)
    }

    /**
     * The amount by which a pane's edge should darken the surface beneath it.
     *
     * Glass has thickness, and its edge casts a very tight, very faint shadow onto what it
     * covers. It is the detail that makes a pane look like it is sitting on the content
     * rather than pasted over it.
     */
    fun edgeDarkening(paneOpacity: Float, thicknessDp: Float = 1f): Float {
        if (thicknessDp <= 0f) return 0f
        return (paneOpacity * thicknessDp * 0.08f).coerceIn(0f, 0.12f)
    }

    // ---- the capsule's two faces -------------------------------------------------------

    /**
     * The blend between a capsule's dark and light faces.
     *
     * The island is drawn on a dark theme and a light theme with the same code, and the
     * only difference between the two renderings is this number: how much of the light face
     * to use. Deriving it from the theme's own background luminance rather than switching on
     * an enum is what stops a fifth theme from needing a fifth branch.
     */
    fun faceBlendFor(backgroundLuminance: Double): Float =
        Easing.smoothstep((backgroundLuminance - 0.08).toFloat() / 0.42f)

    /**
     * The optic edge of a capsule: the thin bright line along the top that reads as the
     * glass's own thickness.
     */
    fun opticEdgeWidthDp(capsuleHeightDp: Float): Float =
        (capsuleHeightDp * 0.02f).coerceIn(0.5f, 1.5f)

    /**
     * The falloff of the capsule's inner shadow, which is what makes it look concave.
     *
     * A single gradient cannot do this: the falloff is steeper at the edge and flattens
     * toward the middle, which is a power curve rather than a line.
     */
    fun innerShadowFalloff(distanceFromEdge01: Float, power: Float = 2.2f): Float {
        // With a power above 1 this sits *below* linear from the first step, which is the
        // concavity: the shadow is deepest at the edge and falls away quickly rather than
        // fading evenly across the whole pane. A linear ramp reads as a flat tint of the
        // corner, which is what a glass pane must not look like.
        val d = distanceFromEdge01.coerceIn(0f, 1f)
        return (1f - d).pow(power)
    }

    /**
     * The offset a parallax layer should take, given the pointer's position.
     *
     * Depth in a glass interface is only convincing if the layers move at different rates.
     * The rates have to differ by enough to be visible and not enough to break the
     * registration between a control and its own shadow.
     */
    fun parallaxOffset(pointerX01: Float, pointerY01: Float, depth: Float, amplitudeDp: Float = 6f): Pair<Float, Float> {
        val d = depth.coerceIn(0f, 1f)
        val x = ((pointerX01 - 0.5f) * 2f) * amplitudeDp * d
        val y = ((pointerY01 - 0.5f) * 2f) * amplitudeDp * d
        return x to y
    }

    /**
     * The radius inside which a touch is considered to be on a rounded pane.
     *
     * Hit-testing a rounded rectangle as a rectangle means the corners of a capsule are
     * tappable outside its visible shape, which is a real bug and an easy one to fix once
     * the corner radius is known.
     */
    fun containsPoint(
        pointX: Float, pointY: Float,
        left: Float, top: Float, right: Float, bottom: Float,
        cornerRadius: Float
    ): Boolean {
        if (pointX < left || pointX > right || pointY < top || pointY > bottom) return false
        val r = min(cornerRadius, min(right - left, bottom - top) / 2f)
        if (r <= 0f) return true
        // distance from the nearest corner's centre, only for points in a corner region
        val cx = when {
            pointX < left + r -> left + r
            pointX > right - r -> right - r
            else -> pointX
        }
        val cy = when {
            pointY < top + r -> top + r
            pointY > bottom - r -> bottom - r
            else -> pointY
        }
        val dx = pointX - cx
        val dy = pointY - cy
        return sqrt(dx * dx + dy * dy) <= r
    }

    /**
     * The area of a rounded rectangle, which is what a blur cost is proportional to.
     */
    fun areaOf(left: Float, top: Float, right: Float, bottom: Float, cornerRadius: Float): Float {
        val w = max(0f, right - left)
        val h = max(0f, bottom - top)
        val r = min(cornerRadius, min(w, h) / 2f)
        return w * h - (4f - kotlin.math.PI.toFloat()) * r * r
    }

    /**
     * Whether a pane's content fits inside its rounded corners.
     *
     * A child at the corner of a capsule needs an inset of `r(1 - 1/√2)` to stay inside the
     * curve — the number nobody computes and everybody approximates with the radius itself.
     */
    fun cornerInsetFor(cornerRadius: Float): Float =
        if (cornerRadius <= 0f) 0f else cornerRadius * (1f - 1f / sqrt(2f))

    /**
     * The inset a child needs at a given point on a rounded pane.
     *
     * Zero in the middle of an edge, [cornerInsetFor] at a corner, and a smooth interpolation
     * between them, so a grid of tiles inside a capsule all sit correctly rather than only
     * the two at the corners.
     */
    fun insetAt(
        x01: Float, y01: Float, cornerRadius: Float, edgeLengthDp: Float
    ): Float {
        if (cornerRadius <= 0f || edgeLengthDp <= 0f) return 0f
        // Distance from the nearest *corner*, which is not the same as the smallest
        // normalised edge distance: the middle of the top edge of a 200 by 120 pane is 20 dp
        // from both top corners, not 20 dp from a side. Using min(x, 1-x, y, 1-y) gave the
        // right answer for a square pane and the wrong one for every other shape — it read
        // "close to an edge" as "close to a corner".
        val nearestCornerX = if (x01 < 0.5f) x01 else 1f - x01
        val nearestCornerY = if (y01 < 0.5f) y01 else 1f - y01
        val fromCorner = sqrt(
            (nearestCornerX * edgeLengthDp).let { it * it } +
                (nearestCornerY * edgeLengthDp).let { it * it }
        )
        if (fromCorner >= cornerRadius) return 0f
        val t = 1f - fromCorner / cornerRadius
        return cornerInsetFor(cornerRadius) * Easing.smoothstep(t)
    }

    /**
     * The apparent colour of a pane, given its own fill and what is behind it.
     *
     * Not a full compositing implementation — the renderer does that — but the one number
     * that decides whether a pane is readable: the resulting luminance.
     */
    fun compositedLuminance(paneColour: Int, behindColour: Int, opacity: Float): Double {
        val a = opacity.coerceIn(0f, 1f)
        val mixed = ColorSpaces.mix(behindColour, paneColour, a, ColorSpaces.Space.OKLAB)
        return ContrastAudit.luminance(mixed)
    }
}
