package com.dynova.testing

import com.dynova.domain.model.*
import com.dynova.domain.model.ActiveOverlayEngine
import com.dynova.overlay.*
import org.junit.Assert.*
import org.junit.Test

class DynovaV604IntegrationTests {
    private fun state(enabled: Boolean = true, access: Boolean = true, connected: Boolean = true,
        mode: OverlayEngineMode = OverlayEngineMode.HYBRID_AUTO,
        placement: StatusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR,
        attached: ActiveOverlayEngine = ActiveOverlayEngine.SUPER_STATUS_BAR) =
        statusBarIntegration(enabled, access, connected, mode, placement, attached)

    @Test fun connectedServiceWithFailedWindowUsesFallbackOnlyWhenPermissionExists() {
        assertTrue(superWindowUsable(true, false))
        assertFalse(superWindowUsable(true, true))
        assertFalse(superWindowUsable(false, false))
        val failed = superWindowUsable(true, true)
        assertEquals(ActiveOverlayEngine.FLOATING_SAFE, OverlayGeometryEngine.resolveTargetEngine(
            true, OverlayEngineMode.HYBRID_AUTO, failed, true))
        assertEquals(ActiveOverlayEngine.NONE, OverlayGeometryEngine.resolveTargetEngine(
            true, OverlayEngineMode.HYBRID_AUTO, failed, false))
        assertEquals(ActiveOverlayEngine.SUPER_STATUS_BAR, OverlayGeometryEngine.resolveTargetEngine(
            true, OverlayEngineMode.HYBRID_AUTO, superWindowUsable(true, false), true))
        assertEquals(StatusBarIntegration.SUPER_WINDOW_FAILED, statusBarIntegration(true, true, true,
            OverlayEngineMode.HYBRID_AUTO, StatusBarPlacement.COVER_STATUS_BAR, ActiveOverlayEngine.FLOATING_SAFE, true))
        assertEquals(StatusBarIntegration.DISABLED, statusBarIntegration(false, true, true,
            OverlayEngineMode.HYBRID_AUTO, StatusBarPlacement.COVER_STATUS_BAR, ActiveOverlayEngine.NONE, true))
    }

    @Test fun permissionToggleNeverMasqueradesAsConnectedWindow() {
        assertEquals(StatusBarIntegration.ACCESS_REQUIRED, state(access = false, connected = false, attached = ActiveOverlayEngine.NONE))
        assertEquals(StatusBarIntegration.DISCONNECTED, state(access = true, connected = false, attached = ActiveOverlayEngine.FLOATING_SAFE))
        assertEquals(StatusBarIntegration.WINDOW_PENDING, state(attached = ActiveOverlayEngine.FLOATING_SAFE))
        assertEquals(StatusBarIntegration.WINDOW_PENDING, state(attached = ActiveOverlayEngine.NONE))
        assertEquals(StatusBarIntegration.ACTIVE, state())
    }
    @Test fun explicitBelowAndSafeChoicesAreIdentified() {
        assertEquals(StatusBarIntegration.SAFE_ENGINE_SELECTED, state(mode = OverlayEngineMode.FLOATING_SAFE, attached = ActiveOverlayEngine.FLOATING_SAFE))
        assertEquals(StatusBarIntegration.BELOW_SELECTED, state(placement = StatusBarPlacement.BELOW_STATUS_BAR))
        assertEquals(StatusBarIntegration.DISABLED, state(enabled = false))
    }
    @Test fun autoEngineFallsBackAndRecoversWhenServiceConnects() {
        assertEquals(ActiveOverlayEngine.FLOATING_SAFE, OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.HYBRID_AUTO, false, true))
        assertEquals(ActiveOverlayEngine.SUPER_STATUS_BAR, OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.HYBRID_AUTO, true, true))
        assertEquals(ActiveOverlayEngine.NONE, OverlayGeometryEngine.resolveTargetEngine(true, OverlayEngineMode.HYBRID_AUTO, false, false))
    }
    @Test fun coverAndSafeModesRetainDistinctPocoPlacementWithoutLosingStableWidth() {
        val m = DisplayOverlayMetrics(1080, 2400, 2.75f, false, 80, true, 540, 40, 74, 60)
        val settings = DynovaSettings(statusBarPlacement = StatusBarPlacement.COVER_STATUS_BAR)
        val w1 = OverlayGeometryEngine.computePlacement(m, settings, IslandDisplayState.COMPACT, ActiveOverlayEngine.SUPER_STATUS_BAR, stabilizeWindowWidth = true)
        val w2 = OverlayGeometryEngine.computePlacement(m, settings, IslandDisplayState.COMPACT, ActiveOverlayEngine.FLOATING_SAFE, stabilizeWindowWidth = true)
        assertTrue(w1.isCoveringStatusBar)
        assertFalse(w2.isCoveringStatusBar)
        assertTrue(w1.yPx < m.statusBarHeightPx)
        assertTrue(w2.yPx >= m.statusBarHeightPx)
        assertEquals(w1.windowWidthPx, w2.windowWidthPx)
    }
    @Test fun newLightStylesHaveStableNamesForPersistence() {
        assertEquals(EdgeLightShowMode.VELVET_GLOW, EdgeLightShowMode.valueOf("VELVET_GLOW"))
        assertEquals(EdgeLightShowMode.TWIN_COMETS, EdgeLightShowMode.valueOf("TWIN_COMETS"))
    }
}
