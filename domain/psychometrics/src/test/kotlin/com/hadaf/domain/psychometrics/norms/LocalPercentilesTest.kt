package com.hadaf.domain.psychometrics.norms

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalPercentilesTest {

    private val history = listOf(40.0, 45.0, 50.0, 52.0, 55.0, 58.0, 60.0, 62.0, 65.0, 68.0)

    @Test
    fun aThinHistoryFallsBackToThePublishedReferenceAndSaysSo() {
        val result = LocalPercentiles.of(score = 115.0, history = listOf(100.0, 105.0), publishedMean = 100.0, publishedSd = 15.0)
        assertTrue(result.percentile > 80.0 && result.percentile < 90.0)
        assertEquals(0.0, result.localWeight)
        assertNotNull(result.warningEn)
        assertTrue(result.basisEn.contains("published reference"))
    }

    @Test
    fun withNeitherHistoryNorReferenceNoNumberIsProduced() {
        val result = LocalPercentiles.of(score = 50.0, history = emptyList())
        assertTrue(result.percentile.isNaN())
        assertTrue(result.basisEn.contains("no percentile"))
    }

    @Test
    fun aLargeHistoryDominatesTheReference() {
        val many = (1..120).map { it * 1.0 }
        val result = LocalPercentiles.of(score = 60.0, history = many, publishedMean = 200.0, publishedSd = 10.0)
        assertTrue(result.localWeight > 0.8)
        assertTrue(result.percentile in 40.0..60.0, "percentile ${result.percentile}")
        assertNull(result.warningEn)
    }

    @Test
    fun thePercentileIsMonotoneAndBounded() {
        val low = LocalPercentiles.of(40.0, history).percentile
        val high = LocalPercentiles.of(68.0, history).percentile
        assertTrue(high > low)
        assertTrue(LocalPercentiles.of(1_000.0, history).percentile <= 99.5)
        assertTrue(LocalPercentiles.of(-1_000.0, history).percentile >= 0.5)
    }

    @Test
    fun theNormalPercentileMatchesTheThreeSigmaLandmarks() {
        assertEquals(50.0, LocalPercentiles.normalPercentile(0.0), 0.5)
        assertTrue(LocalPercentiles.normalPercentile(1.0) in 83.0..85.0)
        assertTrue(LocalPercentiles.normalPercentile(-2.0) in 2.5..4.0)
    }

    @Test
    fun twoDistributionsOnlyDifferWhenTheOverlapIsSmall() {
        val early = listOf(40.0, 41.0, 42.0, 40.5, 41.5, 42.5, 40.2, 41.2)
        val sameLater = early.map { it + 0.4 }
        val betterLater = early.map { it + 12.0 }
        assertTrue(!LocalPercentiles.distributionsDiffer(early, sameLater))
        assertTrue(LocalPercentiles.distributionsDiffer(early, betterLater))
        assertTrue(!LocalPercentiles.distributionsDiffer(listOf(1.0, 2.0), betterLater))
    }
}
