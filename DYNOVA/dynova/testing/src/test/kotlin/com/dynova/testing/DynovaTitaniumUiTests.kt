package com.dynova.testing

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.hasScrollToIndexAction
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.IslandDisplayState
import com.dynova.overlay.ActiveOverlayEngine
import com.dynova.overlay.DynovaOverlayRuntime
import com.dynova.overlay.TestScenario
import com.dynova.domain.model.AppLanguage
import com.dynova.presentation.DynovaAppRoot
import org.junit.After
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
class DynovaTitaniumUiTests {
    @get:Rule val rule = createComposeRule()

    @After fun clearFakeOverlayWindow() {
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.SUPER_STATUS_BAR, attached = false)
        DynovaOverlayRuntime.reportEngineWindowAttached(ActiveOverlayEngine.FLOATING_SAFE, attached = false)
    }

    @Test fun bothModesOpenActivityPanelOnFirstTap() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val coordinator = h.deps.coordinator
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.runOnIdle { coordinator.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.SMALL) }
        rule.waitForIdle()
        rule.runOnIdle { coordinator.onShortTap() }
        rule.waitForIdle()
        assertEquals(IslandDisplayState.EXPANDED, coordinator.presentation.value.displayState)
        assertFalse(coordinator.presentation.value.isMediumCard)
        rule.runOnIdle {
            h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(enabled = true))
            coordinator.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.SMALL)
        }
        rule.waitForIdle()
        rule.runOnIdle { coordinator.onShortTap() }
        rule.waitForIdle()
        assertEquals(IslandDisplayState.EXPANDED, coordinator.presentation.value.displayState)
    }

    @Test fun titaniumTapOpensContextPanelEvenWithOldCyclePreference() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val coordinator = h.deps.coordinator
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.runOnIdle {
            h.settingsFlow.value = h.settingsFlow.value.copy(titanium = h.settingsFlow.value.titanium.copy(enabled = true, tapCyclesSizes = true))
            coordinator.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.SMALL)
        }
        rule.waitForIdle()
        rule.runOnIdle { coordinator.onShortTap() }
        rule.waitForIdle()
        assertEquals(IslandDisplayState.EXPANDED, coordinator.presentation.value.displayState)
        rule.runOnIdle { coordinator.onShortTap() }
        rule.waitForIdle()
        assertEquals(IslandDisplayState.COMPACT, coordinator.presentation.value.displayState)
        assertFalse(coordinator.presentation.value.isMediumCard)
    }

    @Test fun movieModeCanBeEndedFromHomeWithoutChangingMasterSwitch() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.runOnIdle { h.settingsFlow.value = h.settingsFlow.value.copy(titanium =
            h.settingsFlow.value.titanium.copy(enabled = true, movieDurationMinutes = 0)) }
        rule.waitForIdle()
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("movie_mode")
        rule.onNodeWithText("شروع حالت فیلم").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(-1L, h.settingsFlow.value.titanium.movieUntilEpochMs)
        assertTrue(h.settingsFlow.value.islandEnabled)
        rule.onNodeWithText("پایان حالت فیلم").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0L, h.settingsFlow.value.titanium.movieUntilEpochMs)
        assertTrue(h.settingsFlow.value.islandEnabled)
    }

    @Test fun dashboardIslandStatusMatchesWebReadyAndHiddenStateVocabulary() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true, attachOverlayWindow = true)
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.onNodeWithTag("home_island_status").assertTextEquals("Island ready")

        rule.runOnIdle { h.settingsFlow.value = h.settingsFlow.value.copy(temporarilyHidden = true) }
        rule.waitForIdle()
        rule.onNodeWithTag("home_island_status").assertTextEquals("Island hidden or off")

        rule.runOnIdle { h.settingsFlow.value = h.settingsFlow.value.copy(temporarilyHidden = false, islandEnabled = false) }
        rule.waitForIdle()
        rule.onNodeWithTag("home_island_status").assertTextEquals("Island hidden or off")
    }

    @Test fun dashboardPreviewAndMovieCopyMatchTheWebReferenceAndMovieStatus() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        h.settingsFlow.value = h.settingsFlow.value.copy(legacyAdditions =
            h.settingsFlow.value.legacyAdditions.copy(movieDurationMinutes = 0))
        rule.setContent { DynovaAppRoot(h.deps) }

        rule.onNode(hasScrollToIndexAction()).performScrollToKey("preview")
        rule.onNodeWithText("Preview studio", substring = false).assertExists()
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("movie_mode")
        rule.onNodeWithText("Temporarily hide the island; phone calls and notifications continue.", substring = false).assertExists()
        rule.onNodeWithText("Start movie mode", substring = false).performClick()
        rule.waitForIdle()
        assertEquals(-1L, h.settingsFlow.value.legacyAdditions.movieUntilEpochMs)
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("activity_hub")
        rule.onNodeWithTag("home_island_status").assertTextEquals("Movie mode active")
    }

    @Test fun expiredPersistedMovieDeadlineIsClearedWithoutEnablingIsland() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val coordinator = h.deps.coordinator
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.runOnIdle {
            h.settingsFlow.value = h.settingsFlow.value.copy(islandEnabled = false, titanium =
                h.settingsFlow.value.titanium.copy(enabled = true, movieUntilEpochMs = coordinator.clock.currentTimeMillis() - 1000L))
        }
        rule.waitForIdle()
        assertEquals(0L, h.settingsFlow.value.titanium.movieUntilEpochMs)
        assertFalse(h.settingsFlow.value.islandEnabled)
    }

    @Test fun settingsPageIsReachableAndOptInPreservesLegacy() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val oldTheme = h.settingsFlow.value.themeMode
        val oldWidth = h.settingsFlow.value.compactWidthDp
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.onNodeWithTag("navigation_SETTINGS").performClick()
        rule.onNodeWithText("جزیرهٔ تیتانیوم").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("فعال‌کردن حالت تیتانیوم").assertExists()
        // Toggle is a distinct semantics node; invoke its row's switch by matching state.
        rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch))[0].performClick()
        rule.waitForIdle()
        assertTrue(h.settingsFlow.value.titanium.enabled)
        assertEquals(oldTheme, h.settingsFlow.value.themeMode)
        assertEquals(oldWidth, h.settingsFlow.value.compactWidthDp)
    }
    @Test fun legacyAdditionsScreenAllowsCompactOptionWithoutTouchingTitaniumOrLegacyGeometry() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val width = h.settingsFlow.value.compactWidthDp
        val titanium = h.settingsFlow.value.titanium
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.onNodeWithTag("navigation_SETTINGS").performClick()
        rule.onNodeWithText("امکانات تازهٔ جزیرهٔ قبلی").performScrollTo().performClick()
        rule.onNodeWithText("پنل موسیقی جمع‌وجور").assertExists()
        rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch))[0].performClick()
        rule.waitForIdle()
        assertTrue(h.settingsFlow.value.legacyAdditions.compactMusicPanel)
        assertEquals(width, h.settingsFlow.value.compactWidthDp)
        assertEquals(titanium, h.settingsFlow.value.titanium)
    }

    @Test fun originalModeCanUseMovieModeFromHomeAndStopIndependently() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.runOnIdle { h.settingsFlow.value = h.settingsFlow.value.copy(legacyAdditions =
            h.settingsFlow.value.legacyAdditions.copy(movieDurationMinutes = 0)) }
        rule.waitForIdle()
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("movie_mode")
        rule.onNodeWithText("شروع حالت فیلم").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(-1L, h.settingsFlow.value.legacyAdditions.movieUntilEpochMs)
        assertEquals(0L, h.settingsFlow.value.titanium.movieUntilEpochMs)
        rule.onNodeWithText("پایان حالت فیلم").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(0L, h.settingsFlow.value.legacyAdditions.movieUntilEpochMs)
    }

    @Test fun directOpenIsOptionalForOriginalMode() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.PERSIAN, true)
        val c = h.deps.coordinator
        rule.setContent { DynovaAppRoot(h.deps) }
        rule.runOnIdle {
            h.settingsFlow.value = h.settingsFlow.value.copy(legacyAdditions =
                h.settingsFlow.value.legacyAdditions.copy(directActivityPanel = true))
            c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.SMALL)
        }
        rule.waitForIdle()
        rule.runOnIdle { c.onShortTap() }
        rule.waitForIdle()
        assertEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
        assertFalse(c.presentation.value.isMediumCard)
    }

}
