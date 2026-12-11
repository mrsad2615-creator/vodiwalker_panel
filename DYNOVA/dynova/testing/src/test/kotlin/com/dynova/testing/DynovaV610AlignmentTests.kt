package com.dynova.testing

import com.dynova.domain.model.*
import com.dynova.domain.engine.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.roundToInt

/** Math-level checks only: these do not emulate a physical MIUI window. */
class DynovaV610AlignmentTests {
    @Test fun feedbackIsBoundedAndKeepsAWorkingCorrectionWithinTolerance() {
        val adjust = IslandPlacementEngine::measuredTopCompensationPx
        assertEquals(80, adjust(20, 100, 0, 100, 2))
        assertEquals(80, adjust(20, 21, 80, 100, 2))
        assertEquals(200, adjust(0, 1000, 0, 100, 2))
        assertEquals(-200, adjust(500, 0, 0, 100, 2))
        assertEquals(60, adjust(20, 0, 80, 100, 2))
    }

    @Test fun visibleCompactHeightNotEnlargedWindowDeterminesCameraAnchor() {
        val m = DisplayOverlayMetrics(1080, 2400, 2.75f, false, 132, true, 540, 66, 132, 72)
        val settings = DynovaSettings(compactHeightDp = 32, autoDetectCutout = true)
        val compact = IslandPlacementEngine.computePlacement(m, settings, IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR, stabilizeWindowWidth = true)
        val expanded = IslandPlacementEngine.computePlacement(m, settings, IslandDisplayState.EXPANDED,
            ActiveOverlayEngine.SUPER_STATUS_BAR, stabilizeWindowWidth = true)
        val medium = IslandPlacementEngine.computePlacement(m, settings, IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR, presentation = IslandPresentation(isMediumCard = true),
            stabilizeWindowWidth = true)
        assertTrue(compact.windowHeightPx > (32 * m.density).roundToInt())
        assertEquals(m.cutoutCenterYPx, compact.yPx + (32 * m.density).roundToInt() / 2)
        assertEquals(compact.yPx, medium.yPx)
        assertEquals(compact.yPx, expanded.yPx)
        assertEquals(compact.windowWidthPx, medium.windowWidthPx)
        assertEquals(compact.windowWidthPx, expanded.windowWidthPx)
    }
    @Test fun manualUpCanCrossZeroOnlyWhenCoveringStatusBar() {
        val m = DisplayOverlayMetrics(1080, 2400, 3f, false, 90, true, 540, 45, 90, 60)
        val settings = DynovaSettings(compactHeightDp = 36, offsetYDp = -20)
        val w1 = IslandPlacementEngine.computePlacement(m, settings, IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR)
        val w2 = IslandPlacementEngine.computePlacement(m, settings, IslandDisplayState.COMPACT,
            ActiveOverlayEngine.FLOATING_SAFE)
        assertTrue(w1.yPx < 0)
        assertTrue(w2.yPx >= m.statusBarHeightPx)
    }
}
