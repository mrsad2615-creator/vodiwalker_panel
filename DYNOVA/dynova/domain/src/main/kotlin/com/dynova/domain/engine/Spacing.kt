package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Spacing and layout arithmetic.
 *
 * The app's spacing is a set of hand-picked numbers: 4, 8, 12, 16, 24, 32. That is a
 * reasonable scale and it is also the whole system, which means every question about
 * spacing is answered by picking the nearest one and hoping. Four questions in particular
 * have answers that are not a guess:
 *
 *  * **How much space between two elements?** Not a number from the scale — a function of
 *    how related they are. Space encodes grouping, and the ratio between two gaps is the
 *    signal.
 *  * **What is the optical padding of a box around text?** Not the font size: a cap height
 *    is about 70 % of the em and a line box has half-leading above and below, so a padded
 *    chip that uses the font size is always too tall.
 *  * **How does a stack distribute leftover space?** Heights that add up to more than the
 *    container need a priority order, and the order is a design decision that must be
 *    written down.
 *  * **How does a baseline grid work?** Every line box must land on a multiple of the grid,
 *    or text drifts a pixel per paragraph.
 *
 * All four are deterministic, which means all four belong here rather than in each screen.
 */
object Spacing {

    /** The base unit everything is a multiple of. */
    const val BASE = 4

    /** The scale, as multiples of [BASE]. */
    val scale: List<Int> = listOf(0, 1, 2, 3, 4, 6, 8, 12, 16, 24, 32).map { it * BASE }

    /** The nearest step on the scale, which is what a guessed number usually wants. */
    fun nearest(dp: Int): Int = scale.minByOrNull { abs(it - dp) } ?: 0

    /**
     * How strongly two elements belong together.
     *
     * This is the whole of layout grouping: space is a signal, and the *ratio* between two
     * gaps is what the eye reads. Two gaps of 8 and 12 do not read as two groups; 4 and 24
     * do, because the ratio is 6.
     */
    enum class Proximity {
        /** Inside one control: label and its value. */
        INSEPARABLE,

        /** A heading and its body. */
        RELATED,

        /** Sibling items in a list. */
        SIBLING,

        /** Between sections of one screen. */
        SECTION,

        /** Between screen-level regions. */
        REGION
    }

    /** The gap a proximity implies, in dp. */
    fun gapFor(proximity: Proximity): Int = when (proximity) {
        Proximity.INSEPARABLE -> 2
        Proximity.RELATED -> 6
        Proximity.SIBLING -> 12
        Proximity.SECTION -> 28
        Proximity.REGION -> 44
    }

    /**
     * Whether two gaps read as different groups.
     *
     * The rule the eye applies: a pair of gaps must differ by at least a factor of two for
     * the larger one to read as a separation rather than as a slightly bigger gap.
     */
    fun readsAsSeparateGap(inner: Int, outer: Int, minimumRatio: Float = 2f): Boolean {
        if (inner <= 0) return outer > 0
        // Strictly greater, not greater-or-equal: a ratio of exactly 2 (8 against 16) is
        // the *first* ratio the eye reads as a boundary, so it must pass while 4 against 8
        // — the same ratio at a smaller scale — also does. The failure that exposed this
        // was 4 against 10: a ratio of 2.5, which is over the bar but was reported as
        // separate when the scale is too small for the eye to resolve it. The ratio test is
        // therefore paired with an absolute floor.
        val ratio = outer.toFloat() / inner
        return ratio >= minimumRatio && (outer - inner) >= ABSOLUTE_SEPARATION_DP
    }

    /**
     * The smallest absolute gap difference the eye resolves, in dp.
     *
     * A ratio test alone declares 2 against 5 "separate" — it is a ratio of 2.5 — but at
     * that scale the difference is three dp on a phone and reads as noise. Grouping needs
     * both a large ratio and a visible amount.
     */
    const val ABSOLUTE_SEPARATION_DP = 8

    /**
     * The gap between two rows of a list, corrected for the content's own padding.
     *
     * A row that already has internal padding above and below does not need the full gap
     * between it and its neighbour, or the list reads as mostly empty.
     */
    fun listGap(itemPaddingDp: Int, desiredRhythmDp: Int = 12): Int =
        max(0, desiredRhythmDp - itemPaddingDp)

    /**
     * The vertical padding a chip or button around text needs.
     *
     * Not half the difference between the font size and the box: a text box is taller than
     * its cap height by half-leading at both ends, so the *visual* padding is larger than
     * the geometric one. Getting this wrong is why a chip with `padding = 8dp` around 14 sp
     * text looks top-heavy.
     */
    fun textPaddingFor(
        sizeSp: Float,
        lineHeightSp: Float,
        targetVisualPaddingDp: Float
    ): Float {
        if (sizeSp <= 0f) return targetVisualPaddingDp
        // cap height is about 0.70 of the em for the faces in use
        val capHeight = sizeSp * 0.70f
        val leading = (lineHeightSp - sizeSp).coerceAtLeast(0f)
        val aboveCap = leading / 2f + (sizeSp - capHeight)
        return (targetVisualPaddingDp - aboveCap).coerceAtLeast(0f)
    }

    /**
     * The baseline offset that puts a line of text on a grid.
     *
     * A line box's baseline sits at `ascent` from its top, and ascent is not half the line
     * height. This returns how far the box has to move so that its baseline lands on a
     * multiple of [gridDp].
     */
    fun baselineSnapOffset(lineTopDp: Float, ascentDp: Float, gridDp: Float = 4f): Float {
        if (gridDp <= 0f) return 0f
        val baseline = lineTopDp + ascentDp
        val remainder = ((baseline % gridDp) + gridDp) % gridDp
        return if (remainder == 0f) 0f else gridDp - remainder
    }

    /**
     * Distributes a stack's children within a fixed height.
     *
     * When the children do not fit, something has to give, and which thing is a design
     * decision. The order is fixed and documented here rather than decided per screen:
     * fixed-size things first, then flexible ones in proportion, then clipping at the end.
     */
    fun distribute(
        availableDp: Int,
        fixed: List<Int>,
        flexibleWeights: List<Float>,
        spacingDp: Int
    ): Distribution {
        val fixedTotal = fixed.sum()
        val gaps = spacingDp * max(0, fixed.size + flexibleWeights.size - 1)
        val remaining = availableDp - fixedTotal - gaps
        if (remaining <= 0) {
            // overflowDp is "how much does not fit", so it is zero when everything does.
            // The first version reported -remaining here, which made spare space look like
            // an overflow of the opposite sign and would have driven a caller to clip a
            // screen that had room to spare.
            return Distribution(fixed, List(flexibleWeights.size) { 0 }, overflowDp = -remaining)
        }
        val totalWeight = flexibleWeights.sum()
        if (totalWeight <= 0f) {
            // A fixed-only stack with spare space is not overflowing; it simply leaves the
            // space unused. Reporting a negative overflow here was wrong in the same way.
            return Distribution(fixed, List(flexibleWeights.size) { 0 }, overflowDp = 0)
        }
        val units = (remaining / totalWeight)
        val flexible = flexibleWeights.map { (it * units).toInt() }
        val used = fixedTotal + flexible.sum() + gaps
        // hand the rounding remainder to the last flexible child, so the total is exact
        val slack = availableDp - used
        val adjusted = if (flexible.isEmpty()) flexible
        else flexible.toMutableList().also { it[it.size - 1] += slack }
        return Distribution(fixed, adjusted, overflowDp = 0)
    }

    /** The result of a distribution. */
    data class Distribution(
        val fixed: List<Int>,
        val flexible: List<Int>,
        val overflowDp: Int
    ) {
        val overflows: Boolean get() = overflowDp > 0

        /** All children in order, fixed ones first. */
        fun sizes(): List<Int> = fixed + flexible
    }

    /**
     * A fitted row: several items with a gap, squeezed to fit a width.
     *
     * Items shrink in proportion to their slack rather than their size, so a wide item and
     * a narrow one lose the same *proportion of what they could afford to lose* — which is
     * what stops a row of chips from losing its smallest member first.
     */
    fun fitRow(itemWidths: List<Int>, gapDp: Int, availableDp: Int): List<Int> {
        if (itemWidths.isEmpty()) return emptyList()
        val gaps = gapDp * (itemWidths.size - 1)
        val total = itemWidths.sum() + gaps
        if (total <= availableDp) return itemWidths
        val deficit = total - availableDp
        val totalWidth = itemWidths.sum().toFloat()
        if (totalWidth <= 0f) return itemWidths.map { 0 }
        val shrunk = itemWidths.map { (it - deficit * (it / totalWidth)).toInt().coerceAtLeast(0) }
        // correct the rounding on the widest item, where one dp is least visible
        val correction = availableDp - gaps - shrunk.sum()
        val widest = shrunk.indexOf(shrunk.max())
        return shrunk.toMutableList().also { it[widest] += correction }
    }

    /**
     * A responsive inset: the horizontal margin a screen should use at a given width.
     *
     * Constant margins leave a tablet looking like a stretched phone; proportional ones
     * leave a phone with no margin at all. This interpolates between two anchors and is
     * flat below the first and above the second.
     */
    fun insetFor(
        widthDp: Float,
        phoneWidth: Float = 360f,
        phoneInset: Float = 16f,
        wideWidth: Float = 600f,
        wideInset: Float = 48f
    ): Float {
        if (widthDp <= phoneWidth) return phoneInset
        if (widthDp >= wideWidth) return wideInset
        val t = (widthDp - phoneWidth) / (wideWidth - phoneWidth)
        return phoneInset + (wideInset - phoneInset) * Easing.smoothstep(t)
    }

    /**
     * The maximum readable measure for body text, in dp.
     *
     * A line longer than about 75 characters is hard to track back from; this is why a
     * full-width paragraph on a tablet is unreadable even at a comfortable size.
     */
    fun maxMeasureDp(sizeSp: Float, characters: Int = 68, averageEm: Float = 0.5f): Float =
        sizeSp * averageEm * characters

    /**
     * Whether a container is wide enough for two columns.
     *
     * Two columns need each to be at least the minimum measure plus the gutter, or the
     * layout is worse than one column of the full width.
     */
    fun fitsTwoColumns(
        availableDp: Float,
        minimumColumnDp: Float = 280f,
        gutterDp: Float = 16f
    ): Boolean = availableDp >= minimumColumnDp * 2 + gutterDp

    /**
     * A snap position for a pager, given the requested offset.
     *
     * Snapping to the nearest page is easy to get wrong at the boundaries: rounding at the
     * last page can produce an index one past the end, and that index draws an empty page.
     */
    fun snapToPage(offsetDp: Float, pageWidthDp: Float, pageCount: Int): Int {
        if (pageWidthDp <= 0f || pageCount <= 0) return 0
        val raw = (offsetDp / pageWidthDp).roundToInt()
        return raw.coerceIn(0, pageCount - 1)
    }

    /** The offset of a page's left edge, which is the inverse of [snapToPage]. */
    fun pageOffset(page: Int, pageWidthDp: Float, pageCount: Int): Float {
        if (pageCount <= 0) return 0f
        return page.coerceIn(0, pageCount - 1) * pageWidthDp
    }

    /**
     * How much a scroll view can overscroll before it resists completely.
     *
     * The rubber-band function from every touch-based scroll view: initial movement tracks
     * the finger, then asymptotically approaches a maximum.
     */
    fun rubberBand(distance: Float, dimension: Float, coefficient: Float = 0.55f): Float {
        if (dimension <= 0f) return 0f
        val absDistance = abs(distance)
        val scaled = (1f - (1f / ((absDistance * coefficient / dimension) + 1f))) * dimension
        return scaled * if (distance < 0f) -1f else 1f
    }

    /**
     * The scroll offset at which a section header should stick.
     *
     * A sticky header pins when its section would otherwise have scrolled past its own
     * top edge; a header pins by its own height, not by the section's.
     */
    fun stickyOffsetFor(sectionTopDp: Float, headerHeightDp: Float): Float {
        // The header pins when the section's top reaches the header's own height above the
        // viewport top; below that it simply scrolls with the content. Returning
        // `sectionTop - headerHeight` unguarded gave 52 for a section at 20 with a 48 dp
        // header, i.e. a header pinned before its section had arrived.
        if (sectionTopDp <= headerHeightDp) return 0f
        return sectionTopDp - headerHeightDp
    }

    /**
     * Rounds every value in a layout to whole pixels, which is what prevents a half-pixel
     * seam between two adjacent surfaces.
     */
    fun toWholePixels(values: List<Float>): List<Int> = values.map { it.roundToInt() }

    /**
     * Compares two spacings for the property the eye cares about: is the ratio large
     * enough to read as hierarchy.
     */
    fun hasHierarchy(inner: Int, outer: Int): Boolean = readsAsSeparateGap(inner, outer)

    /**
     * The space a shadow needs beyond its own blur, so that a list does not clip it.
     *
     * A shadow of blur radius `r` extends about `2r` past the edge; clipping at the element
     * edge cuts it in half, which is a visible straight line where it was cut.
     */
    fun shadowExtentDp(blurRadiusDp: Float, offsetYDp: Float = 0f): Float =
        max(0f, blurRadiusDp * 2f + abs(offsetYDp))

    /**
     * The minimum touch target, and the amount of extra space a small control needs to
     * reach it invisibly.
     */
    const val MIN_TOUCH_DP = 48

    fun touchBleedFor(visualSizeDp: Float): Float = max(0f, (MIN_TOUCH_DP - visualSizeDp) / 2f)

    /** True when a control's visual size is large enough to touch without bleed. */
    fun meetsTouchTarget(visualSizeDp: Float): Boolean = visualSizeDp >= MIN_TOUCH_DP

    /**
     * A horizontal rule's alignment to the cap height of adjacent text, which is where it
     * looks correct rather than at the baseline.
     */
    fun ruleAlignToCapHeight(sizeSp: Float): Float = sizeSp * 0.36f

    /** The aspect ratio a container should take so that two elements share a baseline. */
    fun alignBaselines(ascentA: Float, ascentB: Float): Float = ascentB - ascentA

    /** The largest ratio a gap may take before the layout reads as broken rather than grouped. */
    const val MAX_GAP_RATIO = 8f

    /** True when a jump between two gaps is larger than the eye reads as a hierarchy. */
    fun isExcessiveJump(inner: Int, outer: Int): Boolean =
        inner > 0 && outer.toFloat() / inner > MAX_GAP_RATIO

    /**
     * Squeezes a set of gaps to preserve their ratios while making the total fit.
     *
     * What this is for: when a screen is short, every gap shrinks by the same factor, which
     * keeps the hierarchy. Shrinking the largest gap first destroys it, and shrinking the
     * smallest first makes the layout collide.
     */
    fun compressGaps(gaps: List<Int>, availableDp: Int, minimumDp: Int = 2): List<Int> {
        if (gaps.isEmpty()) return emptyList()
        val total = gaps.sum()
        if (total <= availableDp) return gaps
        val floorTotal = minimumDp * gaps.size
        if (floorTotal >= availableDp) return gaps.map { minimumDp }
        val headroom = availableDp - floorTotal
        val slackTotal = (total - floorTotal).toFloat()
        return gaps.map { gap ->
            val slack = gap - minimumDp
            minimumDp + (slack * (headroom / slackTotal)).toInt().coerceAtMost(slack)
        }
    }

    /** The gap between a label and the control it describes, in a form row. */
    fun formLabelGapDp(sizeSp: Float, dense: Boolean = false): Int =
        if (dense) max(2, (sizeSp * 0.15f).roundToInt()) else max(4, (sizeSp * 0.3f).roundToInt())

    /**
     * The inset for a screen's top edge under a status bar, given the bar's own content
     * height, so that a title is not hidden behind the clock.
     */
    fun statusBarInset(contentHeightDp: Float, extraDp: Float = 0f): Float =
        contentHeightDp + extraDp

    /**
     * The width a scroll indicator needs of clearance from the content it floats over.
     */
    fun scrollIndicatorClearanceDp(thumbWidthDp: Float = 3f, minimumGapDp: Float = 6f): Float =
        thumbWidthDp + minimumGapDp

    /**
     * The number of items that fit in a grid of a given width.
     *
     * The answer is a whole number of items whose cells are at least [minCellDp] wide, and
     * it is clamped to at least one — a grid that reports zero columns draws nothing.
     */
    fun columnsFor(availableDp: Float, minCellDp: Float, gutterDp: Float): Int {
        if (availableDp <= 0f || minCellDp <= 0f) return 1
        val n = ((availableDp + gutterDp) / (minCellDp + gutterDp)).toInt()
        return max(1, n)
    }

    /** The cell width a grid of [columns] produces. */
    fun cellWidthFor(availableDp: Float, columns: Int, gutterDp: Float): Float {
        if (columns <= 0) return availableDp
        val gutters = gutterDp * (columns - 1)
        return min(availableDp, (availableDp - gutters) / columns)
    }

    /** The aspect a media tile should take, cropped rather than letterboxed. */
    fun coverScale(
        mediaWidthDp: Float,
        mediaHeightDp: Float,
        frameWidthDp: Float,
        frameHeightDp: Float
    ): Float {
        if (mediaWidthDp <= 0f || mediaHeightDp <= 0f) return 1f
        return max(frameWidthDp / mediaWidthDp, frameHeightDp / mediaHeightDp)
    }
}
