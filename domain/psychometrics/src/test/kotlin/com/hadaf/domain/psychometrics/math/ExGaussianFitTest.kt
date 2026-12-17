package com.hadaf.domain.psychometrics.math

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExGaussianFitTest {

    private fun normalOnly(n: Int = 80, mean: Double = 400.0, sd: Double = 30.0) =
        List(n) { mean + sd * Random(it).nextDouble(-1.0, 1.0) }

    @Test
    fun aShortLogIsRefusedWithAReasonRatherThanFitted() {
        val fit = ExGaussianFit.fit(List(6) { 400.0 + it })
        assertFalse(fit.usable)
        assertTrue(fit.reasonEn!!.contains("at least"))
        assertEquals(6, fit.trials)
    }

    @Test
    fun aSymmetricDistributionHasAlmostNoTail() {
        val fit = ExGaussianFit.fit(normalOnly())
        assertTrue(fit.usable)
        assertTrue(fit.tailShare < 0.25, "tail share ${fit.tailShare}")
        assertTrue(fit.mu > 0.0 && fit.sigma > 0.0)
    }

    @Test
    fun aSkewedDistributionLoadsVarianceOntoTheTail() {
        val random = Random(7)
        val skewed = List(200) { 250.0 + 20.0 * random.nextDouble() + if (random.nextDouble() < 0.15) 300.0 else 0.0 }
        val fit = ExGaussianFit.fit(skewed)
        assertTrue(fit.usable)
        assertTrue(fit.tailShare > 0.25, "tail share ${fit.tailShare}")
        assertTrue(ExGaussianFit.lapseProbability(fit) > 0.15)
        assertTrue(ExGaussianFit.describe(fit).first.contains("دنباله"))
    }

    @Test
    fun zeroVarianceIsHandledInsteadOfDividingByIt() {
        val fit = ExGaussianFit.fit(List(20) { 300.0 })
        assertFalse(fit.usable)
        assertTrue(fit.reasonEn!!.contains("Zero variance"))
    }

    @Test
    fun theLogDensityFavoursAPlausibleLatency() {
        val fit = ExGaussianFit.fit(normalOnly())
        val nearMean = ExGaussianFit.logDensity(fit, fit.mean)
        val farAway = ExGaussianFit.logDensity(fit, fit.mean + 900.0)
        assertTrue(nearMean > farAway)
        assertTrue(nearMean.isFinite())
    }

    @Test
    fun anUnusableFitHasNoDensityAndNoLapse() {
        val fit = ExGaussianFit.fit(List(3) { 300.0 })
        assertEquals(Double.NEGATIVE_INFINITY, ExGaussianFit.logDensity(fit, 300.0))
        assertEquals(0.0, ExGaussianFit.lapseProbability(fit))
        assertTrue(ExGaussianFit.describe(fit).second.isNotBlank())
    }
}
