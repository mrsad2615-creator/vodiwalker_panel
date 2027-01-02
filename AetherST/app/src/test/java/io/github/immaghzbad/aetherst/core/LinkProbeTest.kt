package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkProbeTest {
    @Test
    fun throughputUsesMedianInsteadOfPromotingOneFastBurst() {
        assertEquals(4_000, LinkProbe.representativeKbps(listOf(1_000, 7_000)))
        assertEquals(5_000, LinkProbe.representativeKbps(listOf(1_000, 5_000, 9_000)))
        assertEquals(5_000, LinkProbe.representativeKbps(listOf(-1, 5_000, 0)))
    }

    @Test
    fun oneSlowColdResponseDoesNotEndLatencySampling() {
        assertFalse(LinkProbe.shouldStopLatencySampling(consecutiveSlowReplies = 1, failedRequests = 0))
        assertFalse(LinkProbe.shouldStopLatencySampling(consecutiveSlowReplies = 1, failedRequests = 1))
        assertTrue(LinkProbe.shouldStopLatencySampling(consecutiveSlowReplies = 2, failedRequests = 0))
        assertTrue(LinkProbe.shouldStopLatencySampling(consecutiveSlowReplies = 0, failedRequests = 2))
    }

    @Test
    fun noSuccessfulThroughputSampleIsUnmeasured() {
        assertEquals(-1, LinkProbe.representativeKbps(emptyList()))
        assertEquals(-1, LinkProbe.representativeKbps(listOf(-1, 0)))
    }

    @Test
    fun handoffCanRequireTwoSuccessfulDownloadsWithoutCountingLatencySamples() {
        assertTrue(LinkProbe.needsMoreThroughputSamples(samplesTaken = 0, minimumSamples = 2))
        assertTrue(LinkProbe.needsMoreThroughputSamples(samplesTaken = 1, minimumSamples = 2))
        assertFalse(LinkProbe.needsMoreThroughputSamples(samplesTaken = 2, minimumSamples = 2))
        assertFalse(LinkProbe.needsMoreThroughputSamples(samplesTaken = 1, minimumSamples = 1))
    }

    @Test
    fun meteredRequestBudgetAllowsOneRequestOnly() {
        val requestLimit = ConnectionScout.METERED_DOWNLOAD_REQUEST_LIMIT

        assertTrue(LinkProbe.hasDownloadRequestBudget(requestsMade = 0, requestLimit = requestLimit))
        assertFalse(LinkProbe.hasDownloadRequestBudget(requestsMade = 1, requestLimit = requestLimit))
    }
}
