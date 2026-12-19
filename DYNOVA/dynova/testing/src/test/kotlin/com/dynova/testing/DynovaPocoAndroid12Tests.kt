package com.dynova.testing

import com.dynova.domain.model.*
import com.dynova.domain.model.ActiveOverlayEngine
import com.dynova.overlay.*
import org.junit.Assert.*
import org.junit.Test

/** Xiaomi/POCO API-31 window invariants; does not model MIUI SurfaceFlinger. */
class DynovaPocoAndroid12Tests {
    @Test fun targetsPocoXiaomiAndRedmiOnAndroid12Only() {
        assertTrue(OverlayGeometryEngine.requiresStableOverlayWidth(31, "Xiaomi", "POCO"))
        assertTrue(OverlayGeometryEngine.requiresStableOverlayWidth(32, "unknown", "Redmi"))
        assertFalse(OverlayGeometryEngine.requiresStableOverlayWidth(30, "Xiaomi", "POCO"))
        assertFalse(OverlayGeometryEngine.requiresStableOverlayWidth(33, "Xiaomi", "POCO"))
        assertFalse(OverlayGeometryEngine.requiresStableOverlayWidth(31, "Google", "Pixel"))
    }
    @Test fun windowWidthAndPositionNeverChangeAcrossEveryIslandState() {
        val m = DisplayOverlayMetrics(widthPx = 1080, heightPx = 2400, density = 2.75f,
            isLandscape = false, statusBarHeightPx = 80, hasCutout = true,
            cutoutCenterXPx = 540, cutoutCenterYPx = 40, cutoutTopHeightPx = 74, cutoutWidthPx = 60)
        val settings = DynovaSettings(offsetXDp = 7)
        for (engine in listOf(ActiveOverlayEngine.SUPER_STATUS_BAR, ActiveOverlayEngine.FLOATING_SAFE)) {
            val compact = OverlayGeometryEngine.computePlacement(m, settings, IslandDisplayState.COMPACT, engine,
                presentation = IslandPresentation(), stabilizeWindowWidth = true)
            val expanded = OverlayGeometryEngine.computePlacement(m, settings, IslandDisplayState.EXPANDED, engine,
                stabilizeWindowWidth = true)
            val latched = OverlayGeometryEngine.computePlacement(m, settings, IslandDisplayState.COMPACT, engine,
                forceExpandedCanvas = true, stabilizeWindowWidth = true)
            val split = OverlayGeometryEngine.computePlacement(m, settings, IslandDisplayState.MULTI_ACTIVITY, engine,
                stabilizeWindowWidth = true)
            val reply = OverlayGeometryEngine.computePlacement(m, settings, IslandDisplayState.INTERACTIVE, engine,
                replyKeyboardActive = true, stabilizeWindowWidth = true)
            for (spec in listOf(expanded, latched, split, reply)) {
                assertEquals(compact.windowWidthPx, spec.windowWidthPx)
                assertEquals(compact.xPx, spec.xPx)
                assertEquals(compact.yPx, spec.yPx)
            }
            assertTrue("compact height stays small", compact.windowHeightPx < expanded.windowHeightPx)
            assertTrue("stable width remains within display", compact.windowWidthPx <= m.widthPx)
        }
    }
}
