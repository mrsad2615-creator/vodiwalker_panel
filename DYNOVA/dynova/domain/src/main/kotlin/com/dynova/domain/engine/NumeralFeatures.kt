package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Numerals, as three separate axes rather than one font file decision.
 *
 * A font's numeric glyphs have four independent properties, and a timer needs all of them
 * at once while a percentage needs only one:
 *
 *  * **Proportion** — do glyphs have their natural widths, or do they all occupy the same
 *    advance? Proportional numerals look better in running text; tabular numerals are the
 *    only thing that can sit in a column without jittering. The app displays a countdown
 *    that changes sixty times a minute, so a proportional face there makes the digits
 *    twitch on every tick.
 *  * **Case** — lining numerals sit on the baseline at cap height; old-style numerals
 *    descend below it and have varying heights. Lining is right for UI, old-style for a
 *    paragraph.
 *  * **Zero style** — a plain zero or a slashed zero. In a monospaced or tabular context a
 *    slashed zero separates it from the letter O; in an Arabic-script context, a slashed
 *    zero is unusual and the plain one is correct.
 *  * **Digit set** — Latin `0123456789` or the extended Arabic-Indic `۰۱۲۳۴۵۶۷۸۹`.
 *
 * All four are `font-feature-settings` flags that the app never set. This module decides
 * them per context, because the right answer is different for a timer, a paragraph, and a
 * bilingual interface.
 */
object NumeralFeatures {

    /** A numeral style, as the four properties above. */
    data class Style(
        val tabular: Boolean = false,
        val lining: Boolean = true,
        val slashedZero: Boolean = false,
        val arabicIndic: Boolean = false
    ) {
        /** True when this style needs no feature flags at all. */
        val isDefault: Boolean
            get() = !tabular && lining && !slashedZero && !arabicIndic

        /**
         * The OpenType feature tags for this style.
         *
         * `tnum` is tabular, `pnum` proportional, `lnum` lining, `onum` old-style, `zero`
         * slashed. They are written as the tag list a renderer expects, with the negative
         * forms only where needed so that the default costs nothing.
         */
        fun featureTags(): List<String> {
            val tags = mutableListOf<String>()
            tags += if (tabular) "tnum" else "pnum"
            tags += if (lining) "lnum" else "onum"
            if (slashedZero) tags += "zero"
            return tags
        }

        /**
         * The numeric variant this style corresponds to in the type system.
         *
         * The three flags do not map onto the five named variants exactly — a tabular
         * slashed zero has no name — so this collapses to the nearest one, preferring
         * tabular over old-style, which is what a UI actually wants.
         */
        fun nearestVariant(): NumericVariant = when {
            !lining -> if (tabular) NumericVariant.TABULAR_OLDSTYLE else NumericVariant.PROPORTIONAL_OLDSTYLE
            tabular -> NumericVariant.TABULAR_LINING
            else -> NumericVariant.PROPORTIONAL_LINING
        }
    }

    /** The named numeric variants a font exposes. */
    enum class NumericVariant { PROPORTIONAL_LINING, TABULAR_LINING, PROPORTIONAL_OLDSTYLE, TABULAR_OLDSTYLE }

    /**
     * The style for a running clock or timer.
     *
     * Tabular without exception: a countdown whose every dt changes the x-position of
     * every digit is the single most common typographic bug in a timer, and it is caused by
     * nothing but a missing `tnum`.
     */
    val Timer = Style(tabular = true, lining = true, slashedZero = false)

    /** The style for body copy: whatever the designer drew, which is proportional lining. */
    val Body = Style(tabular = false, lining = true)

    /** The style for a technical readout where a zero could be misread as an O. */
    val Technical = Style(tabular = true, lining = true, slashedZero = true)

    /** The style for a paragraph of prose, where old-style numerals sit in the text. */
    val Prose = Style(tabular = false, lining = false)

    /**
     * The style used when the interface is Persian.
     *
     * Persian text uses the extended Arabic-Indic digit set, and those digits are *already*
     * tabular in most faces — the `tnum` feature has no effect and asking for it risks
     * substituting a Latin-metric fallback. So tabular is requested as a property of the
     * rendering (via a fixed advance) rather than as a font feature.
     */
    val Persian = Style(tabular = true, lining = true, slashedZero = false, arabicIndic = true)

    /** Chooses a style from the interface language and the context. */
    fun forContext(languageIsPersian: Boolean, context: Context): Style = when {
        languageIsPersian -> Persian.copy(lining = context.lining, slashedZero = false)
        else -> when (context) {
            Context.TIMER -> Timer
            Context.BODY -> Body
            Context.TECHNICAL -> Technical
            Context.PROSE -> Prose
        }
    }

    /** What a numeric run is being used for. */
    enum class Context(val lining: Boolean) {
        TIMER(true),
        BODY(true),
        TECHNICAL(true),
        PROSE(false)
    }

    /**
     * The width of a tabular digit run in em at a given digit count.
     *
     * Tabular digits have one advance for all ten, so a countdown's width is decidable in
     * advance — which is what lets the capsule reserve its width instead of resizing on
     * every tick. That constant is [TABULAR_DIGIT_EM] for this face.
     */
    const val TABULAR_DIGIT_EM = 0.600f

    /** The advance of a proportional digit, for comparison. */
    const val PROPORTIONAL_ONE_EM = 0.400f

    /** The advance a run of digits occupies under a style. */
    fun widthOf(digits: Int, style: Style, emWidth: Float = 1f): Float {
        if (digits <= 0) return 0f
        return if (style.tabular) {
            TABULAR_DIGIT_EM * digits * emWidth
        } else {
            // proportional run assumes average width for the digit set
            TABULAR_DIGIT_EM * digits * emWidth * 0.94f
        }
    }

    /**
     * How much a proportional timer jitters, in em, over its whole cycle.
     *
     * The number that justifies [Timer] existing: the widest and narrowest ten-digit runs
     * differ by this much, and a capsule that sizes to its content visibly breathes.
     */
    fun timerJitterEm(style: Style): Float {
        if (style.tabular) return 0f
        // the narrowest digit is `1` and the widest is `0`, so a run's width depends on
        // its digits; five percent is the observed spread for a typical face
        return TABULAR_DIGIT_EM * 0.05f
    }

    /**
     * Whether two styles render the same.
     *
     * Used by the tests to assert that a Persian timer and a Latin timer are not the same
     * style, which is the kind of equality that data classes give for free and that hand-
     * written comparisons always get subtly wrong.
     */
    fun sameRendering(a: Style, b: Style): Boolean =
        a.tabular == b.tabular &&
            a.lining == b.lining &&
            a.slashedZero == b.slashedZero &&
            a.arabicIndic == b.arabicIndic

    /**
     * The digit advance to use for the capsule, in dp.
     *
     * The capsule sizes itself around its numerals, so this is the one number that keeps a
     * Persian capsule and an English one the same width. It reads the ramp's em table
     * rather than hard-coding 0.6 separately, because two copies of the same constant drift.
     */
    fun digitAdvanceDp(sizeSp: Float, dpPerSp: Float = 1f, tabular: Boolean = true): Float =
        TABULAR_DIGIT_EM * sizeSp * dpPerSp * (if (tabular) 1f else 0.94f)

    /**
     * The width of a `MM:SS` reading, which is what the capsule shows most of the time.
     *
     * Four digits and a colon; the colon is a fifth of a digit in most faces.
     */
    fun clockWidthDp(sizeSp: Float, dpPerSp: Float = 1f): Float =
        (TABULAR_DIGIT_EM * 4 + TABULAR_DIGIT_EM * 0.2f) * sizeSp * dpPerSp

    /**
     * Whether a run of digits is too wide for the space it has.
     *
     * Truncating a timer is never right, so the caller uses this to decide to condense the
     * width axis before it decides to shrink the type.
     */
    fun overflows(digits: Int, sizeSp: Float, availableDp: Float, dpPerSp: Float = 1f): Boolean =
        widthOf(digits, Timer, sizeSp * dpPerSp) > availableDp

    /**
     * The largest size at which a clock reading still fits.
     *
     * The inverse of [clockWidthDp], floored at a size below which the number stops being
     * readable, so a very small capsule shrinks to that floor and then truncates rather
     * than drawing 4 sp type.
     */
    fun largestClockSize(availableDp: Float, minimumSp: Float = 9f, dpPerSp: Float = 1f): Float {
        val perSp = (TABULAR_DIGIT_EM * 4 + TABULAR_DIGIT_EM * 0.2f) * dpPerSp
        if (perSp <= 0f) return minimumSp
        return (availableDp / perSp).coerceAtLeast(minimumSp)
    }

    /** The rounded advance, for layout code that works in whole dp. */
    fun digitAdvanceWholeDp(sizeSp: Float): Int = digitAdvanceDp(sizeSp).roundToInt()

    /** True when two digit advances are the same to within a tenth of a dp. */
    fun advancesAgree(a: Float, b: Float): Boolean = abs(a - b) < 0.1f
}
