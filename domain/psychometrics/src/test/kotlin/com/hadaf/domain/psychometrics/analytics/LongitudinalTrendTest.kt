package com.hadaf.domain.psychometrics.analytics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LongitudinalTrendTest {

    private fun pts(vararg values: Double, startDay: Double = 0.0): List<LongitudinalTrend.Point> =
        values.mapIndexed { index, value ->
            LongitudinalTrend.Point(epochDay = startDay + index.toDouble(), value = value)
        }

    @Test
    fun twoSessionsAreNotATrendAndTheNoteSaysWhy() {
        val summary = LongitudinalTrend.summarise(pts(60.0, 70.0), noise = 8.0)
        assertFalse(summary.trendIsReal)
        assertEquals(3, summary.sessionsToConfidence)
        assertTrue(summary.noteEn.contains("at least three"))
    }

    @Test
    fun aRisingSeriesWithSmallNoiseIsTrendedAndWithLargeNoiseIsNot() {
        val rising = pts(50.0, 55.0, 60.0, 65.0, 70.0, 75.0)
        val clean = LongitudinalTrend.summarise(rising, noise = 1.0)
        assertTrue(clean.trendIsReal)
        assertTrue(clean.slopePerDay > 0)
        assertEquals(5.0, clean.slopePerSession, 1e-9)

        val noisy = LongitudinalTrend.summarise(rising, noise = 60.0)
        assertFalse(noisy.trendIsReal)
    }

    @Test
    fun aFlatTailIsAPlateauNotADecline() {
        val summary = LongitudinalTrend.summarise(pts(40.0, 55.0, 70.0, 71.0, 70.5, 71.2), noise = 2.0)
        assertTrue(summary.plateau)
        assertTrue(summary.noteEn.contains("plateau"))
    }

    @Test
    fun underFourPointsThereIsNoChangePointToReport() {
        assertNull(LongitudinalTrend.changePoint(listOf(0.0, 1.0, 2.0), listOf(1.0, 2.0, 3.0)))
        val day = LongitudinalTrend.changePoint(
            listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0),
            listOf(10.0, 10.5, 10.2, 20.0, 20.4, 20.1)
        )
        assertTrue(day != null && day in 2.0..4.0, "change point not located: $day")
    }

    @Test
    fun flaggedSessionsAreIgnoredAndNormalisationIsBounded() {
        val mixed = listOf(
            LongitudinalTrend.Point(0.0, 50.0),
            LongitudinalTrend.Point(1.0, 99.0, reliable = false),
            LongitudinalTrend.Point(2.0, 60.0),
            LongitudinalTrend.Point(3.0, 70.0)
        )
        val summary = LongitudinalTrend.summarise(mixed, noise = 5.0)
        assertEquals(3, summary.sessions)
        val normalised = LongitudinalTrend.normalise(mixed)
        assertEquals(3, normalised.size)
        assertTrue(normalised.all { it in 0f..1f })
        assertEquals(0.0, normalised.first().toDouble(), 1e-6)
        assertEquals(1.0, normalised.last().toDouble(), 1e-6)
    }

    @Test
    fun theilSenIgnoresASingleSpikeInTheSeries() {
        val slope = LongitudinalTrend.theilSen(
            listOf(0.0, 1.0, 2.0, 3.0, 4.0),
            listOf(10.0, 10.0, 10.0, 40.0, 10.0)
        )
        assertEquals(0.0, slope, 1e-9)
    }

    @Test
    fun aLargerEffectNeedsFewerSessions() {
        val big = LongitudinalTrend.requiredSessions(noise = 10.0, effect = 20.0)
        val small = LongitudinalTrend.requiredSessions(noise = 10.0, effect = 2.0)
        assertTrue(big < small)
        assertEquals(60, LongitudinalTrend.requiredSessions(noise = 10.0, effect = 0.0))
    }

    @Test
    fun bandsStayInsideTheDataRangeAndAreOrdered() {
        val bands = LongitudinalTrend.bands(pts(50.0, 60.0, 70.0), noise = 5.0)
        assertEquals(2, bands.size)
        // bands[0] is the wider ±2 noise band, bands[1] the inner ±1 band.
        assertTrue(bands[0].start <= bands[1].start)
        assertTrue(bands[1].endInclusive <= bands[0].endInclusive)
    }
}
