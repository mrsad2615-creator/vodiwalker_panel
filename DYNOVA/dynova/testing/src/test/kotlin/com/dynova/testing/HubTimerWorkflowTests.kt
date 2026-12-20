package com.dynova.testing

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.TimerMode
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

    @Test fun standardPresetsStopwatchAndPolicy() = verifyPresetsAndPolicy(titanium = false)
    @Test fun titaniumPresetsStopwatchAndPolicy() = verifyPresetsAndPolicy(titanium = true)

    private fun verifyPresetsAndPolicy(titanium: Boolean) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true, useRealTimer = true)
        val engine = harness.deps.coordinator.timerEngine
        val initial = harness.settingsFlow.value
        harness.settingsFlow.value = initial.copy(titanium = initial.titanium.copy(enabled = titanium))
        rule.setContent { DynovaAppRoot(harness.deps) }
        scroll("activity_hub")
        rule.onNodeWithText("Activity hub").performScrollTo().performClick()
        for (duration in listOf(1_500_000L, 300_000L, 180_000L, 0L)) {
            scroll("live_tools")
            rule.onNodeWithTag("hub_timer_$duration").performScrollTo().performClick()
            rule.runOnIdle {
                assertEquals(if (duration == 0L) TimerMode.STOPWATCH else TimerMode.COUNTDOWN, engine.activeTimer.value?.mode)
                assertEquals(duration, engine.activeTimer.value?.totalDurationMs)
            }
            rule.onNodeWithTag("hub_timer_300000").assertIsNotEnabled()
            rule.onNodeWithTag("hub_timer_0").assertIsNotEnabled()
            if (duration == 0L) {
                rule.onNodeWithText("Pause").performScrollTo().performClick()
                rule.runOnIdle { assertEquals(false, engine.activeTimer.value?.isRunning) }
                rule.onNodeWithText("Resume").performScrollTo().performClick()
                rule.runOnIdle { assertEquals(true, engine.activeTimer.value?.isRunning) }
            }
            rule.onNodeWithText("Stop").performScrollTo().performClick()
            rule.runOnIdle { assertNull(engine.activeTimer.value) }
        }
        rule.runOnIdle {
            val settings = harness.settingsFlow.value
            harness.settingsFlow.value = if (titanium) settings.copy(titanium = settings.titanium.copy(timer = false, stopwatch = false))
                else settings.copy(legacyAdditions = settings.legacyAdditions.copy(countdownEnabled = false, stopwatchEnabled = false))
        }
        scroll("live_tools")
        rule.onNodeWithTag("hub_timer_1500000").assertIsNotEnabled()
        rule.onNodeWithTag("hub_timer_0").assertIsNotEnabled()
        scroll("custom_countdown")
        rule.onNodeWithText("Start countdown").assertIsNotEnabled()
        rule.onNodeWithText("Countdown is disabled in island settings").assertExists()
        rule.runOnIdle { assertNull(engine.activeTimer.value) }
    }

    private fun scroll(key: String) = rule.onNode(hasScrollToIndexAction()).performScrollToKey(key)
}
