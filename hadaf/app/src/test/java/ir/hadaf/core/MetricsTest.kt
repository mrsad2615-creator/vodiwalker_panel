package ir.hadaf.core

import com.google.common.truth.Truth.assertThat
import ir.hadaf.core.metrics.DescriptiveStats
import ir.hadaf.core.metrics.Regression
import ir.hadaf.core.metrics.SignalDetection
import org.junit.Test

/**
 * Tests for the statistics layer.
 *
 * The golden values in this file were computed with an independent reference implementation
 * (tools/verify_math.py) so that a formula error cannot be confirmed by a second copy of the same
 * mistake.
 */
class MetricsTest {

    private val sample = listOf(120.0, 140.0, 160.0, 200.0, 400.0)

    @Test
    fun `mean and median of a known sample`() {
        assertThat(DescriptiveStats.mean(sample)).isWithin(1e-9).of(204.0)
        assertThat(DescriptiveStats.median(sample)).isWithin(1e-9).of(160.0)
    }

    @Test
    fun `median of an even count averages the middle pair`() {
        assertThat(DescriptiveStats.median(listOf(1.0, 2.0, 3.0, 10.0)))
            .isWithin(1e-9).of(2.5)
    }

    @Test
    fun `sample standard deviation uses n minus one`() {
        // Population sd would be 101.59; the sample sd (n - 1) is 113.4900.
        // The value was confirmed with tools/verify_math.py.
        assertThat(DescriptiveStats.standardDeviation(sample)!!).isWithin(1e-3).of(113.4900)
    }

    @Test
    fun `coefficient of variation is a percentage`() {
        val values = listOf(100.0, 110.0, 90.0, 100.0)
        val cv = DescriptiveStats.coefficientOfVariationPercent(values)!!
        assertThat(cv).isWithin(1e-3).of(8.1649)
    }

    @Test
    fun `median absolute deviation ignores the tail`() {
        val mad = DescriptiveStats.medianAbsoluteDeviation(sample)!!
        assertThat(mad).isWithin(1e-9).of(40.0)
    }

    @Test
    fun `outliers are excluded and the count changes`() {
        val withOutlier = listOf(100.0, 102.0, 98.0, 101.0, 99.0, 100.0, 900.0)
        val kept = DescriptiveStats.excludingOutliers(withOutlier)
        assertThat(kept).doesNotContain(900.0)
        assertThat(kept.size).isLessThan(withOutlier.size)
    }

    @Test
    fun `percentile interpolates between ranks`() {
        val p50 = DescriptiveStats.percentile(listOf(10.0, 20.0, 30.0, 40.0), 50.0)!!
        assertThat(p50).isWithin(1e-9).of(25.0)
    }

    @Test
    fun `empty input returns null instead of zero`() {
        assertThat(DescriptiveStats.mean(emptyList())).isNull()
        assertThat(DescriptiveStats.median(emptyList())).isNull()
        assertThat(DescriptiveStats.standardDeviation(listOf(1.0))).isNull()
    }

    @Test
    fun `d prime is zero when hits equal false alarms`() {
        val result = SignalDetection.compute(hits = 10, misses = 10, falseAlarms = 10, correctRejections = 10)!!
        assertThat(result.dPrime).isWithin(1e-6).of(0.0)
        assertThat(result.correctionApplied).isFalse()
        assertThat(result.criterion).isWithin(1e-6).of(0.0)
    }

    @Test
    fun `perfect hit rate is corrected so d prime stays finite`() {
        val result = SignalDetection.compute(hits = 20, misses = 0, falseAlarms = 0, correctRejections = 20)!!
        assertThat(result.correctionApplied).isTrue()
        // The correction gives (20 + 0.5) / 21 = 0.97619 for hits and 0.5 / 21 = 0.02381 for false
        // alarms. z(0.97619) = 1.9808 and z(0.02381) = -1.9808, so d' = 3.9615.
        // Confirmed with tools/verify_math.py.
        assertThat(result.dPrime).isWithin(0.01).of(3.9615)
        assertThat(result.dPrime.isFinite()).isTrue()
    }

    @Test
    fun `d prime is positive for a good responder`() {
        val result = SignalDetection.compute(hits = 18, misses = 2, falseAlarms = 4, correctRejections = 16)!!
        assertThat(result.dPrime).isGreaterThan(1.0)
        assertThat(result.dPrime).isLessThan(3.5)
    }

    @Test
    fun `inverse normal cdf matches known values`() {
        assertThat(SignalDetection.inverseNormalCdf(0.5)).isWithin(1e-6).of(0.0)
        assertThat(SignalDetection.inverseNormalCdf(0.975)).isWithin(1e-4).of(1.95996)
        assertThat(SignalDetection.inverseNormalCdf(0.025)).isWithin(1e-4).of(-1.95996)
    }

    @Test
    fun `search slope recovers a known line`() {
        // Six points, because Regression.fit refuses to report a slope below that count.
        val xs = listOf(6.0, 12.0, 20.0, 28.0, 36.0, 44.0)
        val ys = xs.map { 300.0 + 25.0 * it }
        val fit = Regression.fit(xs, ys)!!
        assertThat(fit.slope).isWithin(1e-6).of(25.0)
        assertThat(fit.intercept).isWithin(1e-6).of(300.0)
        assertThat(fit.rSquared).isWithin(1e-9).of(1.0)
        assertThat(fit.isUsable).isTrue()
    }

    @Test
    fun `a slope with identical x values is undefined`() {
        assertThat(Regression.fit(listOf(5.0, 5.0, 5.0), listOf(1.0, 2.0, 3.0))).isNull()
    }
}
