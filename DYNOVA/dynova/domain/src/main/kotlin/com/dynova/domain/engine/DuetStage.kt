package com.dynova.domain.engine

/**
 * Guest duet stage — the preview's `gr()` + `go()` + `br()` + `fn` clock ported verbatim.
 *
 * The preview composites two figures on the music stage when the duet setting is on: LUNA on the
 * right lane and a smaller guest on her left, both standing on the same ground inside one light.
 * The stage decides the split with three pure functions, and a beat-synced state machine picks
 * the guest's dance frame. This file ports those four pieces with no visual change; the drawing
 * side lives in `PixelCompanionStage`.
 *
 * Everything here is pure arithmetic on doubles, so it is unit-tested in `tools/jvm-tests` without
 * a device.
 */
object DuetLayout {

    // Constants from the preview's `gr()` / `go()`.
    private const val GUEST_SRC_W = 313.0 // dr
    private const val GUEST_SRC_H = 378.0 // pr
    private const val GAP = 3.0           // c0
    private const val RATIO = 0.58        // d0
    private const val RESERVE_WIDE = 0.32 // p0 (width >= 300)
    private const val RESERVE_NARROW = 0.22 // u0 (width < 300)
    private const val MARGIN = 7.0
    private const val EDGE = 4.0
    /**
     * The Shigure Ui duet partner is drawn a moderate 15% larger than the preview's own fit: the
     * user first found the character too small, but a larger boost made it oversized next to LUNA.
     * The boost is applied to the fitted guest scale, and the lane reservation (`guestAnchorX` /
     * `pairRight` / `reserveLeft`) is derived from the boosted scale, so the layout still makes room
     * for the figure. Clamped so it cannot explode on very large stages.
     */
    const val GUEST_SIZE_BOOST = 1.15

    /**
     * `gr(w, h)`: the duet split for a stage of `w` x `h` CSS px.
     *
     * - The guest lane is fixed: 3% of stage width (min 4%) of the height is reserved on the right.
     * - The guest scale is the smaller of the lane's share and the vertical fit.
     * - [teamLightX] is where the shared key light sits: the midpoint of the pair, nudged by 3.5%
     *   of stage width toward the right lane.
     */
    data class Split(
        val topPad: Double,
        val floorY: Double,
        val availH: Double,
        val djScale: Double,
        val djAnchorX: Double,
        val djHalf: Double,
        val guestScale: Double,
        val guestAnchorX: Double,
        val pairRight: Double,
        val reserveFrac: Double,
        val reserveLeft: Double,
        val reserveRight: Double,
        val teamLightX: Double
    )

    fun split(stageW: Double, stageH: Double, isFa: Boolean = false): Split {
        val floorY = stageH - MARGIN
        // `r = max(80, h - 33 - 5)`: the vertical room, from stage height.
        val reserveW = maxOf(80.0, stageH - 33.0 - 5.0)
        val djScale = maxOf(0.04, reserveW / 1200.0)
        val djHalf = 126.0 * djScale + 4.0
        // The preview widens the reserved right lane for wide (tablet) stages.
        val reserveFrac = if (stageW >= 300.0) RESERVE_WIDE else RESERVE_NARROW
        val usableW = stageW - EDGE - stageW * reserveFrac
        val availH = maxOf(69.0, usableW - EDGE - 2.0 * djHalf - GAP)
        val byHeight = reserveW * RATIO / 543.0
        val byWidth = availH / (GUEST_SRC_W + GUEST_SRC_H)
        val guestScale = (maxOf(0.1, minOf(byHeight, byWidth)) * GUEST_SIZE_BOOST).coerceAtMost(0.5)
        val guestAnchorX = EDGE + GUEST_SRC_W * guestScale
        val guestRight = guestAnchorX + GUEST_SRC_H * guestScale + GAP + djHalf
        val pairRight = guestRight + djHalf
        val reserveLeft = minOf(stageW - EDGE, pairRight + EDGE)
        val reserveRight = maxOf(reserveLeft, stageW - EDGE)
        val teamLightX = (guestAnchorX + guestRight) * 0.5 + stageW * 0.035
        return Split(
            topPad = 33.0,
            floorY = floorY,
            availH = availH,
            djScale = djScale,
            djAnchorX = guestRight,
            djHalf = djHalf,
            guestScale = guestScale,
            guestAnchorX = guestAnchorX,
            pairRight = pairRight,
            reserveFrac = reserveFrac,
            reserveLeft = reserveLeft,
            reserveRight = reserveRight,
            teamLightX = teamLightX
        )
    }

    /**
     * `go(frameIndex, anchorX, scale)`: where one guest frame lands.
     *
     * Frame crops vary in width, so the placement is a function of the frame's own crop plus its
     * baseline offset. The real Shigure frames are used at their natural resolution (cropW = sw,
     * cropH = sh); `bx`/`by` in the atlas are set so the figure is centred on the anchor with its
     * feet on the floor and its source jump height preserved. `airN` is the normalized jump height
     * used to fade the shadow.
     */
    data class Placement(
        val left: Double,
        val width: Double,
        val right: Double,
        val footX: Double,
        val airPx: Double,
        val airN: Double
    )

    fun placement(frameIndex: Int, anchorX: Double = 0.0, scale: Double = 0.21): Placement {
        val f = DuetAtlas.FRAMES.getOrElse(frameIndex) { DuetAtlas.FRAMES[DuetAtlas.IDLE_FRAME] }
        // [sheet, sx, sy, sw, sh, baselineX, baselineY, pad]
        val sw = f[3].toDouble()
        val sh = f[4].toDouble()
        val baselineX = f[5].toDouble()
        val baselineY = f[6].toDouble()
        val cropW = sw
        val cropH = sh
        val left = anchorX + (baselineX - 466.0) * scale
        val width = cropW * scale
        val airPx = maxOf(0.0, 677.0 - (baselineY + cropH)) * scale
        return Placement(
            left = left,
            width = width,
            right = left + width,
            footX = left + width * 0.5,
            airPx = airPx,
            airN = clamp01(airPx / 95.0)
        )
    }

    /**
     * `br()`: the shared ground ellipse both figures stand on.
     *
     * LUNA and the guest share one contact shadow so the pair reads as a team on one floor rather
     * than two independent sprites. When the pair approaches [pairRight] the ellipse tightens so it
     * never crosses the reserved lane boundary.
     */
    data class Ground(
        val cx: Double,
        val rx: Double,
        val alpha: Double,
        val atten: Double,
        val glowR: Double
    )

    fun sharedGround(
        guestFootX: Double?,
        guestWidth: Double = 42.0,
        guestAirN: Double = 0.0,
        lunaX: Double,
        lunaAirN: Double = 0.0,
        lunaDipN: Double = 0.0,
        lunaScale: Double = 0.13,
        pairRight: Double = Double.POSITIVE_INFINITY
    ): Ground {
        val s = guestFootX ?: (lunaX - 60.0)
        val r = if (guestFootX != null) guestWidth else 42.0
        val c = if (guestFootX != null) guestAirN else 0.0
        var cx = s * 0.47 + lunaX * 0.53
        val baseRx = maxOf(16.0, r * 0.3, 92.0 * lunaScale * 1.1)
        var rx = maxOf(28.0, kotlin.math.abs(lunaX - s) * 0.5 + baseRx)
        if (cx + rx > pairRight + 6.0) rx = maxOf(26.0, pairRight + 6.0 - cx)
        val atten = maxOf(0.36, (1.0 - c * 0.32) * (1.0 - lunaAirN * 0.42))
        val alpha = 0.62 * atten * (1.0 + lunaDipN * 0.06)
        return Ground(cx = cx, rx = rx, alpha = alpha, atten = atten, glowR = rx * 1.3)
    }

    private fun clamp01(v: Double): Double = if (!v.isFinite()) 0.0 else v.coerceIn(0.0, 1.0)
}

/**
 * `fn` from the preview: the guest's dance clock.
 *
 * The guest does not free-run. It waits for a downbeat — the first 45% of the first beat of each
 * four-beat bar — then starts the 24,360 ms clip and loops it. If playback position jumps (seek,
 * track change, stall) the clip restarts on the next downbeat instead of picking up mid-phrase.
 *
 * This class owns no threads and reads no clocks: the caller passes the current playback position
 * and the monotonic wall clock in ms, so the behaviour is identical on device and in tests.
 */
class GuestDanceClock {

    data class State(
        val frameIndex: Int,
        val clipMs: Double,
        val active: Boolean,
        val waiting: Boolean
    )

    private var clipMs = 0.0
    private var started = false
    private var waiting = false
    private var prevPosMs: Double? = null
    private var prevNowMs: Double? = null
    private var prevPlaying = false
    private var prevBeatFloat: Double? = null
    private var trackKey: String? = null
    private var lagDebtMs = 0.0

    fun reset() {
        clipMs = 0.0
        started = false
        waiting = false
        prevPosMs = null
        prevNowMs = null
        prevPlaying = false
        prevBeatFloat = null
        trackKey = null
        lagDebtMs = 0.0
    }

    /**
     * Advance the clock one tick.
     *
     * `beatMs` is the length of one beat. 535.7 ms is the preview's default (112 BPM) and is also
     * what the app uses when the player reports no BPM: it only drives whether the guest is
     * mid-dance vs. waiting for the bar, never a displayed number.
     */
    fun update(
        playing: Boolean = false,
        animate: Boolean = true,
        posMs: Double = 0.0,
        beatMs: Double = 535.7,
        trackKey: String? = null,
        nowMs: Double? = null,
        canStart: Boolean = true
    ): State {
        if (!animate) {
            prevPosMs = null; prevNowMs = null; prevPlaying = false; prevBeatFloat = null
            lagDebtMs = 0.0; started = false; waiting = false
            return State(DuetAtlas.IDLE_FRAME, 0.0, active = false, waiting = false)
        }
        val pos = if (posMs.isFinite()) maxOf(0.0, posMs) else 0.0
        val now = if (nowMs != null && nowMs.isFinite()) nowMs else null
        val beat = clamp(if (beatMs > 0 && beatMs.isFinite()) beatMs else 535.7, 200.0, 2000.0)
        val switchedTrack = trackKey != null && this.trackKey != null && trackKey != this.trackKey
        if (switchedTrack) lagDebtMs = 0.0
        if (trackKey != null) this.trackKey = trackKey

        val dPos = if (prevPosMs != null) pos - prevPosMs!! else 0.0
        val dNow = if (now != null && prevNowMs != null) now - prevNowMs!! else null
        val backJump = prevPosMs != null && dPos < -40.0

        var discontinuity: Boolean
        if (prevPosMs == null) {
            discontinuity = false
        } else if (dNow != null && dNow >= 0.0) {
            val lag = dPos - dNow
            var adj = lag
            if (lag < -500.0) {
                lagDebtMs = minOf(8000.0, lagDebtMs + minOf(4000.0, -lag))
            } else if (lag > 0.0 && lagDebtMs > 0.0) {
                val pay = minOf(lag, lagDebtMs)
                lagDebtMs -= pay
                adj -= pay
            }
            val limitLag = maxOf(1100.0, dNow * 0.5)
            val limitLead = maxOf(1400.0, dNow * 1.05)
            discontinuity = backJump || adj > limitLag || adj < -limitLead || dPos > 12000.0
            if (discontinuity) lagDebtMs = 0.0
        } else {
            discontinuity = backJump || dPos > 1200.0
        }

        // Playback advance to use for the clip, in ms of the clip's own timebase.
        val advance = if (playing && prevPlaying && !discontinuity) clamp(dPos, 0.0, 12000.0) else 0.0
        val beatFloat = pos / beat
        // Did the bar counter just tick over?
        val barCrossed = playing && prevPlaying && !discontinuity && prevBeatFloat != null &&
            kotlin.math.floor(prevBeatFloat!! / 4.0) < kotlin.math.floor(beatFloat / 4.0)

        prevPosMs = pos
        prevNowMs = now
        prevPlaying = playing
        prevBeatFloat = beatFloat

        if (!playing) {
            lagDebtMs = 0.0
            started = false
            waiting = false
            clipMs = 0.0
            return State(DuetAtlas.IDLE_FRAME, 0.0, active = false, waiting = false)
        }

        val beatInBar = Math.floorMod(kotlin.math.floor(beatFloat + 1e-6).toLong(), 4L).toInt()
        val frac = beatFloat - kotlin.math.floor(beatFloat)
        val isDownbeat = beatInBar == 0 && frac < 0.45

        if (discontinuity || switchedTrack || !started) {
            started = false
            waiting = true
            clipMs = 0.0
        }

        if (started) {
            if (advance > 0.0) clipMs = (clipMs + advance) % DuetAtlas.CLIP_MS
        } else if (isDownbeat || barCrossed) {
            if (!canStart) {
                started = false
                waiting = true
                clipMs = 0.0
                return State(DuetAtlas.IDLE_FRAME, 0.0, active = false, waiting = true)
            }
            started = true
            waiting = false
            val intoBar = maxOf(0.0, (beatFloat - kotlin.math.floor(beatFloat / 4.0) * 4.0) * beat)
            clipMs = if (isDownbeat) frac * beat else minOf(beat, minOf(240.0 + beat * 0.5, intoBar))
        } else {
            return State(DuetAtlas.IDLE_FRAME, 0.0, active = false, waiting = true)
        }
        return State(DuetAtlas.frameAt(clipMs), clipMs, active = true, waiting = false)
    }

    private fun clamp(v: Double, lo: Double, hi: Double): Double = v.coerceIn(lo, hi)
}
