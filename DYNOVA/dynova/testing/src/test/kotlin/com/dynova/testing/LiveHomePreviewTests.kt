package com.dynova.testing

import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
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
        rule.onNodeWithText("Stop test").assertExists()
    }
}
