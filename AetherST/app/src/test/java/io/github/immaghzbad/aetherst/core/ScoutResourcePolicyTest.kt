package io.github.immaghzbad.aetherst.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ScoutResourcePolicyTest {
    @Test
    fun unconstrainedDeviceKeepsTheRequestedConcurrency() {
        val constraints = ScoutResourcePolicy.DeviceConstraints()

        assertEquals(2, ScoutResourcePolicy.liveParallelism(requested = 2, constraints = constraints))
        assertEquals(1, ScoutResourcePolicy.liveParallelism(requested = 1, constraints = constraints))
    }

    @Test
    fun powerSaveModeSerializesLiveProbeWaves() {
        val constraints = ScoutResourcePolicy.DeviceConstraints(powerSaveMode = true)

        assertEquals(1, ScoutResourcePolicy.liveParallelism(requested = 2, constraints = constraints))
        assertEquals(1, ScoutResourcePolicy.liveParallelism(requested = 6, constraints = constraints))
    }

    @Test
    fun moderateThermalPressureSerializesLiveProbeWaves() {
        val constraints = ScoutResourcePolicy.DeviceConstraints(thermalLimited = true)

        assertEquals(1, ScoutResourcePolicy.liveParallelism(requested = 2, constraints = constraints))
    }

    @Test
    fun zeroRequestedConcurrencyIsSafelyBounded() {
        assertEquals(
            1,
            ScoutResourcePolicy.liveParallelism(
                requested = 0,
                constraints = ScoutResourcePolicy.DeviceConstraints(),
            ),
        )
    }
}
