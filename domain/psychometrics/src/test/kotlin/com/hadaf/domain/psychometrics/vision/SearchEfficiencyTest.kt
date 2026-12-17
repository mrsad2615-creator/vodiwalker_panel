package com.hadaf.domain.psychometrics.vision

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchEfficiencyTest {

    private fun trials(sizes: List<Int>, perSize: Int, rtFor: (Int) -> Double) =
        sizes.flatMap { size -> List(perSize) { SearchEfficiency.Observation(size, rtFor(size), true) } }

    @Test
    fun aFlatFunctionIsPopOutAndASteepOneIsSerial() {
        val popOut = SearchEfficiency.slope(trials(listOf(4, 8, 12), 5) { 460.0 })
        assertTrue(popOut.isPopOut)
        assertTrue(popOut.verdictEn.contains("pop-out"))

        val serial = SearchEfficiency.slope(trials(listOf(4, 8, 12), 5) { 400.0 + 20.0 * it })
        assertTrue(serial.slopeMsPerItem > 15.0)
        assertTrue(serial.verdictEn.contains("serial"))
        assertTrue(serial.interceptMs < 500.0)
        assertTrue(serial.r2 > 0.99)
    }

    @Test
    fun aSingleSetSizeCannotMakeASlope() {
        val single = SearchEfficiency.slope(trials(listOf(8), 6) { 500.0 })
        assertEquals(0.0, single.slopeMsPerItem)
        assertTrue(single.verdictEn.contains("at least two set sizes"))
    }

    @Test
    fun errorsAndAnticipationsAreExcludedBeforeTheRegression() {
        val messy = trials(listOf(4, 8), 4) { 400.0 + 10.0 * it } + listOf(
            SearchEfficiency.Observation(20, 5000.0, true),
            SearchEfficiency.Observation(20, 500.0, false),
            SearchEfficiency.Observation(4, 90.0, true)
        )
        val slope = SearchEfficiency.slope(messy)
        assertEquals(listOf(4, 8), slope.setSizes)
        assertTrue(slope.slopeMsPerItem in 5.0..15.0)
    }

    @Test
    fun efficiencyIsBoundedAndDecreasesWithSlope() {
        val fast = SearchEfficiency.slope(trials(listOf(4, 8), 3) { 450.0 })
        val slow = SearchEfficiency.slope(trials(listOf(4, 8), 3) { 400.0 + 30.0 * it })
        assertTrue(SearchEfficiency.efficiency(fast) > SearchEfficiency.efficiency(slow))
        assertTrue(SearchEfficiency.efficiency(fast) in 0.0..1.0)
    }

    @Test
    fun theSetSizesGrowWithLevel() {
        assertEquals(listOf(4, 8), SearchEfficiency.setSizesFor(1))
        assertEquals(listOf(4, 8, 12), SearchEfficiency.setSizesFor(5))
        assertEquals(listOf(6, 12, 18), SearchEfficiency.setSizesFor(9))
    }
}
