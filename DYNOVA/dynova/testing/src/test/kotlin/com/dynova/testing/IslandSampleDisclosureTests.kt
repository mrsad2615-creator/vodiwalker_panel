package com.dynova.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.forIslandRendering
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
class IslandSampleDisclosureTests {
    @get:Rule val rule = createComposeRule()

    @Test fun expandedFloatingOverlayDisclosesSimulatedScenarioInPersianAndClearsOnStop() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        rule.setContent {
            val s by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            DynovaTheme(settings = s.forIslandRendering()) {
                Box(Modifier.width(360.dp).height(400.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(
                        presentation = p, settings = s.forIslandRendering(), coordinator = c,
                        artworkCache = c.artworkCache, quickActionState = QuickActionState(),
                        screenInteractive = true, maxAvailableWidth = 360.dp, isInlinePreview = false
                    )
                }
            }
        }
        rule.runOnIdle { c.previewTestScenario(TestScenario.CHARGING, IslandVisualSize.LARGE) }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()

        rule.onNodeWithTag("island_sample_badge", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("نمونه", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("dynova_morph_shell", useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "سناریوی نمونه شبیه‌سازی‌شده")
        )

        rule.runOnIdle { c.stopTestMode() }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        assertFalse(c.presentation.value.isTestModeActive)
    }

    @Test fun compactSimulatedScenarioAnnouncesSampleStateWithoutChangingCompactLayout() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        rule.setContent {
            val s by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            DynovaTheme(settings = s.forIslandRendering()) {
                Box(Modifier.width(360.dp).height(200.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(
                        presentation = p, settings = s.forIslandRendering(), coordinator = c,
                        artworkCache = c.artworkCache, quickActionState = QuickActionState(),
                        screenInteractive = true, maxAvailableWidth = 360.dp, isInlinePreview = false
                    )
                }
            }
        }
        rule.runOnIdle { c.previewTestScenario(TestScenario.OTP_SMS, IslandVisualSize.SMALL) }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()

        rule.onNodeWithTag("dynova_morph_shell", useUnmergedTree = true).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Simulated sample scenario")
        )
        rule.onNodeWithTag("island_sample_badge", useUnmergedTree = true).assertDoesNotExist()
    }

    @org.junit.Ignore("Titanium now uses Standard renderer; test needs rewrite")
    @Test fun realActivityHasNoSampleBadgeAndTitaniumPanelHeightIsUnchangedByBadge() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        var density = 1f
        var realHeight = 0f
        var sampleHeight = 0f
        val realMusic = IslandActivity.Music(
            sessionKey = "real", trackSignature = "real-track", packageName = "real.player", appName = "RealPlayer",
            title = "Real Song", artist = "Real Artist", album = null, artworkCacheKey = null,
            durationMs = 200_000L, basePositionMs = 10_000L, positionUpdateElapsedMs = 1_000L,
            playbackSpeed = 1f, status = com.dynova.domain.model.PlaybackStatus.PLAYING,
            capabilities = com.dynova.domain.model.MediaCapabilities(), availableSessions = emptyList()
        )
        val realPres = IslandPresentation(
            displayState = IslandDisplayState.EXPANDED,
            primaryActivity = realMusic,
            allActiveActivities = listOf(realMusic),
            isTestModeActive = false
        )
        rule.setContent {
            density = LocalDensity.current.density
            val s = h.settingsFlow.value.copy(
                titanium = h.settingsFlow.value.titanium.copy(enabled = true, reducedMotion = true)
            ).forIslandRendering()
            val live by c.presentation.collectAsState()
            val p = if (live.isTestModeActive) live else realPres
            DynovaTheme(settings = s) {
                Box(Modifier.width(360.dp).height(400.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(
                        presentation = p, settings = s, coordinator = c,
                        artworkCache = c.artworkCache, quickActionState = QuickActionState(),
                        screenInteractive = true, maxAvailableWidth = 360.dp, isInlinePreview = false
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        rule.onNodeWithTag("island_sample_badge", useUnmergedTree = true).assertDoesNotExist()
        realHeight = rule.onNodeWithTag("activity_panel_MUSIC", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height / density

        rule.runOnIdle { c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.LARGE) }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        rule.onNodeWithText("SAMPLE", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Movie mode").assertDoesNotExist()
        sampleHeight = rule.onNodeWithTag("activity_panel_MUSIC", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.height / density
        assertTrue(
            "Titanium sample badge must share the movie-mode row: real=$realHeight dp, sample=$sampleHeight dp",
            abs(sampleHeight - realHeight) <= 20f
        )
    }

    @Test fun realIncomingCallOverridesActiveTestScenarioAndIsNotMarkedSample() {
        val realCall = IslandActivity.Call(
            callKey = "real-call", packageName = "com.android.dialer", appName = "Phone",
            callerLabel = "Real Caller", callStatus = CallStatus.INCOMING, callStartElapsedMs = null,
            isPrivateRedacted = false, canOpenCall = true, canAnswer = true, canEnd = true
        )
        val testMusic = IslandActivity.Music(
            sessionKey = "test", trackSignature = "demo", packageName = "com.dynova.test", appName = "Demo",
            title = "Demo", artist = null, album = null, artworkCacheKey = null,
            durationMs = 180_000L, basePositionMs = 0L, positionUpdateElapsedMs = 1_000L,
            playbackSpeed = 1f, status = com.dynova.domain.model.PlaybackStatus.PLAYING,
            capabilities = com.dynova.domain.model.MediaCapabilities(), availableSessions = emptyList(),
            isTestSimulation = true
        )
        val result = SmartPriorityEngine().arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(), requestedDisplayState = IslandDisplayState.EXPANDED,
                showQuickActions = false, isDeviceLocked = false, nowElapsedMs = 5_000L, cycleIndex = 0,
                music = null, call = realCall, timer = null, battery = null, connectivity = null,
                notifications = emptyList(), testActivities = listOf(testMusic)
            )
        )
        assertEquals(realCall, result.primaryActivity)
        assertFalse("A real incoming call must never be labelled as a simulated sample", result.isTestModeActive)
    }
}
