package com.dynova.testing

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.hasScrollToIndexAction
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
        composeRule.onNode(hasScrollToIndexAction()).performScrollToKey("status")
        composeRule.onNodeWithText("بررسی جایگاه و اتصال").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToKey("placement_status")
        composeRule.onNodeWithTag("permission_placement_state").performScrollTo().assertIsDisplayed().assertTextEquals("حالت ایمن انتخاب شده؛ جزیره زیر نوار وضعیت است")
        composeRule.onNodeWithText("تنظیم جایگاه روی نوار وضعیت").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(OverlayEngineMode.HYBRID_AUTO, h.settingsFlow.value.overlayEngineMode)
        assertEquals(StatusBarPlacement.COVER_STATUS_BAR, h.settingsFlow.value.statusBarPlacement)
        assertEquals(0, h.settingsFlow.value.offsetYDp)
        composeRule.onNodeWithTag("permission_placement_state").performScrollTo().assertIsDisplayed().assertTextEquals("در تنظیمات روشن است، اما سرویس متصل نیست")
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.FLOATING_SAFE, false)
    }
}
