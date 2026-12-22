package com.dynova.testing

import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.dynova.domain.model.AppLanguage
import com.dynova.overlay.TestScenario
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
class LiveHomePreviewTests {
    @get:Rule val rule = createComposeRule()
    @Test fun selectingTimerFromHomeStartsExpandedSample() {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        rule.setContent { DynovaAppRoot(harness.deps) }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("preview")
        rule.onNodeWithText("Timer").performScrollTo().performClick()
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(TestScenario.TIMER, harness.deps.coordinator.activeTestScenario.value) }
        rule.onNodeWithText("Sample mode can also appear in the floating island; some general actions still change real settings.").assertExists()
        rule.onNodeWithText("Stop scenario").assertExists()
    }
    @Test fun activityHubRendersSampleInsideTheAppAndCanEndIt() {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        rule.setContent { DynovaAppRoot(harness.deps) }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("activity_hub")
        rule.onNodeWithText("Activity hub").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("island_stage")
        rule.onNodeWithTag("embedded_island_stage").assertExists()
        rule.onNodeWithText("Timer").performScrollTo().performClick()
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(TestScenario.TIMER, harness.deps.coordinator.activeTestScenario.value) }
        rule.onNodeWithTag("activity_panel_TIMER", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("End preview").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(null, harness.deps.coordinator.activeTestScenario.value) }
    }
    @Test fun titaniumSettingsReturnsToTheActivityHubThatOpenedIt() {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val settings = harness.settingsFlow.value
        harness.settingsFlow.value = settings.copy(titanium = settings.titanium.copy(enabled = true))
        rule.setContent { DynovaAppRoot(harness.deps) }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("activity_hub")
        rule.onNodeWithText("Activity hub").performScrollTo().performClick()
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("island_mode")
        rule.onNodeWithText("Titanium settings").performScrollTo().performClick()
        rule.onNodeWithTag("screen_TITANIUM", useUnmergedTree = true).assertExists()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithTag("screen_ACTIVITY_HUB", useUnmergedTree = true).assertExists()
    }
    @Test fun homeShowsActualOffStateAndMovieOverridesIt() {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, false)
        harness.settingsFlow.value = harness.settingsFlow.value.copy(islandEnabled = false)
        rule.setContent { DynovaAppRoot(harness.deps) }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("activity_hub")
        rule.onNodeWithTag("home_island_status").assertTextEquals("Island is off")
        rule.runOnIdle {
            val settings = harness.settingsFlow.value
            harness.settingsFlow.value = settings.copy(legacyAdditions = settings.legacyAdditions.copy(movieUntilEpochMs = -1L))
        }
        rule.onNodeWithTag("home_island_status").assertTextEquals("Movie mode active")
    }
}
