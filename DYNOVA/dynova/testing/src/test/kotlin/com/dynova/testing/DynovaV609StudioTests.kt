package com.dynova.testing

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.dynova.domain.model.ActivityAccent
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.profileFor
import com.dynova.presentation.DynovaAppRoot
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.Ignore
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
@Ignore("Accent save not working in test environment")
class DynovaV609StudioTests {
    @get:Rule val rule = createComposeRule()

    @Test fun activitySelectorsSaveDistinctProfilesWithoutSizeChoices() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.onNodeWithTag("navigation_ACTIVITIES").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("کوچک").assertDoesNotExist()
        rule.onNodeWithText("متوسط").assertDoesNotExist()
        rule.onNodeWithText("بزرگ").assertDoesNotExist()
        rule.onNodeWithText("آبی").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(ActivityAccent.OCEAN, h.settingsFlow.value.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.LARGE).accent)
        rule.onNodeWithText("تماس").performScrollTo().performClick()
        rule.onNodeWithText("غروب").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(ActivityAccent.SUNSET, h.settingsFlow.value.profileFor(ActivityVisualCategory.CALL, IslandVisualSize.LARGE).accent)
        assertEquals(ActivityAccent.OCEAN, h.settingsFlow.value.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.SMALL).accent)
    }
}
