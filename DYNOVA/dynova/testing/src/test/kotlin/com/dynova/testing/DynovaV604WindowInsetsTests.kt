package com.dynova.testing

import android.view.WindowInsets
import android.view.WindowManager
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.OverlayGeometryEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class DynovaV604WindowInsetsTests {
    @Test fun accessibilityOverlayUsesDisplayTopWithoutAddingSystemBarInsetTwice() {
        val lp = WindowManager.LayoutParams()
        lp.setFitInsetsTypes(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
        OverlayGeometryEngine.configureWindowInsets(lp, ActiveOverlayEngine.SUPER_STATUS_BAR)
        assertEquals(0, lp.fitInsetsTypes)
    }
    @Test fun safeOverlayPreservesExistingInsetPolicy() {
        val lp = WindowManager.LayoutParams()
        val initial = WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
        lp.setFitInsetsTypes(initial)
        OverlayGeometryEngine.configureWindowInsets(lp, ActiveOverlayEngine.FLOATING_SAFE)
        assertEquals(initial, lp.fitInsetsTypes)
    }
}
