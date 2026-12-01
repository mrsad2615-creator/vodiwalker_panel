package ir.hadaf.core.metrics

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Ordinary least squares with one predictor.
 *
 * The VISION laboratory uses the slope of response time against set size (the "search slope"), and
 * the analytics screen uses the slope of a metric against session index to show a trend. Both need
 * a goodness-of-fit value, because HADAF hides a slope that does not explain the data instead of
 * printing a noisy number.
 */
data class LinearFit(
    val slope: Double,
    val intercept: Double,
    val rSquared: Double,
    val sampleCount: Int,
) {
    /** True when the line explains at least 30 percent of the variance. */
    val isUsable: Boolean get() = sampleCount >= 6 && rSquared >= 0.30
}

object Regression {

    /**
     * Fits y = slope * x + intercept.
     *
     * Returns null when there are fewer than two points or when every x is identical, because the
     * slope is undefined then.
     */
    fun fit(xs: List<Double>, ys: List<Double>): LinearFit? {
        require(xs.size == ys.size) { "xs and ys must have the same size" }
        val n = xs.size
        if (n < 2) return null
        val meanX = DescriptiveStats.mean(xs) ?: return null
        val meanY = DescriptiveStats.mean(ys) ?: return null

        var covariance = 0.0
        var varianceX = 0.0
        for (index in 0 until n) {
            val dx = xs[index] - meanX
            covariance += dx * (ys[index] - meanY)
            varianceX += dx * dx
        }
        if (abs(varianceX) < 1e-12) return null

        val slope = covariance / varianceX
        val intercept = meanY - slope * meanX

        var residualSum = 0.0
        var totalSum = 0.0
        for (index in 0 until n) {
            val predicted = slope * xs[index] + intercept
            residualSum += (ys[index] - predicted) * (ys[index] - predicted)
            totalSum += (ys[index] - meanY) * (ys[index] - meanY)
        }
        val rSquared = if (abs(totalSum) < 1e-12) 1.0 else 1.0 - residualSum / totalSum

        return LinearFit(
            slope = slope,
            intercept = intercept,
            rSquared = rSquared.coerceIn(0.0, 1.0),
            sampleCount = n,
        )
    }

    /**
     * Slope of a trend line over session order, with a confidence band on the sign.
     *
     * Returns null when the standard error is too large to say anything. The analytics screen shows
     * "no clear trend" then, which is more honest than a line that ignores its own uncertainty.
     */
    fun trendSlope(values: List<Double>): LinearFit? {
        val xs = values.indices.map { it.toDouble() }
        return fit(xs, values)
    }

    /** The standard error of the slope, for callers that want to test the sign. */
    fun slopeStandardError(xs: List<Double>, ys: List<Double>, fit: LinearFit): Double? {
        val n = xs.size
        if (n <= 2) return null
        var residualSum = 0.0
        val meanX = DescriptiveStats.mean(xs) ?: return null
        var varianceX = 0.0
        for (index in 0 until n) {
            val predicted = fit.slope * xs[index] + fit.intercept
            residualSum += (ys[index] - predicted) * (ys[index] - predicted)
            val dx = xs[index] - meanX
            varianceX += dx * dx
        }
        if (varianceX <= 0.0) return null
        val residualVariance = residualSum / (n - 2).toDouble()
        return sqrt(residualVariance / varianceX)
    }
}
