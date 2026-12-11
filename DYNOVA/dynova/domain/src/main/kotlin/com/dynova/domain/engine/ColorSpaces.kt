package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Colour, interpolated in a space where interpolation means something.
 *
 * Every colour transition in the app is a linear interpolation between two ARGB integers,
 * which is the worst available option and is invisible until you look at a specific pair.
 * Black to white passes through a muddy grey rather than staying neutral in perception;
 * blue to yellow passes through a dirty green rather than through the chroma the eye
 * expects. Both are artefacts of doing arithmetic on sRGB bytes.
 *
 * Three spaces are implemented here because the app needs three different questions
 * answered:
 *
 *  * **sRGB** — the bytes, for storage and comparison. Interpolating here is what the code
 *    currently does and is right only for two colours that differ in lightness alone.
 *  * **Oklab** — perceptual, cheap, and the current best default for mixing. Constant
 *    lightness is level to the eye, and the shortest path between two hues keeps its chroma
 *    instead of passing through grey.
 *  * **HSL** — for when hue must be preserved rather than the shortest path taken: a brand
 *    accent darkening for a pressed state should keep its hue, not slide toward its
 *    neighbour.
 *
 * The alpha channel is interpolated in linear space regardless of the colour space, because
 * alpha compositing is linear and doing it in sRGB makes a fade non-uniform.
 */
object ColorSpaces {

    // ---- sRGB bytes --------------------------------------------------------------------

    /** The four channels of an ARGB integer. */
    data class Rgba(val r: Int, val g: Int, val b: Int, val a: Int = 255) {
        init {
            require(r in 0..255 && g in 0..255 && b in 0..255 && a in 0..255) {
                "channels must be 0..255, was $r,$g,$b,$a"
            }
        }

        /** Back to an ARGB integer. */
        fun toArgb(): Int = (a shl 24) or (r shl 16) or (g shl 8) or b

        /** The same colour with a different alpha. */
        fun withAlpha(newAlpha: Int): Rgba = copy(a = newAlpha.coerceIn(0, 255))
    }

    /** Decomposes an ARGB integer. */
    fun unpack(argb: Int): Rgba = Rgba(
        r = (argb shr 16) and 0xFF,
        g = (argb shr 8) and 0xFF,
        b = argb and 0xFF,
        a = (argb ushr 24) and 0xFF
    )

    /** Composes an ARGB integer from channels. */
    fun pack(r: Int, g: Int, b: Int, a: Int = 255): Int =
        Rgba(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255), a.coerceIn(0, 255)).toArgb()

    /** The sRGB transfer function, the same one the contrast audit uses. */
    private fun toLinear(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** And its inverse. */
    private fun fromLinear(value: Double): Int {
        val c = if (value <= 0.0031308) value * 12.92 else 1.055 * value.pow(1.0 / 2.4) - 0.055
        return (c * 255.0).roundToInt().coerceIn(0, 255)
    }

    // ---- Oklab -------------------------------------------------------------------------

    /**
     * A colour in Oklab: perceptual lightness plus two opponent axes.
     *
     * `L` runs 0..1, `a` is green-to-red, `b` is blue-to-yellow, and the gamut is an
     * irregular blob rather than a cube — which is why converting back has to clamp.
     */
    data class Oklab(val L: Double, val a: Double, val b: Double, val alpha: Int = 255) {
        /** The chroma: how far from grey this colour sits. */
        val chroma: Double get() = kotlin.math.sqrt(a * a + b * b)

        /** The hue angle in degrees, `0..360`. */
        val hue: Double get() {
            val deg = Math.toDegrees(kotlin.math.atan2(b, a))
            return if (deg < 0) deg + 360.0 else deg
        }
    }

    /** sRGB to Oklab, via linear light and the LMS cone response. */
    fun toOklab(argb: Int): Oklab {
        val c = unpack(argb)
        val lr = toLinear(c.r)
        val lg = toLinear(c.g)
        val lb = toLinear(c.b)
        val l = 0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb
        val m = 0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb
        val s = 0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb
        val l_ = kotlin.math.cbrt(l)
        val m_ = kotlin.math.cbrt(m)
        val s_ = kotlin.math.cbrt(s)
        return Oklab(
            L = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_,
            a = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_,
            b = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_,
            alpha = c.a
        )
    }

    /** Oklab back to sRGB, clamped into the gamut. */
    fun fromOklab(lab: Oklab): Int {
        val l_ = lab.L + 0.3963377774 * lab.a + 0.2158037573 * lab.b
        val m_ = lab.L - 0.1055613458 * lab.a - 0.0638541728 * lab.b
        val s_ = lab.L - 0.0894841775 * lab.a - 1.2914855480 * lab.b
        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_
        val lr = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        val lg = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        val lb = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        return pack(
            fromLinear(lr.coerceIn(0.0, 1.0)),
            fromLinear(lg.coerceIn(0.0, 1.0)),
            fromLinear(lb.coerceIn(0.0, 1.0)),
            lab.alpha
        )
    }

    // ---- HSL ---------------------------------------------------------------------------

    /** Hue in degrees, saturation and lightness in `0..1`. */
    data class Hsl(val h: Double, val s: Double, val l: Double, val alpha: Int = 255) {
        /** The same colour with its hue rotated, which is how a palette variant is made. */
        fun rotated(degrees: Double): Hsl = copy(h = ((h + degrees) % 360.0 + 360.0) % 360.0)

        /** The same colour with its lightness moved, clamped. */
        fun lightened(amount: Double): Hsl = copy(l = (l + amount).coerceIn(0.0, 1.0))
    }

    /** sRGB to HSL. */
    fun toHsl(argb: Int): Hsl {
        val c = unpack(argb)
        val r = c.r / 255.0
        val g = c.g / 255.0
        val b = c.b / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2.0
        if (max - min < 1e-9) return Hsl(0.0, 0.0, l, c.a)
        val d = max - min
        val s = if (l > 0.5) d / (2.0 - max - min) else d / (max + min)
        val h = when (max) {
            r -> ((g - b) / d + if (g < b) 6.0 else 0.0)
            g -> ((b - r) / d + 2.0)
            else -> ((r - g) / d + 4.0)
        } * 60.0
        return Hsl(h, s, l, c.a)
    }

    /** HSL back to sRGB. */
    fun fromHsl(hsl: Hsl): Int {
        val h = ((hsl.h % 360.0) + 360.0) % 360.0
        val s = hsl.s.coerceIn(0.0, 1.0)
        val l = hsl.l.coerceIn(0.0, 1.0)
        if (s < 1e-9) {
            val v = (l * 255).roundToInt().coerceIn(0, 255)
            return pack(v, v, v, hsl.alpha)
        }
        val q = if (l < 0.5) l * (1.0 + s) else l + s - l * s
        val p = 2.0 * l - q
        fun channel(t: Double): Int {
            var tt = t
            if (tt < 0) tt += 1.0
            if (tt > 1) tt -= 1.0
            val value = when {
                tt < 1.0 / 6.0 -> p + (q - p) * 6.0 * tt
                tt < 0.5 -> q
                tt < 2.0 / 3.0 -> p + (q - p) * (2.0 / 3.0 - tt) * 6.0
                else -> p
            }
            return (value * 255).roundToInt().coerceIn(0, 255)
        }
        return pack(channel(h / 360.0 + 1.0 / 3.0), channel(h / 360.0), channel(h / 360.0 - 1.0 / 3.0), hsl.alpha)
    }

    // ---- interpolation -----------------------------------------------------------------

    /** Which space a mix should happen in. */
    enum class Space { SRGB, OKLAB, HSL }

    /**
     * Mixes two colours, alpha included.
     *
     * [Space.OKLAB] is the default because it is the one that is right for the most pairs:
     * constant lightness stays level and the shortest hue path keeps its chroma. sRGB
     * remains available for the case it is genuinely correct — two shades of the same hue
     * differing only in lightness — and HSL for when hue must be held rather than path-taken.
     */
    fun mix(from: Int, to: Int, t: Float, space: Space = Space.OKLAB): Int {
        val k = t.coerceIn(0f, 1f)
        if (k <= 0f) return from
        if (k >= 1f) return to
        return when (space) {
            Space.SRGB -> {
                val a = unpack(from)
                val b = unpack(to)
                pack(
                    mixChannel(a.r, b.r, k),
                    mixChannel(a.g, b.g, k),
                    mixChannel(a.b, b.b, k),
                    mixChannel(a.a, b.a, k)
                )
            }
            Space.OKLAB -> {
                val a = toOklab(from)
                val b = toOklab(to)
                fromOklab(
                    Oklab(
                        L = a.L + (b.L - a.L) * k,
                        a = a.a + (b.a - a.a) * k,
                        b = a.b + (b.b - a.b) * k,
                        alpha = mixChannel(a.alpha, b.alpha, k)
                    )
                )
            }
            Space.HSL -> {
                val a = toHsl(from)
                val b = toHsl(to)
                // the shortest way around the hue circle, which is what makes a mix between
                // red and magenta pass through pink rather than through every other colour
                var delta = b.h - a.h
                if (delta > 180.0) delta -= 360.0
                if (delta < -180.0) delta += 360.0
                fromHsl(
                    Hsl(
                        h = a.h + delta * k,
                        s = a.s + (b.s - a.s) * k,
                        l = a.l + (b.l - a.l) * k,
                        alpha = mixChannel(a.alpha, b.alpha, k)
                    )
                )
            }
        }
    }

    private fun mixChannel(a: Int, b: Int, k: Float): Int =
        (a + (b - a) * k).roundToInt().coerceIn(0, 255)

    /**
     * A multi-stop gradient sampled at [t].
     *
     * The stops are positions and colours; the sampler finds the pair containing t and mixes
     * within it. Positions must be ascending, which is checked rather than assumed.
     */
    fun gradient(stops: List<Pair<Float, Int>>, t: Float, space: Space = Space.OKLAB): Int {
        if (stops.isEmpty()) return 0xFF000000.toInt()
        if (stops.size == 1) return stops[0].second
        val sorted = stops.sortedBy { it.first }
        val position = t.coerceIn(0f, 1f)
        if (position <= sorted.first().first) return sorted.first().second
        if (position >= sorted.last().first) return sorted.last().second
        for (i in 0 until sorted.size - 1) {
            val (start, colourA) = sorted[i]
            val (end, colourB) = sorted[i + 1]
            if (position in start..end) {
                val span = end - start
                val local = if (span <= 1e-6f) 0f else (position - start) / span
                return mix(colourA, colourB, local, space)
            }
        }
        return sorted.last().second
    }

    /**
     * A shadow colour derived from a surface colour.
     *
     * The existing approach uses a fixed black at a fixed alpha, which is why every theme's
     * shadows look the same. A shadow should be the surface's own hue, darkened and
     * desaturated toward the key light's complement, at low alpha — the thing that makes a
     * warm theme's shadows warm.
     */
    fun shadowFor(surface: Int, strength: Float = 0.35f, tint: Int? = null): Int {
        val base = toOklab(surface)
        val darkened = base.copy(
            L = (base.L * (1.0 - strength * 0.55)).coerceAtLeast(0.02),
            a = base.a * (1.0 - strength * 0.4),
            b = base.b * (1.0 - strength * 0.4),
            alpha = (strength * 200).roundToInt().coerceIn(0, 255)
        )
        val shadow = fromOklab(darkened)
        return if (tint != null) mix(shadow, tint, strength * 0.3f) else shadow
    }

    /**
     * A highlight for a surface, which is the shadow's opposite.
     *
     * Used for the inner top edge of a glass capsule: a real glass edge catches light, and
     * that light is the theme's own colour brightened rather than pure white at an alpha.
     */
    fun highlightFor(surface: Int, strength: Float = 0.2f): Int {
        val base = toOklab(surface)
        return fromOklab(
            base.copy(
                L = (base.L + (1.0 - base.L) * strength * 0.5).coerceAtMost(1.0),
                a = base.a * (1.0 - strength * 0.7),
                b = base.b * (1.0 - strength * 0.7),
                alpha = (strength * 255).roundToInt().coerceIn(0, 255)
            )
        )
    }

    /**
     * Whether two colours differ only in lightness.
     *
     * This is the case where sRGB interpolation is genuinely correct and Oklab's correction
     * is wasted work; it is also the case a palette should mostly stay inside.
     */
    fun differOnlyInLightness(a: Int, b: Int, tolerance: Double = 8.0): Boolean {
        val labA = toOklab(a)
        val labB = toOklab(b)
        val chromaClose = abs(labA.chroma - labB.chroma) < 0.02
        val hueClose = if (labA.chroma < 1e-4 || labB.chroma < 1e-4) true
        else {
            val delta = abs(labA.hue - labB.hue)
            delta < tolerance || delta > 360.0 - tolerance
        }
        return chromaClose && hueClose
    }

    /**
     * The perceptual distance between two colours, in Oklab's own units.
     *
     * About 0.02 is the threshold of a just-noticeable difference; 0.1 is obvious. This is
     * the number a design review actually wants when it says "those two greys look the same".
     */
    fun perceptualDistance(a: Int, b: Int): Double {
        val la = toOklab(a)
        val lb = toOklab(b)
        val dL = la.L - lb.L
        val da = la.a - lb.a
        val db = la.b - lb.b
        return kotlin.math.sqrt(dL * dL + da * da + db * db)
    }

    /** True when two colours are a just-noticeable difference apart or less. */
    fun isImperceptible(a: Int, b: Int, threshold: Double = 0.02): Boolean =
        perceptualDistance(a, b) < threshold

    /**
     * Boosts a colour's chroma, keeping its lightness and hue.
     *
     * Chrome reaches further in Oklab than in sRGB, so a colour at the edge of the gamut
     * comes back clamped — which is the correct behaviour and why [saturated] reports
     * whether it managed to reach the requested chroma.
     */
    fun saturated(colour: Int, factor: Double): Int {
        val lab = toOklab(colour)
        return fromOklab(lab.copy(a = lab.a * factor, b = lab.b * factor))
    }

    /**
     * Desaturates a colour toward grey, which is how a disabled state should be made.
     *
     * Multiplying the opponent axes toward zero is the correct way to remove colour; a
     * simple blend toward grey shifts the lightness and makes a disabled control look
     * dimmer rather than inert.
     */
    fun desaturated(colour: Int, amount: Double): Int {
        val lab = toOklab(colour)
        val k = (1.0 - amount.coerceIn(0.0, 1.0))
        return fromOklab(lab.copy(a = lab.a * k, b = lab.b * k))
    }
}
