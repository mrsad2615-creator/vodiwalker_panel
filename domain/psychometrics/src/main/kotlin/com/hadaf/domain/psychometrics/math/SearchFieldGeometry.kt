package com.hadaf.domain.psychometrics.math

import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.tan

/**
 * Layout maths for a visual-search display drawn on a receding ground plane.
 *
 * Why a plane and not a flat grid: a search task is a task about *where attention has to travel*.
 * A flat grid gives every item the same size, the same clarity and the same cost, which is a lie
 * about how looking works — objects further from the gaze point are harder to resolve, and objects
 * that sit behind others in a scene are partly hidden. Laying the array on a ground plane tilts it
 * into depth, and depth then carries three honest quantities at once: size, vertical position and
 * how much of the field is spent travelling rather than inspecting.
 *
 * What this object does **not** do: it does not claim the rendered scene is a psychophysical model
 * of crowding. Screen overlap (one marker covering another) is geometry; crowding (identification of
 * a flanked target degrading in the parafovea) is a separate, distance-in-degrees phenomenon with
 * its own measurement. The two are kept apart on purpose — see [eccentricityDegrees] for the only
 * place where visual angle enters, and the sources below for why the distinction matters.
 *
 * Sources
 * - Treisman, A., & Gelade, G. (1980). A feature-integration theory of attention. *Cognitive
 *   Psychology*, 12(1), 97–136. Pop-out search versus serial search; the reason set size and
 *   distractor similarity are the variables worth rendering.
 * - Wolfe, J. M. (2021). Guided Search 6.0: An updated model of visual search. *Psychonomic
 *   Bulletin & Review*, 28, 1060–1094. Attention guidance by feature contrast.
 * - Bouma, H. (1970). Interaction effects in parafoveal letter recognition. *Nature*, 226, 177–178.
 *   The crowding zone scales with eccentricity; the reason [eccentricityDegrees] is reported.
 * - Eriksen, B. A., & Eriksen, C. W. (1974). Effects of noise letters upon the identification of a
 *   target letter in a nonsearch task. *Perception & Psychophysics*, 16(1), 143–149. Flanker
 *   distance, the ancestor of "how close is too close" in a dense array.
 */
object SearchFieldGeometry {

    /** What a marker means to the task. The renderer draws them differently; the maths does not care. */
    enum class Kind { TARGET, DISTRACTOR }

    /**
     * A marker before projection.
     *
     * @param lateral position across the field in field units, −1 is the left edge, 0 is straight
     *   ahead, +1 the right edge.
     * @param depth 0 at the viewer's feet, 1 at the horizon. Values are clamped, not rejected: a
     *   renderer that asks for depth 1.4 gets the far edge and a marker that is visibly tiny, which
     *   is a better failure than an exception in the middle of a trial.
     */
    data class Target(
        val id: Int,
        val lateral: Float,
        val depth: Float,
        val kind: Kind = Kind.DISTRACTOR,
        /**
         * A break in the marker's outline.
         *
         * It exists so a *conjunction* level can be authored — "the plain diamond among notched
         * diamonds and plain rings" — without adding a second marker shape. A shape singleton pops
         * out and measures almost nothing; shape-plus-notch forces a serial scan, which is the
         * condition the search-slope literature is actually about.
         */
        val notched: Boolean = false
    )

    /**
     * A marker after projection, in unit-screen coordinates: x and y in half-widths, y positive
     * downwards (the convention the Compose canvas uses), plus the depth facts a renderer needs to
     * set size and alpha.
     */
    data class Placed(
        val id: Int,
        val kind: Kind,
        val screenX: Float,
        val screenY: Float,
        val depth: Float,
        val scale: Float,
        val occluded: Boolean,
        val eccentricityDegrees: Float,
        val notched: Boolean = false
    ) {
        /** The on-screen radius of a marker of field radius [fieldRadius], for hit testing. */
        fun screenRadius(fieldRadius: Float): Float = fieldRadius * scale
    }

    /**
     * Project every target and decide what is hidden behind what.
     *
     * @param fieldRadius radius of one marker in field units; it is scaled per marker by depth, so a
     *   far marker is physically smaller on screen — hit testing must use [Placed.screenRadius] and
     *   never a constant.
     * @param fovDegrees horizontal field of view of the drawn scene, used only to convert screen
     *   distance into degrees of visual angle.
     */
    fun place(
        targets: List<Target>,
        tiltRad: Float = 0.62f,
        camera: Float = 3.0f,
        fovDegrees: Float = 62f,
        fieldRadius: Float = 0.055f
    ): List<Placed> {
        if (targets.isEmpty()) return emptyList()
        val coarse = targets.map { target ->
            val projected = Orbit3D.projectFloor(target.lateral, target.depth, tiltRad, camera)
            Placed(
                id = target.id,
                kind = target.kind,
                screenX = projected.x,
                screenY = projected.y,
                depth = projected.depth,
                scale = projected.scale,
                occluded = false,
                eccentricityDegrees = eccentricityDegrees(projected.x, projected.y, fovDegrees),
                notched = target.notched
            )
        }

        // Walk from near to far and test each marker against the ones already accepted: only a
        // nearer marker can hide a further one, so the accumulation order *is* the depth test.
        val nearToFar = coarse.sortedBy { it.depth }
        val resolved = ArrayList<Placed>(coarse.size)
        nearToFar.forEach { candidate ->
            val hidden = resolved.any { nearer ->
                occludes(
                    front = nearer,
                    behind = candidate,
                    fieldRadius = fieldRadius
                )
            }
            resolved += if (hidden) candidate.copy(occluded = true) else candidate
        }
        // Return in the caller's order so a renderer can key by id without a lookup table.
        val byId = resolved.associateBy { it.id }
        return targets.mapNotNull { byId[it.id] }
    }

    /**
     * Does [front] cover the centre of [behind]?
     *
     * The test is deliberately the centre, not any overlap: a marker whose edge is clipped is still
     * findable, a marker whose centre is hidden is not. The threshold is 0.85 of the front marker's
     * radius, leaving a sliver of tolerance for anti-aliased edges.
     */
    fun occludes(front: Placed, behind: Placed, fieldRadius: Float = 0.055f): Boolean {
        if (front.depth >= behind.depth) return false
        val distance = hypot(behind.screenX - front.screenX, behind.screenY - front.screenY)
        return distance < front.screenRadius(fieldRadius) * 0.85f
    }

    /**
     * Visual angle between the gaze point (straight ahead, the screen centre) and a marker.
     *
     * Screen distance is measured in half-widths, so the conversion is the pinhole one:
     * `atan(d · tan(fov / 2))`. At the field edge this returns exactly half the field of view, which
     * is the sanity check worth remembering — a value above `fov / 2` means the projection and the
     * field of view disagree.
     */
    fun eccentricityDegrees(screenX: Float, screenY: Float, fovDegrees: Float = 62f): Float {
        val halfFov = (fovDegrees * 0.5f) * (Math.PI.toFloat() / 180f)
        val distance = hypot(screenX, screenY)
        return (atan(distance * tan(halfFov)) * (180f / Math.PI.toFloat()))
    }

    /** Far first, so a renderer can draw over the previous marker with a clear conscience. */
    fun farToNear(placed: List<Placed>): List<Placed> = placed.sortedByDescending { it.depth }

    /** The markers a person can resolve without moving their eyes, with the field's own definition. */
    fun foveal(placed: List<Placed>, withinDegrees: Float = 2.0f): List<Placed> =
        placed.filter { it.eccentricityDegrees <= withinDegrees }

    /**
     * How much the eyes must travel to visit every visible marker, starting from straight ahead.
     *
     * Greedy nearest-neighbour, not optimal: the point is a *lower bound on effort* that is cheap to
     * compute inside a frame, and a greedy route is a decent model of how a scan actually proceeds
     * (the next look goes to whatever is closest to the current fixation, not to the tour optimum).
     * Occluded markers are excluded — an item whose centre is hidden cannot be a fixation target.
     */
    fun scanLength(placed: List<Placed>): Float {
        val order = scanOrder(placed)
        var cursorX = 0f
        var cursorY = 0f
        var total = 0f
        order.forEach { id ->
            val marker = placed.first { it.id == id }
            total += hypot(marker.screenX - cursorX, marker.screenY - cursorY)
            cursorX = marker.screenX
            cursorY = marker.screenY
        }
        return total
    }

    /** The greedy visit order behind [scanLength], so a renderer can show the route it priced. */
    fun scanOrder(placed: List<Placed>): List<Int> {
        val remaining = farToNear(placed).filterNot { it.occluded }.toMutableList()
        val order = ArrayList<Int>(remaining.size)
        var cursorX = 0f
        var cursorY = 0f
        while (remaining.isNotEmpty()) {
            var bestIndex = 0
            var bestDistance = Float.MAX_VALUE
            remaining.forEachIndexed { index, marker ->
                val distance = hypot(marker.screenX - cursorX, marker.screenY - cursorY)
                if (distance < bestDistance) {
                    bestDistance = distance
                    bestIndex = index
                }
            }
            val marker = remaining.removeAt(bestIndex)
            order += marker.id
            cursorX = marker.screenX
            cursorY = marker.screenY
        }
        return order
    }

    /** How many markers share a neighbourhood of [radiusDegrees] of visual angle with each marker. */
    fun neighbourCounts(placed: List<Placed>, radiusDegrees: Float = 4f): Map<Int, Int> =
        placed.associate { marker ->
            marker.id to placed.count { other ->
                other.id != marker.id &&
                    kotlin.math.abs(other.eccentricityDegrees - marker.eccentricityDegrees) <= radiusDegrees
            }
        }

    /**
     * A shape-level summary the interface can print without recomputing anything.
     *
     * `depthSpread` is the difference in on-screen scale between the nearest and furthest marker: a
     * display with a large spread looks like a scene, a display with a spread near zero looks like
     * wallpaper — which is a design defect, not a measurement.
     */
    data class Summary(
        val markers: Int,
        val targets: Int,
        val occluded: Int,
        val meanEccentricityDegrees: Float,
        val maxEccentricityDegrees: Float,
        val depthSpread: Float,
        val scanLength: Float
    )

    fun summarise(placed: List<Placed>): Summary {
        if (placed.isEmpty()) {
            return Summary(0, 0, 0, 0f, 0f, 0f, 0f)
        }
        val scales = placed.map { it.scale }
        return Summary(
            markers = placed.size,
            targets = placed.count { it.kind == Kind.TARGET },
            occluded = placed.count { it.occluded },
            meanEccentricityDegrees = placed.map { it.eccentricityDegrees }.average().toFloat(),
            maxEccentricityDegrees = placed.maxOf { it.eccentricityDegrees },
            depthSpread = scales.max() - scales.min(),
            scanLength = scanLength(placed)
        )
    }

    /**
     * Deterministic scatter for a trial's distractors.
     *
     * Pure function of `seed`, so a trial can be replayed exactly from its stored seed — a
     * requirement for any analysis that wants to reconstruct what a person saw. A 2-D low-discrepancy
     * pair (plastic-number lattice) keeps the markers from clumping, which matters because clumping
     * silently changes the task: two distractors that overlap read as one distractor.
     *
     * @param margin keeps markers off the field edge, in field units.
     */
    fun scatter(
        count: Int,
        seed: Long,
        margin: Float = 0.08f,
        minDepth: Float = 0.05f,
        maxDepth: Float = 0.92f,
        notchedShare: Float = 0f
    ): List<Target> {
        if (count <= 0) return emptyList()
        val golden = 0.7548776662466927f
        val plastic = 0.5698402909980532f
        var state = seed * 6364136223846793005L + 1442695040888963407L
        return (0 until count).map { index ->
            state = state * 6364136223846793005L + 1442695040888963407L
            val jitter = ((state ushr 40).toFloat() / 16777216f) - 0.5f
            val u = frac(index * golden + jitter * 0.06f)
            val v = frac(index * plastic + jitter * 0.045f)
            Target(
                id = index,
                lateral = (u * 2f - 1f) * (1f - margin),
                depth = minDepth + v * (maxDepth - minDepth),
                kind = Kind.DISTRACTOR,
                // Deterministic: the same seed must produce the same notch pattern, or a stored trial
                // cannot be reconstructed from its data.
                notched = notchedShare > 0f && frac(u * 7.31f + v * 3.17f) < notchedShare
            )
        }
    }

    /** Place a single target inside a scattered field, far from every existing marker. */
    fun placeTargetAmong(
        distractors: List<Target>,
        seed: Long,
        minScreenSeparation: Float = 0.16f,
        tiltRad: Float = 0.62f,
        camera: Float = 3.0f
    ): Target? {
        if (distractors.isEmpty()) return null
        val placed = place(distractors, tiltRad = tiltRad, camera = camera)
        var state = seed * 2862933555777941757L + 3037000493L
        var best: Target? = null
        var bestClearance = -1f
        repeat(24) { attempt ->
            state = state * 6364136223846793005L + 1442695040888963407L
            val u = ((state ushr 40).toFloat() / 16777216f)
            val v = frac((state ushr 12).toFloat() / 16777216f + attempt * 0.618f)
            val candidate = Target(id = -1, lateral = u * 1.84f - 0.92f, depth = 0.08f + v * 0.80f)
            val projected = Orbit3D.projectFloor(candidate.lateral, candidate.depth, tiltRad, camera)
            val clearance = placed.minOf { marker ->
                hypot(marker.screenX - projected.x, marker.screenY - projected.y)
            }
            if (clearance > bestClearance) {
                bestClearance = clearance
                best = candidate
            }
            if (clearance >= minScreenSeparation) return candidate.copy(kind = Kind.TARGET)
        }
        return best?.copy(kind = Kind.TARGET)
    }

    private fun frac(value: Float): Float = value - kotlin.math.floor(value)

    /** The tilt that keeps the near row and the far row inside a given vertical budget. */
    fun tiltForVerticalBudget(budget: Float, camera: Float = 3.0f): Float {
        val half = (budget * 0.5f).coerceIn(0.05f, 0.95f)
        val ratio = (half * camera).coerceIn(0.05f, 2.9f)
        return atan(ratio / (camera * cos(0.1f))).coerceIn(0.12f, 1.05f)
    }
}
