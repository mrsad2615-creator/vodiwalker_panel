package com.dynova.testing

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import com.dynova.domain.model.AppLanguage
import com.dynova.presentation.DynovaAppRoot
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class TitaniumParityUiTests {
    @get:Rule val rule = createComposeRule()
    @Test fun multiIslandSwitchUpdatesTitaniumWithoutChangingLegacy() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.runOnIdle { h.settingsFlow.value = h.settingsFlow.value.copy(multiIslandEnabled = true,
            titanium = h.settingsFlow.value.titanium.copy(enabled = true, multiIslandEnabled = true)) }
        rule.onNodeWithTag("navigation_ACTIVITIES").performClick()
        // Multi Island is part of the page itself; only the timer studio sits behind the tools button.
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("multi_island")
        val multi = rule.onNodeWithContentDescription("نمایش هم‌زمان فعالیت‌ها")
        multi.performScrollTo().assertIsOn().performClick().assertIsOff()
        rule.runOnIdle {
            assertFalse(h.settingsFlow.value.titanium.multiIslandEnabled)
            assertTrue(h.settingsFlow.value.multiIslandEnabled)
        }
    }
}
