package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Test

class UdpFlowIdlePolicyTest {
    @Test
    fun recognizedRealtimeServicePortsGetTheExtendedAssociationGracePeriod() {
        listOf(3478, 5060, 5349).forEach { port ->
            assertEquals(
                "port $port is a well-known STUN/TURN or SIP service port",
                UdpFlowIdlePolicy.REALTIME_SERVICE_IDLE_TIMEOUT_MS,
                UdpFlowIdlePolicy.idleTimeoutMs(port),
            )
        }
    }

    @Test
    fun ephemeralMediaAndUnrelatedUdpPortsUseTheNormalTimeout() {
        listOf(53, 1_024, 3_479, 3_480, 49_152, 60_000, 65_535).forEach { port ->
            assertEquals(
                "port $port cannot be identified as realtime traffic from the port alone",
                UdpFlowIdlePolicy.DEFAULT_IDLE_TIMEOUT_MS,
                UdpFlowIdlePolicy.idleTimeoutMs(port),
            )
        }
    }

    @Test
    fun invalidPortNumbersDoNotReceiveAnExtendedLifetime() {
        listOf(-1, 0, 65_536).forEach { port ->
            assertEquals(
                UdpFlowIdlePolicy.DEFAULT_IDLE_TIMEOUT_MS,
                UdpFlowIdlePolicy.idleTimeoutMs(port),
            )
        }
    }
}
