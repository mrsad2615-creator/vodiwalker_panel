package com.dynova.testing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.dynova.core.ArtworkMemoryCache
import com.dynova.core.HapticEngine
import com.dynova.core.InMemoryDiagnosticsLogger
import com.dynova.designsystem.DynovaTheme
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.ActivityVisualProfile
import com.dynova.domain.model.ActivityAccent
import com.dynova.domain.model.IslandVisualSize
import com.dynova.domain.model.baseActivityProfileFor
import com.dynova.domain.model.AnimationSpeedPreset
import com.dynova.domain.model.AppLanguage
import com.dynova.domain.model.ConnectivityEventKind
import com.dynova.domain.model.DailyStats
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.profileFor
import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.EdgeLightShowMode
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.MediaCapabilities
import com.dynova.domain.model.MediaCustomActionItem
import com.dynova.domain.model.MediaSessionSummary
import com.dynova.domain.model.MusicVisualizerStyle
import com.dynova.domain.model.NotificationEntryStyle
import com.dynova.domain.model.NotificationHistoryItem
import com.dynova.domain.model.PerAppRule
import com.dynova.domain.model.PlaybackStatus
import com.dynova.domain.model.QuickActionState
import com.dynova.domain.model.QuickActionType
import com.dynova.domain.repository.BatteryConnectivityContract
import com.dynova.domain.repository.MediaEngineContract
import com.dynova.domain.repository.NotificationEngineContract
import com.dynova.domain.repository.QuickActionController
import com.dynova.domain.repository.SettingsRepository
import com.dynova.domain.repository.TimerEngineContract
import com.dynova.overlay.DynovaIslandCapsule
import com.dynova.overlay.IslandCoordinator
import com.dynova.overlay.TestScenario
import com.dynova.settings.DynovaSettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * DYNOVA v5.0.0 "Aurora Cinema & Hyper-Fluid Edition" — Comprehensive Logic & Native Skia Pixel QA Suite.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class DynovaV5AuroraCinemaAndFluidTests {

    @get:Rule
    val composeRule = createComposeRule()

    private val priorityEngine = SmartPriorityEngine()

    @Test
    fun albumTriadExtractor_producesThreeDistinctLuminousConcertHues_andRejectsMonochrome() {
        // Multicolor concert cover: vibrant violet top-left + cyan center + coral bottom-right
        val cover = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(cover)
        canvas.drawRect(
            0f, 0f, 128f, 128f,
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 128f, 128f,
                    intArrayOf(
                        Color.rgb(138, 66, 255),
                        Color.rgb(20, 198, 255),
                        Color.rgb(255, 76, 130)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
        )
        val cache = ArtworkMemoryCache()
        val triad = cache.extractAlbumTriad(cover)
        assertNotNull("Vibrant multicolor artwork must yield a 3-color Concert Triad", triad)
        val nonNull = requireNotNull(triad)
        assertNotEquals("Primary and secondary triad accents must be distinct", nonNull.primaryArgb, nonNull.secondaryArgb)
        assertNotEquals("Primary and tertiary triad accents must be distinct", nonNull.primaryArgb, nonNull.tertiaryArgb)

        // Verify all 3 accents have OLED-ready luminosity (HSV Value >= 0.70)
        listOf(nonNull.primaryArgb, nonNull.secondaryArgb, nonNull.tertiaryArgb).forEach { argb ->
            val hsv = FloatArray(3)
            Color.colorToHSV(argb, hsv)
            assertTrue("Triad color HSV value (${hsv[2]}) must be >= 0.70 for dark OLED contrast", hsv[2] >= 0.70f)
            assertTrue("Triad color saturation (${hsv[1]}) must be >= 0.35", hsv[1] >= 0.35f)
        }

        // Pure grayscale cover should return null so classic aurora/monochrome fallback applies
        val mono = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(92, 92, 92))
        }
        assertNull("Monochrome grayscale artwork should cleanly return null triad", cache.extractAlbumTriad(mono))
    }

    @Test
    fun perActivityVisualProfilesAreIndependentAndSurvivePresetRoundTrip() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
        val music = com.dynova.domain.model.ActivityVisualProfile(accent = com.dynova.domain.model.ActivityAccent.OCEAN, intensity = 0.4f)
        val call = com.dynova.domain.model.ActivityVisualProfile(lightEnabled = false, motionEnabled = false, accent = com.dynova.domain.model.ActivityAccent.SUNSET)
        val mc = com.dynova.domain.model.ActivityVisualCategory.MUSIC
        val cc = com.dynova.domain.model.ActivityVisualCategory.CALL
        repo.update { it.copy(activityVisualProfiles = mapOf(mc to music, cc to call)) }
        val backup = repo.exportPresetJson()
        repo.update { it.copy(activityVisualProfiles = emptyMap()) }
        assertTrue(repo.importPresetJson(backup))
        assertEquals(music, repo.settings.value.activityVisualProfiles[mc])
        assertEquals(call, repo.settings.value.activityVisualProfiles[cc])
        kotlinx.coroutines.delay(600)
        val reopened = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
        kotlinx.coroutines.withTimeout(5000) { reopened.initialLoadComplete.await() }
        assertEquals(music, reopened.settings.value.activityVisualProfiles[mc])
        assertEquals(call, reopened.settings.value.activityVisualProfiles[cc])
    }

    @Test
    fun legacySizeProfilesRemainStoredAndUnifiedProfileSurvivesRoundTrip() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
        val cat = ActivityVisualCategory.MUSIC
        val small = IslandVisualSize.SMALL
        val large = IslandVisualSize.LARGE
        val sm = ActivityVisualProfile(accent = ActivityAccent.OCEAN)
        val lg = ActivityVisualProfile(accent = ActivityAccent.SUNSET)
        val unified = ActivityVisualProfile(accent = ActivityAccent.VIOLET)
        val old = mapOf(cat to mapOf(small to sm, large to lg))
        repo.update { it.copy(sizedActivityVisualProfiles = old, unifiedActivityVisualProfiles = emptyMap()) }
        assertEquals(lg, repo.settings.value.baseActivityProfileFor(cat, small))
        repo.update { it.copy(unifiedActivityVisualProfiles = mapOf(cat to unified)) }
        val backup = repo.exportPresetJson()
        repo.update { it.copy(unifiedActivityVisualProfiles = emptyMap(), sizedActivityVisualProfiles = emptyMap()) }
        assertTrue(repo.importPresetJson(backup))
        assertEquals(old, repo.settings.value.sizedActivityVisualProfiles)
        assertEquals(unified, repo.settings.value.baseActivityProfileFor(cat, small))
        kotlinx.coroutines.delay(600)
        val reopened = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())
        kotlinx.coroutines.withTimeout(5000) { reopened.initialLoadComplete.await() }
        assertEquals(old, reopened.settings.value.sizedActivityVisualProfiles)
        assertEquals(unified, reopened.settings.value.baseActivityProfileFor(cat, large))
    }

    @Test
    fun offlineJsonPresetBackupAndRestore_roundTripsAllV5StudioSettings_andRejectsInvalidInput() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = DynovaSettingsDataStore(ctx, scope, FakeClockProvider())

        repo.update {
            it.copy(
                themeMode = DynovaThemeMode.PRISMATIC_MONO,
                language = AppLanguage.PERSIAN,
                compactWidthDp = 228,
                compactHeightDp = 40,
                musicVisualizerStyle = MusicVisualizerStyle.ORBITAL_RING,
                edgeLightShowMode = EdgeLightShowMode.PRISM_SWEEP,
                lightShowIntensity = 0.92f,
                musicAuroraBackdrop = true,
                notificationEntryStyle = NotificationEntryStyle.ELASTIC_POP,
                notificationDurationSeconds = 7,
                notificationCountdownArc = true,
                smartReplyChipsEnabled = true,
                volumeHudEnabled = true,
                dndAlertsEnabled = true,
                animationSpeed = AnimationSpeedPreset.CINEMATIC,
                quickActions = listOf(
                    QuickActionType.AUDIO_OUTPUT,
                    QuickActionType.FLASHLIGHT,
                    QuickActionType.TIMER_5_MIN,
                    QuickActionType.FOCUS_MODE
                )
            )
        }

        val exported = repo.exportPresetJson()
        assertTrue("Exported JSON was: $exported", exported.contains("dynovaPresetVersion"))
        assertTrue(exported.contains("ORBITAL_RING"))
        assertTrue(exported.contains("PRISM_SWEEP"))

        // Reject malformed or non-DYNOVA payloads without corrupting live settings
        assertFalse(repo.importPresetJson(""))
        assertFalse(repo.importPresetJson("not json at all"))
        assertFalse(repo.importPresetJson("{\"hello\":\"world\"}"))

        // Mutate settings, then restore exported JSON and assert full fidelity
        repo.update {
            it.copy(
                themeMode = DynovaThemeMode.OBSIDIAN_CHROME,
                compactWidthDp = 180,
                musicVisualizerStyle = MusicVisualizerStyle.DOT_MATRIX,
                edgeLightShowMode = EdgeLightShowMode.OFF,
                notificationEntryStyle = NotificationEntryStyle.SILK_GLIDE,
                notificationDurationSeconds = 3,
                volumeHudEnabled = false
            )
        }

        assertTrue("Valid v5 JSON preset must restore cleanly", repo.importPresetJson(exported))
        val restored = repo.settings.value
        assertEquals(DynovaThemeMode.PRISMATIC_MONO, restored.themeMode)
        assertEquals(228, restored.compactWidthDp)
        assertEquals(40, restored.compactHeightDp)
        assertEquals(MusicVisualizerStyle.ORBITAL_RING, restored.musicVisualizerStyle)
        assertEquals(EdgeLightShowMode.PRISM_SWEEP, restored.edgeLightShowMode)
        assertEquals(0.92f, restored.lightShowIntensity, 0.01f)
        assertEquals(NotificationEntryStyle.ELASTIC_POP, restored.notificationEntryStyle)
        assertEquals(7, restored.notificationDurationSeconds)
        assertTrue(restored.volumeHudEnabled)
        assertTrue(restored.dndAlertsEnabled)
        assertEquals(QuickActionType.AUDIO_OUTPUT, restored.quickActions.first())
    }

    @Test
    fun priorityEngine_handlesVolumeHudPeekOverMusic_dndGating_andStackedNotificationPager() {
        val now = 20_000L
        val music = IslandActivity.Music(
            sessionKey = "spotify",
            trackSignature = "track_1",
            packageName = "com.spotify.music",
            appName = "Spotify",
            title = "Starboy",
            artist = "The Weeknd",
            album = "Starboy",
            artworkCacheKey = null,
            durationMs = 230_000L,
            basePositionMs = 45_000L,
            positionUpdateElapsedMs = now,
            playbackSpeed = 1f,
            status = PlaybackStatus.PLAYING,
            capabilities = MediaCapabilities(canPause = true, canTogglePlayPause = true, canSeek = true),
            availableSessions = emptyList()
        )
        val volHud = IslandActivity.Connectivity(
            eventId = "volume_hud",
            kind = ConnectivityEventKind.VOLUME_CHANGED,
            deviceName = "AirPods Pro",
            batteryPercent = 72,
            alertUntilElapsedMs = now + 2_200L
        )

        // 1. Live Volume HUD peeks briefly ahead of playing music while music becomes secondary droplet!
        val peek = priorityEngine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(volumeHudEnabled = true, multiIslandEnabled = true),
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = music,
                call = null,
                timer = null,
                battery = null,
                connectivity = volHud,
                notifications = emptyList()
            )
        )
        assertEquals(IslandDisplayState.MULTI_ACTIVITY, peek.displayState)
        assertEquals("connectivity:volume_hud", peek.primaryActivity?.activityKey)
        assertEquals("music:spotify", peek.secondaryActivity?.activityKey)

        // 2. When volumeHudEnabled = false, Volume HUD is strictly filtered out
        val suppressed = priorityEngine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(volumeHudEnabled = false),
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = music,
                call = null,
                timer = null,
                battery = null,
                connectivity = volHud,
                notifications = emptyList()
            )
        )
        assertEquals("music:spotify", suppressed.primaryActivity?.activityKey)

        // 3. Multi-notification stack pager cycles cleanly through 3 concurrent messages
        val n1 = IslandActivity.Notification("k1", "pkg.a", "Telegram", title = "Sara", body = "Hi 1", postTimeMs = 300L, alertUntilElapsedMs = now + 6_000L, isContentRedacted = false, forceCompactOnly = false, priorityBoost = false, canOpen = true)
        val n2 = IslandActivity.Notification("k2", "pkg.b", "WhatsApp", title = "Amir", body = "Hi 2", postTimeMs = 200L, alertUntilElapsedMs = now + 6_000L, isContentRedacted = false, forceCompactOnly = false, priorityBoost = false, canOpen = true)
        val n3 = IslandActivity.Notification("k3", "pkg.c", "SMS", title = "Nima", body = "Hi 3", postTimeMs = 100L, alertUntilElapsedMs = now + 6_000L, isContentRedacted = false, forceCompactOnly = false, priorityBoost = false, canOpen = true)

        val page2 = priorityEngine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = DynovaSettings(),
                requestedDisplayState = IslandDisplayState.EXPANDED,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = null,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = listOf(n1, n2, n3),
                notificationPageIndex = 1,
                lastOtpCode = "918273",
                lastOtpKey = "otp_k"
            )
        )
        assertEquals(3, page2.totalNotificationCount)
        assertEquals(1, page2.activeNotificationIndex)
        assertEquals("notif:k2", page2.primaryActivity?.activityKey)
        assertEquals("918273", page2.lastOtpCode)
    }

    @Test
    fun nativeSkiaPixelProof_v5MusicAuroraLightShow_preservesPureBlackCameraAndZeroExteriorHalo() {
        val outDir = File("/var/tmp/dynova_v5_qa").apply { mkdirs() }
        val h = buildCoordinatorHarness(AppLanguage.PERSIAN)

        // Render Compact Music Capsule with AURORA_FLOW light-show + 32dp selfie camera cutout gap
        h.coordinator.startTestScenario(TestScenario.MUSIC)
        var capturedView: View? = null
        composeRule.setContent {
            capturedView = LocalView.current
            val pres = h.coordinator.presentation.collectAsState().value
            val baseSt = h.settingsFlow.collectAsState().value
            DynovaTheme(settings = baseSt) {
                Box(modifier = Modifier.padding(18.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(
                        presentation = pres.copy(isMediumCard = false),
                        settings = baseSt.copy(
                            edgeLightShowMode = EdgeLightShowMode.AURORA_FLOW,
                            lightShowIntensity = 0.92f,
                            musicVisualizerStyle = MusicVisualizerStyle.HARMONIC_BARS,
                            pureOledBlackCapsule = true
                        ),
                        coordinator = h.coordinator,
                        artworkCache = h.artworkCache,
                        quickActionState = QuickActionState(flashlightAvailable = true),
                        screenInteractive = true,
                        maxAvailableWidth = 360.dp,
                        cutoutCenterGapDp = 32.dp
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val view = requireNotNull(capturedView)
        val bmp = renderTransparentBitmap(view)
        savePng(bmp, File(outDir, "01_v5_compact_music_aurora.png"))

        // Corner outside the capsule MUST be 100% transparent (alpha == 0 — zero rectangular halo!)
        assertEquals("Exterior corner alpha must be 0", 0, Color.alpha(bmp.getPixel(4, 4)))
        assertEquals("Exterior right alpha must be 0", 0, Color.alpha(bmp.getPixel(bmp.width - 5, 4)))

        // Center punch-hole pixel MUST remain exact #000000 (ARGB 255, 0, 0, 0) for seamless camera fusion!
        val density = view.resources.displayMetrics.density
        val pillCenterX = bmp.width / 2
        val pillCenterY = ((18f + 18f) * density).toInt().coerceIn(0, bmp.height - 1)
        val holePixel = bmp.getPixel(pillCenterX, pillCenterY)
        assertEquals("Center punch-hole alpha must be 255", 255, Color.alpha(holePixel))
        assertEquals("Center punch-hole R must be 0", 0, Color.red(holePixel))
        assertEquals("Center punch-hole G must be 0", 0, Color.green(holePixel))
        assertEquals("Center punch-hole B must be 0", 0, Color.blue(holePixel))

        // Verify genuine vibrant Aurora Edge Light-Show rim pixels exist near the top/bottom capsule perimeter!
        var luminousRimPixels = 0
        for (x in 0 until bmp.width) {
            for (y in 0 until bmp.height) {
                val px = bmp.getPixel(x, y)
                if (Color.alpha(px) == 255) {
                    val r = Color.red(px)
                    val g = Color.green(px)
                    val b = Color.blue(px)
                    val chroma = maxOf(r, g, b) - minOf(r, g, b)
                    if (chroma >= 28 && maxOf(r, g, b) >= 45) {
                        luminousRimPixels++
                    }
                }
            }
        }
        assertTrue(
            "Concert Aurora Light-Show + 3-color visualizer must produce rich chromatic pixels (got $luminousRimPixels)",
            luminousRimPixels > 120
        )
    }

    @Test
    fun nativeSkiaPixelProof_v5ExpandedConcertPlayer_smartReplies_volumeHud_andCommandHub() {
        val outDir = File("/var/tmp/dynova_v5_qa").apply { mkdirs() }
        val h = buildCoordinatorHarness(AppLanguage.PERSIAN)
        val stageScenario = MutableStateFlow(0)

        var capturedView: View? = null
        composeRule.setContent {
            capturedView = LocalView.current
            val pres = h.coordinator.presentation.collectAsState().value
            val st = h.settingsFlow.collectAsState().value
            val stage = stageScenario.collectAsState().value
            DynovaTheme(settings = st) {
                Box(modifier = Modifier.padding(14.dp), contentAlignment = Alignment.TopCenter) {
                    DynovaIslandCapsule(
                        presentation = if (stage == 3) {
                            pres.copy(lastOtpCode = "482915", lastOtpKey = "otp_recent")
                        } else pres,
                        settings = st,
                        coordinator = h.coordinator,
                        artworkCache = h.artworkCache,
                        quickActionState = QuickActionState(flashlightAvailable = true, superActionsAvailable = true),
                        screenInteractive = true,
                        maxAvailableWidth = 376.dp
                    )
                }
            }
        }

        // Stage 0: Expanded Aurora Concert Music Player (Vinyl LP + Aurora Mesh + Liquid Scrub + Like + Output)
        h.settingsFlow.value = h.settingsFlow.value.copy(
            musicVisualizerStyle = MusicVisualizerStyle.VINYL_STUDIO,
            edgeLightShowMode = EdgeLightShowMode.AURORA_FLOW,
            musicAuroraBackdrop = true,
            lightShowIntensity = 0.90f
        )
        h.coordinator.startTestScenario(TestScenario.MUSIC)
        h.coordinator.setDisplayState(IslandDisplayState.EXPANDED)
        stageScenario.value = 0
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Midnight Horizon").assertIsDisplayed()
        savePng(renderTransparentBitmap(requireNotNull(capturedView)), File(outDir, "02_v5_expanded_concert_music.png"))

        // Stage 1: Expanded Persian RTL Notification with Stacked Pager (1/2) & 1-Tap Smart Reply Chips
        h.coordinator.startTestScenario(TestScenario.NOTIFICATION)
        h.coordinator.setDisplayState(IslandDisplayState.EXPANDED)
        stageScenario.value = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithText("سارا محمدی").assertIsDisplayed()
        composeRule.onNodeWithText("1/2").assertIsDisplayed()
        composeRule.onNodeWithText("باشه 👍").assertIsDisplayed()
        savePng(renderTransparentBitmap(requireNotNull(capturedView)), File(outDir, "03_v5_expanded_smart_reply_fa.png"))

        // Stage 2: Compact Live Media Volume HUD (76%)
        h.coordinator.startTestScenario(TestScenario.VOLUME_HUD)
        h.coordinator.setDisplayState(IslandDisplayState.COMPACT)
        stageScenario.value = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithText("76%").assertIsDisplayed()
        savePng(renderTransparentBitmap(requireNotNull(capturedView)), File(outDir, "04_v5_compact_volume_hud.png"))

        // Stage 3: Expanded Pocket Command Hub (Recent OTP Rescue + Quick Actions + 25m Pomodoro)
        h.coordinator.stopTestMode()
        h.coordinator.setDisplayState(IslandDisplayState.EXPANDED)
        stageScenario.value = 3
        composeRule.waitForIdle()
        composeRule.onNodeWithText("482915").assertIsDisplayed()
        composeRule.onNodeWithText("۲۵د پومودورو").assertIsDisplayed()
        val hubBmp = renderTransparentBitmap(requireNotNull(capturedView))
        assertEquals("Expanded Command Hub exterior corner must be 100% transparent", 0, Color.alpha(hubBmp.getPixel(3, 3)))
        savePng(hubBmp, File(outDir, "05_v5_expanded_command_hub_fa.png"))
    }

    private data class Harness(
        val coordinator: IslandCoordinator,
        val settingsFlow: MutableStateFlow<DynovaSettings>,
        val artworkCache: ArtworkMemoryCache
    )

    private fun buildCoordinatorHarness(language: AppLanguage): Harness {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val clock = FakeClockProvider()
        val cache = ArtworkMemoryCache()
        val diag = InMemoryDiagnosticsLogger(clock)
        val haptics = HapticEngine(ctx)
        val settingsFlow = MutableStateFlow(
            DynovaSettings(
                language = language,
                themeMode = DynovaThemeMode.OBSIDIAN_CHROME,
                islandEnabled = true
            )
        )
        val settingsRepo = object : SettingsRepository {
            override val settings: StateFlow<DynovaSettings> = settingsFlow
            override val dailyStats: StateFlow<DailyStats> = MutableStateFlow(DailyStats(clock.epochDay))
            override suspend fun update(transform: (DynovaSettings) -> DynovaSettings) {
                settingsFlow.value = transform(settingsFlow.value)
            }
            override suspend fun updatePerAppRule(rule: PerAppRule) {}
            override suspend fun resetGeometry() {}
            override suspend fun resetPriorityOrder() {}
            override suspend fun incrementActivityCount() {}
            override suspend fun incrementNotificationCount() {}
            override suspend fun incrementTrackCount() {}
            override suspend fun incrementTimerCompletedCount() {}
            override fun exportPresetJson(): String = "{\"dynovaPresetVersion\":5}"
            override suspend fun importPresetJson(rawJson: String): Boolean = true
        }
        val media = object : MediaEngineContract {
            override val activeMusic = MutableStateFlow<IslandActivity.Music?>(null)
            override val allSessions = MutableStateFlow<List<MediaSessionSummary>>(emptyList())
            override val isMonitoring = MutableStateFlow(true)
            override val trackChangeToken = MutableStateFlow(0L)
            override fun togglePlayPause() {}
            override fun play() {}
            override fun pause() {}
            override fun skipNext() {}
            override fun skipPrevious() {}
            override fun seekTo(positionMs: Long) {}
            override fun seekBy(deltaMs: Long) {}
            override fun triggerCustomAction(actionId: String): Boolean = true
            override fun openAudioOutputSwitcher(): Boolean = true
            override fun selectSession(sessionKey: String) {}
            override fun openActivePlayerApp(): Boolean = true
            override fun openPlayerPackage(packageName: String): Boolean = true
            override fun notifyHeadphoneEvent() {}
            override fun refreshSessions() {}
        }
        val notif = object : NotificationEngineContract {
            override val activeNotifications = MutableStateFlow<List<IslandActivity.Notification>>(emptyList())
            override val activeCall = MutableStateFlow<IslandActivity.Call?>(null)
            override val listenerConnected = MutableStateFlow(true)
            override val history = MutableStateFlow<List<NotificationHistoryItem>>(emptyList())
            override fun openNotification(notificationKey: String): Boolean = true
            override fun dismissNotification(notificationKey: String) {}
            override fun sendInlineReply(notificationKey: String, replyText: String): Boolean = true
            override fun triggerNotificationAction(notificationKey: String, actionIndex: Int): Boolean = true
            override fun copyOtpCode(notificationKey: String, code: String): Boolean = true
            override fun openActiveCall(): Boolean = true
            override fun answerActiveCall(): Boolean = true
            override fun endActiveCall(): Boolean = true
            override suspend fun deleteHistoryItem(id: String) {}
            override suspend fun clearHistory() {}
            override fun requestListenerRebind() {}
        }
        val timer = object : TimerEngineContract {
            override var repeatMode = com.dynova.domain.engine.TimerRepeat.NONE
            override val activeTimer = MutableStateFlow<IslandActivity.Timer?>(null)
            override val timerCompletedToken = MutableStateFlow(0L)
            override fun startCountdown(durationMs: Long, label: String?) {}
            override fun startStopwatch(label: String?) {}
            override fun pauseOrResume() {}
            override fun addOneMinute() {}
            override fun reset() {}
            override fun stopAndClear() {}
        }
        val battery = object : BatteryConnectivityContract {
            override val batteryState = MutableStateFlow<IslandActivity.Battery?>(null)
            override val connectivityEvent = MutableStateFlow<IslandActivity.Connectivity?>(null)
            override val isScreenInteractive = MutableStateFlow(true)
            override val isSystemBatterySaver = MutableStateFlow(false)
            override val isRegistered = MutableStateFlow(true)
            override val isDeviceLocked = MutableStateFlow(false)
            override fun dismissConnectivityAlert() {}
            override fun dismissBatteryPulse() {}
        }
        val qa = object : QuickActionController {
            override val state = MutableStateFlow(QuickActionState(flashlightAvailable = true, superActionsAvailable = true))
            override suspend fun execute(action: QuickActionType) {}
            override fun refresh() {}
        }
        val coord = IslandCoordinator(
            scope = scope,
            clock = clock,
            settingsRepository = settingsRepo,
            mediaEngine = media,
            notificationEngine = notif,
            timerEngine = timer,
            batteryMonitor = battery,
            quickActionController = qa,
            artworkCache = cache,
            hapticEngine = haptics,
            diagnostics = diag
        )
        return Harness(coord, settingsFlow, cache)
    }

    private fun renderTransparentBitmap(view: View): Bitmap {
        val w = view.width.coerceAtLeast(1)
        val h = view.height.coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        view.draw(Canvas(bmp))
        return bmp
    }

    private fun savePng(bmp: Bitmap, target: File) {
        FileOutputStream(target).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
