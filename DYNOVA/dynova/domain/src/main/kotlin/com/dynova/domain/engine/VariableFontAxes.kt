package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Variable fonts: the axes nobody was using.
 *
 * The app ships one typeface with a weight axis and, until now, used exactly one number
 * from it. A variable font has at least two or three more axes, and the interesting parts
 * of typography live on them:
 *
 *  * **weight** — 100 to 900. Used, but only for bold-or-not.
 *  * **optical size (opsz)** — the axis that changes the *shape* of the letter, not just
 *    its thickness. At display sizes the hairlines must get thinner so the letter does not
 *    look heavy; at caption sizes they must get thicker so the letter does not disappear.
 *    This is why a font printed large and the same font printed small are different fonts,
 *    and it is why a phone that scales one master to 12 sp looks muddy.
 *  * **width (wdth)** — condensed to expanded. The island is width-constrained: a condensed
 *    master fits a 200 dp capsule where a normal one does not. This is a layout tool, not
 *    a decoration.
 *  * **slant (slnt)** — a true italic, drawn by shearing the outlines rather than by
 *    substituting a different file.
 *
 * The rules here are the ones a type designer would give: opsz tracks the rendered size
 * rather than being set by hand, width is chosen by the space available rather than by
 * taste, and a role that asks for both a heavy weight and a small size gets its weight
 * pulled back because heavy-at-small is a smudge.
 *
 * This module returns axis settings as plain numbers so it has no Compose dependency; the
 * design system maps them onto `FontVariation.Settings`.
 */
object VariableFontAxes {

    // ---- axis definitions -------------------------------------------------------------

    /** One axis of a variable face, with the range the file actually offers. */
    data class Axis(
        val tag: String,
        val minimum: Float,
        val maximum: Float,
        val default: Float
    ) {
        init {
            require(minimum <= default && default <= maximum) {
                "$tag: default $default must lie within $minimum..$maximum"
            }
        }

        /** Clamps a requested value into the axis's range. */
        fun clamp(value: Float): Float = value.coerceIn(minimum, maximum)

        /** Where a value sits on this axis, `0..1`. */
        fun normalise(value: Float): Float =
            if (maximum <= minimum) 0f else (clamp(value) - minimum) / (maximum - minimum)

        /** The value [fraction] of the way along the axis. */
        fun at(fraction: Float): Float = minimum + (maximum - minimum) * fraction.coerceIn(0f, 1f)
    }

    /**
     * The axes this face is assumed to offer.
     *
     * These ranges are the common ones for a modern text face. The point of stating them
     * here rather than in the renderer is that every rule below clamps to them, so a role
     * that asks for weight 1000 gets 900 instead of a fallback to a static master.
     */
    val Weight = Axis("wght", 100f, 900f, 400f)
    val OpticalSize = Axis("opsz", 8f, 144f, 14f)
    val Width = Axis("wdth", 75f, 125f, 100f)
    val Slant = Axis("slnt", -12f, 0f, 0f)

    /** The axes in the order they are written into a variation setting. */
    val all: List<Axis> = listOf(Weight, OpticalSize, Width, Slant)

    /**
     * A complete set of axis values.
     *
     * Written as four named floats rather than a map so that a caller cannot silently omit
     * one — an omitted axis falls back to the file's default, which is how a font ends up
     * at 400 weight in the middle of a 700-weight screen.
     */
    data class Settings(
        val weight: Float = Weight.default,
        val opticalSize: Float = OpticalSize.default,
        val width: Float = Width.default,
        val slant: Float = 0f
    ) {
        /** The same settings clamped into every axis range. */
        fun clamped(): Settings = Settings(
            Weight.clamp(weight),
            OpticalSize.clamp(opticalSize),
            Width.clamp(width),
            Slant.clamp(slant)
        )

        /** The settings as the `tag=value` pairs a font file understands. */
        fun toAxisMap(): Map<String, Float> = mapOf(
            "wght" to Weight.clamp(weight),
            "opsz" to OpticalSize.clamp(opticalSize),
            "wdth" to Width.clamp(width),
            "slnt" to Slant.clamp(slant)
        )

        /** True when this is the file's default instance and no variation is needed. */
        val isDefault: Boolean
            get() = abs(Weight.clamp(weight) - Weight.default) < 0.01f &&
                abs(OpticalSize.clamp(opticalSize) - OpticalSize.default) < 0.01f &&
                abs(Width.clamp(width) - Width.default) < 0.01f &&
                abs(Slant.clamp(slant)) < 0.01f
    }

    // ---- the rules --------------------------------------------------------------------

    /**
     * The optical size a rendered size should use.
     *
     * Optical size is the one axis that must be derived rather than chosen: it means "the
     * size this was drawn for", so it *is* the rendered size. The only refinement is that
     * a very large display size should not run the axis all the way out — past about 96 sp
     * the hairlines become fragile on a phone screen, so the curve flattens.
     */
    fun opticalSizeFor(sizeSp: Float): Float {
        if (sizeSp <= 0f) return OpticalSize.minimum
        val flattened = if (sizeSp <= 96f) sizeSp else 96f + (sizeSp - 96f) * 0.35f
        return OpticalSize.clamp(flattened)
    }

    /**
     * The width a role should use given how much room it has.
     *
     * Width is a layout decision: when a string has to fit a narrower space than it wants,
     * condensing is better than shrinking, because shrinking loses optical size and
     * legibility while condensing keeps the letter height. The response is gentle until
     * the shortage is severe, then steep — the same shape as eases elsewhere in the system.
     */
    fun widthFor(
        availableDp: Float,
        naturalDp: Float,
        floor: Float = 82f
    ): Float {
        if (naturalDp <= 0f || availableDp <= 0f) return Width.default
        val demand = availableDp / naturalDp
        if (demand >= 1f) {
            // Room to spare: a display line may breathe outward, but only slightly, and
            // only up to the point where letters start colliding.
            val room = (demand - 1f).coerceAtMost(1f)
            return Width.clamp(Width.default + room * 8f)
        }
        val shortage = 1f - demand
        val condensed = Width.default - (shortage * shortage * 60f + shortage * 25f)
        return Width.clamp(condensed.coerceAtLeast(floor))
    }

    /**
     * The weight a role should actually render at.
     *
     * Two corrections, both of which are standard practice and neither of which the app was
     * doing:
     *
     *  * Heavy text below a certain size is a smudge — the counters fill in. Weight is
     *    pulled toward 500 as size drops, by up to 220 units.
     *  * Light text at large sizes is where hairlines show their fragility on a low-DPI
     *    panel; weight is pushed back up slightly above 40 sp.
     */
    fun effectiveWeight(requested: Float, sizeSp: Float): Float {
        val base = Weight.clamp(requested)
        if (sizeSp <= 0f) return base
        var adjusted = base

        if (sizeSp < 16f) {
            val smallness = (16f - sizeSp) / 16f
            if (base > 500f) adjusted -= 220f * smallness.coerceIn(0f, 1f)
        }
        if (sizeSp > 40f) {
            val largeness = ((sizeSp - 40f) / 60f).coerceIn(0f, 1f)
            if (base < 400f) adjusted += 60f * largeness
            // and heavy display text gets slightly lighter, so the bowls do not close
            if (base > 700f) adjusted -= 40f * largeness
        }
        return Weight.clamp(adjusted)
    }

    /**
     * The slant a role should use.
     *
     * Only italic roles slant, and only by a small amount: −12° is a genuine italic angle,
     * while the usual "oblique" of −15° or more reads as a browser default rather than as a
     * designed face.
     */
    fun slantFor(italic: Boolean, sizeSp: Float): Float {
        if (!italic) return 0f
        // Larger italics lean a little less; the lean is more legible against big bowls.
        val lean = if (sizeSp >= 32f) -9f else -12f
        return Slant.clamp(lean)
    }

    /**
     * Resolves every axis for a role in one call.
     *
     * Order matters and is the reason this is a single function rather than four: the
     * effective weight depends on the resolved optical size, and the width depends on
     * whether the weight correction has already narrowed the letters.
     */
    fun resolve(
        requestedWeight: Float,
        sizeSp: Float,
        italic: Boolean = false,
        availableDp: Float? = null,
        naturalDp: Float? = null
    ): Settings {
        val opsz = opticalSizeFor(sizeSp)
        val weight = effectiveWeight(requestedWeight, sizeSp)
        val width = if (availableDp != null && naturalDp != null) {
            widthFor(availableDp, naturalDp)
        } else {
            Width.default
        }
        return Settings(weight, opsz, width, slantFor(italic, sizeSp)).clamped()
    }

    // ---- interpolation and measurement -------------------------------------------------

    /**
     * Interpolates between two axis settings.
     *
     * Used for animating weight: a press that thickens text from 400 to 550 over 120 ms is
     * a smooth ramp rather than a two-frame jump, and because it is a continuous axis the
     * frames in between are real.
     */
    fun lerp(a: Settings, b: Settings, t: Float): Settings {
        val k = t.coerceIn(0f, 1f)
        fun mix(x: Float, y: Float) = x + (y - x) * k
        return Settings(
            mix(a.weight, b.weight),
            mix(a.opticalSize, b.opticalSize),
            mix(a.width, b.width),
            mix(a.slant, b.slant)
        ).clamped()
    }

    /**
     * The extra advance a condensed setting saves, as a fraction.
     *
     * Width is linear in advance for most faces: 100 % width is the reference, and 80 %
     * width makes a line about 20 % narrower. Stated as a function so the layout code that
     * relies on it can be tested against the same number.
     */
    fun advanceFactor(width: Float): Float = (width / 100f).coerceIn(0.75f, 1.25f)

    /**
     * The width that makes [text] fit [availableDp], measured through [naturalDp].
     *
     * Returns null when even the widest condense at [floor] cannot fit, which is the
     * signal to truncate rather than to keep squeezing.
     */
    fun widthToFit(
        naturalDp: Float,
        availableDp: Float,
        floor: Float = 82f
    ): Float? {
        if (naturalDp <= 0f || availableDp <= 0f) return null
        val demand = availableDp / naturalDp
        if (demand >= 1f) return Width.default
        // The width axis is linear in advance, and [widthFor] models that as well — so the
        // answer here has to be the same one [widthFor] gives, or the caller that asks
        // "will it fit?" and the caller that asks "what width?" disagree about the same
        // line. An earlier version used `Width.default * demand` and rejected an 80 %
        // demand that [widthFor] had no trouble with.
        val candidate = widthFor(availableDp, naturalDp, floor)
        return if (candidate <= floor + 0.01f) null else candidate
    }

    /**
     * Estimates the rendered width of a line at a given setting.
     *
     * The caller supplies the base advance in em for the default instance; the effect of
     * width is a straight multiplication, and of weight a small one, since a heavier face
     * is very slightly wider.
     */
    fun estimateWidthDp(
        emAdvance: Float,
        sizeSp: Float,
        settings: Settings,
        dpPerSp: Float = 1f
    ): Float {
        val widthFactor = advanceFactor(settings.width)
        // A 400-to-900 weight range moves the advance by about 4 %; model that linearly.
        val weightFactor = 1f + ((Weight.clamp(settings.weight) - 400f) / 500f) * 0.04f
        return emAdvance * sizeSp * widthFactor * weightFactor * dpPerSp
    }

    /**
     * The axis settings for a press animation at progress [t].
     *
     * Thickening on press and returning to rest is the one place a variable font is clearly
     * better than a static bold: the motion is real, not a switch.
     */
    fun pressSettings(base: Settings, t: Float, peakDelta: Float = 90f): Settings {
        val k = t.coerceIn(0f, 1f)
        // a single hump, so pressing and releasing is continuous
        val hump = kotlin.math.sin(k * kotlin.math.PI).toFloat()
        return base.copy(weight = Weight.clamp(base.weight + hump * peakDelta)).clamped()
    }

    /**
     * The number of distinct weights actually available.
     *
     * A file claiming 100–900 may interpolate continuously or expose nine named instances,
     * which decides whether an animated weight will be smooth. Reported as a rounded count
     * of the steps that differ by at least one unit.
     */
    fun distinctWeights(steps: Int = 9): List<Int> {
        if (steps <= 1) return listOf(Weight.default.roundToInt())
        return (0 until steps).map { i ->
            (Weight.minimum + (Weight.maximum - Weight.minimum) * i / (steps - 1)).roundToInt()
        }
    }
}
