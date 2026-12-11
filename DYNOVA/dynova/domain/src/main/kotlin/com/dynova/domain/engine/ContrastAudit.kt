package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.pow

/**
 * Contrast, computed rather than claimed.
 *
 * One comment in the concert visuals asserts that its typography sits "above 8:1 WCAG AAA
 * contrast". Nothing in the project calculated that number, so the comment was either true
 * by luck or had been true once. The same is true of every colour pair in the theme system:
 * they were chosen by eye on one display and never checked.
 *
 * Contrast is fully specified arithmetic, so there is no reason for it to be a claim. This
 * implements WCAG 2.1 relative luminance and the contrast ratio, plus the thresholds that
 * matter for the text sizes the island actually uses.
 *
 * Colours are handled as 32-bit ARGB integers so this module has no dependency on Compose.
 */
object ContrastAudit {

    /**
     * AA for normal text. 4.5:1 is the floor for anything a user has to read.
     */
    const val AA_NORMAL = 4.5

    /** AA for large text: 18 pt, or 14 pt bold. */
    const val AA_LARGE = 3.0

    /** AAA for normal text. */
    const val AAA_NORMAL = 7.0

    /** AAA for large text. */
    const val AAA_LARGE = 4.5

    /** The floor for a non-text UI component or a graphical object. */
    const val AA_NON_TEXT = 3.0

    /**
     * The sRGB channel to linear conversion from WCAG 2.1.
     *
     * The 0.03928 threshold and the 12.92 divisor are the specification's, not an
     * approximation of it — using a plain gamma of 2.2 gives ratios that differ by up to a
     * tenth, which is enough to move a pair across the AA boundary.
     */
    private fun linearize(channel8: Int): Double {
        val c = (channel8.coerceIn(0, 255)).toDouble() / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    /** The relative luminance of an opaque ARGB colour, in `0..1`. */
    fun luminance(argb: Int): Double {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    /**
     * The WCAG contrast ratio between two colours, from 1.0 to 21.0.
     *
     * Order does not matter: the lighter one always goes on top, which is what the
     * specification says and what every naive implementation gets wrong once.
     */
    fun ratio(foreground: Int, background: Int): Double {
        val a = luminance(foreground)
        val b = luminance(background)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * The ratio between a translucent foreground and an opaque background.
     *
     * The island draws caption text at reduced alpha in several places, and alpha is not a
     * colour — it has to be composited first or the ratio is meaningless. This is the
     * function that turns "70 % white on graphite" into a number.
     */
    fun ratioWithAlpha(foreground: Int, alpha: Float, background: Int): Double {
        val a = alpha.coerceIn(0f, 1f)
        if (a >= 1f) return ratio(foreground, background)
        if (a <= 0f) return 1.0
        val fgR = (foreground shr 16) and 0xFF
        val fgG = (foreground shr 8) and 0xFF
        val fgB = foreground and 0xFF
        val bgR = (background shr 16) and 0xFF
        val bgG = (background shr 8) and 0xFF
        val bgB = background and 0xFF
        val r = (fgR * a + bgR * (1f - a)).toInt().coerceIn(0, 255)
        val g = (fgG * a + bgG * (1f - a)).toInt().coerceIn(0, 255)
        val b = (fgB * a + bgB * (1f - a)).toInt().coerceIn(0, 255)
        return ratio((0xFF shl 24) or (r shl 16) or (g shl 8) or b, background)
    }

    /** Whether a pair meets AA for normal text. */
    fun passesAA(foreground: Int, background: Int): Boolean = ratio(foreground, background) >= AA_NORMAL

    /** Whether a pair meets AAA for normal text. */
    fun passesAAA(foreground: Int, background: Int): Boolean = ratio(foreground, background) >= AAA_NORMAL

    /**
     * The grade a ratio earns, as the shortest string that says it.
     *
     * "AAA" and "AA" are worth distinguishing because a designer choosing between two
     * greys wants to know which one crosses the line, not by how much.
     */
    fun grade(ratio: Double, largeText: Boolean = false): String = when {
        ratio >= (if (largeText) AAA_LARGE else AAA_NORMAL) -> "AAA"
        ratio >= (if (largeText) AA_LARGE else AA_NORMAL) -> "AA"
        ratio >= AA_LARGE -> "AA-large"
        ratio >= 1.5 -> "fail"
        else -> "invisible"
    }

    /**
     * The smallest alpha at which [foreground] over [background] still meets [target].
     *
     * This is what a designer actually needs when a caption has to be dimmer than the body
     * but still readable: the answer is a number, and it is different for every colour pair.
     * Returns null when even full opacity does not reach the target.
     */
    fun minimumAlphaFor(
        foreground: Int,
        background: Int,
        target: Double = AA_NORMAL
    ): Float? {
        if (ratio(foreground, background) < target) return null
        var lo = 0f
        var hi = 1f
        repeat(24) {
            val mid = (lo + hi) / 2f
            if (ratioWithAlpha(foreground, mid, background) >= target) hi = mid else lo = mid
        }
        return hi
    }

    /** One colour pair and whether it is compliant. */
    data class Finding(
        val name: String,
        val foreground: Int,
        val background: Int,
        val ratio: Double,
        val largeText: Boolean = false
    ) {
        val grade: String get() = ContrastAudit.grade(ratio, largeText)
        val passesAA: Boolean get() = ratio >= if (largeText) ContrastAudit.AA_LARGE else ContrastAudit.AA_NORMAL
        val passesAAA: Boolean get() = ratio >= if (largeText) ContrastAudit.AAA_LARGE else ContrastAudit.AAA_NORMAL
    }

    /**
     * Audits a map of named pairs.
     *
     * Returned as a list rather than a boolean so a test can print every failure at once —
     * fixing contrast one pair per build is how a palette ends up half-compliant.
     */
    fun audit(pairs: List<Triple<String, Int, Int>>, largeText: Boolean = false): List<Finding> =
        pairs.map { (name, fg, bg) ->
            Finding(name, fg, bg, ratio(fg, bg), largeText)
        }

    /** Only the findings that fail AA. */
    fun failures(pairs: List<Triple<String, Int, Int>>, largeText: Boolean = false): List<Finding> =
        audit(pairs, largeText).filterNot { it.passesAA }

    /** The ratio formatted the way a design review writes it: `7.4:1`. */
    fun format(ratio: Double): String {
        val rounded = (kotlin.math.round(ratio * 10.0) / 10.0)
        return "$rounded:1"
    }

    /**
     * True when two colours are indistinguishable at a glance.
     *
     * Used to reject a theme whose "primary" and "secondary" text are the same grey — a
     * mistake that passes every contrast check because both are readable, and leaves the
     * hierarchy invisible.
     *
     * Luminance alone is not enough for this. Ember (#0C0806) and Glacier (#05080C) have
     * almost exactly the same luminance — 1.006:1 apart — and are obviously different
     * colours: one is a coal fire and the other is ice. A test built on contrast alone
     * declares them identical, which is why this measures the three channels instead.
     *
     * The default threshold is 0.015 on a 0..1 scale, which is about four 8-bit steps in
     * one channel. Ember and Glacier sit at 0.021 and are therefore distinct while #171717
     * and #181818 sit at 0.004 and are not. That is a narrow band and it is deliberate:
     * the question this answers is "are these the same colour?", not "do these differ
     * enough?", and the second question is [hasVisibleStep]'s.
     */
    fun isIndistinguishable(a: Int, b: Int, threshold: Double = 0.015): Boolean {
        val distance = colourDistance(a, b)
        return distance < threshold
    }

    /**
     * The Euclidean distance between two colours in 8-bit sRGB, normalised to `0..1`.
     *
     * Not perceptually uniform — a proper implementation would go through CIELAB — but it
     * answers the question this module asks it: are these the same colour? Two hues with
     * identical luminance separate immediately, and two genuinely identical colours give
     * exactly zero.
     */
    fun colourDistance(a: Int, b: Int): Double {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toDouble()) / 441.6729559300637
    }

    /**
     * Whether a purely decorative rule is visible at all.
     *
     * WCAG deliberately sets no contrast requirement for a divider: unlike an icon or an
     * input border it carries no information, so holding it to the 3:1 component bar makes
     * every hairline in the product look like a cable. What it does need is to be visible,
     * and that is a much lower bar — 1.4:1 against its own background.
     */
    fun isDividerVisible(divider: Int, background: Int, minimum: Double = 1.4): Boolean =
        ratio(divider, background) >= minimum

    /**
     * The luminance step between two adjacent levels of a surface ramp.
     *
     * An elevation ramp needs a visible step at each level; under about 1.06 the surfaces
     * read as one flat area and the elevation is invisible regardless of what the shadows
     * do.
     */
    fun hasVisibleStep(a: Int, b: Int, minimum: Double = 1.06): Boolean = ratio(a, b) >= minimum
}
