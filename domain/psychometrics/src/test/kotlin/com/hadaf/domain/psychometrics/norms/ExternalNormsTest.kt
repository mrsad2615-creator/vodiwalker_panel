package com.hadaf.domain.psychometrics.norms

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExternalNormsTest {

    @Test
    fun aReferenceMeanLandsOnOneHundredAndOneSdAboveIsOneFifteen() {
        val mean = ExternalNorms.standardise("MEM_FORWARD_SPAN", 6.5)!!
        assertEquals(100.0, mean.standardScore, 1e-9)
        assertEquals(50.0, mean.percentile, 1e-3)

        val oneSd = ExternalNorms.standardise("MEM_FORWARD_SPAN", 6.5 + 1.3)!!
        assertEquals(115.0, oneSd.standardScore, 1e-9)
        assertTrue(oneSd.percentile > 83.0)
    }

    @Test
    fun backwardSpanUsesItsOwnDistributionNotTheForwardOne() {
        val backward = ExternalNorms.standardise("MEM_BACKWARD_SPAN", 4.7)!!
        assertEquals(100.0, backward.standardScore, 1e-9)
        val forwardAtSameRaw = ExternalNorms.standardise("MEM_FORWARD_SPAN", 4.7)!!
        assertTrue(backward.standardScore > forwardAtSameRaw.standardScore)
    }

    @Test
    fun protocolsWithoutAPublishedReferenceGetNoStandardScoreRatherThanAGuess() {
        assertNull(ExternalNorms.standardise("MEM_PATTERN_MEMORY", 6.0))
        assertNull(ExternalNorms.standardise("BRAIN_DUAL_N_BACK", 3.0))
        assertFalse(ExternalNorms.hasReference("MEM_PATTERN_MEMORY"))
        assertTrue(ExternalNorms.hasReference("MEM_FORWARD_SPAN"))
    }

    @Test
    fun extremeRawScoresAreClampedAndStillCarryTheirCaveat() {
        val extreme = ExternalNorms.standardise("MEM_FORWARD_SPAN", 30.0)!!
        assertEquals(160.0, extreme.standardScore, 1e-9)
        assertTrue(extreme.caveatEn.contains("not a local norm"))
    }
}
