package com.dynova.testing

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.OverlayEngineMode
import com.dynova.domain.model.StatusBarPlacement
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.presentation.DynovaAppRoot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class DynovaV604PermissionUiTests {
    @get:Rule val composeRule = createComposeRule()

    @Test fun disconnectedAccessibilityAndPlacementRepairAreVisible() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, false)
        h.permFlow.value = h.permFlow.value.copy(accessibilityOverlayEnabled = true, accessibilityOverlayConnected = false)
        h.settingsFlow.value = h.settingsFlow.value.copy(overlayEngineMode = OverlayEngineMode.FLOATING_SAFE,
            statusBarPlacement = StatusBarPlacement.BELOW_STATUS_BAR, offsetYDp = 25)
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.FLOATING_SAFE, true)
        composeRule.setContent { DynovaAppRoot(deps = h.deps) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("بررسی جایگاه و اتصال").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("حالت ایمن انتخاب شده؛ جزیره زیر نوار وضعیت است").assertIsDisplayed()
        composeRule.onNodeWithText("تنظیم جایگاه روی نوار وضعیت").performClick()
        composeRule.waitForIdle()
        assertEquals(OverlayEngineMode.HYBRID_AUTO, h.settingsFlow.value.overlayEngineMode)
        assertEquals(StatusBarPlacement.COVER_STATUS_BAR, h.settingsFlow.value.statusBarPlacement)
        assertEquals(0, h.settingsFlow.value.offsetYDp)
        composeRule.onNodeWithText("در تنظیمات روشن است، اما سرویس متصل نیست").assertIsDisplayed()
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.FLOATING_SAFE, false)
    }
}
