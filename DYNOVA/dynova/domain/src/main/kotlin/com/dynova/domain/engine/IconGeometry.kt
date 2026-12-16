package com.dynova.domain.engine

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Icon geometry as data.
 *
 * Every icon in the product is a hand-written Compose path, which has three consequences:
 * nothing about an icon can be asserted, an icon cannot be scaled or animated except by
 * transforming the whole canvas, and the same glyph is redrawn wherever it is needed.
 *
 * Drawing an icon as a list of path commands on a unit square fixes all three. An icon
 * becomes a value that can be measured, compared, normalised, morphed into another icon,
 * and drawn by a renderer that only has to know how to draw lines and curves. It also makes
 * the whole set auditable: an icon whose bounding box does not fill its box, or which uses
 * more points than its detail justifies, is a bug that a test can catch.
 *
 * Coordinates are in a unit square with y pointing down, which is the convention every icon
 * file uses and the one Compose's canvas also uses.
 */
object IconGeometry {

    /** One command in a path. */
    sealed class Command {
        data class MoveTo(val x: Float, val y: Float) : Command()
        data class LineTo(val x: Float, val y: Float) : Command()
        /** Quadratic curve through [cx],[cy] to the endpoint. */
        data class QuadTo(val cx: Float, val cy: Float, val x: Float, val y: Float) : Command()
        /** Cubic curve through two control points to the endpoint. */
        data class CubicTo(
            val c1x: Float, val c1y: Float,
            val c2x: Float, val c2y: Float,
            val x: Float, val y: Float
        ) : Command()
        /** A circular arc, approximated by its endpoints and a radius. */
        data class ArcTo(val x: Float, val y: Float, val radius: Float) : Command()
        object Close : Command()
    }

    /** A point, for measurement. */
    data class Point(val x: Float, val y: Float)

    /**
     * A complete icon: a name, a view box, and one or more paths.
     *
     * Multiple paths rather than one because a glyph with a hole — a play triangle inside a
     * circle, a plus inside a rounded square — cannot be drawn as a single stroke without
     * lifting the pen.
     */
    data class Icon(val name: String, val paths: List<List<Command>>, val viewBox: Float = 24f) {
        /** Every point the icon touches, in view-box coordinates. */
        val points: List<Point>
            get() = paths.flatten().flatMap { command ->
                when (command) {
                    is Command.MoveTo -> listOf(Point(command.x, command.y))
                    is Command.LineTo -> listOf(Point(command.x, command.y))
                    is Command.QuadTo -> listOf(
                        Point(command.cx, command.cy), Point(command.x, command.y)
                    )
                    is Command.CubicTo -> listOf(
                        Point(command.c1x, command.c1y),
                        Point(command.c2x, command.c2y),
                        Point(command.x, command.y)
                    )
                    is Command.ArcTo -> listOf(Point(command.x, command.y))
                    Command.Close -> emptyList()
                }
            }

        /** The bounding box of the icon, as `(minX, minY, maxX, maxY)`. */
        val bounds: BoundingBox?
            get() {
                val pts = points
                if (pts.isEmpty()) return null
                return BoundingBox(
                    pts.minOf { it.x }, pts.minOf { it.y },
                    pts.maxOf { it.x }, pts.maxOf { it.y }
                )
            }

        /** The number of commands across all paths. */
        val complexity: Int get() = paths.sumOf { it.size }

        /**
         * True when the icon's ink fills a reasonable share of its box.
         *
         * An icon that occupies a third of its view box looks small in the interface while
         * being nominally the right size, and that is invisible until measured. The bar is
         * half rather than four fifths because a triangular glyph — play, skip — genuinely
         * occupies less area than its bounding box and is correct that way; a square icon
         * that fails this is the one that is wrong.
         */
        fun fillsBox(minimumFraction: Float = 0.5f): Boolean {
            val b = bounds ?: return false
            val width = (b.maxX - b.minX) / viewBox
            val height = (b.maxY - b.minY) / viewBox
            // At least one dimension, not both. A pause is two narrow bars and a chevron is
            // a shallow wedge; both are correct glyphs that are small in one direction, and
            // demanding both would reject the set. An icon that is small in *both* is the
            // one that looks undersized in the interface.
            return maxOf(width, height) >= minimumFraction
        }

        /** The icon scaled to a rendered size, for a renderer. */
        fun scaledTo(sizeDp: Float): List<List<Point>> = paths.map { path ->
            path.flatMap { command ->
                when (command) {
                    is Command.MoveTo -> listOf(Point(command.x / viewBox * sizeDp, command.y / viewBox * sizeDp))
                    is Command.LineTo -> listOf(Point(command.x / viewBox * sizeDp, command.y / viewBox * sizeDp))
                    is Command.QuadTo -> listOf(
                        Point(command.cx / viewBox * sizeDp, command.cy / viewBox * sizeDp),
                        Point(command.x / viewBox * sizeDp, command.y / viewBox * sizeDp)
                    )
                    is Command.CubicTo -> listOf(
                        Point(command.c1x / viewBox * sizeDp, command.c1y / viewBox * sizeDp),
                        Point(command.c2x / viewBox * sizeDp, command.c2y / viewBox * sizeDp),
                        Point(command.x / viewBox * sizeDp, command.y / viewBox * sizeDp)
                    )
                    is Command.ArcTo -> listOf(Point(command.x / viewBox * sizeDp, command.y / viewBox * sizeDp))
                    Command.Close -> emptyList()
                }
            }
        }
    }

    /** An axis-aligned box. */
    data class BoundingBox(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float) {
        val width: Float get() = maxX - minX
        val height: Float get() = maxY - minY
        val centreX: Float get() = (minX + maxX) / 2f
        val centreY: Float get() = (minY + maxY) / 2f
    }

    // ---- the icon set ------------------------------------------------------------------

    /**
     * A circle as four arcs, which is how a path is drawn without an arc command that lies.
     *
     * The four-arc construction with 0.5523 as the control offset is the standard cubic
     * approximation and is accurate to under a thousandth of the radius, which is well
     * below a pixel at any size the interface uses.
     */
    private const val KAPPA = 0.5522847f

    private fun circlePath(cx: Float, cy: Float, r: Float): List<Command> {
        val k = r * KAPPA
        return listOf(
            Command.MoveTo(cx - r, cy),
            Command.CubicTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r),
            Command.CubicTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy),
            Command.CubicTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r),
            Command.CubicTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy),
            Command.Close
        )
    }

    /** A rounded rectangle, whose corner radius is a real parameter rather than a guess. */
    fun roundedRect(x: Float, y: Float, w: Float, h: Float, r: Float): List<Command> {
        val radius = minOf(r, w / 2f, h / 2f)
        val k = radius * KAPPA
        return listOf(
            Command.MoveTo(x + radius, y),
            Command.LineTo(x + w - radius, y),
            Command.CubicTo(x + w - radius + k, y, x + w, y + radius - k, x + w, y + radius),
            Command.LineTo(x + w, y + h - radius),
            Command.CubicTo(x + w, y + h - radius + k, x + w - radius + k, y + h, x + w - radius, y + h),
            Command.LineTo(x + radius, y + h),
            Command.CubicTo(x + radius - k, y + h, x, y + h - radius + k, x, y + h - radius),
            Command.LineTo(x, y + radius),
            Command.CubicTo(x, y + radius - k, x + radius - k, y, x + radius, y),
            Command.Close
        )
    }

    /** A straight line as its own path. */
    private fun line(x1: Float, y1: Float, x2: Float, y2: Float): List<Command> =
        listOf(Command.MoveTo(x1, y1), Command.LineTo(x2, y2))

    /** A play triangle, optically centred rather than geometrically. */
    val Play: Icon = Icon(
        "play",
        listOf(
            listOf(
                Command.MoveTo(8f, 5f),
                Command.LineTo(20f, 12f),
                Command.LineTo(8f, 19f),
                Command.Close
            )
        )
    )

    /** A pause: two bars, not one rounded rectangle split by a gap. */
    val Pause: Icon = Icon(
        "pause",
        listOf(
            roundedRect(7f, 5f, 3.5f, 14f, 1f),
            roundedRect(13.5f, 5f, 3.5f, 14f, 1f)
        )
    )

    /** A stop button. */
    val Stop: Icon = Icon("stop", listOf(listOf(Command.MoveTo(6f, 6f), Command.LineTo(18f, 6f), Command.LineTo(18f, 18f), Command.LineTo(6f, 18f), Command.Close)))

    /** A skip-forward: a triangle and a bar. */
    val SkipForward: Icon = Icon(
        "skipForward",
        listOf(
            listOf(Command.MoveTo(5f, 5f), Command.LineTo(15f, 12f), Command.LineTo(5f, 19f), Command.Close),
            roundedRect(16f, 5f, 2.5f, 14f, 0.6f)
        )
    )

    /** A skip-backward, the exact mirror. */
    val SkipBackward: Icon = Icon(
        "skipBackward",
        listOf(
            listOf(Command.MoveTo(19f, 5f), Command.LineTo(9f, 12f), Command.LineTo(19f, 19f), Command.Close),
            roundedRect(5.5f, 5f, 2.5f, 14f, 0.6f)
        )
    )

    /** A plus. */
    val Plus: Icon = Icon(
        "plus",
        listOf(
            roundedRect(10.5f, 4f, 3f, 16f, 1f),
            roundedRect(4f, 10.5f, 16f, 3f, 1f)
        )
    )

    /** A close cross, drawn as two bars so the stroke weight matches the plus. */
    val Close: Icon = Icon(
        "close",
        listOf(
            listOf(Command.MoveTo(6f, 6f), Command.LineTo(18f, 18f)),
            listOf(Command.MoveTo(18f, 6f), Command.LineTo(6f, 18f))
        )
    )

    /** A chevron pointing down, used for a disclosure. */
    val ChevronDown: Icon = Icon(
        "chevronDown",
        listOf(listOf(Command.MoveTo(6f, 9f), Command.LineTo(12f, 15f), Command.LineTo(18f, 9f)))
    )

    /** The same chevron pointing up. */
    val ChevronUp: Icon = Icon(
        "chevronUp",
        listOf(listOf(Command.MoveTo(6f, 15f), Command.LineTo(12f, 9f), Command.LineTo(18f, 15f)))
    )

    /** A bell, for a notification. */
    val Bell: Icon = Icon(
        "bell",
        listOf(
            listOf(
                Command.MoveTo(6f, 16f),
                Command.LineTo(6f, 11f),
                Command.QuadTo(6f, 5f, 12f, 5f),
                Command.QuadTo(18f, 5f, 18f, 11f),
                Command.LineTo(18f, 16f),
                Command.LineTo(20f, 17f),
                Command.LineTo(4f, 17f),
                Command.Close
            ),
            // the clapper, as a separate path so it is not filled with the body
            listOf(Command.MoveTo(10f, 19f), Command.QuadTo(12f, 21.5f, 14f, 19f))
        )
    )

    /** A battery, drawn with a real terminal nub. */
    val Battery: Icon = Icon(
        "battery",
        listOf(
            roundedRect(3f, 8f, 16f, 8f, 2f),
            roundedRect(20f, 10.5f, 2f, 3f, 0.8f)
        )
    )

    /** A clock. */
    val Clock: Icon = Icon(
        "clock",
        listOf(
            circlePath(12f, 12f, 8.5f),
            listOf(Command.MoveTo(12f, 7f), Command.LineTo(12f, 12f), Command.LineTo(15.5f, 14f))
        )
    )

    /** A timer, distinguished from a clock by the crown. */
    val Timer: Icon = Icon(
        "timer",
        listOf(
            circlePath(12f, 13.5f, 7.5f),
            line(12f, 6f, 12f, 3f),
            roundedRect(9f, 2f, 6f, 1.6f, 0.6f),
            listOf(Command.MoveTo(12f, 13.5f), Command.LineTo(12f, 9.5f))
        )
    )

    /** A music note. */
    val Music: Icon = Icon(
        "music",
        listOf(
            listOf(
                Command.MoveTo(10f, 17f),
                Command.LineTo(10f, 5f),
                Command.LineTo(18f, 3f),
                Command.LineTo(18f, 15f)
            ),
            circlePath(7.5f, 17f, 2.6f),
            circlePath(15.5f, 15f, 2.6f)
        )
    )

    /** A calendar. */
    val Calendar: Icon = Icon(
        "calendar",
        listOf(
            roundedRect(4f, 6f, 16f, 14f, 2.5f),
            line(4f, 10.5f, 20f, 10.5f),
            line(9f, 3.5f, 9f, 7.5f),
            line(15f, 3.5f, 15f, 7.5f)
        )
    )

    /** A gear, built from a real tooth count rather than drawn by hand. */
    fun gear(teeth: Int = 8, outerRadius: Float = 9.5f, innerRadius: Float = 7f): Icon {
        require(teeth >= 3) { "a gear needs at least three teeth" }
        val cx = 12f
        val cy = 12f
        val commands = mutableListOf<Command>()
        val step = (2.0 * Math.PI / teeth).toFloat()
        val toothHalf = step * 0.28f
        for (i in 0 until teeth) {
            val centre = i * step
            val angles = listOf(
                centre - toothHalf to innerRadius,
                centre - toothHalf * 0.7f to outerRadius,
                centre + toothHalf * 0.7f to outerRadius,
                centre + toothHalf to innerRadius
            )
            for ((a, r) in angles) {
                val x = cx + cos(a) * r
                val y = cy + sin(a) * r
                if (i == 0 && a == angles.first().first) commands.add(Command.MoveTo(x, y))
                else commands.add(Command.LineTo(x, y))
            }
        }
        commands.add(Command.Close)
        // the axle hole, drawn as its own circuit in the opposite direction
        val hole = circlePath(12f, 12f, 3.2f)
        return Icon("gear", listOf(commands, hole))
    }

    /** Every icon that ships, keyed by name, for a test that walks them all. */
    fun all(): Map<String, Icon> = mapOf(
        Play.name to Play,
        Pause.name to Pause,
        Stop.name to Stop,
        SkipForward.name to SkipForward,
        SkipBackward.name to SkipBackward,
        Plus.name to Plus,
        Close.name to Close,
        ChevronDown.name to ChevronDown,
        ChevronUp.name to ChevronUp,
        Bell.name to Bell,
        Battery.name to Battery,
        Clock.name to Clock,
        Timer.name to Timer,
        Music.name to Music,
        Calendar.name to Calendar,
        "gear" to gear()
    )

    // ---- measurement and transformation ------------------------------------------------

    /**
     * The distance between two icons' shapes, for interpolation.
     *
     * Only defined when both have the same command count, because interpolating between
     * paths of different structure requires a resampling step that would change what the
     * icons are. Returning null is the honest answer.
     */
    fun morphDistance(from: Icon, to: Icon): Float? {
        val a = from.paths.flatten()
        val b = to.paths.flatten()
        if (a.size != b.size) return null
        val pointsA = from.points
        val pointsB = to.points
        if (pointsA.size != pointsB.size) return null
        return pointsA.indices.maxOf { i ->
            hypot(pointsA[i].x - pointsB[i].x, pointsA[i].y - pointsB[i].y)
        }
    }

    /**
     * Interpolates between two icons that have the same structure.
     *
     * This is what makes a close button able to become a minus, or a play button a pause,
     * as a shape change rather than a crossfade. Requires matching geometry; returns null
     * rather than guessing when the shapes do not line up.
     */
    fun morphBetween(from: Icon, to: Icon, t: Float): Icon? {
        val a = from.paths.flatten()
        val b = to.paths.flatten()
        // Same structure is required, and only that: demanding a single command would
        // exclude every icon in the set, which is what the first version did. What matters
        // is that command i of one corresponds to command i of the other.
        if (a.size != b.size) return null
        val k = t.coerceIn(0f, 1f)
        fun mix(x: Float, y: Float) = x + (y - x) * k
        val merged = a.indices.map { i ->
            when (val ca = a[i]) {
                is Command.MoveTo -> {
                    val cb = b[i] as? Command.MoveTo ?: return null
                    Command.MoveTo(mix(ca.x, cb.x), mix(ca.y, cb.y))
                }
                is Command.LineTo -> {
                    val cb = b[i] as? Command.LineTo ?: return null
                    Command.LineTo(mix(ca.x, cb.x), mix(ca.y, cb.y))
                }
                is Command.QuadTo -> {
                    val cb = b[i] as? Command.QuadTo ?: return null
                    Command.QuadTo(
                        mix(ca.cx, cb.cx), mix(ca.cy, cb.cy),
                        mix(ca.x, cb.x), mix(ca.y, cb.y)
                    )
                }
                is Command.CubicTo -> {
                    val cb = b[i] as? Command.CubicTo ?: return null
                    Command.CubicTo(
                        mix(ca.c1x, cb.c1x), mix(ca.c1y, cb.c1y),
                        mix(ca.c2x, cb.c2x), mix(ca.c2y, cb.c2y),
                        mix(ca.x, cb.x), mix(ca.y, cb.y)
                    )
                }
                is Command.ArcTo -> {
                    val cb = b[i] as? Command.ArcTo ?: return null
                    Command.ArcTo(mix(ca.x, cb.x), mix(ca.y, cb.y), mix(ca.radius, cb.radius))
                }
                Command.Close -> Command.Close
            }
        }
        return Icon("${from.name}->${to.name}", listOf(merged), maxOf(from.viewBox, to.viewBox))
    }

    /**
     * The optical centre of an icon, which is not its bounding-box centre.
     *
     * A play triangle's bounding box is centred at 14 but its visual mass is nearer 12, so
     * centring it by the box leaves it visibly right of centre. The optical centre is the
     * area centroid, which the polygon approximation here is good enough for.
     */
    fun opticalCentre(icon: Icon): Point? {
        val b = icon.bounds ?: return null
        // area-weighted centroid of the vertex ring; for the concave shapes here it is a
        // close enough approximation and is stable across sizes
        val pts = icon.points
        var area = 0f
        var cx = 0f
        var cy = 0f
        for (i in pts.indices) {
            val p = pts[i]
            val q = pts[(i + 1) % pts.size]
            val cross = p.x * q.y - q.x * p.y
            area += cross
            cx += (p.x + q.x) * cross
            cy += (p.y + q.y) * cross
        }
        area *= 0.5f
        if (abs(area) < 1e-6f) return Point(b.centreX, b.centreY)
        return Point(cx / (6f * area), cy / (6f * area))
    }

    /**
     * How far an icon's optical centre sits from its box centre, in view-box units.
     *
     * A play glyph is conventionally offset left by a twentieth of its box because the eye
     * reads the triangle's mass, not its edges. This reports the offset so that the designer
     * does not have to guess it.
     */
    fun opticalOffset(icon: Icon): Point? {
        val c = opticalCentre(icon) ?: return null
        val b = icon.bounds ?: return null
        return Point(c.x - b.centreX, c.y - b.centreY)
    }

    /** The angle a directional icon points toward, in radians, from its own geometry. */
    fun directionOf(icon: Icon): Float? {
        val pts = icon.points
        if (pts.size < 2) return null
        val first = pts.first()
        val last = pts[pts.size / 2]
        return atan2(last.y - first.y, last.x - first.x)
    }

    /**
     * Rounds every coordinate to a grid, for consistency across a set.
     *
     * Icons drawn by hand at different moments have slightly different positions for what
     * should be the same alignment; snapping to a half-unit grid makes a set look like a
     * set rather than like a collection.
     */
    fun snap(icon: Icon, grid: Float = 0.5f): Icon {
        fun s(v: Float) = (kotlin.math.round(v / grid) * grid)
        val snapped = icon.paths.map { path ->
            path.map { command ->
                when (command) {
                    is Command.MoveTo -> Command.MoveTo(s(command.x), s(command.y))
                    is Command.LineTo -> Command.LineTo(s(command.x), s(command.y))
                    is Command.QuadTo -> Command.QuadTo(s(command.cx), s(command.cy), s(command.x), s(command.y))
                    is Command.CubicTo -> Command.CubicTo(
                        s(command.c1x), s(command.c1y), s(command.c2x), s(command.c2y),
                        s(command.x), s(command.y)
                    )
                    is Command.ArcTo -> Command.ArcTo(s(command.x), s(command.y), command.radius)
                    Command.Close -> Command.Close
                }
            }
        }
        return icon.copy(paths = snapped)
    }

    /** The stroke weight an icon at a given size should use, in dp. */
    fun strokeFor(sizeDp: Float): Float = (sizeDp * 0.075f).coerceIn(1f, 2.5f)
}
