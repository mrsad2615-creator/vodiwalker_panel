package com.dynova.testing

import com.dynova.domain.model.*
import com.dynova.domain.model.ActiveOverlayEngine
import com.dynova.overlay.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class DynovaV607MediumTests {
    @Test fun oldCompactSettingDoesNotPreventPanelOpening() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        h.settingsFlow.value = h.settingsFlow.value.copy(alwaysCompact = true)
        val c = h.deps.coordinator
        c.startTestScenario(TestScenario.MUSIC)
        c.onShortTap()
        assertEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
        assertTrue(h.settingsFlow.value.alwaysCompact) // retained on disk
    }
    @Test fun legacyMediumPreviewIsNoLongerAVisibleIntermediate() {
        val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
        val c = h.deps.coordinator
        c.previewTestScenario(TestScenario.MUSIC, IslandVisualSize.MEDIUM)
        assertFalse(c.presentation.value.isMediumCard)
        assertNotEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
        c.onShortTap()
        assertEquals(IslandDisplayState.EXPANDED, c.presentation.value.displayState)
    }
    @Test fun perAppSummaryOnlyStillBlocksOpening() {
        for (titanium in listOf(false, true)) {
            val h = DynovaV3MultiEngineAndPixelTests.createFakeAppHarness(AppLanguage.ENGLISH, true)
            val pkg = "com.dynova.test.music"
            h.settingsFlow.value = h.settingsFlow.value.copy(perAppRules = mapOf(pkg to PerAppRule(pkg, PerAppBehavior.COMPACT_ONLY)),
                titanium = h.settingsFlow.value.titanium.copy(enabled = titanium))
            val c = h.deps.coordinator
            c.startTestScenario(TestScenario.MUSIC)
            c.onShortTap()
            assertNotEquals("$titanium respects per-app restriction", IslandDisplayState.EXPANDED, c.presentation.value.displayState)
            assertFalse(c.presentation.value.isMediumCard)
        }
    }
    @Test fun unifiedProfilesOverrideButDoNotDestroyLegacyMaps() {
        val old = ActivityVisualProfile(accent = ActivityAccent.OCEAN)
        val newer = ActivityVisualProfile(accent = ActivityAccent.VIOLET, openMotion = IslandMotionStyle.EXPRESSIVE)
        val legacy = mapOf(ActivityVisualCategory.MUSIC to mapOf(IslandVisualSize.MEDIUM to old))
        val s = DynovaSettings(sizedActivityVisualProfiles = legacy,
            unifiedActivityVisualProfiles = mapOf(ActivityVisualCategory.MUSIC to newer))
        for (size in IslandVisualSize.values()) assertEquals(newer, s.baseActivityProfileFor(ActivityVisualCategory.MUSIC, size))
        assertEquals(old, s.sizedActivityVisualProfiles[ActivityVisualCategory.MUSIC]?.get(IslandVisualSize.MEDIUM))
        assertNotEquals(newer, s.baseActivityProfileFor(ActivityVisualCategory.CALL, IslandVisualSize.LARGE))
    }
    @Test fun expandedAndSummaryWindowsKeepStablePocoAnchor() {
        val metrics = DisplayOverlayMetrics(1080, 2400, 2.75f, false, 80, true, 540, 40, 74, 60)
        val settings = DynovaSettings()
        val activity = IslandActivity.Battery(70, true, false, PlugType.AC, 300, 4100,
            isLowBattery = false, alertUntilElapsedMs = 10000)
        val base = IslandPresentation(displayState = IslandDisplayState.COMPACT, primaryActivity = activity)
        for (engine in listOf(ActiveOverlayEngine.SUPER_STATUS_BAR, ActiveOverlayEngine.FLOATING_SAFE)) {
            val summary = OverlayGeometryEngine.computePlacement(metrics, settings, base.displayState, engine,
                presentation = base, stabilizeWindowWidth = true)
            val panel = OverlayGeometryEngine.computePlacement(metrics, settings, IslandDisplayState.EXPANDED, engine,
                presentation = base, stabilizeWindowWidth = true)
            assertEquals(summary.windowWidthPx, panel.windowWidthPx)
            assertEquals(summary.xPx, panel.xPx)
            assertTrue(summary.windowHeightPx < panel.windowHeightPx)
        }
    }
}
