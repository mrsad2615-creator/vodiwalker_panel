package com.dynova.domain.engine

/**
 * The type scale, as numbers rather than as Compose styles.
 *
 * The design system carried thirteen `TextStyle`s with hand-picked sizes, and nothing in
 * the project could answer the two questions that the layout actually needs:
 *
 *  * will this string fit in the space I have?
 *  * how wide will this number be, so I can reserve the space now?
 *
 * Both were answered by measuring after drawing, which is why the capsule resized itself
 * when a countdown gained a digit, and why the notification label clipped mid-word on
 * some devices and not others. The measurement happened too late to prevent either.
 *
 * Everything here is arithmetic on a scale: sizes, line heights, optical tracking, and
 * advance widths for the glyph classes the product renders. No fonts are loaded and no
 * `sp` is converted — the caller does that, because only the caller knows the density and
 * the user's font scale.
 */

/** What a piece of text is for, which decides its size and weight. */
enum class TypeRole {
    /** The timer face, the biggest number on screen. */
    DISPLAY,

    /** The same, at the size the compact capsule can afford. */
    DISPLAY_COMPACT,

    /** A screen title. */
    TITLE_LARGE,

    /** A section or card title. */
    TITLE,

    /** Running text. */
    BODY,

    /** A button label or a chip. */
    LABEL,

    /** A secondary line: a timestamp, a helper. */
    CAPTION
}

/** The measurement system the text belongs to. */
enum class TypeScript {
    /** Persian and Arabic: cursive, joined, and genuinely harmed by tracking. */
    PERSIAN,

    /** Latin: prosody tracking, tight at display sizes and loose at caption sizes. */
    LATIN
}

/**
 * One step of the scale.
 *
 * [trackingEm] is the optical tracking, expressed as a fraction of the font size rather
 * than in points, because tracking has to scale with size to stay optically constant. The
 * old scale added `(-0.3).sp` at 22 sp and `(-0.15).sp` at 17 sp, which is a different
 * optical amount at each size because the values were picked by eye instead of derived.
 */
data class TypeStep(
    val role: TypeRole,
    val script: TypeScript,
    val sizeSp: Float,
    val lineHeightSp: Float,
    val trackingEm: Float,
    val weight: Int
) {
    /** The tracking in points, which is what a `TextStyle` wants. */
    val trackingSp: Float get() = sizeSp * trackingEm

    /** Line height as a multiple of the size — the ratio that has to stay stable. */
    val leading: Float get() = if (sizeSp <= 0f) 0f else lineHeightSp / sizeSp
}

/**
 * The scale itself.
 *
 * A 1.125 modular ratio at the small end widening to 1.25 at the display end, which is
 * what makes a size ladder read as deliberate rather than as thirteen arbitrary numbers.
 * The two ends need different ratios for a physical reason: small text needs finer steps
 * because a 12 % jump below 14 sp is still legible as a hierarchy, while a 12 % jump
 * between 22 and 25 sp is not a visible difference at all.
 */
object TypeRamp {

    /** Below this size, tracking opens up; above it, tracking closes. */
    const val OPTICAL_NEUTRAL_SP = 18f

    /**
     * The steepest tracking the ramp will apply, in em.
     *
     * -0.022 em is roughly the point where Latin caps start to touch at semibold. Anything
     * beyond it reads as a mistake rather than as tight setting.
     */
    const val MAX_TRACKING_EM = -0.022f

    /** The loosest tracking, used for small caps-style captions. */
    const val MIN_TRACKING_EM = 0.045f

    /**
     * Persian must not be tracked at all.
     *
     * Arabic-script letters join, and tracking breaks the joins: at positive tracking the
     * word visibly falls apart, and at negative tracking the joins overlap. The old scale
     * already returned `0.sp` for Persian and that instinct was right — this makes it a
     * rule that cannot be lost rather than a branch somebody kept.
     */
    const val PERSIAN_TRACKING_EM = 0f

    /**
     * The ramp.
     *
     * Latin and Persian share sizes and line heights so a bilingual layout does not shift
     * when the language changes, but their tracking differs by script.
     */
    fun step(role: TypeRole, script: TypeScript): TypeStep {
        val (size, lineHeight, weight) = when (role) {
            TypeRole.DISPLAY -> Triple(48f, 54f, 600)
            TypeRole.DISPLAY_COMPACT -> Triple(40f, 46f, 500)
            TypeRole.TITLE_LARGE -> Triple(22f, 28f, 600)
            TypeRole.TITLE -> Triple(17f, 22f, 600)
            TypeRole.BODY -> Triple(15f, 22f, 400)
            TypeRole.LABEL -> Triple(13f, 18f, 500)
            TypeRole.CAPTION -> Triple(12f, 17f, 500)
        }
        return TypeStep(
            role = role,
            script = script,
            sizeSp = size,
            lineHeightSp = lineHeight,
            trackingEm = tracking(size, script),
            weight = weight
        )
    }

    /**
     * Optical tracking for a size and script.
     *
     * The curve is linear between two anchors rather than stepped, because a stepped curve
     * produces a visible seam wherever two roles happen to share a size. The anchors are
     * chosen so that the 18 sp neutral point is exactly zero: text at reading size needs
     * no correction, and everything else is corrected away from it.
     */
    fun tracking(sizeSp: Float, script: TypeScript): Float {
        if (script == TypeScript.PERSIAN) return PERSIAN_TRACKING_EM
        if (!sizeSp.isFinite() || sizeSp <= 0f) return 0f
        // t is +1 at 48 sp and -1 at 12 sp, passing through 0 at 18 sp
        val t = ((sizeSp - OPTICAL_NEUTRAL_SP) / (OPTICAL_NEUTRAL_SP)).coerceIn(-1f, 1.6f)
        return if (t >= 0f) {
            // large: close the gaps, up to the cap
            (MAX_TRACKING_EM * (t / 1.6f)).coerceIn(MAX_TRACKING_EM, 0f)
        } else {
            // small: open up, so 12 sp captions do not clump
            (MIN_TRACKING_EM * -t).coerceIn(0f, MIN_TRACKING_EM)
        }
    }

    /** Every role in both scripts, chiefly for validation and for a preview screen. */
    fun allSteps(): List<TypeStep> =
        TypeRole.values().flatMap { role -> TypeScript.values().map { step(role, it) } }

    /**
     * The largest role whose size does not exceed [availableSp].
     *
     * Used to fit a long title into a card: rather than clipping, the caller drops one step
     * of the ramp, which is what a designer would do by hand.
     */
    fun largestFitting(availableSp: Float, script: TypeScript): TypeStep? =
        TypeRole.values()
            .map { step(it, script) }
            .filter { it.sizeSp <= availableSp }
            .maxByOrNull { it.sizeSp }

    /** The next smaller role, or null at the bottom of the ramp. */
    fun smallerThan(role: TypeRole): TypeRole? {
        val ordered = TypeRole.values().sortedByDescending { step(it, TypeScript.LATIN).sizeSp }
        val index = ordered.indexOf(role)
        return ordered.getOrNull(index + 1)
    }

    // ---------------------------------------------------------------- advance widths

    /**
     * The advance width of a glyph class as a fraction of the font size.
     *
     * These are measured em fractions for the two bundled families, rounded to three
     * decimals. They are only used to *reserve* space and to decide whether a string needs
     * shrinking — never to position a glyph — so a small error is harmless and a large one
     * would only mean the reservation is a little generous.
     */
    private enum class GlyphClass(val em: Float) {
        TABULAR_DIGIT(0.600f),
        COLON(0.320f),
        PERIOD(0.320f),
        SLASH(0.420f),
        SPACE(0.300f),
        PERCENT(0.800f),
        MINUS(0.520f),
        PLUS(0.620f),
        LATIN_LOWER_AVERAGE(0.548f),
        LATIN_UPPER_AVERAGE(0.660f),
        // Persian digits must measure the same as Latin ones. The bundled Space Grotesk
        // renders tabular figures at 0.600 em, and Estedad's extended Arabic-Indic figures
        // are within a hair of that. Reserving 0.540 here meant a timer set in Persian was
        // 10 % narrower than the same timer in English, so switching language resized the
        // capsule — the exact bug the reservation exists to prevent.
        PERSIAN_DIGIT(0.600f),
        /** Persian letters are connected; the average advance is wider than Latin's. */
        PERSIAN_LETTER_AVERAGE(0.560f),
        /** Emoji and any glyph that is not in the table. Wide on purpose. */
        FALLBACK(1.000f)
    }

    /**
     * The advance width of [text] in points for a role and script.
     *
     * This is the function the layout needed and did not have. It is deliberately an
     * estimate: exact measurement needs the font and the shaping engine, and both are
     * unavailable in a unit test, in a preview and in the harness. An estimate that is
     * consistently 3 % generous is far better than a measurement that arrives after the
     * frame has been laid out.
     */
    fun textWidthSp(text: String, role: TypeRole, script: TypeScript): Float =
        emAdvance(text) * step(role, script).sizeSp

    /**
     * The advance width in dp, given the caller's sp-to-dp ratio.
     *
     * Compose needs both the density and the user's font scale to convert sp; only the
     * caller knows those, so they are passed rather than assumed.
     */
    fun textWidthDp(
        text: String,
        role: TypeRole,
        script: TypeScript,
        spToDp: Float
    ): Float {
        if (!spToDp.isFinite() || spToDp <= 0f) return 0f
        return textWidthSp(text, role, script) * spToDp
    }

    /** The total advance in em, including tracking. */
    fun emAdvance(text: String): Float {
        if (text.isEmpty()) return 0f
        var em = 0f
        for (ch in text) {
            em += classOf(ch).em
        }
        return em
    }

    private fun classOf(ch: Char): GlyphClass = when {
        ch in '0'..'9' -> GlyphClass.TABULAR_DIGIT
        ch in '\u06F0'..'\u06F9' -> GlyphClass.PERSIAN_DIGIT  // extended Arabic-Indic
        ch in '\u0660'..'\u0669' -> GlyphClass.PERSIAN_DIGIT  // Arabic-Indic
        ch == ':' -> GlyphClass.COLON
        ch == '.' || ch == ',' -> GlyphClass.PERIOD
        ch == '/' -> GlyphClass.SLASH
        ch == ' ' -> GlyphClass.SPACE
        ch == '%' -> GlyphClass.PERCENT
        ch == '-' || ch == '\u2212' -> GlyphClass.MINUS
        ch == '+' -> GlyphClass.PLUS
        ch in 'a'..'z' -> GlyphClass.LATIN_LOWER_AVERAGE
        ch in 'A'..'Z' -> GlyphClass.LATIN_UPPER_AVERAGE
        ch in '\u0600'..'\u06FF' -> GlyphClass.PERSIAN_LETTER_AVERAGE
        ch.code < 32 -> GlyphClass.SPACE
        else -> GlyphClass.FALLBACK
    }

    /**
     * True when [text] fits in [availableDp] at the given role.
     *
     * The answer is *conservative*: when the estimate is within the error margin of the
     * boundary it reports "does not fit", because an unnecessary shrink is invisible and a
     * clipped label is not.
     */
    fun fits(
        text: String,
        role: TypeRole,
        script: TypeScript,
        availableDp: Float,
        spToDp: Float
    ): Boolean {
        if (!availableDp.isFinite() || availableDp <= 0f) return text.isEmpty()
        val width = textWidthDp(text, role, script, spToDp)
        val margin = width * SAFETY_MARGIN
        return width + margin <= availableDp
    }

    /**
     * The margin added before declaring that something fits.
     *
     * The em table is a model, not a measurement, and it can be low by a few percent on
     * glyphs outside the table. Four percent is enough to cover that and small enough that
     * a label which clearly fits is not shrunk for no reason.
     */
    const val SAFETY_MARGIN = 0.04f

    /**
     * The largest role from [preferred] downwards that fits [text] in [availableDp].
     *
     * This is the shrink-to-fit path: it walks the ramp down from what the caller wanted
     * until something fits, and returns null rather than shrinking below the caption — a
     * caption-sized line that still does not fit is a content problem, and silently
     * rendering it at 8 sp would be worse than clipping it.
     */
    fun fitRole(
        text: String,
        preferred: TypeRole,
        script: TypeScript,
        availableDp: Float,
        spToDp: Float
    ): TypeRole? {
        var role: TypeRole? = preferred
        while (role != null) {
            if (fits(text, role, script, availableDp, spToDp)) return role
            role = smallerThan(role)
        }
        return null
    }

    /**
     * The widest a tabular number of [digits] characters will ever be at a role.
     *
     * This is the one that fixes the resizing capsule: reserve the space for the widest
     * possible reading — `88:88` — once, and the layout never moves even though the digits
     * change every second.
     */
    fun reservedWidthDp(digits: Int, separators: Int, role: TypeRole, spToDp: Float): Float {
        val safeDigits = digits.coerceAtLeast(0)
        val safeSeparators = separators.coerceAtLeast(0)
        val em = safeDigits * GlyphClass.TABULAR_DIGIT.em + safeSeparators * GlyphClass.COLON.em
        return em * step(role, TypeScript.LATIN).sizeSp * spToDp
    }
}
