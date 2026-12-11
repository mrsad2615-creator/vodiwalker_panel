package com.hadaf.domain.psychometrics.analytics

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * What the chart means.
 *
 * The analytics screen draws trajectories; a line going up is not a finding. Six sessions of a task
 * with 15-point standard error can rise by 20 points and mean nothing, and a genuinely improving
 * person can have two flat weeks in the middle of it. This object answers the questions a
 * trajectory is supposed to answer, with the statistics that make each answer defensible:
 *
 * - is there a trend, and how steep is it **relative to the instrument's noise**;
 * - where did the trend change, if it did (plateau or breakthrough);
 * - is the latest point a real change, or inside the reliable-change band;
 * - how many more sessions before the slope could be called?
 *
 * Sources
 * - Theil & Sen for the robust slope (see `SessionQuality`).
 * - Page, E. S. (1954). Continuous inspection schemes. *Biometrika*, 41(1/2), 100–115. The CUSUM
 *   change-point test used by [changePoint].
 * - Jacobson & Truax (1991) for the reliable-change threshold.
 */
object LongitudinalTrend {

    /** One session: when it happened (epoch day) and what it measured. */
    data class Point(val epochDay: Double, val value: Double, val reliable: Boolean = true)

    /** A window of the trajectory, summarised. */
    data class Summary(
        val sessions: Int,
        val slopePerSession: Double,
        val slopePerDay: Double,
        val firstHalfMean: Double,
        val secondHalfMean: Double,
        val noise: Double,
        val trendIsReal: Boolean,
        val plateau: Boolean,
        val changePointDay: Double?,
        val sessionsToConfidence: Int,
        val noteFa: String,
        val noteEn: String
    )

    /**
     * @param noise standard error of a single session on the same scale as [Point.value] — for a
     *   percentage metric, the SEM of that percentage; for a raw score, its SEM. A trend smaller
     *   than this is not a trend.
     */
    fun summarise(points: List<Point>, noise: Double): Summary {
        val usable = points.filter { it.reliable }.sortedBy { it.epochDay }
        if (usable.size < 3) {
            return Summary(
                sessions = usable.size,
                slopePerSession = 0.0,
                slopePerDay = 0.0,
                firstHalfMean = usable.map { it.value }.average().takeIf { !it.isNaN() } ?: 0.0,
                secondHalfMean = usable.map { it.value }.average().takeIf { !it.isNaN() } ?: 0.0,
                noise = noise,
                trendIsReal = false,
                plateau = false,
                changePointDay = null,
                sessionsToConfidence = max(3, 3 - usable.size),
                noteFa = "برای خواندن روند حداقل سه جلسه لازم است.",
                noteEn = "A trend needs at least three sessions."
            )
        }

        val values = usable.map { it.value }
        val days = usable.map { it.epochDay }
        val slopePerSession = theilSen(days, values)
        val span = days.last() - days.first()
        val slopePerDay = if (span <= 0.0) 0.0 else (values.last() - values.first()) / span

        val half = usable.size / 2
        val firstHalf = usable.take(half).map { it.value }.average()
        val secondHalf = usable.takeLast(half).map { it.value }.average()
        val observedChange = abs(secondHalf - firstHalf)

        // A change is real when it clears the noise of two means of this size, not the noise of one
        // session: SE(difference of means) = noise * sqrt(2/n) for n sessions per half.
        val threshold = noise * kotlin.math.sqrt(2.0 / half)
        val trendIsReal = observedChange > threshold && abs(slopePerSession) > 0.0

        // Plateaus: the last three sessions are flat within the noise band.
        val lastThree = values.takeLast(3)
        val plateau = (lastThree.max() - lastThree.min()) <= noise

        val changeDay = changePoint(days, values)
        val sessionsToConfidence = requiredSessions(noise = noise, effect = observedChange)

        val noteFa = when {
            plateau -> "سه جلسهٔ آخر در محدودهٔ خطای ابزار است: فلات، نه افت."
            trendIsReal -> "تغییر از خطای اندازه‌گیری بزرگ‌تر است."
            else -> "تغییر داخل خطای اندازه‌گیری است؛ هنوز نمی‌توان روند خواند."
        }
        val noteEn = when {
            plateau -> "The last three sessions sit inside the instrument's error: a plateau, not a decline."
            trendIsReal -> "The change is larger than the measurement error."
            else -> "The change is inside the measurement error; it is not a trend yet."
        }

        return Summary(
            sessions = usable.size,
            slopePerSession = slopePerSession,
            slopePerDay = slopePerDay,
            firstHalfMean = firstHalf,
            secondHalfMean = secondHalf,
            noise = noise,
            trendIsReal = trendIsReal,
            plateau = plateau,
            changePointDay = changeDay,
            sessionsToConfidence = sessionsToConfidence,
            noteFa = noteFa,
            noteEn = noteEn
        )
    }

    /** Theil–Sen slope of value against day. */
    fun theilSen(xs: List<Double>, ys: List<Double>): Double {
        if (xs.size < 2) return 0.0
        val slopes = mutableListOf<Double>()
        for (i in xs.indices) {
            for (j in i + 1 until xs.size) {
                val dx = xs[j] - xs[i]
                if (dx != 0.0) slopes += (ys[j] - ys[i]) / dx
            }
        }
        if (slopes.isEmpty()) return 0.0
        slopes.sort()
        val middle = slopes.size / 2
        return if (slopes.size % 2 == 0) (slopes[middle - 1] + slopes[middle]) / 2.0 else slopes[middle]
    }

    /**
     * CUSUM change point: the day after which the running mean of the standardised deviation is
     * furthest from zero. Returns the day of the change, or null when the series is too short.
     */
    fun changePoint(xs: List<Double>, ys: List<Double>): Double? {
        if (ys.size < 4) return null
        val mean = ys.average()
        val sd = run {
            val variance = ys.sumOf { (it - mean) * (it - mean) } / (ys.size - 1)
            kotlin.math.sqrt(variance).coerceAtLeast(1e-9)
        }
        var running = 0.0
        var best = 0.0
        var bestIndex = -1
        for (i in ys.indices) {
            running += (ys[i] - mean) / sd
            if (abs(running) > abs(best)) {
                best = running
                bestIndex = i
            }
        }
        return if (bestIndex <= 0 || bestIndex >= ys.size - 1) null else xs[bestIndex]
    }

    /**
     * Sessions needed before an effect of this size would clear the noise.
     *
     * From SE(difference) = noise * sqrt(2/n) ≤ |effect| / 2 : n ≥ 8 * (noise / effect)². Capped,
     * because a number above 60 is not a plan, it is a polite refusal.
     */
    fun requiredSessions(noise: Double, effect: Double): Int {
        if (effect <= 0.0) return 60
        val n = 8.0 * (noise / effect) * (noise / effect)
        return n.toInt().coerceIn(0, 60)
    }

    /** A compact sparkline-ready projection: the values normalised to 0..1 inside their own range. */
    fun normalise(points: List<Point>): List<Float> {
        val usable = points.filter { it.reliable }.sortedBy { it.epochDay }
        if (usable.isEmpty()) return emptyList()
        val min = usable.minOf { it.value }
        val max = usable.maxOf { it.value }
        val span = max - min
        return usable.map { point ->
            if (span <= 0.0) 0.5f else ((point.value - min) / span).toFloat().coerceIn(0f, 1f)
        }
    }

    /** Bands for the chart: median ± 1 and ± 2 noise units, clamped to the data range. */
    fun bands(points: List<Point>, noise: Double): List<ClosedFloatingPointRange<Double>> {
        val usable = points.filter { it.reliable }
        if (usable.isEmpty()) return emptyList()
        val median = usable.map { it.value }.sorted().let { it[it.size / 2] }
        val low = usable.minOf { it.value } - noise
        val high = usable.maxOf { it.value } + noise
        return listOf(
            max(low, median - 2 * noise)..min(high, median + 2 * noise),
            max(low, median - noise)..min(high, median + noise)
        )
    }
}
