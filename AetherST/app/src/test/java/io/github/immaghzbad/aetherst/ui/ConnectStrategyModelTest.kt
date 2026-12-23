package io.github.immaghzbad.aetherst.ui

import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.ConnectStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectStrategyModelTest {
    @Test
    fun normalClearsTurboAndStrong() {
        val selected = AetherConfig(turboConnect = true, bestConnectionEnabled = true)
            .withConnectStrategy(ConnectStrategy.NORMAL)

        assertEquals(ConnectStrategy.NORMAL, selected.connectStrategy)
        assertFalse(selected.turboConnect)
        assertFalse(selected.bestConnectionEnabled)
        assertFalse(selected.strongConnection)
    }

    @Test
    fun turboAndStrongSelectionsAreMutuallyExclusive() {
        val turbo = AetherConfig(bestConnectionEnabled = true).withConnectStrategy(ConnectStrategy.TURBO)
        val strong = AetherConfig(turboConnect = true).withConnectStrategy(ConnectStrategy.STRONG)

        assertEquals(ConnectStrategy.TURBO, turbo.connectStrategy)
        assertTrue(turbo.turboConnect)
        assertFalse(turbo.bestConnectionEnabled)
        assertEquals(ConnectStrategy.STRONG, strong.connectStrategy)
        assertFalse(strong.turboConnect)
        assertTrue(strong.bestConnectionEnabled)
        assertTrue(strong.strongConnection)
    }

    @Test
    fun legacyConflictingValuesResolveToTurboWithoutReportingStrong() {
        val legacy = AetherConfig(turboConnect = true, bestConnectionEnabled = true)

        assertEquals(ConnectStrategy.TURBO, legacy.connectStrategy)
        assertFalse(legacy.strongConnection)
    }
}
