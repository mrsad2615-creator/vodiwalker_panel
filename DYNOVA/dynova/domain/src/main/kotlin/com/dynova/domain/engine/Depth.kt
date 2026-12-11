package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Depth: what is in front of what, and why.
 *
 * The app has no z-order model. Every overlay is positioned by a literal number in its own
 * composable and drawn in whatever order the composition happens to produce, which means
 * two things that should be related — a sheet and the dialog that opens from it — have no
 * relationship at all. That works until it does not, and then it fails in ways that look
 * like rendering bugs: a bubble drawn behind the capsule it detached from, a scrim that
 * does not cover a toolbar, a dialog that a notification banner draws on top of.
 *
 * This module gives the layer stack a name and an order, so that "is this in front?"
 * becomes a question with an answer.
 *
 * The numbering leaves gaps on purpose. A layer is not a number in a sequence; it is a
 * *region* of z-space, and the gaps are where future layers go without renumbering
 * everything that refers to the existing ones.
 */
object Depth {

    /**
     * The layer stack, bottom to top.
     *
     * The spacing between values is not decorative. Within a layer, two sibling elements may
     * need to overlap by a unit or two — a bubble nudging past another bubble — and that has
     * to remain possible without either of them escaping its layer.
     */
    enum class Layer(val z: Int) {
        /** The screen's own background. */
        BACKGROUND(0),

        /** Content that scrolls beneath everything else. */
        CONTENT(100),

        /** The island itself, above the content it floats over. */
        ISLAND(200),

        /** Bubbles that have detached from the island but still belong to it. */
        BUBBLE(250),

        /** Persistent chrome: a navigation bar, a tool rail. */
        CHROME(300),

        /** A sheet that covers part of the screen. */
        SHEET(400),

        /** The scrim beneath a modal. */
        SCRIM(450),

        /** A modal dialog. */
        DIALOG(500),

        /** A transient banner or toast above everything. */
        BANNER(600),

        /** A system-level overlay: a permission prompt, a call screen. */
        SYSTEM(700);

        /** The highest z permitted inside this layer before it would collide with the next. */
        fun ceiling(): Int = (entries.getOrNull(ordinal + 1)?.z ?: (z + 100)) - 1

        /**
         * The largest offset a placement may take inside this layer.
         *
         * Derived from the band rather than declared separately, so there is exactly one
         * place that decides how tall a layer is.
         */
        fun maxOffset(): Int = (ceiling() - z).coerceAtLeast(0)

        /** True when this layer is drawn above [other]. */
        fun isAbove(other: Layer): Boolean = z > other.z

        /** True when this layer should carry a scrim beneath it. */
        val isModal: Boolean get() = this == SHEET || this == SCRIM || this == DIALOG || this == SYSTEM

        /** The layer beneath this one, or null for the background. */
        fun below(): Layer? = entries.getOrNull(ordinal - 1)
    }

    /**
     * A placement inside a layer.
     *
     * The layer decides the region; the offset decides the position within it. Two bubbles
     * at offsets 0 and 12 keep their relative order no matter what else is on screen,
     * because both are inside [Layer.BUBBLE] and nothing else can slip between them.
     */
    data class Placement(val layer: Layer, val offset: Int = 0) {
        init {
            // The offset is bounded by the layer's own band, not by a shared 0..99. Those
            // two numbers disagreed: a placement could be constructed with an offset that
            // put it in the layer above, which is how a bubble ends up drawn over a dialog.
            require(offset in 0..layer.maxOffset()) {
                "${layer.name} offset must be 0..${layer.maxOffset()}, was $offset"
            }
        }

        /** The absolute z. */
        val z: Int get() = layer.z + offset

        /** The same layer position, raised by the given offset. */
        fun nudged(by: Int): Placement = copy(offset = (offset + by).coerceIn(0, layer.maxOffset()))

        /** True when this placement draws above [other]. */
        fun isAbove(other: Placement): Boolean = z > other.z

        /**
         * The layer this placement would collide with if nudged too far.
         *
         * The test is against the layer's own ceiling, not against an arbitrary window:
         * an earlier version compared the next layer's base z with `z + 100`, and since the
         * next layer typically sits only fifty units up, every placement at offset zero
         * reported a collision with the layer above it.
         */
        fun collidesWith(): Layer? =
            if (z >= layer.ceiling()) Layer.entries.getOrNull(layer.ordinal + 1) else null
    }

    /**
     * The default placement for a kind of surface.
     *
     * A single table rather than the same `when` written four times in four composables —
     * which is what the app has now, and which is how a bubble ends up above a dialog.
     */
    fun placementOf(kind: Surface): Placement = Placement(
        when (kind) {
            Surface.SCREEN_BACKGROUND -> Layer.BACKGROUND
            Surface.SCROLLING_CONTENT -> Layer.CONTENT
            Surface.ISLAND -> Layer.ISLAND
            Surface.DETACHED_BUBBLE -> Layer.BUBBLE
            Surface.TOOLBAR -> Layer.CHROME
            Surface.BOTTOM_SHEET -> Layer.SHEET
            Surface.MODAL_SCRIM -> Layer.SCRIM
            Surface.DIALOG -> Layer.DIALOG
            Surface.TOAST -> Layer.BANNER
            Surface.SYSTEM_PROMPT -> Layer.SYSTEM
        }
    )

    /** The kinds of surface the interface actually draws. */
    enum class Surface {
        SCREEN_BACKGROUND, SCROLLING_CONTENT, ISLAND, DETACHED_BUBBLE,
        TOOLBAR, BOTTOM_SHEET, MODAL_SCRIM, DIALOG, TOAST, SYSTEM_PROMPT
    }

    /**
     * Sorts surfaces into draw order.
     *
     * A stable sort, because two elements in the same layer with the same offset must keep
     * their declared order — otherwise a list's rows shuffle whenever it recomposes.
     */
    fun drawOrder(placements: List<Placement>): List<Placement> =
        placements.sortedWith(compareBy { it.z })

    /** The topmost placement of a set, or null when it is empty. */
    fun topmost(placements: List<Placement>): Placement? = placements.maxByOrNull { it.z }

    /** The bottommost placement of a set, or null when it is empty. */
    fun bottommost(placements: List<Placement>): Placement? = placements.minByOrNull { it.z }

    /**
     * Whether two placements overlap in z far enough to interleave.
     *
     * Distinct from "is one above the other": two placements in adjacent layers are ordered
     * but do not interleave, and that distinction decides whether a shadow can be drawn
     * between them.
     */
    fun canInterleave(a: Placement, b: Placement): Boolean =
        a.layer == b.layer && a.offset != b.offset

    /**
     * The z a scrim should take, given the modal it belongs to.
     *
     * A scrim sits directly beneath its modal but above everything else, which means it
     * cannot simply be [Layer.SCRIM] — it has to be relative to the modal, or a dialog over
     * a sheet gets a scrim that hides the sheet's own header.
     */
    fun scrimFor(modal: Placement): Placement =
        Placement(modal.layer, max(0, modal.offset - 1))

    /**
     * How much a surface at a given depth should be dimmed by the scrim above it.
     *
     * A modal dims what is behind it; how much depends on how far behind, because a sheet
     * one layer down should stay legible and a background four layers down should not.
     */
    fun dimmingFor(depthBelow: Int, maximum: Float = 0.55f): Float {
        if (depthBelow <= 0) return 0f
        // the first layer down is dimmed least; by four layers the dimming saturates
        val saturated = min(1f, depthBelow / 4f)
        return maximum * Easing.smoothstep(saturated)
    }

    /**
     * Whether a surface is still reachable by touch, given what is above it.
     *
     * A scrim blocks everything beneath it; a banner blocks only the area it covers. The
     * distinction is the entire reason this function exists rather than "is any modal open".
     */
    fun isInteractive(placement: Placement, blockersAbove: List<Placement>): Boolean {
        for (blocker in blockersAbove) {
            if (blocker.z > placement.z && blocker.layer.isModal) return false
        }
        return true
    }

    /**
     * A shadow's strength for a surface, given what is behind it.
     *
     * A surface over another raised surface casts almost nothing — the two are close
     * together — while the same surface over a flat background casts its full shadow. Using
     * one shadow computed from the layer's own elevation gets this wrong for every nested
     * case, which is most of them.
     */
    fun shadowStrengthFor(placement: Placement, backdrop: Placement?, base: Float = 1f): Float {
        if (backdrop == null) return base
        val gap = placement.z - backdrop.z
        if (gap <= 0) return 0f
        // Normalised against the gap a sheet-to-content stack produces, which is the
        // shallowest real case. Dividing by 150 made a dialog over a sheet (100 units) keep
        // two thirds of its shadow, so a nested surface looked as far off as a floating one —
        // the opposite of what depth is supposed to communicate.
        return base * min(1f, gap / 400f)
    }

    /**
     * The parallax rate a layer moves at during a scroll.
     *
     * The background moves slowest and the foreground fastest, which is the only thing that
     * makes a scroll feel like depth. The rates are bounded so that nothing drifts far
     * enough to leave its own bounds.
     */
    fun parallaxRate(layer: Layer): Float = when (layer) {
        Layer.BACKGROUND -> 0.4f
        Layer.CONTENT -> 1f
        Layer.ISLAND -> 1.08f
        Layer.BUBBLE -> 1.12f
        Layer.CHROME -> 0f
        Layer.SHEET, Layer.SCRIM, Layer.DIALOG, Layer.BANNER, Layer.SYSTEM -> 0f
    }

    /** True when a layer should not move with a scroll at all. */
    fun isFixed(layer: Layer): Boolean = parallaxRate(layer) == 0f

    /**
     * The offset a layer should be drawn at, given a scroll offset.
     *
     * Fixed layers stay at zero; a sheet that is being dragged tracks its own drag rather
     * than the scroll, which is why this returns zero for it rather than a rate.
     */
    fun offsetFor(layer: Layer, scrollOffsetDp: Float): Float {
        if (isFixed(layer)) return 0f
        return -scrollOffsetDp * parallaxRate(layer)
    }

    /**
     * Whether a surface has scrolled far enough past the top to be hidden behind the
     * chrome.
     */
    fun isOccludedByChrome(contentTopDp: Float, chromeHeightDp: Float): Boolean =
        contentTopDp + chromeHeightDp <= 0f

    /**
     * The number of layers between two surfaces, which is what depth-based effects scale
     * with.
     */
    fun layersBetween(a: Placement, b: Placement): Int {
        val lo = min(a.layer.ordinal, b.layer.ordinal)
        val hi = max(a.layer.ordinal, b.layer.ordinal)
        return hi - lo
    }

    /**
     * True when a placement is legal: inside its layer and not colliding with the next.
     */
    fun isLegal(placement: Placement): Boolean =
        placement.z >= placement.layer.z && placement.z <= placement.layer.ceiling()

    /**
     * The full draw list for a screen, sorted and with every illegal placement reported.
     *
     * The reporting half matters more than the sorting half: a placement that has been
     * nudged past its own layer is a bug that draws correctly on one screen and wrongly on
     * another, depending on what else is composed.
     */
    fun assemble(placements: List<Placement>): Assembly {
        val illegal = placements.filterNot { isLegal(it) }
        return Assembly(drawOrder(placements), illegal)
    }

    /** The result of assembling a screen's surfaces. */
    data class Assembly(val ordered: List<Placement>, val illegal: List<Placement>) {
        val isValid: Boolean get() = illegal.isEmpty()

        /** The topmost surface, which is the one a back press should dismiss. */
        val top: Placement? get() = ordered.lastOrNull()

        /** The number of distinct layers in use. */
        val layerCount: Int get() = ordered.map { it.layer }.toSet().size
    }

    /**
     * The layer a back press should act on: the topmost modal, or null when there is none.
     *
     * The reason this is here rather than in a navigation controller: whether something is
     * dismissible is a property of the layer stack, and a screen that guesses by checking
     * three booleans gets the order wrong as soon as two things are open.
     */
    fun dismissibleOnBack(placements: List<Placement>): Placement? =
        placements.filter { it.layer.isModal }.maxByOrNull { it.z }

    /**
     * The maximum number of layers a screen may stack before it stops being readable.
     *
     * Beyond about four simultaneous surfaces a phone screen has no content left; a fifth
     * is a design problem rather than a z-order problem, and saying so here is cheaper than
     * discovering it in a screenshot.
     */
    const val MAX_SIMULTANEOUS_SURFACES = 4

    /** True when a screen is over-stacked. */
    fun isOverStacked(placements: List<Placement>): Boolean =
        placements.map { it.layer }.toSet().size > MAX_SIMULTANEOUS_SURFACES

    /**
     * The distance from a surface to the one directly above it, in z.
     *
     * Used by depth effects: a bubble that has just detached is a few units above the
     * capsule, and the gap decides how much it separates.
     */
    fun gapToAbove(placement: Placement, above: Placement?): Int? =
        if (above == null || above.z <= placement.z) null else above.z - placement.z

    /** True when two placements are in the same layer. */
    fun sameLayer(a: Placement, b: Placement): Boolean = a.layer == b.layer

    /** The offset needed to place one surface directly above another. */
    fun offsetAbove(other: Placement): Int = (other.offset + 1).coerceAtMost(other.layer.maxOffset())

    /** True when a placement sits exactly at the base of its layer. */
    fun isBaseOfLayer(placement: Placement): Boolean = placement.offset == 0

    /**
     * The z a detached bubble should take when several detach at once.
     *
     * Newer bubbles go on top, and the order is stable across recompositions because it is
     * derived from the count rather than from composition order.
     */
    fun bubbleZ(index: Int): Int =
        // One unit per bubble, not two. The bubble layer is fifty units tall, so at two
        // units each the twenty-fifth bubble left the layer entirely — and the tests caught
        // it at the fiftieth. One unit is also the correct spacing: bubbles never need to
        // interleave, they only need to be distinguishable.
        Layer.BUBBLE.z + min(49, max(0, index))

    /** The z a second, third, and later toast takes so that stacked toasts do not hide. */
    fun toastZ(index: Int): Int =
        Layer.BANNER.z + min(99, max(0, index)) * 3

    /**
     * Whether a surface would be drawn outside the screen's own bounds, which is a clipping
     * question rather than a z question but is decided by the same placement.
     */
    fun isOffScreen(offsetX: Float, width: Float, screenWidth: Float, tolerance: Float = 0.5f): Boolean =
        offsetX + width <= tolerance || offsetX >= screenWidth - tolerance

    /** The overlap area of two axis-aligned rectangles, in dp². */
    fun overlapArea(
        ax: Float, ay: Float, aw: Float, ah: Float,
        bx: Float, by: Float, bw: Float, bh: Float
    ): Float {
        val dx = max(0f, min(ax + aw, bx + bw) - max(ax, bx))
        val dy = max(0f, min(ay + ah, by + bh) - max(ay, by))
        return dx * dy
    }

    /**
     * Whether two surfaces overlap enough to need a separation effect.
     *
     * A shadow or a blur is wasted work when two surfaces do not touch, and a test can
     * assert that a bubble which has floated away is no longer paying for one.
     */
    fun needsSeparation(
        ax: Float, ay: Float, aw: Float, ah: Float,
        bx: Float, by: Float, bw: Float, bh: Float,
        minimumOverlapDp2: Float = 4f
    ): Boolean = overlapArea(ax, ay, aw, ah, bx, by, bw, bh) >= minimumOverlapDp2

    /** The absolute distance between two z values. */
    fun zDistance(a: Placement, b: Placement): Int = abs(a.z - b.z)
}
