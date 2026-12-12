package com.dynova.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.*
import com.dynova.domain.model.ActiveOverlayEngine
import com.dynova.settings.DynovaSettingsDataStore
import com.dynova.overlay.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class DynovaTitaniumTests {
    @Test fun oldModeIsUnchangedAndAdvancedProjectionNeverMutatesLegacy() {
        val legacy = DynovaSettings(themeMode = DynovaThemeMode.CRYSTAL_WHITE, compactWidthDp = 190,
            offsetYDp = 9, callsEnabled = false, allowDragToMove = true)
        assertEquals(legacy, legacy.forIslandRendering())
        val optIn = legacy.copy(titanium = TitaniumIslandSettings(enabled = true, widthDp = 250, calls = true))
        val active = optIn.forIslandRendering()
        assertEquals(250, active.compactWidthDp)
        assertEquals(0, active.offsetYDp)
        assertTrue(active.callsEnabled)
        assertFalse(active.allowDragToMove)
        assertEquals(DynovaThemeMode.NOIR_GLASS, active.themeMode)
        val restored = optIn.copy(titanium = optIn.titanium.copy(enabled = false)).forIslandRendering()
        assertEquals(190, restored.compactWidthDp)
        assertEquals(9, restored.offsetYDp)
        assertFalse(restored.callsEnabled)
        assertEquals(DynovaThemeMode.CRYSTAL_WHITE, restored.themeMode)
        assertTrue(restored.allowDragToMove)
    }

    @Test fun advancedValuesAreBoundedAndIndependent() {
        val t = TitaniumIslandSettings(enabled = true, widthDp = 1000, heightDp = 1, panelWidthFraction = 2f,
            offsetXDp = -500, edgeIntensity = 3f, notifications = false, stopwatch = false).sanitized()
        assertEquals(300, t.widthDp); assertEquals(28, t.heightDp)
        assertEquals(0.98f, t.panelWidthFraction, 0.001f); assertEquals(-140, t.offsetXDp)
        assertEquals(1f, t.edgeIntensity, 0.001f)
        val s = DynovaSettings(titanium = t).forIslandRendering()
        assertFalse(s.notificationsEnabled); assertTrue(s.timerEnabled); assertFalse(s.edgeGlowEnabled)
    }

    @Test fun orientationSuppressionIsTemporaryAndOverridesExitLatchOnBothEngines() {
        val portrait = DisplayOverlayMetrics(1080, 2400, 3f, false, 90, true, 540, 45, 90, 60)
        val landscape = portrait.copy(widthPx = 2400, heightPx = 1080, isLandscape = true)
        val raw = DynovaSettings(supportLandscape = false, titanium = TitaniumIslandSettings(enabled = true))
        val active = raw.forIslandRendering()
        for (engine in listOf(ActiveOverlayEngine.SUPER_STATUS_BAR, ActiveOverlayEngine.FLOATING_SAFE)) {
            fun visible(metrics: DisplayOverlayMetrics, s: DynovaSettings, exit: Boolean = false) =
                OverlayGeometryEngine.computePlacement(metrics, s, IslandDisplayState.COMPACT, engine,
                    forceVisibleForExit = exit).visible
            assertTrue(visible(portrait, active))
            assertTrue(visible(portrait, active, true))
            assertFalse(visible(landscape, active))
            assertTrue(visible(portrait, active)) // portrait -> landscape -> portrait
            assertTrue(visible(landscape, raw.copy(titanium = raw.titanium.copy(hideInLandscape = false)).forIslandRendering()))
            assertTrue(visible(portrait, raw.copy(titanium = raw.titanium.copy(enabled = false)).forIslandRendering()))
            assertFalse(visible(landscape, raw.copy(titanium = raw.titanium.copy(enabled = false)).forIslandRendering()))
        }
    }

    @Test fun sharedSizeSwitchesLimitWithoutOverwritingIndividualProfiles() {
        val individual = ActivityVisualProfile(lightEnabled = true, motionEnabled = false, intensity = 0.8f)
        val raw = DynovaSettings(sizedActivityVisualProfiles = mapOf(ActivityVisualCategory.MUSIC to
            mapOf(IslandVisualSize.MEDIUM to individual)), titanium = TitaniumIslandSettings(enabled = true,
            lightingEnabled = true, mediumLight = false))
        val profile = raw.forIslandRendering().profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.MEDIUM)
        assertFalse(profile.lightEnabled); assertFalse(profile.motionEnabled)
        assertEquals(0.8f, profile.intensity, 0.001f)
        val back = raw.copy(titanium = raw.titanium.copy(enabled = false)).forIslandRendering()
        assertEquals(individual, back.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.MEDIUM))
        val motionOff = raw.copy(titanium = raw.titanium.copy(smallMotion = false)).forIslandRendering()
        assertFalse(motionOff.profileFor(ActivityVisualCategory.CALL, IslandVisualSize.SMALL).motionEnabled)
    }

    @Test fun movieModeOverridesExitVisibilityOnlyInTitaniumAndExpiresByDeadline() {
        val now = System.currentTimeMillis()
        val base = TitaniumIslandSettings(enabled = true, movieUntilEpochMs = now + 60_000L)
        assertTrue(base.movieModeActive(now))
        assertFalse(base.movieModeActive(now + 60_000L))
        assertTrue(base.copy(movieUntilEpochMs = -1).movieModeActive(now))
        assertFalse(base.copy(enabled = false).movieModeActive(now))
        val metrics = DisplayOverlayMetrics(2400, 1080, 3f, true, 90, false, 1200, 45, 0, 0)
        for (engine in listOf(ActiveOverlayEngine.SUPER_STATUS_BAR, ActiveOverlayEngine.FLOATING_SAFE)) {
            val active = DynovaSettings(titanium = base).forIslandRendering()
            assertFalse(OverlayGeometryEngine.computePlacement(metrics, active, IslandDisplayState.EXPANDED,
                engine, forceVisibleForExit = true).visible)
            val legacy = active.copy(titanium = base.copy(enabled = false))
            assertTrue(OverlayGeometryEngine.computePlacement(metrics, legacy, IslandDisplayState.COMPACT, engine).visible)
        }
    }

    private val engine = SmartPriorityEngine()
    private fun input(settings: DynovaSettings) = SmartPriorityEngine.ArbitrationInput(
        settings, IslandDisplayState.COMPACT, false, false, 1000L, 1,
        music = null, call = null, timer = null, battery = null, connectivity = null, notifications = emptyList())

    @Test fun alwaysHidePrivacyNeverExposesRecentOtpEvenOnUnlockedDevice() {
        val s = DynovaSettings(titanium = TitaniumIslandSettings(enabled = true, privacy = PrivacyMode.ALWAYS_HIDE_CONTENT)).forIslandRendering()
        val result = engine.arbitrate(input(s).copy(lastOtpCode = "123456"))
        assertNull(result.lastOtpCode)
    }

    @Test fun incomingCallWinsEvenWhenUserPreviouslySwitchedActivity() {
        val s = DynovaSettings(titanium = TitaniumIslandSettings(enabled = true)).forIslandRendering()
        val call = IslandActivity.Call("c", "phone", "Phone", "Caller", callStatus = CallStatus.INCOMING,
            callStartElapsedMs = null, isPrivateRedacted = false, canOpenCall = true, canAnswer = true, canEnd = false)
        val timer = IslandActivity.Timer("t", TimerMode.COUNTDOWN, null, 60000L, 61000L, 1000L, 60000L, true, false, false)
        val result = engine.arbitrate(input(s).copy(call = call, timer = timer))
        assertTrue(result.primaryActivity is IslandActivity.Call)
        assertTrue(result.allActiveActivities.any { it is IslandActivity.Timer })
    }

    @Test fun selectedActivityRemainsSelectedWhenPanelExpands() {
        val s = DynovaSettings(titanium = TitaniumIslandSettings(enabled = true)).forIslandRendering()
        val timer = IslandActivity.Timer("t", TimerMode.COUNTDOWN, null, 60000L, 61000L, 1000L, 60000L, true, false, false)
        val music = IslandActivity.Music("s", "track", "player", "Player", "Track", null, null, null,
            durationMs = 180000L, basePositionMs = 0L, positionUpdateElapsedMs = 1000L,
            playbackSpeed = 1f, status = PlaybackStatus.PLAYING, capabilities = MediaCapabilities(), availableSessions = emptyList())
        val compact = engine.arbitrate(input(s).copy(timer = timer, music = music))
        val expanded = engine.arbitrate(input(s).copy(timer = timer, music = music, requestedDisplayState = IslandDisplayState.EXPANDED))
        assertEquals(compact.primaryActivity?.activityKey, expanded.primaryActivity?.activityKey)
        assertEquals(2, expanded.allActiveActivities.size)
    }

    @Test fun modeAndSettingsSurviveDatastoreRecreation() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
            withTimeout(5000) { repo.initialLoadComplete.await() }
            val t = TitaniumIslandSettings(enabled = true, widthDp = 249, heightDp = 40,
                music = false, stopwatch = false, privacy = PrivacyMode.ALWAYS_HIDE_CONTENT, reducedMotion = true,
                hideInPortrait = false, tapCyclesSizes = true, lightingEnabled = true, smallLight = false,
                mediumLight = false, largeLight = false, smallMotion = false, mediumMotion = false, largeMotion = false,
                movieDurationMinutes = 137, hideInLandscape = false, movieUntilEpochMs = -1L,
                colorfulEffects = true, musicAuroraBackdrop = true, edgeLightMode = EdgeLightShowMode.PRISM_SWEEP,
                visualizerStyle = MusicVisualizerStyle.DOT_MATRIX, notificationMotion = NotificationEntryStyle.ELASTIC_POP,
                useActivityMotion = true, themeMode = DynovaThemeMode.CRYSTAL_WHITE, glassOpacity = 0.88f, swipeLeft = GestureAction.MEDIA_NEXT, swipeRight = GestureAction.MEDIA_PREVIOUS)
            repo.update { it.copy(titanium = t, compactWidthDp = 177) }
            delay(600)
            val reopened = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
            withTimeout(5000) { reopened.initialLoadComplete.await() }
            assertEquals(t, reopened.settings.value.titanium)
            assertEquals(177, reopened.settings.value.compactWidthDp)
        } finally { scope.cancel() }
    }
    @Test fun oldTitaniumPresetMigratesToPortraitVisibleLandscapeHidden() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
            withTimeout(5000) { repo.initialLoadComplete.await() }
            val old = """{"dynovaPresetVersion":5,"titanium":{"enabled":true,"width":249,"hideInPortrait":true}}"""
            assertTrue(repo.importPresetJson(old))
            assertTrue(repo.settings.value.titanium.hideInLandscape)
            assertEquals(249, repo.settings.value.titanium.widthDp)
            val metrics = DisplayOverlayMetrics(1080, 2400, 3f, false, 90, true, 540, 45, 90, 60)
            val settings = repo.settings.value.forIslandRendering()
            assertTrue(OverlayGeometryEngine.computePlacement(metrics, settings, IslandDisplayState.COMPACT, ActiveOverlayEngine.FLOATING_SAFE).visible)
            assertFalse(OverlayGeometryEngine.computePlacement(metrics.copy(widthPx = 2400, heightPx = 1080, isLandscape = true), settings, IslandDisplayState.COMPACT, ActiveOverlayEngine.FLOATING_SAFE).visible)
        } finally { scope.cancel() }
    }

    @Test fun titaniumEffectPreferencesAreProjectedWithoutChangingLegacyPreferences() {
        val t = TitaniumIslandSettings(enabled = true, lightingEnabled = true, colorfulEffects = true, themeMode = DynovaThemeMode.CRYSTAL_WHITE, glassOpacity = 0.88f,
            musicAuroraBackdrop = true, edgeLightMode = EdgeLightShowMode.PRISM_SWEEP,
            visualizerStyle = MusicVisualizerStyle.DOT_MATRIX, notificationMotion = NotificationEntryStyle.ELASTIC_POP,
            swipeLeft = GestureAction.MEDIA_NEXT, swipeRight = GestureAction.MEDIA_PREVIOUS)
        val raw = DynovaSettings(edgeLightShowMode = EdgeLightShowMode.VELVET_GLOW,
            musicVisualizerStyle = MusicVisualizerStyle.LIQUID_WAVE, titanium = t)
        val projected = raw.forIslandRendering()
        assertEquals(DynovaThemeMode.CRYSTAL_WHITE, projected.themeMode)
        assertEquals(0.88f, projected.glassOpacity, 0.001f)
        assertEquals(EdgeLightShowMode.PRISM_SWEEP, projected.edgeLightShowMode)
        assertEquals(MusicVisualizerStyle.DOT_MATRIX, projected.musicVisualizerStyle)
        assertEquals(NotificationEntryStyle.ELASTIC_POP, projected.notificationEntryStyle)
        assertEquals(GestureAction.MEDIA_NEXT, projected.swipeLeftAction)
        assertEquals(GestureAction.MEDIA_PREVIOUS, projected.swipeRightAction)
        assertTrue(projected.adaptiveAlbumAccent); assertTrue(projected.musicAuroraBackdrop)
        assertEquals(EdgeLightShowMode.PRISM_SWEEP, projected.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.LARGE).lightMode)
        val legacy = raw.copy(titanium = t.copy(enabled = false)).forIslandRendering()
        assertEquals(EdgeLightShowMode.VELVET_GLOW, legacy.edgeLightShowMode)
        assertEquals(MusicVisualizerStyle.LIQUID_WAVE, legacy.musicVisualizerStyle)
    }

    @Test fun legacyAdditionsPersistSeparatelyAndPreserveTitanium() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val repo = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
            withTimeout(5000) { repo.initialLoadComplete.await() }
            val additions = LegacyIslandAdditions(compactMusicPanel = true, directActivityPanel = true,
                movieButtonInPanel = true, metallicRim = true, rimIntensity = 0.7f,
                notificationAppIcon = true, fullNotificationBody = true, smallLight = false, largeMotion = false, countdownEnabled = false, stopwatchEnabled = true, movieDurationMinutes = 137, movieUntilEpochMs = -1L)
            val t = TitaniumIslandSettings(enabled = false, widthDp = 260, movieDurationMinutes = 30)
            repo.update { it.copy(legacyAdditions = additions, titanium = t) }
            delay(600)
            val reopened = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
            withTimeout(5000) { reopened.initialLoadComplete.await() }
            assertEquals(additions, reopened.settings.value.legacyAdditions)
            assertEquals(t, reopened.settings.value.titanium)
            val imported = reopened.exportPresetJson()
            assertTrue(reopened.importPresetJson(imported))
            assertEquals(-1L, reopened.settings.value.legacyAdditions.movieUntilEpochMs)
            assertTrue(reopened.settings.value.legacyAdditions.compactMusicPanel)
        } finally { scope.cancel() }
    }

    @Test fun legacyMovieHidesBothEnginesWithoutAffectingTitaniumDeadline() {
        val metrics = DisplayOverlayMetrics(1080, 2400, 3f, false, 90, true, 540, 45, 90, 60)
        val raw = DynovaSettings(legacyAdditions = LegacyIslandAdditions(movieUntilEpochMs = -1),
            titanium = TitaniumIslandSettings(enabled = false, movieUntilEpochMs = 0))
        assertTrue(raw.movieModeActive())
        assertFalse(raw.copy(titanium = raw.titanium.copy(enabled = true)).movieModeActive())
        for (engine in listOf(ActiveOverlayEngine.SUPER_STATUS_BAR, ActiveOverlayEngine.FLOATING_SAFE)) {
            assertFalse(OverlayGeometryEngine.computePlacement(metrics, raw, IslandDisplayState.EXPANDED, engine, forceVisibleForExit = true).visible)
            assertTrue(OverlayGeometryEngine.computePlacement(metrics, raw.copy(legacyAdditions = raw.legacyAdditions.copy(movieUntilEpochMs = 0)), IslandDisplayState.EXPANDED, engine).visible)
        }
    }

    @Test fun legacyTimerAndStopwatchVisibilityAreIndependentAndRespectMaster() {
        val settings = DynovaSettings(timerEnabled = true, legacyAdditions = LegacyIslandAdditions(countdownEnabled = false, stopwatchEnabled = true))
        assertFalse(settings.isTimerModeEnabled(TimerMode.COUNTDOWN))
        assertTrue(settings.isTimerModeEnabled(TimerMode.STOPWATCH))
        assertFalse(settings.copy(timerEnabled = false).isTimerModeEnabled(TimerMode.STOPWATCH))
        val t = settings.copy(titanium = TitaniumIslandSettings(enabled = true, timer = true, stopwatch = false))
        assertTrue(t.isTimerModeEnabled(TimerMode.COUNTDOWN))
        assertFalse(t.isTimerModeEnabled(TimerMode.STOPWATCH))
    }

    @Test fun legacySizeSwitchesRestrictWithoutOverwritingActivityProfile() {
        val individual = ActivityVisualProfile(lightEnabled = true, motionEnabled = true, intensity = 0.8f)
        val raw = DynovaSettings(activityVisualProfiles = mapOf(ActivityVisualCategory.MUSIC to individual),
            legacyAdditions = LegacyIslandAdditions(smallLight = false, largeMotion = false))
        assertFalse(raw.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.SMALL).lightEnabled)
        assertFalse(raw.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.LARGE).motionEnabled)
        assertTrue(raw.profileFor(ActivityVisualCategory.MUSIC, IslandVisualSize.MEDIUM).lightEnabled)
        assertEquals(individual, raw.activityVisualProfiles[ActivityVisualCategory.MUSIC])
    }

}
