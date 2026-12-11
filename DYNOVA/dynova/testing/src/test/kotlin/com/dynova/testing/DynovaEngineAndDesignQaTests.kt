package com.dynova.testing

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.dynova.core.TimeFormatter
import com.dynova.data.TimerEngineImpl
import com.dynova.designsystem.DynovaColorSchemes
import com.dynova.designsystem.DynovaMotion
import com.dynova.designsystem.DynovaPalette
import com.dynova.designsystem.DynovaRadius
import com.dynova.designsystem.DynovaSpacing
import com.dynova.designsystem.GlassElevationLevel
import com.dynova.domain.engine.MultiSessionSelector
import com.dynova.domain.engine.PlaybackPositionCalculator
import com.dynova.domain.engine.SmartPriorityEngine
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.DynovaSettings
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.MediaCapabilities
import com.dynova.domain.model.MediaSessionSummary
import com.dynova.domain.model.MultiIslandStyle
import com.dynova.domain.model.PerAppBehavior
import com.dynova.domain.model.PerAppRule
import com.dynova.domain.model.PlaybackStatus
import com.dynova.domain.model.PlugType
import com.dynova.domain.model.PriorityCategory
import com.dynova.domain.model.PrivacyMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class DynovaEngineAndDesignQaTests {

    // =========================================================================
    // 1. MUSIC ENGINE — PRECISION TIMING & PROGRESS TESTS (Section 5.D & 14)
    // =========================================================================

    private fun sampleMusic(
        basePos: Long = 30_000L,
        updateElapsed: Long = 10_000L,
        duration: Long? = 200_000L,
        speed: Float = 1.0f,
        status: PlaybackStatus = PlaybackStatus.PLAYING,
        pkg: String = "com.spotify.music"
    ) = IslandActivity.Music(
        sessionKey = "$pkg@1",
        trackSignature = "$pkg|t1",
        packageName = pkg,
        appName = "Spotify",
        title = "Track One",
        artist = "Artist",
        album = "Album",
        artworkCacheKey = null,
        durationMs = duration,
        basePositionMs = basePos,
        positionUpdateElapsedMs = updateElapsed,
        playbackSpeed = speed,
        status = status,
        capabilities = MediaCapabilities(
            canPlay = true,
            canPause = true,
            canTogglePlayPause = true,
            canSkipNext = true,
            canSkipPrevious = true,
            canSeek = duration != null && duration > 0L,
            canOpenApp = true
        ),
        availableSessions = emptyList()
    )

    @Test
    fun `music progress advances accurately using elapsedRealtime and playbackSpeed`() {
        val music = sampleMusic(basePos = 20_000L, updateElapsed = 10_000L, duration = 100_000L, speed = 1.0f)
        val snap = PlaybackPositionCalculator.compute(music, nowElapsedMs = 25_000L)
        assertEquals(35_000L, snap.currentPositionMs)
        assertEquals(65_000L, snap.remainingMs)
        assertEquals(0.35f, snap.fraction, 0.001f)
        assertTrue(snap.isDurationKnown)
        assertTrue(snap.isPlaying)

        // 1.5x playback speed test
        val fast = sampleMusic(basePos = 20_000L, updateElapsed = 10_000L, duration = 100_000L, speed = 1.5f)
        val fastSnap = PlaybackPositionCalculator.compute(fast, nowElapsedMs = 20_000L)
        assertEquals(35_000L, fastSnap.currentPositionMs)
        assertEquals(65_000L, fastSnap.remainingMs)
    }

    @Test
    fun `music progress freezes on pause and never yields negative or overflow time`() {
        val paused = sampleMusic(basePos = 42_000L, updateElapsed = 10_000L, duration = 180_000L, status = PlaybackStatus.PAUSED)
        val snap = PlaybackPositionCalculator.compute(paused, nowElapsedMs = 99_000L)
        assertEquals(42_000L, snap.currentPositionMs)
        assertEquals(138_000L, snap.remainingMs)
        assertFalse(snap.isPlaying)

        // Overflow clamp
        val nearEnd = sampleMusic(basePos = 195_000L, updateElapsed = 10_000L, duration = 200_000L)
        val clamped = PlaybackPositionCalculator.compute(nearEnd, nowElapsedMs = 30_000L)
        assertEquals(200_000L, clamped.currentPositionMs)
        assertEquals(0L, clamped.remainingMs)
        assertEquals(1.0f, clamped.fraction, 0.0001f)

        // Negative position clamp
        val negative = sampleMusic(basePos = -500L, updateElapsed = 10_000L, duration = 200_000L, status = PlaybackStatus.PAUSED)
        assertEquals(0L, PlaybackPositionCalculator.compute(negative, nowElapsedMs = 10_000L).currentPositionMs)
    }

    @Test
    fun `music progress handles unknown duration streams without fake numbers`() {
        val liveStream = sampleMusic(basePos = 12_000L, updateElapsed = 5_000L, duration = -1L)
        val snap = PlaybackPositionCalculator.compute(liveStream, nowElapsedMs = 10_000L)
        assertFalse(snap.isDurationKnown)
        assertNull(snap.remainingMs)
        assertEquals(17_000L, snap.currentPositionMs)
        assertEquals(TimeFormatter.UNKNOWN_DURATION_TEXT, TimeFormatter.formatRemaining(snap.remainingMs))
    }

    @Test
    fun `music seek reconciles optimistic position and yields to newer callback`() {
        val music = sampleMusic(basePos = 10_000L, updateElapsed = 5_000L, duration = 120_000L)
        val duringSeek = PlaybackPositionCalculator.compute(
            music = music,
            nowElapsedMs = 6_500L,
            pendingSeekTargetMs = 60_000L,
            pendingSeekIssuedElapsedMs = 6_000L
        )
        assertEquals(60_500L, duringSeek.currentPositionMs)

        // Player callback arrives at t=6800 confirming 59_800ms
        val updatedFromCallback = music.copy(basePositionMs = 59_800L, positionUpdateElapsedMs = 6_800L)
        val reconciled = PlaybackPositionCalculator.compute(
            music = updatedFromCallback,
            nowElapsedMs = 7_800L,
            pendingSeekTargetMs = 60_000L,
            pendingSeekIssuedElapsedMs = 6_000L
        )
        assertEquals(60_800L, reconciled.currentPositionMs)

        // Sanitize malformed epoch wall-clock reported as elapsedRealtime
        val sanitized = PlaybackPositionCalculator.sanitizeUpdateElapsedTime(1_763_400_000_000L, 50_000L)
        assertEquals(50_000L, sanitized)
    }

    // =========================================================================
    // 2. MULTI-PLAYER ARBITRATION & HYSTERESIS TESTS (Section 5.E)
    // =========================================================================

    @Test
    fun `multi-session selector prioritizes playing session and respects hysteresis and preferred player`() {
        val selector = MultiSessionSelector()
        val spotifyPaused = MediaSessionSummary(
            sessionKey = "spotify",
            packageName = "com.spotify.music",
            appName = "Spotify",
            title = "Song A",
            artist = "Artist A",
            status = PlaybackStatus.PAUSED,
            isPlaying = false,
            lastActiveElapsedMs = 10_000L
        )
        val ytmPaused = MediaSessionSummary(
            sessionKey = "ytm",
            packageName = "com.google.android.apps.youtube.music",
            appName = "YouTube Music",
            title = "Song B",
            artist = "Artist B",
            status = PlaybackStatus.PAUSED,
            isPlaying = false,
            lastActiveElapsedMs = 12_000L
        )

        // Within hysteresis window (stopped at 12_500, now 13_500, hysteresis 2_500ms) -> stick with Spotify
        val held = selector.select(
            MultiSessionSelector.SelectionInput(
                sessions = listOf(spotifyPaused, ytmPaused),
                currentSessionKey = "spotify",
                currentStoppedPlayingElapsedMs = 12_500L,
                manualPinnedSessionKey = null,
                manualPinnedAtElapsedMs = 0L,
                preferredPackage = "",
                hysteresisMs = 2_500L,
                nowElapsedMs = 13_500L
            )
        )
        assertEquals("spotify", held.selectedSessionKey)

        // If YouTube Music starts PLAYING, immediately promote it even during hysteresis
        val ytmPlaying = ytmPaused.copy(status = PlaybackStatus.PLAYING, isPlaying = true, lastActiveElapsedMs = 13_600L)
        val promoted = selector.select(
            MultiSessionSelector.SelectionInput(
                sessions = listOf(spotifyPaused, ytmPlaying),
                currentSessionKey = "spotify",
                currentStoppedPlayingElapsedMs = 12_500L,
                manualPinnedSessionKey = null,
                manualPinnedAtElapsedMs = 0L,
                preferredPackage = "com.spotify.music",
                hysteresisMs = 2_500L,
                nowElapsedMs = 13_700L
            )
        )
        assertEquals("ytm", promoted.selectedSessionKey)

        // Session destroyed -> cleanly fall back to remaining paused session
        val afterClose = selector.select(
            MultiSessionSelector.SelectionInput(
                sessions = listOf(spotifyPaused),
                currentSessionKey = "ytm",
                currentStoppedPlayingElapsedMs = null,
                manualPinnedSessionKey = null,
                manualPinnedAtElapsedMs = 0L,
                preferredPackage = "",
                hysteresisMs = 2_500L,
                nowElapsedMs = 20_000L
            )
        )
        assertEquals("spotify", afterClose.selectedSessionKey)
    }

    // =========================================================================
    // 3. SMART PRIORITY, MULTI-ISLAND, PRIVACY & FOCUS TESTS (Sections 6 & 7)
    // =========================================================================

    @Test
    fun `smart priority enforces Call over FinishingTimer over Music over Charging over Notification`() {
        val engine = SmartPriorityEngine()
        val settings = DynovaSettings(multiIslandEnabled = true, multiIslandStyle = MultiIslandStyle.SPLIT_CAPSULE)
        val now = 20_000L

        val call = IslandActivity.Call(
            callKey = "c1", packageName = "com.android.dialer", appName = "Phone",
            callerLabel = "Arash", callStatus = CallStatus.ACTIVE, callStartElapsedMs = 15_000L,
            isPrivateRedacted = false, canOpenCall = true, canAnswer = false, canEnd = true
        )
        val finishTimer = IslandActivity.Timer("t1", com.dynova.domain.model.TimerMode.COUNTDOWN, null, 60_000L, now + 5_000L, 0L, 5_000L, true, false, isFinishingSoon = true)
        val music = sampleMusic()
        val charging = IslandActivity.Battery(
            percentage = 76, isCharging = true, isFull = false, plugType = PlugType.AC,
            temperatureTenthsC = 300, voltageMv = 4100, chargingWatts = 27.5f,
            isLowBattery = false, alertUntilElapsedMs = now + 5_000L
        )
        val notif = IslandActivity.Notification(
            notificationKey = "n1", packageName = "org.telegram.messenger", appName = "Telegram",
            title = "Hello", body = "Secret msg", postTimeMs = now, alertUntilElapsedMs = now + 5_000L,
            isContentRedacted = false, forceCompactOnly = false, priorityBoost = false, canOpen = true
        )

        val resAll = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = settings,
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = music,
                call = call,
                timer = finishTimer,
                battery = charging,
                connectivity = null,
                notifications = listOf(notif)
            )
        )
        assertEquals(IslandDisplayState.MULTI_ACTIVITY, resAll.displayState)
        assertTrue(resAll.primaryActivity is IslandActivity.Call)
        assertTrue(resAll.secondaryActivity is IslandActivity.Timer)
        assertEquals(5, resAll.allActiveActivities.size)

        // Verify Privacy Mode redacts notification content on lockscreen
        val lockedNotifOnly = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = settings.copy(privacyMode = PrivacyMode.LOCKSCREEN_ONLY),
                requestedDisplayState = IslandDisplayState.EXPANDED,
                showQuickActions = false,
                isDeviceLocked = true,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = null,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = listOf(notif)
            )
        )
        val outNotif = lockedNotifOnly.primaryActivity as IslandActivity.Notification
        assertTrue(outNotif.isContentRedacted)
        assertNull(outNotif.title)
        assertNull(outNotif.body)

        // Verify Focus Mode suppresses notifications completely
        val focusModeRes = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = settings.copy(focusModeEnabled = true),
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = now,
                cycleIndex = 0,
                music = null,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = listOf(notif)
            )
        )
        assertNull(focusModeRes.primaryActivity)
        assertEquals(IslandDisplayState.HIDDEN, focusModeRes.displayState)

        // Verify Per-App Rule COMPACT_ONLY blocks expansion
        val compactRuleSettings = settings.copy(
            perAppRules = mapOf(
                "org.telegram.messenger" to PerAppRule("org.telegram.messenger", PerAppBehavior.COMPACT_ONLY)
            )
        )
        val forcedCompact = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = compactRuleSettings,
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
                notifications = listOf(notif)
            )
        )
        assertEquals(IslandDisplayState.COMPACT, forcedCompact.displayState)
    }

    // =========================================================================
    // 4. TIMER ENGINE & TIME FORMATTER TESTS
    // =========================================================================

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `countdown timer enters finishing-soon and completes cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val clock = FakeClockProvider(elapsedMs = 1_000L)
        val timerEngine = TimerEngineImpl(scope, clock, null, null, null)

        timerEngine.startCountdown(20_000L, "Focus")
        val started = timerEngine.activeTimer.value
        assertNotNull(started)
        assertTrue(requireNotNull(started).isRunning)
        assertFalse(started.isFinishingSoon)

        clock.advanceBy(10_000L)
        assertEquals(10_000L, timerEngine.computeDisplayMillis(started, clock.elapsedRealtime()))

        clock.advanceBy(10_500L)
        scope.advanceTimeBy(25_000L)
        val completed = timerEngine.activeTimer.value
        assertNotNull(completed)
        assertTrue(requireNotNull(completed).isFinished)
        assertEquals(0L, timerEngine.computeDisplayMillis(completed, clock.elapsedRealtime()))
    }

    @Test
    fun `time formatter guarantees clean tabular strings without negatives`() {
        assertEquals("00:00", TimeFormatter.formatDuration(0L))
        assertEquals("03:25", TimeFormatter.formatDuration(205_000L))
        assertEquals("1:02:09", TimeFormatter.formatDuration(3_729_000L))
        assertEquals("-01:15", TimeFormatter.formatRemaining(75_000L))
        assertEquals("--:--", TimeFormatter.formatDuration(null))
        assertEquals("--:--", TimeFormatter.formatDuration(-1L))
    }

    // =========================================================================
    // 5. DESIGN SYSTEM QA — MONOCHROME PALETTE, WCAG >= 4.5:1, 4PT GRID, ZERO HARDCODES
    // =========================================================================

    private fun wcagContrast(fg: Color, bg: Color): Float {
        val l1 = fg.luminance()
        val l2 = bg.luminance()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun isStrictMonochrome(c: Color): Boolean {
        if (c.alpha == 0f) return true
        // Allow ChromeSilver (#BFC3C7) which has exact spec delta of 8/255 (~0.032f); zero saturated hues
        val maxDiff = max(max(abs(c.red - c.green), abs(c.green - c.blue)), abs(c.red - c.blue))
        return maxDiff <= 0.04f
    }

    @Test
    fun `all three themes are strictly monochrome and pass WCAG AA 4_5 to 1 contrast`() {
        val schemes = listOf(
            DynovaColorSchemes.ObsidianChrome,
            DynovaColorSchemes.CrystalWhite,
            DynovaColorSchemes.PrismaticMono
        )

        schemes.forEach { s ->
            val allTokens = listOf(
                s.background, s.backgroundSecondary, s.backgroundAccentGlow,
                s.surfaceBase, s.surfaceElevated, s.surfacePrismaticMid,
                s.capsuleBase, s.capsulePrismaticMid, s.bubbleFill, s.bubbleActiveFill,
                s.divider, s.borderStrong, s.borderSubtle, s.specularLight,
                s.textHeadline, s.textImportant, s.textPrimary, s.textSecondary,
                s.textHighlight, s.textInverse, s.iconActive, s.iconInactive,
                s.controlTrackOff, s.controlTrackOn, s.controlThumbOff, s.controlThumbOn
            )
            allTokens.forEach { color ->
                assertTrue(
                    "Non-monochrome color detected in ${s.mode}: $color",
                    isStrictMonochrome(color)
                )
            }

            // WCAG AA >= 4.5:1 for headline, primary, and secondary text on both background and cards
            val headlineOnBg = wcagContrast(s.textHeadline, s.background)
            val headlineOnCard = wcagContrast(s.textHeadline, s.surfaceBase)
            val secondaryOnBg = wcagContrast(s.textSecondary, s.background)
            val secondaryOnCard = wcagContrast(s.textSecondary, s.surfaceBase)
            val inverseOnActive = wcagContrast(s.textInverse, s.controlTrackOn)

            assertTrue("${s.mode} headline/bg contrast=$headlineOnBg", headlineOnBg >= 4.5f)
            assertTrue("${s.mode} headline/card contrast=$headlineOnCard", headlineOnCard >= 4.5f)
            assertTrue("${s.mode} secondary/bg contrast=$secondaryOnBg", secondaryOnBg >= 4.5f)
            assertTrue("${s.mode} secondary/card contrast=$secondaryOnCard", secondaryOnCard >= 4.5f)
            assertTrue("${s.mode} inverse/control contrast=$inverseOnActive", inverseOnActive >= 4.5f)

            // Dark theme rule (Section 2.6): secondary text >= ChromeSilver (#BFC3C7) luminance
            if (!s.isLight) {
                assertTrue(
                    "${s.mode} secondary text darker than ChromeSilver",
                    s.textSecondary.luminance() >= DynovaPalette.ChromeSilver.luminance() - 0.001f
                )
            }
        }
    }

    @Test
    fun `spacing tokens strictly follow 4pt grid, spring physics and 5 elevation levels`() {
        DynovaSpacing.allCoreScaleTokens().forEach { token ->
            assertEquals("Off-grid token: $token", 0f, token.value % 4f, 0.001f)
        }
        assertEquals(64f, DynovaSpacing.SettingRowHeight.value, 0.001f)
        assertEquals(40f, DynovaSpacing.IconBubbleSize.value, 0.001f)
        assertEquals(28f, DynovaRadius.Panel.value, 0.001f)
        assertEquals(32f, DynovaRadius.CapsuleExpanded.value, 0.001f)
        assertTrue(DynovaMotion.CapsuleSpringDamping in 0.75f..0.85f)
        assertTrue(DynovaMotion.CapsuleSpringStiffness in 300f..500f)
        assertEquals(0.96f, DynovaMotion.PressScale, 0.001f)
        assertEquals(5, GlassElevationLevel.entries.size)
    }

    @Test
    fun `presentation and overlay modules contain zero hardcoded Color hex or stock Material icons`() {
        val projectRoot = File("..").canonicalFile
        val uiDirs = listOf(
            File(projectRoot, "presentation/src/main/kotlin"),
            File(projectRoot, "overlay/src/main/kotlin")
        ).filter { it.exists() }

        val hexColorRegex = Regex("""Color\s*\(\s*0x""")
        val materialIconRegex = Regex("""Icons\.(Default|Filled|Outlined|Rounded|Sharp)""")

        uiDirs.forEach { dir ->
            dir.walkTopDown().filter { it.extension == "kt" }.forEach { file ->
                val text = file.readText()
                assertFalse(
                    "Hardcoded Color(0x...) found in ${file.name}",
                    hexColorRegex.containsMatchIn(text)
                )
                assertFalse(
                    "Stock Material icon found in ${file.name}",
                    materialIconRegex.containsMatchIn(text)
                )
            }
        }
    }

    @Test
    fun `autoHideWhenIdle hides idle capsule and immediately surfaces real activities`() {
        val engine = SmartPriorityEngine()
        val settings = DynovaSettings(autoHideWhenIdle = true)

        val idleRes = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = settings,
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = 1_000L,
                cycleIndex = 0,
                music = null,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = emptyList()
            )
        )
        assertEquals(IslandDisplayState.HIDDEN, idleRes.displayState)
        assertNull(idleRes.primaryActivity)

        // When music starts, capsule surfaces cleanly in COMPACT
        val music = IslandActivity.Music(
            sessionKey = "spotify:1",
            packageName = "com.spotify.music",
            appName = "Spotify",
            title = "Midnight",
            artist = "Glass",
            album = null,
            artworkCacheKey = null,
            durationMs = 200_000L,
            basePositionMs = 12_000L,
            positionUpdateElapsedMs = 1_000L,
            playbackSpeed = 1f,
            status = PlaybackStatus.PLAYING,
            capabilities = MediaCapabilities(canPlay = true, canPause = true),
            availableSessions = emptyList(),
            trackSignature = "spotify:1:Midnight"
        )
        val activeRes = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = settings,
                requestedDisplayState = IslandDisplayState.COMPACT,
                showQuickActions = false,
                isDeviceLocked = false,
                nowElapsedMs = 1_000L,
                cycleIndex = 0,
                music = music,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = emptyList()
            )
        )
        assertEquals(IslandDisplayState.COMPACT, activeRes.displayState)
        assertTrue(activeRes.primaryActivity is IslandActivity.Music)

        // When Quick Actions requested, expands cleanly even with no background activity
        val qaRes = engine.arbitrate(
            SmartPriorityEngine.ArbitrationInput(
                settings = settings,
                requestedDisplayState = IslandDisplayState.EXPANDED,
                showQuickActions = true,
                isDeviceLocked = false,
                nowElapsedMs = 1_000L,
                cycleIndex = 0,
                music = null,
                call = null,
                timer = null,
                battery = null,
                connectivity = null,
                notifications = emptyList()
            )
        )
        assertEquals(IslandDisplayState.EXPANDED, qaRes.displayState)
        assertTrue(qaRes.showQuickActions)
    }

    @Test
    fun `v3_0 capsule geometry and multi_engine defaults are calibrated for real punch_hole status bars`() {
        val defaults = DynovaSettings()
        assertEquals(36, defaults.compactHeightDp)
        assertEquals(204, defaults.compactWidthDp)
        assertEquals(122, defaults.idleWidthDp)
        assertEquals(30, defaults.cutoutSafeGapDp)
        assertFalse(defaults.allowDragToMove)
        assertTrue(defaults.pureOledBlackCapsule)
        assertTrue(defaults.agslLiquidShaderEnabled)
        assertEquals(0.94f, defaults.expandedWidthFraction, 0.001f)
        assertEquals(188, defaults.expandedMinHeightDp)
        assertEquals(com.dynova.domain.model.OverlayEngineMode.HYBRID_AUTO, defaults.overlayEngineMode)
        assertEquals(com.dynova.domain.model.StatusBarPlacement.COVER_STATUS_BAR, defaults.statusBarPlacement)
        assertTrue(defaults.notificationMediaFallbackEnabled)
        assertTrue(defaults.audioHardwareGuardEnabled)
        assertTrue(defaults.autoHideWhenIdle)
    }

    @Test
    fun `multi_engine overlay guarantees zero full_screen blur, zero shadow box, opaque core, and privacy lock`() {
        val projectRoot = File("..").canonicalFile
        val controllerFile = File(
            projectRoot,
            "overlay/src/main/kotlin/com/dynova/overlay/OverlayWindowController.kt"
        )
        val a11yServiceFile = File(
            projectRoot,
            "overlay/src/main/kotlin/com/dynova/overlay/DynovaAccessibilityOverlayService.kt"
        )
        val a11yXmlFile = File(
            projectRoot,
            "app/src/main/res/xml/dynova_accessibility_service.xml"
        )
        val capsuleFile = File(
            projectRoot,
            "overlay/src/main/kotlin/com/dynova/overlay/DynovaIslandCapsule.kt"
        )
        val glassFile = File(
            projectRoot,
            "designsystem/src/main/kotlin/com/dynova/designsystem/DynovaGlass.kt"
        )

        val controllerCode = controllerFile.readText()
        assertFalse(
            "FLAG_BLUR_BEHIND must never be enabled (only cleared with .inv())",
            Regex("""or\s+WindowManager\.LayoutParams\.FLAG_BLUR_BEHIND""").containsMatchIn(controllerCode)
        )
        assertFalse(
            "FLAG_DIM_BEHIND must never be enabled",
            Regex("""or\s+WindowManager\.LayoutParams\.FLAG_DIM_BEHIND""").containsMatchIn(controllerCode)
        )
        assertTrue(controllerCode.contains("blurBehindRadius = 0"))
        assertTrue(controllerCode.contains("dimAmount = 0f"))
        assertTrue(controllerCode.contains("FLAG_NOT_FOCUSABLE"))
        assertTrue(controllerCode.contains("FLAG_NOT_TOUCH_MODAL"))
        assertTrue(controllerCode.contains("isForceDarkAllowed = false"))
        assertTrue(controllerCode.contains("outlineProvider = null"))

        // Engine W1 uses TYPE_ACCESSIBILITY_OVERLAY and enforces strict privacy lock in XML
        val a11yCode = a11yServiceFile.readText()
        assertTrue(a11yCode.contains("TYPE_ACCESSIBILITY_OVERLAY"))
        val a11yXml = a11yXmlFile.readText()
        assertTrue(a11yXml.contains("""android:canRetrieveWindowContent="false""""))
        assertTrue(a11yXml.contains("""android:canRequestFilterKeyEvents="false""""))
        assertTrue(a11yXml.contains("""android:canPerformGestures="false""""))
        assertTrue(a11yXml.contains("""android:accessibilityEventTypes="""""))

        // Capsule must never draw exterior shadow box and must enforce solid 100% opaque shield
        val capsuleCode = capsuleFile.readText()
        assertTrue(capsuleCode.contains("drawOuterShadow = false"))

        val glassCode = glassFile.readText()
        assertTrue(glassCode.contains("solidCapsuleShieldColor"))
        assertFalse(
            "BlurMaskFilter must not be used (causes clipped rectangular halo on overlay/GPU)",
            glassCode.contains("android.graphics.BlurMaskFilter") || glassCode.contains("BlurMaskFilter(")
        )
    }
}
