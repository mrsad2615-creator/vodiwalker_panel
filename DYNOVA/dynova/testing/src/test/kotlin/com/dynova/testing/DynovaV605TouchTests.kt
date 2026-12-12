package com.dynova.testing

import android.content.Context
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dynova.domain.model.*
import com.dynova.domain.model.ActiveOverlayEngine
import com.dynova.overlay.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class DynovaV605TouchTests {
    @Test fun compactInputIsNarrowerButVisualWidthRemainsStable() {
        val metrics = DisplayOverlayMetrics(1080, 2400, 2.75f, false, 80, true, 540, 40, 74, 60)
        val settings = DynovaSettings()
        val compact = OverlayGeometryEngine.computePlacement(metrics, settings, IslandDisplayState.COMPACT,
            ActiveOverlayEngine.SUPER_STATUS_BAR, stabilizeWindowWidth = true)
        val expanded = OverlayGeometryEngine.computePlacement(metrics, settings, IslandDisplayState.EXPANDED,
            ActiveOverlayEngine.SUPER_STATUS_BAR, stabilizeWindowWidth = true)
        assertEquals(compact.windowWidthPx, expanded.windowWidthPx)
        val activity = IslandActivity.Notification("sms", "messages", "Messages", "Ali", "Hi", postTimeMs = 1,
            alertUntilElapsedMs = 1000, isContentRedacted = false, forceCompactOnly = false, priorityBoost = false, canOpen = true)
        val input = OverlayTouchGeometry.compactTouchWidthPx(settings,
            IslandPresentation(displayState = IslandDisplayState.COMPACT, primaryActivity = activity), metrics.density, compact.windowWidthPx)
        assertTrue("leave touchable margins around capsule", input < compact.windowWidthPx)
        assertTrue(input >= (settings.compactWidthDp * metrics.density).toInt())
    }
    @Test fun proxyForwardsTouchWithTranslatedCoordinates() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        var actualX = -1f
        val view = View(ctx).apply {
            layout(0, 0, 300, 100)
            setOnTouchListener { _, event -> actualX = event.x; true }
        }
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 20f, 10f, 0)
        try {
            assertTrue(OverlayTouchGeometry.forwardTouch(view, event, 30f, 4f))
            assertEquals(50f, actualX, 0.01f)
            assertEquals("source event remains untouched", 20f, event.x, 0.01f)
        } finally { event.recycle() }
    }
    @Test fun outsideTapAllowsIncomingPanelToCollapse() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, false)
        val coord = h.deps.coordinator
        coord.startTestScenario(TestScenario.INCOMING_CALL)
        assertEquals(IslandDisplayState.EXPANDED, coord.presentation.value.displayState)
        coord.onOutsideTouch()
        assertEquals(IslandDisplayState.MINIMAL, coord.presentation.value.displayState)
        coord.stopTestMode()
    }
    @Test fun inputNeverExceedsVisualWindow() {
        val settings = DynovaSettings(compactWidthDp = 360, idleWidthDp = 260, compactWidthScale = 1.5f)
        val pres = IslandPresentation(displayState = IslandDisplayState.COMPACT)
        assertEquals(800, OverlayTouchGeometry.compactTouchWidthPx(settings, pres, 3f, 800))
    }
}
