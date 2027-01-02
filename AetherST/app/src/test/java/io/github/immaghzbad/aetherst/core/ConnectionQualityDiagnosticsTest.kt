package io.github.immaghzbad.aetherst.core

import io.github.immaghzbad.aetherst.shared.model.ScoutCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionQualityDiagnosticsTest {
    @Test
    fun routeFamilyIncludesOnlyProtocolTransportAndConfiguredPath() {
        val first = candidate(endpoint = "162.159.192.1:2408")
        val second = first.copy(endpoint = "198.51.100.42:443")

        assertEquals("wg/udp/direct", ConnectionQualityDiagnostics.routeFamily(first))
        assertEquals(
            ConnectionQualityDiagnostics.routeFamily(first),
            ConnectionQualityDiagnostics.routeFamily(second),
        )
        assertEquals(
            "masque/h2/upstream",
            ConnectionQualityDiagnostics.routeFamily(first.copy(protocol = "masque", transport = "h2", path = "upstream")),
        )
    }

    @Test
    fun aggregateUsesSuccessfulSamplesAndDoesNotTreatFailuresAsZero() {
        val summary = ConnectionQualityDiagnostics.summarize(
            listOf(
                candidate(latencyMs = 100, kbps = 1_000, samples = 2, throughputSamples = 1, ok = true),
                candidate(latencyMs = 300, kbps = 3_000, samples = 3, throughputSamples = 2, ok = true),
                candidate(latencyMs = -1, kbps = -1, samples = 0, ok = false),
            ),
        )

        assertEquals(3, summary.tested)
        assertEquals(2, summary.succeeded)
        assertEquals(1, summary.failed)
        assertEquals(5, summary.rttSampleCount)
        assertEquals(3, summary.throughputSampleCount)
        assertEquals(200, summary.rttP50Ms)
        assertEquals(300, summary.rttP90Ms)
        assertEquals(2_000, summary.throughputP50Kbps)
    }

    @Test
    fun rttDistributionDropsInvalidSentinelsAndReportsCount() {
        val summary = ConnectionQualityDiagnostics.summarizeRtts(listOf(300, -1, 100, 0, 200))

        assertEquals(3, summary.sampleCount)
        assertEquals(200, summary.p50Ms)
        assertEquals(300, summary.p90Ms)
    }

    @Test
    fun eventFormatterRedactsFreeFormValuesAndDropsUnapprovedIdentifiers() {
        val line = ConnectionQualityDiagnostics.format(
            event = "candidate_decision",
            fields = listOf(
                "route_family" to "wg/udp/direct",
                "reason" to "https://user:secret@example.test/path",
                "endpoint" to "162.159.192.1:2408",
                "attempt_id" to 123L,
                "probe_download_budget_bytes" to 720_000L,
                "budget_ms" to 14_000L,
                "tail_ms" to 3_000L,
                "budget_exhausted" to true,
                "single_sample_recovery" to true,
                "required_throughput_samples" to 1,
                "parallel_requested" to 2,
                "parallel" to 1,
                "power_save" to true,
                "thermal_limited" to false,
            ),
        )

        assertTrue(line.contains("route_family=wg/udp/direct"))
        assertTrue(line.contains("reason=redacted"))
        assertTrue(line.contains("attempt_id=123"))
        assertTrue(line.contains("probe_download_budget_bytes=720000"))
        assertTrue(line.contains("budget_ms=14000"))
        assertTrue(line.contains("tail_ms=3000"))
        assertTrue(line.contains("budget_exhausted=true"))
        assertTrue(line.contains("single_sample_recovery=true"))
        assertTrue(line.contains("required_throughput_samples=1"))
        assertTrue(line.contains("parallel_requested=2"))
        assertTrue(line.contains("parallel=1"))
        assertTrue(line.contains("power_save=true"))
        assertTrue(line.contains("thermal_limited=false"))
        assertFalse(line.contains("https://"))
        assertFalse(line.contains("secret"))
        assertFalse(line.contains("162.159.192.1"))
    }

    @Test
    fun policyExplanationsMapToStableDiagnosticCodes() {
        assertEquals("incomplete_measurement", ConnectionQualityDiagnostics.decisionReasonCode("candidate has no usable data-plane measurement"))
        assertEquals("clear_gain", ConnectionQualityDiagnostics.decisionReasonCode("clearly stronger"))
        assertEquals("gain_below_margin", ConnectionQualityDiagnostics.decisionReasonCode("not enough gain"))
        assertEquals("throughput_guard", ConnectionQualityDiagnostics.decisionReasonCode("throughput 100 < 200 × 1.25"))
        assertEquals("throughput_unconfirmed", ConnectionQualityDiagnostics.decisionReasonCode("candidate throughput lacks independent confirmation"))
        assertEquals("no_live_link_one_sample", ConnectionQualityDiagnostics.decisionReasonCode("no live link to keep; one usable recovery sample"))
        assertEquals("unsuitable_path_one_sample", ConnectionQualityDiagnostics.decisionReasonCode("current path confirmed unsuitable; one usable recovery sample"))
        assertEquals("current_probe_inconclusive", ConnectionQualityDiagnostics.decisionReasonCode("current measurement inconclusive; two-sample recovery"))
        assertEquals("other", ConnectionQualityDiagnostics.decisionReasonCode("some arbitrary text"))
    }

    private fun candidate(
        endpoint: String = "162.159.192.1:2408",
        latencyMs: Int = -1,
        kbps: Int = -1,
        samples: Int = 1,
        throughputSamples: Int = 0,
        ok: Boolean = false,
    ) = ScoutCandidate(
        label = "WireGuard",
        endpoint = endpoint,
        protocol = "wg",
        transport = "udp",
        path = ScoutRoutePlanner.DIRECT_PATH,
        latencyMs = latencyMs,
        kbps = kbps,
        score = 0f,
        ok = ok,
        samples = samples,
        throughputSamples = throughputSamples,
    )
}
