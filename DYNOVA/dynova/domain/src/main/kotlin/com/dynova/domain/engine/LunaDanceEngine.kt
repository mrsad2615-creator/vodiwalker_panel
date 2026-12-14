package com.dynova.domain.engine

/**
 * The preview's stage choreography for the companion, ported so the Android stage can drive it.
 *
 * Every formula here is copied from `dynova-preview.html`, not invented:
 *  - `Dc(bpm, 104)` normalises a tempo into [80, 160] by octave folding (102 -> 102, 70 -> 140,
 *    200 -> 100, missing -> 104).
 *  - `Gc(beatFloat, seed)` derives beat / bar / phrase / macro-bar from the beat float and picks
 *    the A/B slot per 8-bar macro bar, plus a deterministic ±1 variation per bar (`rt` hash).
 *  - `Ka(section, posMs)` resolves the track's section (intro / verse / drop / breakdown / drop)
 *    with its progress and energy. The preview has no audio analysis either: the section comes
 *    from the track's own duration grid, and energy is the fixed table from `Bc`.
 *  - The pose is 11 spring-damped channels (`rootY`, `airY`, `hipX`, `legRot`, `torsoRot`,
 *    `headRot`, `headNodY`, `earRot`, `hairSkew`, `squash`, `glint`) plus an energy spring and a
 *    per-beat pulse. The springs are integrated at the preview's own step subdivisions (dt is
 *    clamped to 0.1 s and split into ≤ 1/120 s sub-steps).
 *  - The three groove styles (`SYNTHWAVE`, `FUNK_GROOVE`, `ELECTRO_HOUSE`) carry the preview's
 *    exact tables, so the caller can select one by name.
 *
 * It is pure arithmetic on doubles and holds no clocks: the caller feeds position and dt. The
 * fallback tempo is 104 BPM — the preview's `Dc(t?.bpm, 104)` default — not a measured value.
 */
object LunaDanceEngine {

    /** Preview's `key` hash: deterministic pseudo-random in [0, 1). */
    fun hash(seed: Int, a: Int, b: Int): Double {
        // Constants are the signed-32-bit view of the preview's 2654435761 / 2246822519 / 3266489917.
        // Same 32-bit wrapping arithmetic as the preview's `Math.imul` chain.
        var n = (seed * -1640531535) xor (a * -2048144777) xor (b * -1028477379)
        n = n xor (n ushr 16)
        n *= 2146121005 // imul by 2146121005 (fits in a 32-bit Int)
        n = n xor (n ushr 15)
        n *= -2073254261 // 2221713035 as a signed 32-bit constant
        n = n xor (n ushr 16)
        return (n.toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0
    }

    /** `Dc(bpm, 104)`: fold an arbitrary tempo into [80, 160] by doubling/halving. */
    fun normalizeBpm(bpm: Int?, fallback: Int = 104): Double {
        var value = bpm?.toDouble() ?: Double.NaN
        if (!value.isFinite() || value <= 0.0) value = fallback.toDouble()
        while (value < 80.0) value *= 2.0
        while (value > 160.0) value /= 2.0
        return value
    }

    data class Phrase(
        val beatIndex: Int,
        val beatInBar: Int,
        val barIndex: Int,
        val barInPhrase: Int,
        val macroBar: Int,
        val isSlotB: Boolean,
        val isFill: Boolean,
        val variation: Int,
        val beatPhase: Double
    )

    /** `Gc(beatFloat, seed)`. */
    fun phrase(beatFloat: Double, seed: Int = 17): Phrase {
        val b = maxOf(0.0, beatFloat)
        val beatIndex = kotlin.math.floor(b).toInt()
        val beatInBar = beatIndex % 4
        val barIndex = beatIndex / 4
        val barInPhrase = barIndex % 4
        val macroBar = barIndex % 8
        val slotB = macroBar == 2 || macroBar == 6
        val fill = barInPhrase == 3 && beatInBar == 3
        val variation = if (hash(seed, barIndex, if (slotB) 1 else 0) > 0.5) 1 else -1
        return Phrase(
            beatIndex = beatIndex,
            beatInBar = beatInBar,
            barIndex = barIndex,
            barInPhrase = barInPhrase,
            macroBar = macroBar,
            isSlotB = slotB,
            isFill = fill,
            variation = variation,
            beatPhase = b - beatIndex
        )
    }

    data class Section(val id: String, val index: Int, val progress: Double, val energy: Double)

    private data class SectionSpan(val id: String, val startMs: Double, val endMs: Double, val energy: Double)

    private val SECTIONS = listOf(
        SectionSpan("intro", 0.0, 16_000.0, 0.38),
        SectionSpan("verse", 16_000.0, 64_000.0, 0.64),
        SectionSpan("drop", 64_000.0, 128_000.0, 0.94),
        SectionSpan("breakdown", 128_000.0, 148_000.0, 0.34),
        SectionSpan("drop", 148_000.0, 9_999_999.0, 0.96)
    )

    /** `Ka(section, posMs)`: the preview's section table, resolved by position alone. */
    fun section(posMs: Double): Section {
        val n = maxOf(0.0, posMs)
        for ((i, s) in SECTIONS.withIndex()) {
            if (n >= s.startMs && n < s.endMs) {
                val span = maxOf(1.0, s.endMs - s.startMs)
                val progress = clamp((n - s.startMs) / span)
                val scale = when (s.id) {
                    "build" -> 0.7 + 0.3 * progress
                    "breakdown" -> 1.0 - 0.18 * progress
                    else -> 1.0
                }
                return Section(s.id, i, progress, clamp((s.energy * scale).let { if (it < 0.15) 0.15 else it }))
            }
        }
        val last = SECTIONS.last()
        return Section(last.id, SECTIONS.size - 1, 1.0, last.energy)
    }

    private fun clamp(v: Double, lo: Double = 0.0, hi: Double = 1.0): Double = when {
        !v.isFinite() -> lo
        v < lo -> lo
        v > hi -> hi
        else -> v
    }

    private fun clampDt(dt: Double): Double = clamp(dt, 0.0, 0.1)

    /** Preview's `Hc(freqHz, zeta, bpm/60)`: the spring's phase lead, in seconds, capped at 0.16. */
    fun phaseLead(freqHz: Double, zeta: Double, bpmOver60: Double): Double {
        val w = 2.0 * Math.PI * maxOf(0.1, freqHz)
        val a = 2.0 * Math.PI * maxOf(0.01, bpmOver60)
        val o = kotlin.math.atan2(2.0 * zeta * w * a, w * w - a * a)
        return clamp(o / a, 0.0, 0.16)
    }

    /** Preview's `Wc(beat, syncopation)`: beat float with the syncopation shift applied. */
    fun syncopated(beat: Double, syncopation: Double): Double = beat + syncopation * 0.15

    data class Groove(
        val name: String,
        val bouncePx: Double,
        val swayPx: Double,
        val headDeg: Double,
        val bodyDeg: Double,
        val earDeg: Double,
        val hairDeg: Double,
        val hop: Double,
        val syncopation: Double
    )

    val SYNTHWAVE = Groove("SYNTHWAVE", 17.0, 5.5, 0.9, 1.15, 8.0, 3.2, 0.55, 0.12)
    val FUNK_GROOVE = Groove("FUNK_GROOVE", 21.0, 7.5, 1.2, 1.45, 9.0, 3.8, 0.35, 0.42)
    val ELECTRO_HOUSE = Groove("ELECTRO_HOUSE", 25.0, 5.0, 0.85, 1.05, 8.5, 3.0, 1.0, 0.06)

    /**
     * The calm, family-friendly profile the stage uses by default. Same 11-channel spring
     * structure and the same section/phrase grid as [SYNTHWAVE], but every amplitude is cut
     * roughly in half and the springs are softer (lower frequency, same damping), so the figure
     * sways and nods gently instead of bouncing and swinging. The drop hop is small, so there are
     * no big jumps. It is a deliberate, documented reduction of the preview's motion — not the
     * preview's own table.
     */
    val CALM = Groove("CALM", 10.0, 3.5, 0.55, 0.70, 5.0, 2.0, 0.25, 0.08)

    fun groove(style: String?): Groove = when (style) {
        "FUNK_GROOVE" -> FUNK_GROOVE
        "ELECTRO_HOUSE" -> ELECTRO_HOUSE
        "CALM" -> CALM
        else -> SYNTHWAVE
    }

    /** One spring-damper channel, integrated exactly like the preview's `Ze` class. */
    class SpringChannel(freqHz: Double, zeta: Double) {
        val freqHz: Double = freqHz
        val zeta: Double = zeta
        var x: Double = 0.0
            private set
        var v: Double = 0.0
            private set

        fun reset(value: Double = 0.0) {
            x = value
            v = 0.0
        }

        fun step(target: Double, dt: Double): Double {
            val total = clampDt(dt)
            if (total <= 0.0) return x
            val n = maxOf(1, kotlin.math.ceil(total / (1.0 / 120.0)).toInt())
            val h = total / n
            val s = 2.0 * Math.PI * freqHz
            val k = s * s
            val c = 2.0 * zeta * s
            for (i in 0 until n) {
                val d = k * (target - x) - c * v
                v += d * h
                x += v * h
            }
            if (kotlin.math.abs(target - x) < 1e-5 && kotlin.math.abs(v) < 1e-4) {
                x = target
                v = 0.0
            }
            return x
        }
    }

    /** The 11 pose channels the preview settles to zero when the music stops. */
    data class Pose(
        val rootY: Double = 0.0,
        val airY: Double = 0.0,
        val hipX: Double = 0.0,
        val legRot: Double = 0.0,
        val torsoRot: Double = 0.0,
        val headRot: Double = 0.0,
        val headNodY: Double = 0.0,
        val earRot: Double = 0.0,
        val hairSkew: Double = 0.0,
        val squash: Double = 0.0,
        val glint: Double = 0.0
    )

    /** Full output of one step. */
    data class Frame(
        val section: Section,
        val phrase: Phrase,
        val beatMs: Double,
        val bpm: Double,
        val beatFloat: Double,
        val energy: Double,
        val drive: Double,
        val pulse: Double,
        val pose: Pose
    )

    /**
     * Stateful choreography: one instance per stage, stepped by the caller's frame loop.
     *
     * `step(playing, animate, posMs, dtSeconds, intensity, bpm)` mirrors `ja(...)` in the preview
     * with the fields the Android stage can supply (no live audio bands: the preview itself falls
     * back to bass=0.55, mid=0.45, hat=0.4 when no analyser is present, which is what happens here).
     */
    class Engine(
        style: String = "SYNTHWAVE",
        seed: Int = 17,
        fallbackBpm: Int = 104,
        calm: Boolean = false
    ) {
        private val groove: Groove = if (calm) CALM else groove(style)
        private val seed: Int = seed
        private val fallbackBpm: Int = fallbackBpm
        // Calm springs: same damping, lower frequency, so the figure settles gently rather than
        // snapping to each target. Only the frequencies change; the channel set is identical.
        private val energy = SpringChannel(if (calm) 1.1 else 1.4, 0.9)
        private val rootY = SpringChannel(if (calm) 2.6 else 3.6, 0.82)
        private val airY = SpringChannel(if (calm) 3.0 else 4.2, 0.78)
        private val hipX = SpringChannel(if (calm) 1.9 else 2.8, 0.8)
        private val legRot = SpringChannel(if (calm) 2.0 else 2.9, 0.78)
        private val torsoRot = SpringChannel(if (calm) 1.8 else 2.6, 0.72)
        private val headRot = SpringChannel(if (calm) 2.0 else 2.9, 0.62)
        private val headNodY = SpringChannel(if (calm) 2.3 else 3.4, 0.7)
        private val earRot = SpringChannel(if (calm) 2.1 else 3.1, 0.3)
        private val hairSkew = SpringChannel(if (calm) 1.5 else 2.1, 0.38)
        private val squash = SpringChannel(if (calm) 2.8 else 4.0, 0.68)
        private val glint = SpringChannel(if (calm) 3.6 else 5.0, 0.75)

        fun reset() {
            energy.reset(); rootY.reset(); airY.reset(); hipX.reset(); legRot.reset()
            torsoRot.reset(); headRot.reset(); headNodY.reset(); earRot.reset()
            hairSkew.reset(); squash.reset(); glint.reset()
        }

        fun step(
            playing: Boolean,
            animate: Boolean,
            posMs: Double,
            dtSeconds: Double,
            intensity: Double = 1.0,
            bpm: Int? = null
        ): Frame {
            val dt = clampDt(dtSeconds)
            val normalizedBpm = normalizeBpm(bpm, fallbackBpm)
            val beatMs = 60_000.0 / normalizedBpm
            val visualPos = maxOf(0.0, posMs)
            val sec = section(visualPos)
            val beatFloat = visualPos / beatMs
            val ph = phrase(beatFloat, seed)
            val live = playing && animate

            val energyValue = energy.step(if (live) sec.energy else 0.0, dt)
            val drive = (if (live) energyValue else 0.0) * clamp(intensity, 0.2, 1.5)
            val lead = phaseLead(rootY.freqHz, rootY.zeta, normalizedBpm / 60.0)
            val j = beatFloat + lead * 1000.0 / beatMs
            val syncopation = groove.syncopation * kotlin.math.sin(2.0 * Math.PI * j * 0.5)
            val bouncePhase = 0.5 + 0.5 * kotlin.math.cos(2.0 * Math.PI * j)
            val swayPhase = kotlin.math.sin(Math.PI * syncopated(j, syncopation))
            val bassWeight = 0.78 + 0.44 * 0.55 // preview's fallback bass when no analyser: 0.55
            val hat = 0.4 // preview's fallback hat

            var airTarget = 0.0
            if (live && sec.id == "drop" && ph.isSlotB && (ph.beatInBar == 0 || ph.isFill)) {
                val hopPhase = maxOf(0.0, kotlin.math.sin(Math.PI * ph.beatPhase))
                airTarget = -34.0 * groove.hop * hopPhase * drive
            }
            val barAccent = when {
                ph.beatInBar == 0 -> 1.18
                ph.beatInBar % 2 == 1 -> 0.92
                else -> 1.0
            }
            val nodWobble = kotlin.math.sin(2.0 * Math.PI * j * 2.0) * hat * 1.4

            val rootTarget = bouncePhase * groove.bouncePx * drive * bassWeight * barAccent
            val hipTarget = swayPhase * groove.swayPx * drive
            val legTarget = -swayPhase * 0.4 * drive
            val torsoTarget = swayPhase * groove.bodyDeg * drive
            val headTarget = swayPhase * groove.headDeg * drive +
                (if (ph.isSlotB) ph.variation * 0.45 * drive else 0.0)
            val nodTarget = (bouncePhase - 0.5) * 1.1 * drive + nodWobble * drive * 0.2
            val earTarget = (-swayPhase * groove.earDeg - bouncePhase * 3.2 + nodWobble * 1.6) * drive
            val hairTarget = (swayPhase * groove.hairDeg + ph.variation * 0.6) * drive
            val squashTarget = (bouncePhase - 0.45) * 0.024 * drive * bassWeight
            val glintTarget = if (live) {
                val oddBeat = if (ph.beatInBar % 2 == 1) kotlin.math.exp(-ph.beatPhase * 5.5) * (0.55 + 0.45 * 0.45) else 0.0
                val dropBeat = if (sec.id == "drop") kotlin.math.exp(-ph.beatPhase * 4.0) * 0.85 else 0.0
                maxOf(oddBeat, dropBeat)
            } else 0.0

            val pose = Pose(
                rootY = rootY.step(rootTarget, dt),
                airY = airY.step(airTarget, dt),
                hipX = hipX.step(hipTarget, dt),
                legRot = legRot.step(legTarget, dt),
                torsoRot = torsoRot.step(torsoTarget, dt),
                headRot = headRot.step(headTarget, dt),
                headNodY = headNodY.step(nodTarget, dt),
                earRot = earRot.step(earTarget, dt),
                hairSkew = hairSkew.step(hairTarget, dt),
                squash = squash.step(squashTarget, dt),
                glint = glint.step(glintTarget, dt)
            )
            val pulse = if (live) kotlin.math.exp(-ph.beatPhase * 5.0) * energyValue else 0.0
            return Frame(sec, ph, beatMs, normalizedBpm, beatFloat, energyValue, drive, pulse, pose)
        }
    }
}
