package ir.hadaf.core.metrics

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Descriptive statistics for trial data.
 *
 * Every function here is pure and allocation-light, because the results screen recomputes
 * statistics when the user changes the trial filter. The formulas are stated in
 * docs/MEASUREMENT_SPECIFICATION.md and each one is covered by a unit test.
 */
object DescriptiveStats {

    /** Returns the arithmetic mean, or null for an empty list. */
    fun mean(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        var sum = 0.0
        for (value in values) sum += value
        return sum / values.size
    }

    fun meanLong(values: List<Long>): Double? = mean(values.map { it.toDouble() })

    /**
     * Returns the median. For an even count the method averages the two central values,
     * which is the convention that the HADAF results screens display.
     */
    fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[middle]
        } else {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        }
    }

    fun medianLong(values: List<Long>): Double? = median(values.map { it.toDouble() })

    /** Returns the sample standard deviation (n - 1 denominator), or null below two values. */
    fun standardDeviation(values: List<Double>): Double? {
        if (values.size < 2) return null
        val average = mean(values) ?: return null
        var sumSquares = 0.0
        for (value in values) {
            val delta = value - average
            sumSquares += delta * delta
        }
        return sqrt(sumSquares / (values.size - 1).toDouble())
    }

    /**
     * Returns the coefficient of variation as a percentage.
     *
     * HADAF reports consistency as this value. A small value means the responses were spread
     * evenly. The value is undefined when the mean is zero, and the method returns null then
     * instead of infinity.
     */
    fun coefficientOfVariationPercent(values: List<Double>): Double? {
        val average = mean(values) ?: return null
        if (abs(average) < 1e-9) return null
        val deviation = standardDeviation(values) ?: return null
        return deviation / average * 100.0
    }

    /** Returns the value at [percentile] (0..100) with linear interpolation between ranks. */
    fun percentile(values: List<Double>, percentile: Double): Double? {
        require(percentile in 0.0..100.0) { "percentile must be in [0, 100], was $percentile" }
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        if (sorted.size == 1) return sorted[0]
        val rank = percentile / 100.0 * (sorted.size - 1)
        val lowerIndex = rank.toInt()
        val upperIndex = minOf(lowerIndex + 1, sorted.lastIndex)
        val fraction = rank - lowerIndex
        return sorted[lowerIndex] * (1.0 - fraction) + sorted[upperIndex] * fraction
    }

    /** Returns the median absolute deviation, a robust spread measure that ignores tails. */
    fun medianAbsoluteDeviation(values: List<Double>): Double? {
        val center = median(values) ?: return null
        return median(values.map { abs(it - center) })
    }

    /**
     * Returns a copy of [values] without the entries that fall outside
     * median ± [threshold] × MAD. Trial counts change, so callers must report both the input
     * size and the output size: HADAF never removes an observation silently.
     */
    fun excludingOutliers(values: List<Double>, threshold: Double = 3.5): List<Double> {
        if (values.size < 4) return values
        val center = median(values) ?: return values
        val mad = medianAbsoluteDeviation(values) ?: return values
        if (mad <= 0.0) return values
        val cutoff = threshold * mad
        return values.filter { abs(it - center) <= cutoff }
    }

    /** Rounds to [decimals] places for display. Storage always keeps the full precision. */
    fun round(value: Double, decimals: Int): Double {
        require(decimals in 0..12) { "decimals must be in [0, 12], was $decimals" }
        var factor = 1.0
        repeat(decimals) { factor *= 10.0 }
        return kotlin.math.round(value * factor) / factor
    }
}
