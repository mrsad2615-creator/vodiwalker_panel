package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadMemorySummaryTest {
    @Test
    fun aggregateSummaryDoesNotPrintDestinationNames() {
        val memory = RoadMemory()
        val corePort = 1_819
        val destination = "private-example-domain.invalid"
        val now = 10_000L
        memory.record(destination, corePort, ok = false, now = now)

        val summary = memory.summary(listOf(corePort), now + 1)

        assertTrue(summary.contains("1 destinations, 0 opened, 1 refused"))
        assertTrue(summary.contains("destinations needing another route: 1"))
        assertFalse("Aggregate diagnostics should not expose a browsing destination", summary.contains(destination))
    }
}
