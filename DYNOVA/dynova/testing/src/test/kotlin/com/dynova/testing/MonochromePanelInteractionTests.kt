package com.dynova.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.forIslandRendering
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w800dp-h400dp-xhdpi")
class MonochromePanelInteractionTests {
    @get:Rule val rule = createComposeRule()

    @Test fun standardFocusSampleCanEndAndRestartWithoutLeavingSample() {
        show(TestScenario.FOCUS_DND, titanium = false)
        rule.onNodeWithText("Do Not Disturb").assertExists()
        rule.onNodeWithText("End focus").performClick()
        rule.onNodeWithText("Focus is off").assertExists()
        rule.onNodeWithText("Start focus").performClick()
        rule.onNodeWithText("Do Not Disturb").assertExists()
    }

    @Test fun titaniumRingerSampleSupportsAllThreePositions() {
        show(TestScenario.RINGER_SILENT, titanium = true)
        rule.onNodeWithText("Silent").assertIsSelected()
        rule.onNodeWithText("Vibrate").performClick().assertIsSelected()
        rule.onNodeWithText("Ring").performClick().assertIsSelected()
        rule.onNodeWithText("Silent").performClick().assertIsSelected()
    }

    @Test fun torchSampleTogglesInPlaceWithoutEndingThePreview() {
        show(TestScenario.FLASHLIGHT, titanium = false)
        rule.onNodeWithContentDescription("Turn off flashlight").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithContentDescription("Turn on flashlight").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithContentDescription("Turn off flashlight").assertExists()
        rule.onNodeWithText("Level changes the visual beam only").assertExists()
    }

    private fun show(scenario: TestScenario, titanium: Boolean) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val coordinator = harness.deps.coordinator
        val initial = harness.settingsFlow.value
        harness.settingsFlow.value = initial.copy(titanium = initial.titanium.copy(enabled = titanium, reducedMotion = true))
        coordinator.previewTestScenario(scenario, IslandVisualSize.LARGE)
        rule.setContent {
            val presentation by coordinator.presentation.collectAsState()
            val quick by coordinator.quickActionState.collectAsState()
            val settings by harness.settingsFlow.collectAsState()
            val rendered = settings.forIslandRendering()
            DynovaTheme(settings = rendered) {
                Box(Modifier.size(380.dp, 390.dp)) {
                    DynovaIslandCapsule(presentation = presentation, settings = rendered, coordinator = coordinator,
                        artworkCache = coordinator.artworkCache, quickActionState = quick, screenInteractive = false,
                        maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.waitForIdle()
    }
}
