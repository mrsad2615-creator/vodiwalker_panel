package com.dynova.testing

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.forIslandRendering
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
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
class SharedIslandPanelMatrixTests {
    @get:Rule val rule = createComposeRule()

    @Test fun standardIslandRendersAllTenWebPanels() = verifyPanels(titanium = false)
    @Test fun titaniumIslandRendersAllTenWebPanels() = verifyPanels(titanium = true)

    private fun verifyPanels(titanium: Boolean) {
        val harness = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true, sdkInt = NativeParityFixture.apiLevel)
        val initialSettings = harness.settingsFlow.value
        harness.settingsFlow.value = initialSettings.copy(
            themeMode = DynovaThemeMode.valueOf(NativeParityFixture.themeModeName),
            titanium = initialSettings.titanium.copy(reducedMotion = NativeParityFixture.json.getJSONObject("app").getBoolean("reducedMotion"))
        )
        val coordinator = harness.deps.coordinator
        val initial = harness.settingsFlow.value
        harness.settingsFlow.value = initial.copy(titanium = initial.titanium.copy(enabled = titanium, reducedMotion = true))
        lateinit var host: View
        rule.setContent {
            host = LocalView.current
            val settings by harness.settingsFlow.collectAsState()
            val presentation by coordinator.presentation.collectAsState()
            val actions by coordinator.quickActionState.collectAsState()
            val rendering = settings.forIslandRendering()
            DynovaTheme(settings = rendering, animateThemeTransition = false) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.size(390.dp, 475.dp)) {
                    DynovaIslandCapsule(presentation = presentation, settings = rendering, coordinator = coordinator,
                        artworkCache = coordinator.artworkCache, quickActionState = actions, screenInteractive = false,
                        maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
            }
        }
        for ((scenario, category) in scenes) {
            rule.runOnIdle { coordinator.previewTestScenario(scenario, IslandVisualSize.LARGE) }
            rule.mainClock.advanceTimeBy(800L)
            val panel = rule.onNodeWithTag("activity_panel_${category.name}", useUnmergedTree = true)
            panel.assertExists()
            assertEquals("Active scenario for $category", scenario, coordinator.activeTestScenario.value)
            val bounds = panel.fetchSemanticsNode().boundsInRoot
            rule.runOnIdle {
                saveNativeParityCapture(host, bounds,
                    if (titanium) "panels-titanium" else "panels-standard", scenario.name)
            }
        }
    }

    private val scenes = listOf(
        TestScenario.MUSIC to ActivityVisualCategory.MUSIC,
        TestScenario.INCOMING_CALL to ActivityVisualCategory.CALL,
        TestScenario.NOTIFICATION to ActivityVisualCategory.NOTIFICATION,
        TestScenario.TIMER to ActivityVisualCategory.TIMER,
        TestScenario.CHARGING to ActivityVisualCategory.BATTERY,
        TestScenario.HEADPHONES to ActivityVisualCategory.CONNECTIVITY,
        TestScenario.VOLUME_HUD to ActivityVisualCategory.VOLUME,
        TestScenario.FOCUS_DND to ActivityVisualCategory.DND,
        TestScenario.RINGER_SILENT to ActivityVisualCategory.RINGER,
        TestScenario.FLASHLIGHT to ActivityVisualCategory.FLASHLIGHT
    )
}
