package com.dynova.testing

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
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
class HubTimerWorkflowTests {
    @get:Rule val rule = createComposeRule()

    @Test fun customTimerValidatesLocalizedDigitsAndUsesProductionTimerLifecycle() {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true, useRealTimer = true)
        val timer = harness.deps.coordinator.timerEngine
        rule.setContent { DynovaAppRoot(harness.deps) }
        scroll("activity_hub")
        rule.onNodeWithText("Activity hub").performScrollTo().performClick()
        scroll("custom_countdown")
        rule.onNodeWithContentDescription("Minutes").performTextReplacement("۰۰")
        rule.onNodeWithContentDescription("Seconds").performTextReplacement("۶۰")
        rule.onNodeWithText("Start countdown").assertIsNotEnabled()
        rule.onNodeWithText("Enter a duration between 1 second and 59:59").assertExists()
        assertNull(timer.activeTimer.value)
        rule.onNodeWithContentDescription("Seconds").performTextReplacement("۴۲")
        rule.onNodeWithText("Start countdown").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(42_000L, timer.activeTimer.value?.totalDurationMs) }
        rule.onNodeWithText("Start countdown").assertIsNotEnabled()
        scroll("live_tools")
        rule.onNodeWithText("Pause").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(false, timer.activeTimer.value?.isRunning) }
        rule.onNodeWithText("Resume").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(true, timer.activeTimer.value?.isRunning) }
        rule.onNodeWithText("Stop").performScrollTo().performClick()
        rule.runOnIdle { assertNull(timer.activeTimer.value) }
    }

    private fun scroll(key: String) = rule.onNode(hasScrollToIndexAction()).performScrollToKey(key)
}
