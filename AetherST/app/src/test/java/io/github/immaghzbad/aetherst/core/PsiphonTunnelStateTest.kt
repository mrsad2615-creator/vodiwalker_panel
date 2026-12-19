package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PsiphonTunnelStateTest {
    private fun newState() = PsiphonTunnelState(probeTtlMs = 6_000L)

    @Test
    fun connectionNoticeAloneIsNotReadyUntilTheSdkReportsItsLoopbackSocksListener() {
        val state = newState()
        state.beginRun()
        state.onConnected(now = 1_000L)

        assertTrue(state.isRunning())
        assertFalse(state.hasSocksListener())
        assertFalse(state.isConnected(now = 1_001L))
        assertFalse(state.stableFor(0L, now = 1_001L))

        assertTrue(state.onSocksListener(port = 31_080, now = 1_100L))
        assertTrue(state.isConnected(now = 1_101L))
        assertEquals(31_080, state.socksPort())
    }

    @Test
    fun sdkConnectingNoticeInvalidatesThePreviousConnectedStateAndProbeEpoch() {
        val state = newState()
        state.beginRun()
        state.onSocksListener(port = 3_080, now = 1_000L)
        state.onConnected(now = 1_000L)
        assertTrue(state.isConnected(now = 1_001L))
        val oldProbeEpoch = state.probeEpoch()

        state.onConnecting()
        assertFalse(state.isConnected(now = 1_002L))
        assertFalse(state.onProbeSucceeded(oldProbeEpoch, now = 1_003L))

        val reconnectEpoch = state.probeEpoch()
        assertTrue(state.onProbeSucceeded(reconnectEpoch, now = 2_000L))
        assertTrue(state.isConnected(now = 2_001L))
        assertFalse(state.stableFor(3_000L, now = 4_999L))
        assertTrue(state.stableFor(3_000L, now = 5_000L))
        assertFalse(state.isConnected(now = 8_000L))
    }

    @Test
    fun occupiedProxyPortCannotBeMistakenForAConnectedPsiphonTunnelAndRequestsOneAutomaticRetry() {
        val state = newState()
        state.beginRun()
        state.onSocksPortConflict()
        state.onConnected(now = 1_000L)

        assertTrue(state.hasSocksPortConflict())
        assertFalse(state.hasSocksListener())
        assertFalse(state.isConnected(now = 1_001L))
        assertEquals(0, state.socksPort())
        assertEquals(0, PsiphonPortPolicy.automaticRetryPort(3_080, state.hasSocksListener(), retryAllowed = true))
        assertNull(PsiphonPortPolicy.automaticRetryPort(0, state.hasSocksListener(), retryAllowed = false))
    }

    @Test
    fun exitingInvalidatesTheListenerTunnelAndProbe() {
        val state = newState()
        state.beginRun()
        state.onSocksListener(port = 3_080, now = 1_000L)
        state.onConnected(now = 1_000L)
        assertTrue(state.isConnected(now = 1_001L))

        state.onExiting()
        assertFalse(state.isRunning())
        assertFalse(state.hasSocksListener())
        assertFalse(state.isConnected(now = 1_002L))
        assertFalse(state.stableFor(0L, now = 1_002L))
    }

    @Test
    fun explicitStopInvalidatesListenerAndRejectsLateProbe() {
        val state = newState()
        state.beginRun()
        state.onSocksListener(port = 3_080, now = 1_000L)
        val epochBeforeStop = state.probeEpoch()

        state.stop()

        assertFalse(state.isRunning())
        assertEquals(0, state.socksPort())
        assertFalse(state.onProbeSucceeded(epochBeforeStop, now = 1_001L))
        assertFalse(state.isConnected(now = 1_001L))
    }
}
