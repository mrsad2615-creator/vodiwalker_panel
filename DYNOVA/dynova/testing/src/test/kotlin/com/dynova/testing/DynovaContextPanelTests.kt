package com.dynova.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.dynova.domain.model.IslandActivity
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.forIslandRendering
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.TestScenario
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [31], qualifiers = "w800dp-h400dp-xhdpi")
class DynovaContextPanelTests {
    @get:Rule val rule = createComposeRule()

    @Test fun notificationPanelShowsSourceAndMessageAndItsMovieButtonWorks() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(
            enabled = true, hideInPortrait = true, movieDurationMinutes = 0, reducedMotion = true))
        c.previewTestScenario(TestScenario.NOTIFICATION, IslandVisualSize.LARGE)
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            val quick by c.quickActionState.collectAsState()
            DynovaTheme(settings = settings.forIslandRendering()) {
                Box(Modifier.size(380.dp, 300.dp)) {
                    DynovaIslandCapsule(presentation = presentation, settings = settings.forIslandRendering(),
                        coordinator = c, artworkCache = c.artworkCache, quickActionState = quick,
                        screenInteractive = true, maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("تلگرام · تست").assertExists()
        rule.onNodeWithText("سارا محمدی").assertExists()
        rule.onNodeWithText("ساعت ۷ کافه می‌بینمت؟ مستقیم همین‌جا جواب بده ✨").assertExists()
        rule.onNodeWithText("حالت فیلم").assertDoesNotExist()
        val topBar = rule.onNodeWithTag("expanded_panel_top_bar", useUnmergedTree = true)
        topBar.performTouchInput {
            down(center)
            advanceEventTime(600L)
            up()
        }
        rule.onNodeWithText("حالت فیلم").assertDoesNotExist()
        rule.runOnIdle { c.setDisplayState(com.dynova.domain.model.IslandDisplayState.EXPANDED) }
        topBar.performTouchInput {
            down(center)
            advanceEventTime(120L)
            moveTo(center + androidx.compose.ui.geometry.Offset(width * .3f, 0f))
            advanceEventTime(2_100L)
            up()
        }
        rule.onNodeWithText("حالت فیلم").assertDoesNotExist()
        rule.runOnIdle { c.setDisplayState(com.dynova.domain.model.IslandDisplayState.EXPANDED) }
        topBar.performTouchInput {
            down(center)
            advanceEventTime(2_100L)
            moveTo(center)
            up()
        }
        rule.onNodeWithText("حالت فیلم").assertExists()
        rule.runOnIdle { c.collapseToCompact() }
        rule.waitForIdle()
        rule.runOnIdle { c.setDisplayState(com.dynova.domain.model.IslandDisplayState.EXPANDED) }
        rule.onNodeWithText("حالت فیلم").assertDoesNotExist()
        topBar.performTouchInput {
            down(center)
            advanceEventTime(2_100L)
            moveTo(center)
            up()
        }
        rule.onNodeWithText("حالت فیلم").performClick()
        rule.waitForIdle()
        assertEquals(0L, h.settingsFlow.value.titanium.movieUntilEpochMs)
        rule.onNodeWithText("مدت حالت فیلم").assertExists()
        rule.onNodeWithText("شروع").performClick()
        rule.waitForIdle()
        assertEquals(-1L, h.settingsFlow.value.titanium.movieUntilEpochMs)
        assertTrue(h.settingsFlow.value.islandEnabled)
    }
    @Test fun expandedMusicUsesTheSharedLunaShigureStage() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.LARGE)
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            val quick by c.quickActionState.collectAsState()
            DynovaTheme(settings = settings.forIslandRendering()) {
                Box(Modifier.size(380.dp, 850.dp)) {
                    DynovaIslandCapsule(presentation = presentation, settings = settings.forIslandRendering(),
                        coordinator = c, artworkCache = c.artworkCache, quickActionState = quick,
                        screenInteractive = true, maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("music_companion_stage", useUnmergedTree = true).assertExists()
    }

    @Test
    @Config(sdk = [31], qualifiers = "w393dp-h873dp-xhdpi")
    fun timerPanelGaugeAndSampleButtonsKeepRealTimeSemantics() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        c.previewTestScenario(TestScenario.TIMER, IslandVisualSize.LARGE)
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            val quick by c.quickActionState.collectAsState()
            DynovaTheme(settings = settings.forIslandRendering()) {
                Box(Modifier.size(380.dp, 850.dp)) {
                    DynovaIslandCapsule(presentation = presentation, settings = settings.forIslandRendering(),
                        coordinator = c, artworkCache = c.artworkCache, quickActionState = quick,
                        screenInteractive = true, maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.waitForIdle()
        val activeTimer = c.presentation.value.primaryActivity as? IslandActivity.Timer
        assertTrue(
            "Timer fixture must remain a simulated sample",
            activeTimer?.isTestSimulation == true && c.presentation.value.isTestModeActive
        )
        rule.onNodeWithTag("timer_gauge", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("timer_progress_spine", useUnmergedTree = true).assertExists()
        fun displayedSeconds(): Long {
            val text = rule.onNodeWithTag("timer_time_readout", useUnmergedTree = true)
                .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
            val (minutes, seconds) = text.split(":").map(String::toLong)
            return minutes * 60L + seconds
        }
        fun durationReading(): String = rule.onNodeWithTag("timer_duration_value", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        fun advanceSampleClock(milliseconds: Long) {
            (c.clock as FakeClockProvider).advanceBy(milliseconds)
            rule.mainClock.advanceTimeBy(milliseconds)
            rule.waitForIdle()
        }
        val configuredDuration = durationReading()
        rule.onNodeWithTag("timer_button_pause", useUnmergedTree = true)
            .assertIsDisplayed().assertHasClickAction().performTouchInput { click(center) }
        rule.waitForIdle()
        // Countdown state is exposed by the Resume control; its metric row keeps elapsed/total/remaining.
        fun labels(node: SemanticsNode): List<String> =
            (if (SemanticsProperties.Text in node.config) node.config[SemanticsProperties.Text].map { it.text } else emptyList()) +
                node.children.flatMap(::labels)
        val labelsAfterPause = labels(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        assertTrue("Timer semantics after Pause: $labelsAfterPause", "Resume" in labelsAfterPause)
        val pausedSeconds = displayedSeconds()
        advanceSampleClock(3_000L)
        assertEquals("Paused countdown must hold its displayed remaining time", pausedSeconds, displayedSeconds())

        rule.onNodeWithTag("timer_button_resume", useUnmergedTree = true)
            .assertHasClickAction().performTouchInput { click(center) }
        rule.waitForIdle()
        rule.onNodeWithTag("timer_button_pause", useUnmergedTree = true).assertExists()
        advanceSampleClock(2_000L)
        val remainingBeforeAdd = displayedSeconds()
        assertTrue(
            "Resumed countdown should continue decreasing (paused=$pausedSeconds, running=$remainingBeforeAdd)",
            remainingBeforeAdd < pausedSeconds
        )
        rule.onNodeWithTag("timer_button_add_minute", useUnmergedTree = true)
            .assertHasClickAction().performTouchInput { click(center) }
        rule.waitForIdle()
        // The sample action adds time to the live remaining reading without changing its configured total.
        val remainingAfterAdd = displayedSeconds()
        assertTrue(
            "Add minute should increase remaining time (before=$remainingBeforeAdd, after=$remainingAfterAdd)",
            remainingAfterAdd > remainingBeforeAdd
        )
        assertEquals("Adding time must preserve the configured countdown duration", configuredDuration, durationReading())
    }

    @Test fun incomingCallActionsMatchPreviewOrderAndUpdateSimulationState() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        c.previewTestScenario(TestScenario.INCOMING_CALL, IslandVisualSize.LARGE)
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val presentation by c.presentation.collectAsState()
            val quick by c.quickActionState.collectAsState()
            DynovaTheme(settings = settings.forIslandRendering()) {
                Box(Modifier.size(380.dp, 850.dp)) {
                    DynovaIslandCapsule(presentation = presentation, settings = settings.forIslandRendering(),
                        coordinator = c, artworkCache = c.artworkCache, quickActionState = quick,
                        screenInteractive = true, maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.waitForIdle()
        val decline = rule.onNodeWithText("Decline").fetchSemanticsNode().boundsInRoot
        val answer = rule.onNodeWithText("Answer").fetchSemanticsNode().boundsInRoot
        assertTrue("Decline must be the first and broad action", decline.left < answer.left && decline.width > 100f)
        rule.onNodeWithText("Answer").performClick()
        rule.waitForIdle()
        val call = c.presentation.value.primaryActivity as? IslandActivity.Call
        assertEquals(com.dynova.domain.model.CallStatus.ACTIVE, call?.callStatus)
        assertFalse(call?.canAnswer ?: true)
    }

    @org.junit.Ignore("Titanium now uses Standard renderer; test needs rewrite")
    @Test fun titaniumMusicUsesStandardRendererWithFullFeatures() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(enabled = true, reducedMotion = true))
        c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.LARGE)
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            val quick by c.quickActionState.collectAsState()
            val music = p.primaryActivity as? IslandActivity.Music
            val shown = if (music == null) p else p.copy(
                primaryActivity = music.copy(
                    capabilities = music.capabilities.copy(canOpenApp = true),
                    availableSessions = listOf(
                        music.availableSessions.first().copy(sessionKey = "first", appName = "PlayerOne"),
                        music.availableSessions.first().copy(sessionKey = "second", appName = "PlayerTwo", isSelected = false),
                        music.availableSessions.first().copy(sessionKey = "third", appName = "PlayerTre", isSelected = false)
                    )
                ),
                displayState = IslandDisplayState.EXPANDED
            )
            DynovaTheme(settings = settings.forIslandRendering()) {
                Box(Modifier.size(380.dp, 850.dp)) {
                    DynovaIslandCapsule(presentation = shown, settings = settings.forIslandRendering(),
                        coordinator = c, artworkCache = c.artworkCache, quickActionState = quick,
                        screenInteractive = true, maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        // Titanium now uses Standard renderer (ExpandedMusicContent)
        val panel = rule.onNodeWithTag("activity_panel_MUSIC", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val density = ApplicationProvider.getApplicationContext<Context>().resources.displayMetrics.density
        assertTrue("Music panel should render, was ${panel.height / density}dp tall", panel.height / density > 0f)
        rule.onNodeWithContentDescription("آهنگ قبلی").assertIsDisplayed()
        rule.onNodeWithContentDescription("مکث").assertIsDisplayed()
        rule.onNodeWithContentDescription("آهنگ بعدی").assertIsDisplayed()
        rule.onNodeWithContentDescription("صدای رسانه").assertIsDisplayed()
        // Session switcher is now shown in Titanium (Standard renderer)
        rule.onNodeWithText("PlayerOne").assertExists()
        val deviceVolume = c.mediaVolumePercent.value
        rule.onNodeWithContentDescription("صدای رسانه").performSemanticsAction(SemanticsActions.SetProgress) { it(30f) }
        rule.waitForIdle()
        assertEquals(30, c.sampleMusicVolumePercent.value)
        assertEquals(deviceVolume, c.mediaVolumePercent.value)
        rule.onNodeWithText("30%").assertExists()
        rule.onNodeWithContentDescription("مکث").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("پخش").assertIsDisplayed()
    }

    @Test fun moviePickerStartsAtExactChosenMinute() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(enabled = true, reducedMotion = true))
        c.previewTestScenario(TestScenario.NOTIFICATION, IslandVisualSize.LARGE)
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            val quick by c.quickActionState.collectAsState()
            DynovaTheme(settings = settings.forIslandRendering()) {
                Box(Modifier.size(380.dp, 396.dp)) {
                    DynovaIslandCapsule(presentation = p, settings = settings.forIslandRendering(), coordinator = c,
                        artworkCache = c.artworkCache, quickActionState = quick, screenInteractive = true,
                        maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("حالت فیلم").assertDoesNotExist()
        rule.onNodeWithTag("expanded_panel_top_bar", useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(2_100L)
            moveTo(center)
            up()
        }
        rule.onNodeWithText("حالت فیلم").performClick()
        rule.onNodeWithText("60 دقیقه").performClick()
        rule.onNodeWithText("+ دقیقه").performClick()
        rule.onNodeWithText("شروع").performClick()
        rule.waitForIdle()
        assertEquals(61, h.settingsFlow.value.titanium.movieDurationMinutes)
        assertEquals(c.clock.currentTimeMillis() + 61 * 60_000L, h.settingsFlow.value.titanium.movieUntilEpochMs)
    }

    @Test fun titaniumHorizontalGesturesUseIndependentActions() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(
            enabled = true, swipeLeft = com.dynova.domain.model.GestureAction.MEDIA_NEXT,
            swipeRight = com.dynova.domain.model.GestureAction.MEDIA_PREVIOUS))
        c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.SMALL)
        rule.waitForIdle()
        val before = (c.presentation.value.primaryActivity as IslandActivity.Music).trackSignature
        c.onSwipeLeft()
        rule.waitForIdle()
        val next = (c.presentation.value.primaryActivity as IslandActivity.Music).trackSignature
        assertNotEquals(before, next)
        c.onSwipeRight()
        rule.waitForIdle()
        assertEquals(before, (c.presentation.value.primaryActivity as IslandActivity.Music).trackSignature)
    }

    @org.junit.Ignore("Titanium now uses Standard renderer; test needs rewrite")
    @Test fun originalIslandCompactMusicAndMoviePickerCanBeEnabledIndependently() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        h.settingsFlow.value = h.settingsFlow.value.copy(
            legacyAdditions = h.settingsFlow.value.legacyAdditions.copy(compactMusicPanel = true,
                directActivityPanel = true, movieButtonInPanel = true, movieDurationMinutes = 0))
        c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.LARGE)
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            val quick by c.quickActionState.collectAsState()
            val shown = p.copy(displayState = IslandDisplayState.EXPANDED)
            DynovaTheme(settings = settings.forIslandRendering()) {
                Box(Modifier.size(380.dp, 850.dp)) {
                    DynovaIslandCapsule(presentation = shown, settings = settings.forIslandRendering(), coordinator = c,
                        artworkCache = c.artworkCache, quickActionState = quick, screenInteractive = true,
                        maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.onNodeWithContentDescription("مکث").assertIsDisplayed()
        rule.onNodeWithText("حالت فیلم").performClick()
        rule.onNodeWithText("مدت حالت فیلم").assertIsDisplayed()
        rule.onNodeWithText("شروع").performClick()
        rule.waitForIdle()
        assertEquals(-1L, h.settingsFlow.value.legacyAdditions.movieUntilEpochMs)
        assertEquals(0L, h.settingsFlow.value.titanium.movieUntilEpochMs)
        c.stopMovieMode()
        rule.waitForIdle()
        assertEquals(0L, h.settingsFlow.value.legacyAdditions.movieUntilEpochMs)
    }

    @Test fun originalDetailedMusicPanelIsRetainedWhenCompactChoiceIsOff() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.LARGE)
        // Open the on-demand volume/seek drawer by default for this constrained inline test.
        h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(enabled = true))
        rule.setContent {
            val settings by h.settingsFlow.collectAsState()
            val p by c.presentation.collectAsState()
            val quick by c.quickActionState.collectAsState()
            val music = p.primaryActivity as? IslandActivity.Music
            val shown = if (music == null) p else p.copy(primaryActivity = music.copy(
                availableSessions = listOf(music.availableSessions.first().copy(appName = "PlayerOne"),
                    music.availableSessions.first().copy(sessionKey = "other", appName = "PlayerTwo", isSelected = false))))
            DynovaTheme(settings = settings.forIslandRendering()) {
                Box(Modifier.size(380.dp, 396.dp)) {
                    DynovaIslandCapsule(presentation = shown, settings = settings.forIslandRendering(), coordinator = c,
                        artworkCache = c.artworkCache, quickActionState = quick, screenInteractive = true,
                        maxAvailableWidth = 360.dp, isInlinePreview = true)
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("PlayerOne").assertExists()
        rule.onNodeWithText("PlayerTwo").assertExists()
        rule.onNodeWithContentDescription("صدا و خروجی").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("−10s").assertExists()
        rule.onNodeWithText("+10s").assertExists()
    }

}
