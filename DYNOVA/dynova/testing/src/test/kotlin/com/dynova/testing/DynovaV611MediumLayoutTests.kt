package com.dynova.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.*
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Host-side renderer checks; real cutouts, touch and MIUI still require a device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w412dp-h915dp-xxhdpi")
class DynovaV611MediumLayoutTests {
    @get:Rule val rule = createComposeRule()

    @Test fun allActivityPanelsRenderInBothLanguagesAndModes() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            DynovaTheme(settings = settings) {
                Box(Modifier.width(388.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(p, settings, c, c.artworkCache, QuickActionState(),
                        screenInteractive = true, maxAvailableWidth = 388.dp,
                        cutoutTopClearanceDp = 26.dp, cutoutCenterGapDp = 34.dp)
                }
            }
        }
        val scenarios = mapOf(TestScenario.MUSIC to "MUSIC", TestScenario.INCOMING_CALL to "CALL",
            TestScenario.NOTIFICATION to "NOTIFICATION", TestScenario.OTP_SMS to "NOTIFICATION",
            TestScenario.TIMER to "TIMER", TestScenario.CHARGING to "BATTERY",
            TestScenario.HEADPHONES to "CONNECTIVITY", TestScenario.VOLUME_HUD to "VOLUME",
            TestScenario.FOCUS_DND to "DND", TestScenario.RINGER_SILENT to "RINGER",
            TestScenario.FLASHLIGHT to "FLASHLIGHT")
        for (titanium in listOf(false, true)) for (language in listOf(AppLanguage.PERSIAN, AppLanguage.ENGLISH)) {
            rule.runOnIdle { h.settingsFlow.value = h.settingsFlow.value.copy(language = language,
                titanium = h.settingsFlow.value.titanium.copy(enabled = titanium)) }
            for ((scenario, category) in scenarios) {
                rule.runOnIdle { c.previewTestScenario(scenario, IslandVisualSize.LARGE) }
                rule.mainClock.advanceTimeBy(1000)
                rule.waitForIdle()
                rule.onNodeWithTag("activity_panel_$category").assertIsDisplayed()
                rule.onNodeWithTag("dynova_medium_card").assertDoesNotExist()
            }
        }
    }

    @Test fun notificationPanelStillRendersWithLargerFontAndCameraClearance() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        rule.setContent {
            val density = LocalDensity.current
            val settings by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.4f)) {
                DynovaTheme(settings = settings) {
                    Box(Modifier.width(388.dp), contentAlignment = Alignment.TopCenter) {
                        DynovaIslandCapsule(p, settings, c, c.artworkCache, QuickActionState(),
                            screenInteractive = true, maxAvailableWidth = 388.dp,
                            cutoutTopClearanceDp = 34.dp, cutoutCenterGapDp = 34.dp)
                    }
                }
            }
        }
        rule.runOnIdle { c.previewTestScenario(TestScenario.NOTIFICATION, IslandVisualSize.LARGE) }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.onNodeWithTag("activity_panel_NOTIFICATION").assertIsDisplayed()
    }
}
