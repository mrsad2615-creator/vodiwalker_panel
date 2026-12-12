package com.dynova.testing

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.dynova.domain.model.AppLanguage
import com.dynova.presentation.DynovaAppRoot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class ProfileNavigationUiTests {
    @get:Rule val rule = createComposeRule()
    @Test fun profilesReachableFromSettingsAndDescribeScope() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.onNodeWithTag("navigation_SETTINGS").performClick()
        rule.onNodeWithText("نمایه‌های ذخیره‌شده").performScrollTo().performClick()
        rule.onNodeWithText("نمایه‌های جزیره").assertExists()
        rule.onNodeWithText("ذخیرهٔ تنظیمات فعلی").assertExists()
        rule.onNodeWithText("هنوز نمایه‌ای ذخیره نشده است.").assertExists()
    }
}
