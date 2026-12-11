package com.dynova.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.QuickActionState
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class ActivityPanelHeightRegressionTests {
    @get:Rule val rule = createComposeRule()
    @Test fun shortPanelsFollowTheirContentAfterMusicInsteadOfLeavingLargeEmptyArea() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            val s by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            DynovaTheme(settings = s) {
                Box(Modifier.width(360.dp).height(400.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(p, s, c, c.artworkCache, QuickActionState(), true, 360.dp,
                        isInlinePreview = true)
                }
            }
        }
        for (mode in listOf(false, true)) {
            rule.runOnIdle { h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(enabled = mode)) }
            for (scenario in listOf(TestScenario.MUSIC, TestScenario.CHARGING, TestScenario.INCOMING_CALL)) {
                rule.runOnIdle { c.previewTestScenario(scenario, IslandVisualSize.LARGE) }
                rule.mainClock.advanceTimeBy(1200)
                rule.waitForIdle()
                val shell = rule.onNodeWithTag("dynova_morph_shell", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val cat = when(scenario) { TestScenario.MUSIC -> "MUSIC"; TestScenario.CHARGING -> "BATTERY"; else -> "CALL" }
                val panel = rule.onNodeWithTag("activity_panel_$cat", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val excessDp = (shell.height - panel.height) / density
                assertTrue("$scenario mode=$mode: shell must wrap its panel, excess=$excessDp dp", excessDp <= 3f)
            }
        }
    }
    @Test fun tallerPanelReportsNaturalHeightEvenAfterWindowWasShortened() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        var measuredHeight = 0
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            val s by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            DynovaTheme(settings = s) {
                Box(Modifier.width(360.dp).height(120.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(p, s, c, c.artworkCache, QuickActionState(), true, 360.dp,
                        isInlinePreview = true, onExpandedHeightMeasured = { measuredHeight = it })
                }
            }
        }
        rule.runOnIdle { c.previewTestScenario(TestScenario.CHARGING, IslandVisualSize.LARGE) }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.runOnIdle { c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.LARGE) }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        assertTrue("music must request growth beyond a shortened window, measured=${measuredHeight / density}dp", measuredHeight > density * 120f)
    }

}
