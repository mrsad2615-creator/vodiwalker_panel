package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkProbeTest {
    @Test
    fun throughputUsesMedianInsteadOfPromotingOneFastBurst() {
        assertEquals(4_000, LinkProbe.representativeKbps(listOf(1_000, 7_000)))
        assertEquals(5_000, LinkProbe.representativeKbps(listOf(1_000, 5_000, 9_000)))
        assertEquals(5_000, LinkProbe.representativeKbps(listOf(-1, 5_000, 0)))
    }

    @Test
    fun noSuccessfulThroughputSampleIsUnmeasured() {
        assertEquals(-1, LinkProbe.representativeKbps(emptyList()))
        assertEquals(-1, LinkProbe.representativeKbps(listOf(-1, 0)))
    }
}
